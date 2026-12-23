package ua.uateacher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.messaging.Topology;
import ua.uateacher.support.IntegrationTest;
import ua.uateacher.support.TestPdfs;

/**
 * S-02.5, ARCH-11 §10: draft-then-commit wizard. Invalid drafts are kept, finish re-validates, creates the student,
 * login, enrollments (active and pending) and consents in one transaction, and leaves nothing when it fails.
 */
@IntegrationTest
class OnboardingIT {
    static final JsonMapper JSON = JsonMapper.shared();
    static final UUID HOUSEHOLD = UUID.fromString("0193f000-0000-7000-8000-000000000001");
    static final String PASSWORD = "Сонце-над-Дніпром-7";

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    RabbitAdmin admin;

    @Autowired
    RabbitTemplate rabbit;

    /** The dev household is shared by all tests: start and end without a student. */
    @BeforeEach
    @AfterEach
    void removeStudent() {
        String students = "(select id from profile.student where household_id = :h)";
        for (String sql : List.of(
                "delete from assessment.diagnostic_session where household_id = :h",
                "delete from curriculum.enrollment where household_id = :h",
                "delete from profile.consent where student_id in " + students,
                "delete from profile.availability_window where student_id in " + students,
                "delete from profile.student_profile where student_id in " + students,
                "delete from profile.onboarding_run where household_id = :h",
                "delete from profile.student where household_id = :h",
                "delete from iam.user_account where household_id = :h and role = 'STUDENT'"))
            jdbc.sql(sql).param("h", HOUSEHOLD).update();
    }

    @Test
    void wizardCreatesTheStudentWithActiveAndPendingEnrollments() throws Exception {
        String queue = "test.onboarding." + UUID.randomUUID();
        admin.declareQueue(new Queue(queue, true, false, false));
        for (String key : List.of("profile.#", "curriculum.enrollment.#"))
            admin.declareBinding(BindingBuilder.bind(new Queue(queue))
                    .to(new TopicExchange(Topology.EVENTS))
                    .with(key));
        String version = activeUkrainianCurriculum();

        assertThat(get("/api/parent/me").path("onboardingComplete").asBoolean()).isFalse();
        JsonNode run = get("/api/parent/onboarding");
        assertThat(run.path("status").asString()).isEqualTo("IN_PROGRESS");
        assertThat(run.at("/steps/student/status").asString()).isEqualTo("NOT_STARTED");
        assertThat(texts(run.path("allowedActions"))).containsExactly("SAVE", "DISCARD");

        // an invalid draft is kept and marked (D-76)
        run = put("student", Map.of("firstName", "Олеся1", "currentGrade", 20), run);
        assertThat(run.at("/steps/student/status").asString()).isEqualTo("INVALID");
        assertThat(fields(run.at("/steps/student/errors"))).containsExactlyInAnyOrder("firstName", "currentGrade");
        assertThat(run.at("/steps/student/data/firstName").asString()).isEqualTo("Олеся1");
        run = put("student", Map.of("firstName", "Олеся", "lastName", "Мар'яненко", "currentGrade", 4), run);
        assertThat(run.at("/steps/student/status").asString()).isEqualTo("VALID");
        assertThat(run.at("/steps/student/data/lastName").asString()).isEqualTo("Марʼяненко");

        assertThat(get("/api/parent/onboarding/suggestions/username?firstName=Олеся")
                        .path("username")
                        .asString())
                .isEqualTo("olesia");
        run = put("credentials", Map.of("username", "olesia", "password", "12345678"), run);
        assertThat(run.at("/steps/credentials/errors/0/code").asString()).isEqualTo("PASSWORD_TOO_COMMON");
        assertThat(run.at("/steps/credentials/data/passwordSet").asBoolean()).isFalse();
        run = put("credentials", Map.of("username", "olesia", "password", PASSWORD), run);
        assertThat(run.at("/steps/credentials/status").asString()).isEqualTo("VALID");
        assertThat(run.toString()).doesNotContain(PASSWORD).doesNotContain("argon2");
        run = put("credentials", Map.of("username", "olesia"), run); // without the password: the hash is kept
        assertThat(run.at("/steps/credentials/data/passwordSet").asBoolean()).isTrue();

        JsonNode options = get("/api/parent/onboarding/options/subjects?grade=4");
        assertThat(options.findValues("curriculumVersionId").stream().map(JsonNode::asString))
                .contains(version);
        run = put(
                "subjects",
                Map.of(
                        "subjects",
                        List.of(
                                Map.of("subjectCode", "UKR_LANGUAGE", "curriculumVersionId", version),
                                Map.of("subjectCode", "MATH", "grade", 4))),
                run);
        assertThat(run.at("/steps/subjects/status").asString()).isEqualTo("VALID");

        run = put(
                "availability",
                Map.of(
                        "windows",
                        List.of(
                                window(1, "15:00", "16:00", "LEARNING_AVAILABLE"),
                                window(1, "15:30", "17:00", "LEARNING_AVAILABLE")),
                        "dailyLearningCapMinutes",
                        120),
                run);
        assertThat(run.at("/steps/availability/errors/0/code").asString()).isEqualTo("OVERLAP");
        run = put(
                "availability",
                Map.of(
                        "windows",
                        List.of(
                                window(1, "08:30", "14:00", "UNAVAILABLE"),
                                window(1, "15:30", "18:00", "LEARNING_AVAILABLE")),
                        "dailyLearningCapMinutes",
                        120,
                        "subjectCaps",
                        Map.of("MATH", 45)),
                run);
        assertThat(run.at("/steps/availability/status").asString()).isEqualTo("VALID");

        run = putConsents(run);
        assertThat(texts(run.path("allowedActions"))).contains("COMPLETE");

        assertThat(mvc.post().uri("/api/parent/onboarding/complete").header("If-Match", "\"999\""))
                .hasStatus(HttpStatus.PRECONDITION_FAILED);
        var done = mvc.post()
                .uri("/api/parent/onboarding/complete")
                .header("If-Match", etag(run))
                .exchange();
        assertThat(done.getResponse().getStatus())
                .as(done.getResponse().getContentAsString())
                .isEqualTo(200);
        JsonNode result = JSON.readTree(done.getResponse().getContentAsString());
        assertThat(result.path("activeEnrollmentIds")).hasSize(1);
        assertThat(result.path("pendingEnrollmentIds")).hasSize(1);
        String studentId = result.path("studentId").asString();

        assertThat(jdbc.sql("select first_name from profile.student where id = :id::uuid")
                        .param("id", studentId)
                        .query(String.class)
                        .single())
                .isEqualTo("Олеся");
        assertThat(jdbc.sql("select password_hash from iam.user_account where username = 'olesia' and role = 'STUDENT'")
                        .query(String.class)
                        .single())
                .startsWith("$argon2id$");
        assertThat(jdbc.sql("select status from curriculum.enrollment where student_id = :id::uuid order by status")
                        .param("id", studentId)
                        .query(String.class)
                        .list())
                .containsExactly("ACTIVE", "PENDING_CURRICULUM");
        assertThat(jdbc.sql("select count(*) from profile.availability_window where student_id = :id::uuid")
                        .param("id", studentId)
                        .query(Integer.class)
                        .single())
                .isEqualTo(2);
        assertThat(jdbc.sql("select consent_type from profile.consent where student_id = :id::uuid")
                        .param("id", studentId)
                        .query(String.class)
                        .list())
                .containsExactly("MICROPHONE");
        assertThat(jdbc.sql("select steps::text from profile.onboarding_run where student_id = :id::uuid")
                        .param("id", studentId)
                        .query(String.class)
                        .single())
                .as("drafts, with the password hash, are cleared at completion")
                .isEqualTo("{}");

        assertThat(get("/api/parent/me").path("onboardingComplete").asBoolean()).isTrue();
        assertThat(mvc.get().uri("/api/parent/onboarding"))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson()
                .extractingPath("$.code")
                .isEqualTo("ONBOARDING_NOT_AVAILABLE");

        List<String> received = new ArrayList<>();
        for (var m = rabbit.receive(queue, 10_000); m != null; m = rabbit.receive(queue, 1_500)) {
            String body = new String(m.getBody(), java.nio.charset.StandardCharsets.UTF_8);
            assertThat(body).as("no personal data in events (D-47)").doesNotContain("Олеся");
            JsonNode message = JSON.readTree(body);
            received.add(message.path("type").asString() + ":"
                    + message.at("/payload/change").asString(""));
        }
        assertThat(received)
                .containsExactlyInAnyOrder(
                        "profile.student.onboarded:",
                        "profile.consent.granted:",
                        "curriculum.enrollment.changed:STARTED",
                        "curriculum.enrollment.changed:PENDING_CREATED");
        admin.deleteQueue(queue);

        // the started enrollment opens its diagnostic (D-73, S-07.6); the pending one waits for its curriculum
        await().atMost(Duration.ofSeconds(20))
                .until(() -> jdbc.sql(
                                        "select count(*) from assessment.diagnostic_session where household_id = :h and status = 'IN_PROGRESS'")
                                .param("h", HOUSEHOLD)
                                .query(Integer.class)
                                .single()
                        == 1);
    }

    /** ARCH-11 §3.3, D-72: a pending enrollment is started later with an active version and opens its diagnostic. */
    @Test
    void aPendingEnrollmentStartsOnceItsCurriculumIsActive() throws Exception {
        JsonNode run = validRun(null);
        run = put("subjects", Map.of("subjects", List.of(Map.of("subjectCode", "UKR_LANGUAGE", "grade", 4))), run);
        var done = mvc.post()
                .uri("/api/parent/onboarding/complete")
                .header("If-Match", etag(run))
                .exchange();
        assertThat(done.getResponse().getStatus())
                .as(done.getResponse().getContentAsString())
                .isEqualTo(200);
        String enrollment = JSON.readTree(done.getResponse().getContentAsString())
                .at("/pendingEnrollmentIds/0")
                .asString();
        String version = activeUkrainianCurriculum();

        // the console offers the active version ("можна розпочати")
        JsonNode pending = get("/api/parent/students").at("/0/enrollments/0");
        assertThat(pending.path("status").asString()).isEqualTo("PENDING_CURRICULUM");
        assertThat(pending.path("curriculumOptions").findValues("curriculumVersionId").stream()
                        .map(JsonNode::asString))
                .contains(version);

        // no work for a pending subject (ARCH-11 §3.3, T-02.5.3)
        String studentId = get("/api/parent/students").at("/0/studentId").asString();
        assertThat(postJson(
                        "/api/parent/students/" + studentId + "/task-generations",
                        Map.of("enrollmentId", enrollment, "lessonMaterialId", UUID.randomUUID())))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.code")
                .isEqualTo("INVALID_STATE");
        assertThat(jdbc.sql("select count(*) from work.task_generation_request where enrollment_id = :e::uuid")
                        .param("e", enrollment)
                        .query(Integer.class)
                        .single())
                .isZero();

        String start = "/api/parent/enrollments/" + enrollment + "/start";
        assertThat(postJson(start, Map.of()))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .extractingPath("$.errors[0].field")
                .isEqualTo("curriculumVersionId");
        assertThat(postJson(start, Map.of("curriculumVersionId", UUID.randomUUID())))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.code")
                .isEqualTo("CURRICULUM_VERSION_NOT_ACTIVE");
        assertThat(postJson(start, Map.of("curriculumVersionId", version, "textbookDocumentId", UUID.randomUUID())))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .isEqualTo("NOT_OFFERED");
        assertThat(postJson(
                        "/api/parent/enrollments/" + UUID.randomUUID() + "/start",
                        Map.of("curriculumVersionId", version)))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(jdbc.sql("select status from curriculum.enrollment where id = :id::uuid")
                        .param("id", enrollment)
                        .query(String.class)
                        .single())
                .as("refused starts change nothing")
                .isEqualTo("PENDING_CURRICULUM");

        String queue = "test.enrollment-start." + UUID.randomUUID();
        admin.declareQueue(new Queue(queue, true, false, false));
        admin.declareBinding(BindingBuilder.bind(new Queue(queue))
                .to(new TopicExchange(Topology.EVENTS))
                .with("curriculum.enrollment.#"));
        var started = postJson(start, Map.of("curriculumVersionId", version));
        assertThat(started).hasStatus(HttpStatus.OK);
        JsonNode view = JSON.readTree(started.getResponse().getContentAsString());
        assertThat(view.path("status").asString()).isEqualTo("ACTIVE");
        assertThat(view.path("curriculumOptions")).isEmpty();
        assertThat(postJson(start, Map.of("curriculumVersionId", version)))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.code")
                .isEqualTo("ENROLLMENT_NOT_PENDING");

        var m = rabbit.receive(queue, 10_000);
        assertThat(m).isNotNull();
        JsonNode event = JSON.readTree(new String(m.getBody(), java.nio.charset.StandardCharsets.UTF_8));
        assertThat(event.at("/payload/change").asString()).isEqualTo("STARTED");
        assertThat(event.at("/payload/curriculumVersionId").asString()).isEqualTo(version);
        admin.deleteQueue(queue);
        assertThat(jdbc.sql(
                                "select count(*) from platform.audit_log where action = 'ENROLLMENT_STARTED' and entity_id = :id::uuid")
                        .param("id", enrollment)
                        .query(Integer.class)
                        .single())
                .isEqualTo(1);

        // the diagnostic opens for the started subject, as for one started in the wizard (D-73)
        await().atMost(Duration.ofSeconds(20))
                .until(() -> jdbc.sql(
                                        "select count(*) from assessment.diagnostic_session where enrollment_id = :e::uuid and status = 'IN_PROGRESS'")
                                .param("e", enrollment)
                                .query(Integer.class)
                                .single()
                        == 1);
    }

    @Test
    void finishRevalidatesEveryStep() throws Exception {
        JsonNode run = validRun(null);
        // the username is taken by someone else after the step was saved
        jdbc.sql("""
                        insert into iam.user_account (id, household_id, username, password_hash, role, status)
                        values (:id, :h, 'olesia', 'x', 'STUDENT', 'ACTIVE')""").param("id", UUID.randomUUID()).param("h", HOUSEHOLD).update();
        assertThat(mvc.post().uri("/api/parent/onboarding/complete").header("If-Match", etag(run)))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .satisfies(j -> {
                    assertThat(j).extractingPath("$.code").isEqualTo("ONBOARDING_STEPS_INVALID");
                    assertThat(j).extractingPath("$.errors[0].field").isEqualTo("steps.CREDENTIALS.username");
                    assertThat(j).extractingPath("$.errors[0].code").isEqualTo("USERNAME_TAKEN");
                });
        assertThat(get("/api/parent/onboarding").at("/steps/credentials/status").asString())
                .isEqualTo("INVALID");
        assertThat(studentCount()).isZero();
    }

    /** Fault injection (ARCH-11 §10): the last write of finish fails, so nothing of it may remain. */
    @Test
    void aFailedFinishLeavesNothing() throws Exception {
        JsonNode run = validRun(null);
        jdbc.sql("""
                        create or replace function profile.fail_consent() returns trigger language plpgsql as
                        $$ begin raise exception 'injected failure'; end $$""").update();
        jdbc.sql("create trigger fail_consent before insert on profile.consent "
                        + "for each row execute function profile.fail_consent()")
                .update();
        try {
            assertThat(mvc.post().uri("/api/parent/onboarding/complete").header("If-Match", etag(run)))
                    .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        } finally {
            jdbc.sql("drop trigger fail_consent on profile.consent").update();
            jdbc.sql("drop function profile.fail_consent()").update();
        }
        assertThat(studentCount()).isZero();
        assertThat(jdbc.sql("select count(*) from iam.user_account where household_id = :h and role = 'STUDENT'")
                        .param("h", HOUSEHOLD)
                        .query(Integer.class)
                        .single())
                .isZero();
        assertThat(jdbc.sql("select count(*) from curriculum.enrollment where household_id = :h")
                        .param("h", HOUSEHOLD)
                        .query(Integer.class)
                        .single())
                .isZero();
        JsonNode after = get("/api/parent/onboarding");
        assertThat(after.path("status").asString()).isEqualTo("IN_PROGRESS");
        assertThat(after.at("/steps/credentials/data/passwordSet").asBoolean()).isTrue();
    }

    @Test
    void discardDeletesTheDrafts() throws Exception {
        JsonNode run = get("/api/parent/onboarding");
        run = put("credentials", Map.of("username", "olesia", "password", PASSWORD), run);
        String id = run.path("id").asString();
        assertThat(mvc.delete().uri("/api/parent/onboarding"))
                .hasStatus(HttpStatus.PRECONDITION_REQUIRED)
                .bodyJson()
                .extractingPath("$.code")
                .isEqualTo("PRECONDITION_REQUIRED");
        assertThat(mvc.delete().uri("/api/parent/onboarding").header("If-Match", etag(run)))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(jdbc.sql("select status || ' ' || steps::text from profile.onboarding_run where id = :id::uuid")
                        .param("id", id)
                        .query(String.class)
                        .single())
                .isEqualTo("DISCARDED {}");
        JsonNode fresh = get("/api/parent/onboarding");
        assertThat(fresh.path("id").asString()).isNotEqualTo(id);
        assertThat(fresh.at("/steps/credentials/status").asString()).isEqualTo("NOT_STARTED");
    }

    // ------------------------------------------------------------------ helpers

    /** A run with every step VALID; subjects are pending (no curriculum) unless a version is given. */
    private JsonNode validRun(String curriculumVersion) throws Exception {
        JsonNode run = get("/api/parent/onboarding");
        run = put("student", Map.of("firstName", "Олеся", "currentGrade", 4), run);
        run = put("credentials", Map.of("username", "olesia", "password", PASSWORD), run);
        run = put("subjects", Map.of("subjects", List.of(Map.of("subjectCode", "MATH"))), run);
        run = put("availability", Map.of("windows", List.of(window(2, "15:00", "17:00", "LEARNING_AVAILABLE"))), run);
        run = putConsents(run);
        assertThat(texts(run.path("allowedActions"))).contains("COMPLETE");
        return run;
    }

    private JsonNode putConsents(JsonNode run) throws Exception {
        JsonNode catalog = get("/api/parent/onboarding/options/consents");
        String textVersion = catalog.at("/consents/0/textVersion").asString();
        return put(
                "consents",
                Map.of(
                        "granted",
                        List.of(Map.of("type", "MICROPHONE", "textVersion", textVersion)),
                        "dataNoticeAcknowledged",
                        true,
                        "dataNoticeVersion",
                        catalog.path("dataNoticeVersion").asString()),
                run);
    }

    private static Map<String, Object> window(int weekday, String start, String end, String kind) {
        return Map.of("weekday", weekday, "startTime", start, "endTime", end, "kind", kind);
    }

    private JsonNode put(String step, Object body, JsonNode run) throws Exception {
        var r = mvc.put()
                .uri("/api/parent/onboarding/steps/" + step)
                .header("If-Match", etag(run))
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(body))
                .exchange();
        assertThat(r.getResponse().getStatus())
                .as(r.getResponse().getContentAsString())
                .isEqualTo(200);
        return JSON.readTree(r.getResponse().getContentAsString());
    }

    private static String etag(JsonNode run) {
        return "\"" + run.path("version").asInt() + "\"";
    }

    private int studentCount() {
        return jdbc.sql("select count(*) from profile.student where household_id = :h")
                .param("h", HOUSEHOLD)
                .query(Integer.class)
                .single();
    }

    private static List<String> texts(JsonNode array) {
        List<String> out = new ArrayList<>();
        array.forEach(n -> out.add(n.asString()));
        return out;
    }

    private static List<String> fields(JsonNode errors) {
        List<String> out = new ArrayList<>();
        errors.forEach(n -> out.add(n.path("field").asString()));
        return out;
    }

    /** An ACTIVE curriculum version for Ukrainian Language, grade 4, with one competency. */
    private String activeUkrainianCurriculum() throws Exception {
        String u = UUID.randomUUID().toString().substring(0, 6);
        String curriculum = post("/api/parent/curricula", Map.of("name", "Мова " + u, "kind", "MODEL_PROGRAM"));
        String v = post("/api/parent/curricula/" + curriculum + "/versions", Map.of("editionLabel", "2026"));
        String cs = post(
                "/api/parent/curriculum-versions/" + v + "/subjects",
                Map.of("subjectCode", "UKR_LANGUAGE", "gradeFrom", 4, "gradeTo", 4));
        String topic = post(
                "/api/parent/curriculum-versions/" + v + "/nodes",
                Map.of("curriculumSubjectId", cs, "nodeType", "TOPIC", "title", "Звуки"));
        var upload = mvc.post()
                .uri("/api/parent/documents")
                .multipart()
                .file(new MockMultipartFile(
                        "file", "s.pdf", "application/pdf", TestPdfs.pdf(List.of(List.of("джерело " + u)))))
                .param("docType", "OTHER")
                .param("title", "джерело")
                .exchange();
        String doc = JSON.readTree(upload.getResponse().getContentAsString())
                .path("documentVersionId")
                .asString();
        post(
                "/api/parent/curriculum-nodes/" + topic + "/competencies",
                Map.of(
                        "code",
                        "4 УМ " + u,
                        "statement",
                        "розрізняє звуки",
                        "grade",
                        4,
                        "sourceDocumentVersionId",
                        doc,
                        "sourcePage",
                        1,
                        "sourceQuote",
                        "звуки"));
        int version =
                get("/api/parent/curriculum-versions/" + v).path("version").asInt();
        assertThat(mvc.post()
                        .uri("/api/parent/curriculum-versions/{id}/activate", v)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + version + "}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        return v;
    }

    private org.springframework.test.web.servlet.assertj.MvcTestResult postJson(String uri, Object body)
            throws Exception {
        return mvc.post()
                .uri(uri)
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(body))
                .exchange();
    }

    private String post(String uri, Object body) throws Exception {
        var r = mvc.post()
                .uri(uri)
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(body))
                .exchange();
        assertThat(r.getResponse().getStatus())
                .as(r.getResponse().getContentAsString())
                .isEqualTo(201);
        return JSON.readTree(r.getResponse().getContentAsString()).path("id").asString();
    }

    private JsonNode get(String uri) throws Exception {
        var r = mvc.get().uri(uri).exchange();
        assertThat(r.getResponse().getStatus())
                .as(r.getResponse().getContentAsString())
                .isEqualTo(200);
        return JSON.readTree(r.getResponse().getContentAsString());
    }
}
