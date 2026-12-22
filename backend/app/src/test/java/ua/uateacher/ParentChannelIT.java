package ua.uateacher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.NotificationType;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.integration.llm.FakeLlmProvider;
import ua.uateacher.integration.llm.LlmProvider;
import ua.uateacher.integration.telegram.FakeTelegramClient;
import ua.uateacher.integration.telegram.TelegramClient;
import ua.uateacher.messaging.producer.DocumentEventProducer;
import ua.uateacher.service.NotificationService;
import ua.uateacher.service.ReportService;
import ua.uateacher.support.FakeLlm;
import ua.uateacher.support.IntegrationTest;
import ua.uateacher.support.TestLogin;

/** Parent channel (S-18.1, S-18.2): pairing, notifications with dedup and retries, the daily report. */
@IntegrationTest
class ParentChannelIT {
    static final UUID H = TestLogin.HOUSEHOLD;
    static final JsonMapper JSON = JsonMapper.shared();
    static final String CHAT = "7001";

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    TelegramClient telegramClient;

    @Autowired
    LlmProvider provider;

    @Autowired
    NotificationService notifications;

    @Autowired
    ReportService reports;

    @Autowired
    DocumentEventProducer documentEvents;

    @Autowired
    TransactionTemplate tx;

    FakeTelegramClient telegram;
    FakeLlmProvider fake;
    UUID student;

    @BeforeEach
    void setUp() {
        telegram = (FakeTelegramClient) telegramClient;
        fake = (FakeLlmProvider) provider;
        cleanUp();
        telegram.reset();
        student = UUID.randomUUID();
        jdbc.sql("insert into profile.student (id, household_id, first_name, last_name, current_grade)"
                        + " values (:s, :h, 'Олеся', 'Коваль', 3)")
                .param("s", student)
                .param("h", H)
                .update();
    }

    @AfterEach
    void tearDown() {
        fake.reset();
        telegram.reset();
        cleanUp();
    }

    @Test
    void aPairingCodeBindsTheParentsPrivateChatAndStrangersGetNothing() throws Exception {
        JsonNode pairing = post("/api/parent/telegram/pairing-codes", HttpStatus.CREATED);
        String code = pairing.path("code").asString();
        assertThat(code).matches("[A-Z2-9]{4}-[A-Z2-9]{4}");
        assertThat(jdbc.sql("select pairing_code_hash from iam.channel_binding where id = :id")
                        .param("id", UUID.fromString(pairing.path("bindingId").asString()))
                        .query(String.class)
                        .single())
                .hasSize(64)
                .doesNotContain(code.replace("-", ""));

        // a group chat and a stranger without a code get a fixed reply and nothing else
        telegram.receive("-1009", "group", "9001", code);
        telegram.receive("9002", "private", "9002", "привіт, покажи оцінки");
        awaitReply("-1009", "особистих повідомленнях");
        awaitReply("9002", "лише батькам");
        assertThat(bindingStatus(pairing)).isEqualTo("PENDING");

        // the parent sends the code from a private chat (with /start, lower case, without the dash)
        telegram.receive(CHAT, "private", "8001", "/start " + code.toLowerCase().replace("-", ""));
        awaitReply(CHAT, "Готово");
        assertThat(bindingStatus(pairing)).isEqualTo("VERIFIED");
        JsonNode list = get("/api/parent/channel-bindings");
        assertThat(list.size()).isEqualTo(1);
        assertThat(list.at("/0/status").asString()).isEqualTo("VERIFIED");
        assertThat(list.at("/0/mine").asBoolean()).isTrue();
        assertThat(jdbc.sql(
                                "select count(*) from platform.audit_log where household_id = :h and action = 'CHANNEL_BINDING_VERIFIED' and entity_id = :id")
                        .param("h", H)
                        .param("id", UUID.fromString(pairing.path("bindingId").asString()))
                        .query(Integer.class)
                        .single())
                .isEqualTo(1);

        // the code is spent; guessing is limited per Telegram user
        telegram.receive("9003", "private", "9003", code);
        awaitReply("9003", "не підійшов");
        for (int i = 0; i < 5; i++) telegram.receive("9004", "private", "9004", "AAAA-AAA" + (char) ('A' + i));
        telegram.receive("9004", "private", "9004", "BBBB-BBBB");
        await().atMost(Duration.ofSeconds(10))
                .until(() -> telegram.sentTo("9004").size() == 6);
        assertThat(telegram.sentTo("9004").getLast().text()).contains("Забагато");

        // the parent unbinds: nothing more is queued for the chat
        mvc.delete()
                .uri("/api/parent/channel-bindings/" + pairing.path("bindingId").asString())
                .exchange()
                .assertThat()
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(get("/api/parent/channel-bindings").size()).isZero();
        assertThat(queue(NotificationType.TASK_BLOCKED, "after-revoke", "x")).isZero();
    }

    @Test
    void eventsBecomeNotificationsOnceAndFailedSendsAreRetried() throws Exception {
        UUID binding = bind();
        UUID version = UUID.randomUUID();
        for (int i = 0; i < 2; i++) // the same document twice: one notification (dedup key)
        RequestContext.runAs(
                    new RequestContext.Context(Actor.system("test"), H, Ids.next()),
                    () -> tx.executeWithoutResult(
                            t -> documentEvents.processed(UUID.randomUUID(), version, 1, "TEXTBOOK", 10, 3)));
        await().atMost(Duration.ofSeconds(20)).until(() -> count("CONTENT_REVIEW_WAITING") == 1);
        Thread.sleep(500);
        assertThat(count("CONTENT_REVIEW_WAITING")).isEqualTo(1);

        assertThat(notifications.sendDue()).isEqualTo(1);
        assertThat(telegram.sentTo(CHAT).getLast().text()).contains("Пропозицій на перевірку: 3");

        // a transient failure is retried after a backoff; a permanent one fails at once
        telegram.failFor(CHAT::equals, true);
        assertThat(queue(NotificationType.TASK_BLOCKED, "t1", "Олеся: завдання чекає"))
                .isEqualTo(1);
        assertThat(notifications.sendDue()).isZero();
        JsonNode row = notification("TASK_BLOCKED");
        assertThat(row.path("status").asString()).isEqualTo("PENDING");
        assertThat(row.path("attempts").asInt()).isEqualTo(1);
        assertThat(row.path("lastError").asString()).contains("fake failure");
        telegram.failFor(chat -> false, true);
        jdbc.sql(
                        "update comms.notification set next_attempt_at = now() - interval '1 second' where household_id = :h and status = 'PENDING'")
                .param("h", H)
                .update();
        assertThat(notifications.sendDue()).isEqualTo(1);
        row = notification("TASK_BLOCKED");
        assertThat(row.path("status").asString()).isEqualTo("SENT");
        assertThat(row.path("attempts").asInt()).isEqualTo(2);

        telegram.failFor(CHAT::equals, false);
        queue(NotificationType.EVALUATION_INCONCLUSIVE, "e1", "перевірка");
        notifications.sendDue();
        assertThat(notification("EVALUATION_INCONCLUSIVE").path("status").asString())
                .isEqualTo("FAILED");

        // a notification queued before the chat was unbound is cancelled, not sent
        telegram.failFor(chat -> false, true);
        queue(NotificationType.TASK_BLOCKED, "t2", "ще одне");
        jdbc.sql("update iam.channel_binding set status = 'REVOKED', revoked_at = now() where id = :id")
                .param("id", binding)
                .update();
        int before = telegram.sentTo(CHAT).size();
        notifications.sendDue();
        assertThat(telegram.sentTo(CHAT)).hasSize(before);
        assertThat(get("/api/parent/notifications").findValues("status").stream()
                        .map(JsonNode::asString))
                .contains("SENT", "FAILED", "CANCELLED");
    }

    @Test
    void theDailyReportIsBuiltFromFactsOnceAndSentWithOrWithoutTheNarrative() throws Exception {
        bind();
        fake.respondWith(r -> r.system().startsWith("You write a short evening summary")
                ? FakeLlmProvider.text("Дитина сьогодні спокійно **попрацювала** і впоралася із завданнями.")
                : FakeLlmProvider.text("{}"));
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Europe/Kyiv"));
        JsonNode report = asSystem(() -> JSON.valueToTree(reports.buildDaily(student, today)));
        assertThat(report.at("/facts/attemptsSubmitted").asInt()).isZero();
        assertThat(report.path("narrative").asString())
                .isEqualTo("Дитина сьогодні спокійно попрацювала і впоралася із завданнями.");
        assertThat(report.path("text").asString())
                .contains("Звіт за", "Олеся", "навчальної активності не було", "💬 Дитина", "Контрольний код журналу")
                .doesNotContain("Коваль");
        // no name in what the model saw
        LlmProvider.Request call = fake.requests().stream()
                .filter(r -> r.system().startsWith("You write a short evening summary"))
                .findFirst()
                .orElseThrow();
        assertThat(FakeLlm.allText(call)).contains("<report_facts").doesNotContain("Олеся", "Коваль");

        // built once per day; the report goes out through the channel
        JsonNode again = asSystem(() -> JSON.valueToTree(reports.buildDaily(student, today)));
        assertThat(again.at("/summary/reportId").asString())
                .isEqualTo(report.at("/summary/reportId").asString());
        assertThat(count("DAILY_REPORT")).isEqualTo(1);
        notifications.sendDue();
        assertThat(telegram.sentTo(CHAT).getLast().text()).startsWith("📘 Звіт за");
        assertThat(get("/api/parent/reports").at("/0/status").asString()).isEqualTo("SENT");
        assertThat(get("/api/parent/reports/" + report.at("/summary/reportId").asString())
                        .path("text")
                        .asString())
                .isEqualTo(report.path("text").asString());

        // the model refuses: the report still goes out, without the narrative
        fake.respondWith(r -> FakeLlmProvider.refusal("cyber"));
        JsonNode plain = asSystem(() -> JSON.valueToTree(reports.buildDaily(student, today.minusDays(1))));
        assertThat(plain.path("narrative").isNull() || plain.path("narrative").isMissingNode())
                .isTrue();
        assertThat(jdbc.sql("select narrative_failure from comms.report where id = :id")
                        .param(
                                "id",
                                UUID.fromString(plain.at("/summary/reportId").asString()))
                        .query(String.class)
                        .single())
                .isNotBlank();
        assertThat(plain.path("text").asString()).doesNotContain("💬");
        assertThat(count("DAILY_REPORT")).isEqualTo(2);
    }

    @Test
    void theReportJobRunsAtTheHouseholdsLocalReportHour() {
        fake.respondWith(r -> FakeLlmProvider.text("Гарний день."));
        // 2026-12-10 17:00 UTC = 19:00 Kyiv: not yet; 18:00 UTC = 20:00 Kyiv: the report hour
        reports.runDue(Instant.parse("2026-12-10T17:00:00Z"));
        assertThat(reportCount()).isZero();
        reports.runDue(Instant.parse("2026-12-10T18:00:00Z"));
        assertThat(reportCount()).isEqualTo(1);
        assertThat(jdbc.sql("select period_from from comms.report where student_id = :s")
                        .param("s", student)
                        .query(Instant.class)
                        .single())
                .isEqualTo(Instant.parse("2026-12-09T22:00:00Z"));
    }

    // ------------------------------------------------------------------ helpers

    private UUID bind() throws Exception {
        String code = post("/api/parent/telegram/pairing-codes", HttpStatus.CREATED)
                .path("code")
                .asString();
        telegram.receive(CHAT, "private", "8001", code);
        awaitReply(CHAT, "Готово");
        return jdbc.sql("select id from iam.channel_binding where household_id = :h and status = 'VERIFIED'")
                .param("h", H)
                .query(UUID.class)
                .single();
    }

    private int queue(NotificationType type, String ref, String body) {
        return tx.execute(t -> notifications.notifyHousehold(H, type, ref, Map.of(), body, null));
    }

    private JsonNode notification(String type) throws Exception {
        for (JsonNode n : get("/api/parent/notifications"))
            if (n.path("type").asString().equals(type)) return n;
        throw new AssertionError("no " + type);
    }

    private int count(String type) {
        return jdbc.sql("select count(*) from comms.notification where household_id = :h and notification_type = :t")
                .param("h", H)
                .param("t", type)
                .query(Integer.class)
                .single();
    }

    private int reportCount() {
        return jdbc.sql("select count(*) from comms.report where student_id = :s")
                .param("s", student)
                .query(Integer.class)
                .single();
    }

    private String bindingStatus(JsonNode pairing) {
        return jdbc.sql("select status from iam.channel_binding where id = :id")
                .param("id", UUID.fromString(pairing.path("bindingId").asString()))
                .query(String.class)
                .single();
    }

    private void awaitReply(String chat, String contains) {
        await().atMost(Duration.ofSeconds(10))
                .until(() ->
                        telegram.sentTo(chat).stream().anyMatch(s -> s.text().contains(contains)));
    }

    private static <T> T asSystem(java.util.concurrent.Callable<T> body) {
        try {
            return RequestContext.callAs(new RequestContext.Context(Actor.system("test"), H, Ids.next()), body::call);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private JsonNode get(String uri) throws Exception {
        var r = mvc.get().uri(uri).exchange();
        assertThat(r).hasStatus(HttpStatus.OK);
        return JSON.readTree(r.getResponse().getContentAsString());
    }

    private JsonNode post(String uri, HttpStatus expected) throws Exception {
        var r = mvc.post().uri(uri).contentType(MediaType.APPLICATION_JSON).exchange();
        assertThat(r).hasStatus(expected);
        return JSON.readTree(r.getResponse().getContentAsString());
    }

    private void cleanUp() {
        for (String sql : List.of(
                "delete from comms.notification where household_id = :h",
                "delete from comms.report where household_id = :h",
                "delete from iam.channel_binding where household_id = :h",
                "delete from profile.student where household_id = :h and first_name = 'Олеся' and id not in (select student_id from curriculum.enrollment)"))
            jdbc.sql(sql).param("h", H).update();
    }
}
