package ua.uateacher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.integration.llm.FakeLlmProvider;
import ua.uateacher.integration.llm.LlmProvider;
import ua.uateacher.support.FakeLlm;
import ua.uateacher.support.IntegrationTest;
import ua.uateacher.support.TestLogin;

/**
 * E-08 first cut (S-08.1–S-08.3, D-103): a parent asks for a task on a lesson, the job calls the teacher agent with a
 * context pack free of personal data, validates the output, stores the frozen task on the student's board, and the
 * student sees it without answer keys.
 */
@IntegrationTest
class TaskGenerationIT {
    static final JsonMapper JSON = JsonMapper.shared();
    static final UUID H = TestLogin.HOUSEHOLD;
    static final UUID P = TestLogin.PARENT;
    static final UUID UKR = UUID.fromString("0193f000-0000-7000-8000-00000000a101");
    static final UUID MATH = UUID.fromString("0193f000-0000-7000-8000-00000000a102");

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    LlmProvider provider;

    @Autowired
    MongoTemplate mongo;

    FakeLlmProvider fake;
    final List<LlmProvider.Request> generationCalls = new CopyOnWriteArrayList<>();

    UUID student;
    UUID enrollment;
    UUID lesson;
    UUID exercise;
    UUID competency;
    UUID mathLesson;

    @BeforeEach
    void setUp() {
        fake = (FakeLlmProvider) provider;
        cleanUp();
        fixture();
    }

    @AfterEach
    void tearDown() {
        fake.reset();
        cleanUp();
    }

    @Test
    void parentRequestsATaskAndTheStudentSeesItWithoutAnswerKeys() throws Exception {
        answerGeneration(r -> FakeLlmProvider.text(validTask(FakeLlm.refOf(r, "Добирає спільнокореневі слова"))));

        JsonNode queued = post(
                "/api/parent/students/" + student + "/task-generations",
                Map.of("enrollmentId", enrollment, "lessonMaterialId", lesson, "difficulty", 2),
                HttpStatus.ACCEPTED);
        assertThat(queued.path("status").asString()).isEqualTo("QUEUED");
        assertThat(queued.path("lessonTitle").asString()).isEqualTo("Корінь слова");
        JsonNode done = awaitFinished(queued.path("id").asString());
        assertThat(done.path("status").asString()).isEqualTo("SUCCEEDED");
        String taskId = done.path("taskId").asString();

        // the prompt: grade, subject, difficulty and enrolled competencies; the student's name never (ARCH-09 §6)
        assertThat(generationCalls).hasSize(1);
        LlmProvider.Request call = generationCalls.getFirst();
        assertThat(call.featureContext()).contains("Клас: 3", "Українська мова", "Складність: 2 з 5", "[UKR-3-07]");
        String content = FakeLlm.allText(call);
        assertThat(content).contains("<lesson_material kind=\"LESSON\"", "label=\"42\"", "учень пише");
        assertThat(content + call.featureContext()).doesNotContain("Олеся", "Коваль");

        // the parent's view: TO_DO, items with keys, history CREATED → SCHEDULED
        JsonNode task = get("/api/parent/tasks/" + taskId);
        assertThat(task.at("/task/status").asString()).isEqualTo("TO_DO");
        assertThat(task.at("/task/origin").asString()).isEqualTo("PARENT_REQUEST");
        assertThat(task.at("/task/subjectCode").asString()).isEqualTo("UKR_LANGUAGE");
        assertThat(task.at("/task/itemCount").asInt()).isEqualTo(4);
        assertThat(task.path("promptVersion").asString()).isEqualTo("generate-task/v1");
        assertThat(task.at("/competencies/0/code").asString()).isEqualTo("UKR-3-07");
        assertThat(task.at("/items/0/answerKey/correctOptions/0").asInt()).isEqualTo(1);
        assertThat(task.at("/items/1/answerKey/blankAnswers/0/0").asString()).isEqualTo("ліс");
        assertThat(task.at("/items/1/blankCount").asInt()).isEqualTo(1);
        assertThat(task.at("/items/2/answerKey/numericAnswer").asInt()).isEqualTo(3);
        assertThat(task.at("/items/3/checkMode").asString()).isEqualTo("AI");
        assertThat(task.at("/items/0/sourceLabel").asString()).isEqualTo("42");
        assertThat(task.path("history").findValues("reason").stream().map(JsonNode::asString))
                .containsExactly("CREATED", "SCHEDULED");
        assertThat(jdbc.sql("select source_material_id from work.task_item where task_id = :t and ordinal = 1")
                        .param("t", UUID.fromString(taskId))
                        .query(UUID.class)
                        .single())
                .isEqualTo(exercise);
        assertThat(get("/api/parent/students/" + student + "/tasks").findValues("taskId").stream()
                        .map(JsonNode::asString))
                .containsExactly(taskId);
        assertThat(get("/api/parent/students/" + student + "/task-generations")
                        .path(0)
                        .path("taskId")
                        .asString())
                .isEqualTo(taskId);

        // the trace keeps the raw output and the accepted item ids (D-07)
        var trace = mongo.findOne(
                Query.query(Criteria.where("householdId")
                        .is(H.toString())
                        .and("purpose")
                        .is("TASK")
                        .and("validation.passed")
                        .is(true)),
                org.bson.Document.class,
                "generated_exercises");
        assertThat(trace).isNotNull();
        assertThat(trace.get("acceptedAs", org.bson.Document.class).getList("ids", String.class))
                .hasSize(4);

        // W6: content is frozen once the task left BACKLOG; W1: history is append-only
        assertThatThrownBy(() -> jdbc.sql("update work.task_item set points = 9 where task_id = :t")
                        .param("t", UUID.fromString(taskId))
                        .update())
                .hasMessageContaining("frozen");
        assertThatThrownBy(() -> jdbc.sql("delete from work.task_status_history where task_id = :t")
                        .param("t", UUID.fromString(taskId))
                        .update())
                .hasMessageContaining("append-only");

        // the student: one board with one task to do, items without answer keys
        JsonNode boards = studentGet("/api/student/boards");
        assertThat(boards).hasSize(1);
        assertThat(boards.at("/0/subjectCode").asString()).isEqualTo("UKR_LANGUAGE");
        assertThat(boards.at("/0/counts/toDo").asInt()).isEqualTo(1);
        JsonNode cards =
                studentGet("/api/student/boards/" + boards.at("/0/boardId").asString() + "/tasks");
        assertThat(cards.at("/0/taskId").asString()).isEqualTo(taskId);
        JsonNode view = studentGet("/api/student/tasks/" + taskId);
        assertThat(view.at("/items/0/options")).hasSize(3);
        assertThat(view.at("/items/1/text").asString()).contains("___");
        assertThat(view.toString())
                .doesNotContain("answerKey", "correctOptions", "blankAnswers", "referenceAnswer", "Дерево росте");
        assertThat(view.path("materials").findValues("materialId").stream().map(JsonNode::asString))
                .contains(lesson.toString(), exercise.toString());
        assertThat(view.path("allowedActions")).isEmpty();

        // parent paths are not on the student connector and another student's task is not found
        assertThat(mvc.get()
                        .uri("/api/student/tasks/" + UUID.randomUUID())
                        .header(TestLogin.STUDENT, student.toString()))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void anInvalidTaskIsRegeneratedOnceWithTheProblems() throws Exception {
        answerGeneration(
                r -> FakeLlmProvider.text(generationCalls.size() == 1 ? blankMismatchTask() : validTask("C1")));
        String id = post(
                        "/api/parent/students/" + student + "/task-generations",
                        Map.of("enrollmentId", enrollment, "lessonMaterialId", lesson),
                        HttpStatus.ACCEPTED)
                .path("id")
                .asString();
        JsonNode done = awaitFinished(id);
        assertThat(done.path("status").asString()).isEqualTo("SUCCEEDED");
        assertThat(generationCalls).hasSize(2);
        assertThat(FakeLlm.allText(generationCalls.get(1))).contains("BLANK_COUNT_MISMATCH");
        assertThat(done.path("difficulty").asInt()).isEqualTo(3);
    }

    @Test
    void twoInvalidTasksFailTheRequest() throws Exception {
        answerGeneration(r -> FakeLlmProvider.text(blankMismatchTask()));
        String id = post(
                        "/api/parent/students/" + student + "/task-generations",
                        Map.of("enrollmentId", enrollment, "lessonMaterialId", lesson),
                        HttpStatus.ACCEPTED)
                .path("id")
                .asString();
        JsonNode done = awaitFinished(id);
        assertThat(done.path("status").asString()).isEqualTo("FAILED");
        assertThat(done.path("errorCode").asString()).isEqualTo("GENERATION_INVALID");
        assertThat(done.has("taskId")).isFalse();
        assertThat(jdbc.sql("select count(*) from work.learning_task where student_id = :s")
                        .param("s", student)
                        .query(Long.class)
                        .single())
                .isZero();
    }

    @Test
    void requestValidation() throws Exception {
        String uri = "/api/parent/students/" + student + "/task-generations";
        assertThat(code(post(
                        uri,
                        Map.of("enrollmentId", enrollment, "lessonMaterialId", mathLesson),
                        HttpStatus.BAD_REQUEST)))
                .isEqualTo("VALIDATION_FAILED");
        assertThat(code(post(
                        uri, Map.of("enrollmentId", enrollment, "lessonMaterialId", exercise), HttpStatus.BAD_REQUEST)))
                .isEqualTo("VALIDATION_FAILED");
        assertThat(code(post(
                        uri,
                        Map.of("enrollmentId", enrollment, "lessonMaterialId", lesson, "difficulty", 9),
                        HttpStatus.BAD_REQUEST)))
                .isEqualTo("VALIDATION_FAILED");
        assertThat(code(post(
                        "/api/parent/students/" + UUID.randomUUID() + "/task-generations",
                        Map.of("enrollmentId", enrollment, "lessonMaterialId", lesson),
                        HttpStatus.NOT_FOUND)))
                .isEqualTo("NOT_FOUND");
        assertThat(get("/api/parent/students").findValues("studentId").stream().map(JsonNode::asString))
                .contains(student.toString());
    }

    // ------------------------------------------------------------------ model answers

    private void answerGeneration(Function<LlmProvider.Request, LlmProvider.Response> responder) {
        fake.respondWith(r -> {
            if (!r.system().startsWith("You write practice tasks")) return FakeLlmProvider.text("{}");
            generationCalls.add(r);
            return responder.apply(r);
        });
    }

    private static String validTask(String ref) {
        return json(Map.of(
                "title",
                "Спільнокореневі слова",
                "description",
                "Потренуєшся знаходити корінь слова.",
                "instructions",
                "Виконай завдання по черзі.",
                "learningObjectives",
                List.of("Знаходити корінь слова"),
                "estimatedMinutes",
                10,
                "items",
                List.of(
                        item(
                                "SINGLE_CHOICE",
                                "Яке слово спільнокореневе до слова «ліс»?",
                                List.of("лис", "лісник", "лист"),
                                List.of(1),
                                List.of(),
                                null,
                                "",
                                ref,
                                "42"),
                        item(
                                "FILL_BLANK",
                                "Допиши корінь: ___ овий.",
                                List.of(),
                                List.of(),
                                List.of(List.of("ліс")),
                                null,
                                "",
                                ref,
                                ""),
                        item(
                                "NUMERIC",
                                "Скільки спільнокореневих слів: ліс, лісник, лісовий?",
                                List.of(),
                                List.of(),
                                List.of(),
                                3.0,
                                "",
                                ref,
                                ""),
                        item(
                                "FREE_TEXT",
                                "Поясни, що таке корінь слова.",
                                List.of(),
                                List.of(),
                                List.of(),
                                null,
                                "Дерево росте з кореня, а слово має спільну частину — корінь.",
                                "",
                                ""))));
    }

    private static String blankMismatchTask() {
        return json(Map.of(
                "title",
                "Корінь",
                "description",
                "",
                "instructions",
                "Виконай.",
                "learningObjectives",
                List.of(),
                "estimatedMinutes",
                10,
                "items",
                List.of(
                        item(
                                "FILL_BLANK",
                                "Допиши: ___ і ___.",
                                List.of(),
                                List.of(),
                                List.of(List.of("ліс")),
                                null,
                                "",
                                "",
                                ""),
                        item("NUMERIC", "Скільки буде 2 + 2?", List.of(), List.of(), List.of(), 4.0, "", "", ""))));
    }

    private static Map<String, Object> item(
            String type,
            String text,
            List<String> options,
            List<Integer> correct,
            List<List<String>> blanks,
            Double numeric,
            String reference,
            String ref,
            String sourceLabel) {
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("type", type);
        m.put("text", text);
        m.put("options", options);
        m.put("correctOptions", correct);
        m.put("blankAnswers", blanks);
        m.put("numericAnswer", numeric);
        m.put("tolerance", 0);
        m.put("referenceAnswer", reference);
        m.put("points", 2);
        m.put("competencyRefs", ref.isEmpty() ? List.of() : List.of(ref));
        m.put("sourceLabel", sourceLabel);
        return m;
    }

    private static String json(Object o) {
        return JSON.writeValueAsString(o);
    }

    // ------------------------------------------------------------------ fixture

    private void fixture() {
        UUID media = UUID.randomUUID();
        UUID document = UUID.randomUUID();
        UUID version = UUID.randomUUID();
        UUID curriculum = UUID.randomUUID();
        UUID cv = UUID.randomUUID();
        UUID cs = UUID.randomUUID();
        UUID node = UUID.randomUUID();
        competency = UUID.randomUUID();
        lesson = UUID.randomUUID();
        exercise = UUID.randomUUID();
        mathLesson = UUID.randomUUID();
        student = UUID.randomUUID();
        enrollment = UUID.randomUUID();
        String sha = UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", "");
        sql("""
                insert into platform.media_asset (id, household_id, kind, bucket, object_key, content_type, size_bytes,
                    sha256, retention_class, created_by_actor)
                values (:media, :h, 'PDF', 'test', 'task-it', 'application/pdf', 1, :sha, 'PERMANENT',
                    '{"type":"SYSTEM","id":"test"}')""", Map.of("media", media, "sha", sha));
        sql("""
                insert into platform.document (id, household_id, doc_type, title, subject_id, grade_from, grade_to,
                    created_by_parent_id) values (:doc, :h, 'TEXTBOOK', 'Підручник для тесту', :ukr, 3, 3, :p)""", Map.of("doc", document));
        sql("""
                insert into platform.document_version (id, document_id, version_no, media_asset_id, sha256, status,
                    uploaded_by_parent_id) values (:v, :doc, 1, :media, :sha, 'ACTIVE', :p)""", Map.of("v", version, "doc", document, "media", media, "sha", sha));
        sql(
                "insert into curriculum.curriculum (id, household_id, name, kind) values (:c, :h, 'Програма для тесту', 'STANDARD_PROGRAM')",
                Map.of("c", curriculum));
        sql(
                "insert into curriculum.curriculum_version (id, curriculum_id, edition_label, status) values (:cv, :c, '2026', 'ACTIVE')",
                Map.of("cv", cv, "c", curriculum));
        sql(
                "insert into curriculum.curriculum_subject (id, curriculum_version_id, subject_id, grade_from, grade_to) values (:cs, :cv, :ukr, 3, 3)",
                Map.of("cs", cs, "cv", cv));
        sql(
                "insert into curriculum.curriculum_node (id, curriculum_subject_id, node_type, title, ordinal, grade, path) values (:n, :cs, 'TOPIC', 'Будова слова', 1, 3, '1')",
                Map.of("n", node, "cs", cs));
        sql("""
                insert into curriculum.competency (id, curriculum_subject_id, node_id, code, statement, grade, lineage_key,
                    source_document_version_id, source_page, source_quote, status)
                values (:comp, :cs, :n, 'UKR-3-07', 'Добирає спільнокореневі слова', 3, :lk, :v, 1, 'добирає', 'ACTIVE')""", Map.of("comp", competency, "cs", cs, "n", node, "lk", UUID.randomUUID(), "v", version));
        material(
                lesson,
                version,
                UKR,
                null,
                "LESSON",
                "Корінь слова",
                "§5",
                "Корінь — спільна частина споріднених слів. Олеся Коваль пише слово ліс.");
        material(exercise, version, UKR, lesson, "EXERCISE", "Вправа 42", "42", "Випиши спільнокореневі слова.");
        material(mathLesson, version, MATH, null, "LESSON", "Додавання", "§1", "Додавання чисел.");
        sql(
                "insert into content.material_competency (material_id, competency_id) values (:m, :comp)",
                Map.of("m", lesson, "comp", competency));
        sql(
                "insert into profile.student (id, household_id, first_name, last_name, current_grade) values (:s, :h, 'Олеся', 'Коваль', 3)",
                Map.of("s", student));
        sql("""
                insert into curriculum.enrollment (id, household_id, student_id, curriculum_subject_id, subject_id, grade,
                    academic_year, status, selected_by_parent_id, started_on)
                values (:e, :h, :s, :cs, :ukr, 3, '2026/2027', 'ACTIVE', :p, current_date)""", Map.of("e", enrollment, "s", student, "cs", cs));
    }

    private void material(
            UUID id, UUID version, UUID subject, UUID parent, String kind, String title, String label, String text) {
        var params = new java.util.HashMap<String, Object>(Map.of(
                "id", id, "v", version, "subj", subject, "kind", kind, "title", title, "label", label, "text", text));
        params.put("parent", parent);
        sql("""
                insert into content.learning_material (id, household_id, document_version_id, subject_id, grade,
                    parent_material_id, kind, title, label, ordinal, first_page, last_page, text_content, status)
                values (:id, :h, :v, :subj, 3, :parent, :kind, :title, :label, 1, 10, 11, :text, 'ACTIVE')""", params);
    }

    private void sql(String sql, Map<String, ?> params) {
        var spec = jdbc.sql(sql).param("h", H).param("p", P).param("ukr", UKR);
        for (var e : params.entrySet()) spec = spec.param(e.getKey(), e.getValue());
        spec.update();
    }

    /** Everything this test class creates in the shared dev household. */
    private void cleanUp() {
        String tasks = "(select id from work.learning_task where household_id = :h)";
        String students =
                "(select id from profile.student where household_id = :h and first_name = 'Олеся' and last_name = 'Коваль')";
        String materials =
                "(select id from content.learning_material where household_id = :h and document_version_id in "
                        + "(select v.id from platform.document_version v join platform.document d on d.id = v.document_id "
                        + "where d.title = 'Підручник для тесту'))";
        jdbc.sql("alter table work.task_status_history disable trigger task_status_history_append_only")
                .update();
        jdbc.sql("alter table work.task_item disable trigger task_item_frozen").update();
        try {
            for (String sql : List.of(
                    "delete from work.task_generation_request where household_id = :h",
                    "delete from work.task_status_history where task_id in " + tasks,
                    "delete from work.task_item where task_id in " + tasks,
                    "delete from work.task_competency where task_id in " + tasks,
                    "delete from work.task_material where task_id in " + tasks,
                    "delete from work.learning_task where household_id = :h",
                    "delete from work.subject_board where household_id = :h",
                    "delete from curriculum.enrollment where student_id in " + students,
                    "delete from profile.student where id in " + students,
                    "delete from content.material_competency where material_id in " + materials,
                    "delete from content.learning_material where id in " + materials
                            + " and parent_material_id is not null",
                    "delete from content.learning_material where id in " + materials,
                    "delete from curriculum.competency where code = 'UKR-3-07' and curriculum_subject_id in (select cs.id from curriculum.curriculum_subject cs join curriculum.curriculum_version cv on cv.id = cs.curriculum_version_id join curriculum.curriculum c on c.id = cv.curriculum_id where c.name = 'Програма для тесту')",
                    "delete from curriculum.curriculum_node where curriculum_subject_id in (select cs.id from curriculum.curriculum_subject cs join curriculum.curriculum_version cv on cv.id = cs.curriculum_version_id join curriculum.curriculum c on c.id = cv.curriculum_id where c.name = 'Програма для тесту')",
                    "delete from curriculum.curriculum_subject where curriculum_version_id in (select cv.id from curriculum.curriculum_version cv join curriculum.curriculum c on c.id = cv.curriculum_id where c.name = 'Програма для тесту')",
                    "delete from curriculum.curriculum_version where curriculum_id in (select id from curriculum.curriculum where name = 'Програма для тесту')",
                    "delete from curriculum.curriculum where name = 'Програма для тесту'",
                    "delete from platform.document_version where document_id in (select id from platform.document where title = 'Підручник для тесту')",
                    "delete from platform.document where title = 'Підручник для тесту'",
                    "delete from platform.media_asset where object_key = 'task-it'"))
                jdbc.sql(sql).param("h", H).update();
        } finally {
            jdbc.sql("alter table work.task_status_history enable trigger task_status_history_append_only")
                    .update();
            jdbc.sql("alter table work.task_item enable trigger task_item_frozen")
                    .update();
        }
        generationCalls.clear();
    }

    // ------------------------------------------------------------------ http

    private JsonNode awaitFinished(String id) {
        JsonNode[] last = new JsonNode[1];
        await().atMost(Duration.ofSeconds(30))
                .pollInterval(Duration.ofMillis(100))
                .until(() -> {
                    last[0] = get("/api/parent/task-generations/" + id);
                    String s = last[0].path("status").asString();
                    return s.equals("SUCCEEDED") || s.equals("FAILED");
                });
        return last[0];
    }

    private JsonNode get(String uri) throws Exception {
        var r = mvc.get().uri(uri).exchange();
        assertThat(r).hasStatus(HttpStatus.OK);
        return JSON.readTree(r.getResponse().getContentAsString());
    }

    private JsonNode studentGet(String uri) throws Exception {
        var r = mvc.get().uri(uri).header(TestLogin.STUDENT, student.toString()).exchange();
        assertThat(r).hasStatus(HttpStatus.OK);
        return JSON.readTree(r.getResponse().getContentAsString());
    }

    private JsonNode post(String uri, Object body, HttpStatus expected) throws Exception {
        var r = mvc.post()
                .uri(uri)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(body))
                .exchange();
        assertThat(r).hasStatus(expected);
        return JSON.readTree(r.getResponse().getContentAsString());
    }

    private static String code(JsonNode problem) {
        return problem.path("code").asString();
    }
}
