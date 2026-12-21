package ua.uateacher.service.bootstrap;

import java.util.Arrays;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.JsonNodeFactory;
import ua.uateacher.common.security.AuthMode;
import ua.uateacher.persistence.jpa.entity.Household;
import ua.uateacher.persistence.jpa.entity.Parent;
import ua.uateacher.persistence.jpa.entity.UserAccount;
import ua.uateacher.persistence.jpa.repository.HouseholdRepository;
import ua.uateacher.persistence.jpa.repository.ParentRepository;
import ua.uateacher.persistence.jpa.repository.UserAccountRepository;
import ua.uateacher.service.config.properties.AuthProperties;

/** With {@code uat.auth.mode=DEV_STUB} creates the configured household and parent once; refused in prod. */
@Component
@RequiredArgsConstructor
@Slf4j
public class DevDataInitializer {
    private final AuthProperties props;
    private final Environment env;
    private final HouseholdRepository households;
    private final UserAccountRepository accounts;
    private final ParentRepository parents;

    @EventListener(ApplicationStartedEvent.class)
    @Transactional
    public void ensureDevParent() {
        if (props.mode() != AuthMode.DEV_STUB) return;
        if (Arrays.asList(env.getActiveProfiles()).contains("prod"))
            throw new IllegalStateException("uat.auth.mode=DEV_STUB is not allowed in the prod profile");
        var dev = props.dev();
        if (!households.existsById(dev.householdId())) {
            households.save(Household.builder()
                    .id(dev.householdId())
                    .name(dev.householdName())
                    .build());
            log.info("Dev household {} created", dev.householdId());
        }
        if (!accounts.existsById(dev.parentId())) {
            accounts.save(UserAccount.builder()
                    .id(dev.parentId())
                    .householdId(dev.householdId())
                    .username("dev-parent-" + dev.parentId().toString().substring(0, 8))
                    .passwordHash("!dev-stub-no-login")
                    .role("PARENT")
                    .status("ACTIVE")
                    .build());
        }
        if (!parents.existsById(dev.parentId())) {
            parents.insert(Parent.builder()
                    .id(dev.parentId())
                    .householdId(dev.householdId())
                    .userAccountId(dev.parentId())
                    .displayName(dev.parentName())
                    .notificationPrefs(JsonNodeFactory.instance.objectNode())
                    .build());
            log.info("Dev parent {} created", dev.parentId());
        }
        log.warn("DEV_STUB authentication: every request acts as parent {}", dev.parentId());
    }
}
