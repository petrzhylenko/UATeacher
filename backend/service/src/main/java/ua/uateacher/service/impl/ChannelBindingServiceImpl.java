package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;
import static ua.uateacher.common.exception.ExceptionUtils.throwIf;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.AuditEntry;
import ua.uateacher.common.domain.BindingStatus;
import ua.uateacher.common.domain.Channel;
import ua.uateacher.common.domain.NotificationType;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.contract.model.ChannelBindingResponse;
import ua.uateacher.contract.model.PairingCodeResponse;
import ua.uateacher.integration.config.properties.TelegramProperties;
import ua.uateacher.integration.telegram.TelegramClient;
import ua.uateacher.persistence.jpa.entity.ChannelBinding;
import ua.uateacher.persistence.jpa.repository.ChannelBindingRepository;
import ua.uateacher.persistence.jpa.repository.ParentRepository;
import ua.uateacher.service.AuditService;
import ua.uateacher.service.ChannelBindingService;
import ua.uateacher.service.NotificationService;
import ua.uateacher.service.support.ParentTexts;

/**
 * Pairing (S-18.1, ARCH-05 TP1): the console shows a one-time code (8 characters from an alphabet without look-alikes,
 * 15 minutes, only its SHA-256 stored); the parent sends it to the bot from a private chat, which verifies the binding.
 * A Telegram user gets at most {@value #MAX_FAILURES} wrong codes an hour. Telegram user and chat ids are never logged.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ChannelBindingServiceImpl implements ChannelBindingService {
    static final Duration CODE_TTL = Duration.ofMinutes(15);
    static final int MAX_FAILURES = 5;
    static final Duration FAILURE_WINDOW = Duration.ofHours(1);
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int CODE_LENGTH = 8;
    private static final Pattern CODE = Pattern.compile("[A-Z0-9]{" + CODE_LENGTH + "}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ChannelBindingRepository bindings;
    private final ParentRepository parents;
    private final NotificationService notifications;
    private final AuditService audit;
    private final ObjectProvider<TelegramClient> telegram;
    private final TelegramProperties telegramProps;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();

    // ------------------------------------------------------------------ console

    @Override
    @Transactional
    public PairingCodeResponse createPairingCode() {
        throwIf(Objects.isNull(telegram.getIfAvailable()), ErrorCode.TELEGRAM_NOT_CONFIGURED);
        UUID householdId = RequestContext.householdId();
        UUID parentId = RequestContext.actor().uuid();
        Instant now = clock.instant();
        bindings.findByParentIdAndStatus(parentId, BindingStatus.PENDING).forEach(old -> {
            old.setStatus(BindingStatus.REVOKED);
            old.setRevokedAt(now);
        });
        bindings.flush();
        String code = newCode();
        ChannelBinding b = bindings.saveAndFlush(ChannelBinding.builder()
                .id(Ids.next())
                .householdId(householdId)
                .parentId(parentId)
                .channel(Channel.TELEGRAM)
                .status(BindingStatus.PENDING)
                .pairingCodeHash(hash(code))
                .pairingExpiresAt(now.plus(CODE_TTL))
                .createdAt(now)
                .build());
        log.info("Pairing code issued for binding {}", b.getId());
        return new PairingCodeResponse(
                b.getId(),
                code.substring(0, 4) + "-" + code.substring(4),
                b.getPairingExpiresAt(),
                StringUtils.hasText(telegramProps.botUsername()) ? telegramProps.botUsername() : null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChannelBindingResponse> list() {
        UUID me = RequestContext.actor().uuid();
        Instant now = clock.instant();
        return bindings
                .findByHouseholdIdAndStatusInOrderByCreatedAtDesc(
                        RequestContext.householdId(), List.of(BindingStatus.VERIFIED, BindingStatus.PENDING))
                .stream()
                .filter(b -> b.getStatus() == BindingStatus.VERIFIED
                        || (b.getParentId().equals(me)
                                && b.getPairingExpiresAt().isAfter(now)))
                .map(b -> new ChannelBindingResponse(
                        b.getId(),
                        b.getParent().getDisplayName(),
                        ChannelBindingResponse.ChannelEnum.TELEGRAM,
                        b.getStatus(),
                        b.getCreatedAt(),
                        b.getVerifiedAt(),
                        b.getStatus() == BindingStatus.PENDING ? b.getPairingExpiresAt() : null,
                        b.getParentId().equals(me)))
                .toList();
    }

    @Override
    @Transactional
    public void revoke(UUID bindingId) {
        ChannelBinding b = bindings.findById(bindingId)
                .filter(x -> x.getHouseholdId().equals(RequestContext.householdId()))
                .filter(x -> x.getStatus() != BindingStatus.REVOKED)
                .orElseThrow(() -> notFound("ChannelBinding"));
        b.setStatus(BindingStatus.REVOKED);
        b.setRevokedAt(clock.instant());
        bindings.saveAndFlush(b);
        audit.record(AuditEntry.of(
                "CHANNEL_BINDING_REVOKED",
                "ChannelBinding",
                b.getId(),
                Map.of("parentId", b.getParentId().toString())));
        log.info("Channel binding {} revoked", b.getId());
    }

    // ------------------------------------------------------------------ the bot

    @Override
    public void onTelegramMessage(String chatId, String chatType, String fromUserId, String text) {
        if (Objects.isNull(chatId) || Objects.isNull(fromUserId)) return;
        if (!"private".equals(chatType)) {
            reply(chatId, ParentTexts.GROUP_REFUSED);
            return;
        }
        Optional<String> code = code(text);
        if (code.isEmpty()) {
            boolean bound = bindings.findByChannelAndExternalUserIdAndStatus(
                            Channel.TELEGRAM, fromUserId, BindingStatus.VERIFIED)
                    .isPresent();
            reply(chatId, bound ? ParentTexts.HELP_BOUND : ParentTexts.UNKNOWN_USER);
            return;
        }
        if (tooManyFailures(fromUserId)) {
            reply(chatId, ParentTexts.TOO_MANY_ATTEMPTS);
            return;
        }
        Optional<ChannelBinding> pending = bindings.findByPairingCodeHashAndStatus(
                        hash(code.get()), BindingStatus.PENDING)
                .filter(b -> b.getPairingExpiresAt().isAfter(clock.instant()));
        if (pending.isEmpty()) {
            fail(fromUserId);
            reply(chatId, ParentTexts.CODE_INVALID);
            return;
        }
        ChannelBinding b = pending.get();
        RequestContext.runAs(
                new RequestContext.Context(Actor.parent(b.getParentId()), b.getHouseholdId(), Ids.next()),
                () -> tx.executeWithoutResult(t -> verify(b.getId(), chatId, fromUserId)));
        failures.remove(fromUserId);
        reply(chatId, ParentTexts.BOUND);
    }

    private void verify(UUID bindingId, String chatId, String fromUserId) {
        Instant now = clock.instant();
        // the same Telegram account bound again (a new code, another parent's console): the old binding ends
        bindings.findByChannelAndExternalUserIdAndStatus(Channel.TELEGRAM, fromUserId, BindingStatus.VERIFIED)
                .ifPresent(old -> {
                    old.setStatus(BindingStatus.REVOKED);
                    old.setRevokedAt(now);
                    bindings.saveAndFlush(old);
                });
        ChannelBinding b = bindings.findById(bindingId).orElseThrow();
        b.setStatus(BindingStatus.VERIFIED);
        b.setExternalUserId(fromUserId);
        b.setChatId(chatId);
        b.setVerifiedAt(now);
        b.setPairingCodeHash(null);
        b.setPairingExpiresAt(null);
        bindings.saveAndFlush(b);
        audit.record(AuditEntry.of(
                "CHANNEL_BINDING_VERIFIED",
                "ChannelBinding",
                b.getId(),
                Map.of("parentId", b.getParentId().toString())));
        String name =
                parents.findById(b.getParentId()).map(p -> p.getDisplayName()).orElse("батьки");
        // every parent hears about a new chat bound to the household (ARCH-05 TP3)
        notifications.notifyHousehold(
                b.getHouseholdId(),
                NotificationType.CHANNEL_BOUND,
                b.getId().toString(),
                Map.of("bindingId", b.getId().toString()),
                ParentTexts.channelBound(name),
                b.getParentId());
        log.info("Channel binding {} verified", b.getId());
    }

    private void reply(String chatId, String text) {
        TelegramClient client = telegram.getIfAvailable();
        if (Objects.isNull(client)) return;
        try {
            client.sendMessage(chatId, text);
        } catch (RuntimeException e) {
            log.warn("Telegram reply not sent: {}", e.getMessage());
        }
    }

    // ------------------------------------------------------------------ codes

    /** "/start ABCD-EFGH", "abcd efgh" or "ABCDEFGH". */
    static Optional<String> code(String text) {
        if (!StringUtils.hasText(text)) return Optional.empty();
        String t = text.strip();
        if (t.startsWith("/start")) t = t.substring("/start".length());
        t = t.replaceAll("[\\s-]", "").toUpperCase(java.util.Locale.ROOT);
        return CODE.matcher(t).matches() ? Optional.of(t) : Optional.empty();
    }

    private static String newCode() {
        StringBuilder b = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) b.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return b.toString();
    }

    static String hash(String code) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private boolean tooManyFailures(String user) {
        Deque<Instant> d = failures.get(user);
        if (Objects.isNull(d)) return false;
        synchronized (d) {
            Instant since = clock.instant().minus(FAILURE_WINDOW);
            while (!d.isEmpty() && d.peekFirst().isBefore(since)) d.pollFirst();
            return d.size() >= MAX_FAILURES;
        }
    }

    private void fail(String user) {
        Deque<Instant> d = failures.computeIfAbsent(user, k -> new ArrayDeque<>());
        synchronized (d) {
            d.addLast(clock.instant());
        }
    }
}
