package ua.uateacher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.awaitility.Awaitility.await;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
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
import ua.uateacher.api.listener.PlanningTriggerListener;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.integration.llm.FakeLlmProvider;
import ua.uateacher.integration.llm.LlmProvider;
import ua.uateacher.messaging.IntegrationMessage;
import ua.uateacher.messaging.MessageTypes;
import ua.uateacher.messaging.Topology;
import ua.uateacher.service.KnowledgeService;
import ua.uateacher.support.FakeLlm;
import ua.uateacher.support.IntegrationTest;
import ua.uateacher.support.TestLogin;

/**
 * E-08 (D-103, D-104): a parent asks for a task on a lesson, the job calls the teacher agent with a context pack free
 * of personal data, validates the output and stores the frozen task on the student's board; the student sees it
 * without answer keys, starts an attempt, autosaves answers and submits; evaluation outcomes move the task.
 */
@IntegrationTest
class LearningWorkIT {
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

    @Autowired
    RabbitAdmin admin;

    @Autowired
    RabbitTemplate rabbit;

    @Autowired
    KnowledgeService knowledge;

    @Autowired
    PlanningTriggerListener planningTriggers;

    FakeLlmProvider fake;
    final List<LlmProvider.Request> generationCalls = new CopyOnWriteArrayList<>();
    final List<LlmProvider.Request> evaluationCalls = new CopyOnWriteArrayList<>();
    volatile Function<LlmProvider.Request, LlmProvider.Response> generationResponder;
    volatile Function<LlmProvider.Request, LlmProvider.Response> evaluationResponder = r -> FakeLlmProvider.text("{}");
    final List<LlmProvider.Request> hintCalls = new CopyOnWriteArrayList<>();
    volatile Function<LlmProvider.Request, LlmProvider.Response> hintResponder =
            r -> FakeLlmProvider.text("Подумай, яка частина слова спільна для всіх споріднених слів.");
    final List<LlmProvider.Request> diagnosticCalls = new CopyOnWriteArrayList<>();
    volatile Function<LlmProvider.Request, LlmProvider.Response> diagnosticResponder =
            r -> FakeLlmProvider.text(diagnosticItem(askedBefore(r)));

    UUID student;
    UUID enrollment;
    UUID lesson;
    UUID exercise;
    UUID competency;
    UUID fixtureSubject;
    UUID fixtureNode;
    UUID fixtureVersion;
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
        assertThat(texts(view.path("allowedActions"))).containsExactly("START");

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

    // ------------------------------------------------------------------ attempts (S-08.4)

    @Test
    void studentStartsAnAttemptAutosavesAnswersAndSubmits() throws Exception {
        String queue = "test.work." + UUID.randomUUID();
        admin.declareQueue(new Queue(queue, true, false, false));
        admin.declareBinding(BindingBuilder.bind(new Queue(queue))
                .to(new TopicExchange(Topology.EVENTS))
                .with("work.task.submitted"));
        String taskId = generatedTask();
        assertThat(texts(studentGet("/api/student/tasks/" + taskId).path("allowedActions")))
                .containsExactly("START");

        JsonNode attempt = studentPost("/api/student/tasks/" + taskId + "/start", null, HttpStatus.OK);
        String attemptId = attempt.at("/attempt/attemptId").asString();
        assertThat(attempt.at("/attempt/attemptNo").asInt()).isEqualTo(1);
        assertThat(attempt.at("/attempt/status").asString()).isEqualTo("DRAFT");
        assertThat(attempt.path("items")).hasSize(4);
        assertThat(attempt.path("responses")).isEmpty();
        assertThat(attempt.toString()).doesNotContain("answerKey", "Дерево росте");
        // a second start (another tab, a retry) returns the open attempt
        assertThat(studentPost("/api/student/tasks/" + taskId + "/start", null, HttpStatus.OK)
                        .at("/attempt/attemptId")
                        .asString())
                .isEqualTo(attemptId);
        JsonNode task = studentGet("/api/student/tasks/" + taskId);
        assertThat(task.at("/card/status").asString()).isEqualTo("IN_PROGRESS");
        assertThat(task.path("currentAttemptId").asString()).isEqualTo(attemptId);
        assertThat(texts(task.path("allowedActions"))).containsExactly("CONTINUE");

        List<String> items = attempt.path("items").findValues("id").stream()
                .map(JsonNode::asString)
                .toList();
        String base = "/api/student/attempts/" + attemptId + "/responses/";
        studentPut(base + items.get(0), Map.of("selectedOptions", List.of(1)), HttpStatus.OK);
        assertThat(code(studentPut(
                        base + items.get(0), Map.of("selectedOptions", List.of(0, 1)), HttpStatus.BAD_REQUEST)))
                .isEqualTo("VALIDATION_FAILED");
        assertThat(code(studentPut(base + items.get(0), Map.of("text", "лісник"), HttpStatus.BAD_REQUEST)))
                .isEqualTo("VALIDATION_FAILED");
        assertThat(code(studentPut(base + items.get(1), Map.of("blanks", List.of("а", "б")), HttpStatus.BAD_REQUEST)))
                .isEqualTo("VALIDATION_FAILED");
        studentPut(base + items.get(1), Map.of("blanks", List.of(" ліс ")), HttpStatus.OK);
        studentPut(base + items.get(2), Map.of("number", 3), HttpStatus.OK);
        studentPut(base + items.get(3), Map.of("text", "Спільна частина слів."), HttpStatus.OK);
        studentPut(base + items.get(3), Map.of(), HttpStatus.OK); // cleared
        assertThat(code(studentPut(base + UUID.randomUUID(), Map.of("number", 1), HttpStatus.NOT_FOUND)))
                .isEqualTo("NOT_FOUND");
        JsonNode saved = studentGet("/api/student/attempts/" + attemptId);
        assertThat(saved.path("responses")).hasSize(3);
        assertThat(saved.at("/responses/1/answer/blanks/0").asString()).isEqualTo("ліс");
        assertThat(saved.at("/responses/2/answer/number").asInt()).isEqualTo(3);

        JsonNode submitted = studentPost("/api/student/attempts/" + attemptId + "/submit", null, HttpStatus.ACCEPTED);
        assertThat(submitted.path("status").asString()).isEqualTo("SUBMITTED");
        assertThat(studentGet("/api/student/tasks/" + taskId).at("/card/status").asString())
                .isEqualTo("REVIEW");
        assertThat(code(studentPut(base + items.get(0), Map.of("selectedOptions", List.of(2)), HttpStatus.CONFLICT)))
                .isEqualTo("INVALID_STATE");
        assertThat(code(studentPost("/api/student/attempts/" + attemptId + "/submit", null, HttpStatus.CONFLICT)))
                .isEqualTo("INVALID_STATE");
        assertThat(code(studentPost("/api/student/tasks/" + taskId + "/start", null, HttpStatus.CONFLICT)))
                .isEqualTo("TRANSITION_NOT_ALLOWED");
        assertThatThrownBy(() -> jdbc.sql("delete from work.attempt_item_response where attempt_id = :a")
                        .param("a", UUID.fromString(attemptId))
                        .update())
                .hasMessageContaining("submitted");

        // the parent sees the submitted answers; assessment gets work.task.submitted without personal data
        awaitStatus(taskId, "DONE"); // graded by code: 3 of 4 items right = 75 ≥ 71
        JsonNode parentView = get("/api/parent/tasks/" + taskId);
        assertThat(parentView.at("/attempts/0/status").asString()).isEqualTo("EVALUATED");
        assertThat(parentView.at("/attempts/0/responses")).hasSize(3);
        assertThat(parentView.path("history").findValues("reason").stream().map(JsonNode::asString))
                .containsExactly("CREATED", "SCHEDULED", "STARTED", "SUBMITTED", "EVAL_PASS");
        var m = rabbit.receive(queue, 10_000);
        assertThat(m).isNotNull();
        JsonNode event = JSON.readTree(new String(m.getBody(), java.nio.charset.StandardCharsets.UTF_8));
        assertThat(event.at("/payload/attemptId").asString()).isEqualTo(attemptId);
        assertThat(event.at("/payload/attemptNo").asInt()).isEqualTo(1);
        assertThat(event.toString()).doesNotContain("Олеся");
        admin.deleteQueue(queue);
    }

    @Test
    void evaluationOutcomesMoveTheTaskAndAReEvaluationCanReopenIt() throws Exception {
        String taskId = generatedTask();
        String first = submitNewAttempt(taskId, false); // nothing answered → 0 → FAIL
        awaitStatus(taskId, "REWORK");
        assertThat(failures(taskId)).isEqualTo(1);

        String second = submitNewAttempt(taskId, true);
        assertThat(studentGet("/api/student/tasks/" + taskId + "/attempts").findValues("attemptNo").stream()
                        .map(JsonNode::asInt))
                .containsExactly(1, 2);
        awaitStatus(taskId, "DONE");
        assertThat(failures(taskId)).isZero();
        UUID passing = jdbc.sql(
                        "select id from assessment.evaluation where task_attempt_id = :a and status = 'COMPLETED'")
                .param("a", UUID.fromString(second))
                .query(UUID.class)
                .single();
        // a stale outcome for the first attempt changes nothing
        evaluated(taskId, first, "FAIL", null);

        // a re-evaluation (T2; requested by the parent, S-07.5) reopens the task
        evaluated(taskId, second, "FAIL", passing);
        awaitStatus(taskId, "REWORK");
        assertThat(get("/api/parent/tasks/" + taskId).path("history").findValues("reason").stream()
                        .map(JsonNode::asString))
                .containsSubsequence("EVAL_FAIL", "EVAL_PASS", "REEVAL_FAIL");
    }

    @Test
    void everyThirdConsecutiveFailureBlocksTheTaskWithRemedialWorkUntilProficient() throws Exception {
        String taskId = generatedTask();
        for (int i = 1; i <= 3; i++) {
            submitNewAttempt(taskId, false);
            awaitStatus(taskId, i < 3 ? "REWORK" : "BLOCKED");
        }
        assertThat(jdbc.sql("select blocked_reason from work.learning_task where id = :t")
                        .param("t", UUID.fromString(taskId))
                        .query(String.class)
                        .single())
                .isEqualTo("REMEDIATION");
        assertThat(failures(taskId)).isEqualTo(3);
        assertThat(studentGet("/api/student/tasks/" + taskId).path("allowedActions"))
                .isEmpty();

        // W3: a remedial task is requested for the competency below PROFICIENT, linked to the blocked task
        UUID blocked = UUID.fromString(taskId);
        assertThat(jdbc.sql("select remediation_competency_ids from work.learning_task where id = :t")
                        .param("t", blocked)
                        .query((rs, n) -> List.of((UUID[]) rs.getArray(1).getArray()))
                        .single())
                .containsExactly(competency);
        String remedialRequest = jdbc.sql(
                        "select id::text from work.task_generation_request where remedial_for_task_id = :t and origin = 'REMEDIAL'")
                .param("t", blocked)
                .query(String.class)
                .single();
        JsonNode remedial = awaitFinished(remedialRequest);
        assertThat(remedial.path("status").asString()).isEqualTo("SUCCEEDED");
        assertThat(remedial.path("remedialForTaskId").asString()).isEqualTo(taskId);
        assertThat(remedial.path("difficulty").asInt()).isEqualTo(2);
        String remedialTask = remedial.path("taskId").asString();
        JsonNode summary = get("/api/parent/tasks/" + remedialTask).path("task");
        assertThat(summary.path("origin").asString()).isEqualTo("REMEDIAL");
        assertThat(summary.path("remedialForTaskId").asString()).isEqualTo(taskId);

        // the task reopens by itself once the competency is PROFICIENT, with the failure count reset
        for (int i = 0; i < 12 && !Set.of("PROFICIENT", "MASTERED").contains(projectionLevel(competency)); i++) {
            var e = evidenceEvent(UUID.randomUUID(), UUID.randomUUID(), null, 1.0, Instant.now(), competency);
            asParent(() -> knowledge.onEvaluationCompleted(e));
        }
        assertThat(projectionLevel(competency)).isIn("PROFICIENT", "MASTERED");
        awaitStatus(taskId, "TO_DO");
        assertThat(failures(taskId)).isZero();
        assertThat(get("/api/parent/tasks/" + taskId).path("history").findValues("reason").stream()
                        .map(JsonNode::asString)
                        .toList())
                .endsWith("REMEDIATION_BLOCK", "UNBLOCKED");
    }

    @Test
    void anExaminerTaskGetsAFreshVariantAfterEachFailure() throws Exception {
        answerGeneration(r -> FakeLlmProvider.text(validTask("C1")));
        String id = post(
                        "/api/parent/students/" + student + "/task-generations",
                        Map.of("enrollmentId", enrollment, "lessonMaterialId", lesson, "mode", "EXAMINER"),
                        HttpStatus.ACCEPTED)
                .path("id")
                .asString();
        JsonNode done = awaitFinished(id);
        assertThat(done.path("mode").asString()).isEqualTo("EXAMINER");
        String taskId = done.path("taskId").asString();
        assertThat(get("/api/parent/tasks/" + taskId).at("/task/mode").asString())
                .isEqualTo("EXAMINER");
        List<String> firstItems = itemIds(taskId, 1);
        String firstText = jdbc.sql(
                        "select prompt->>'text' from work.task_item where task_id = :t and variant_no = 1 and ordinal = 1")
                .param("t", UUID.fromString(taskId))
                .query(String.class)
                .single();

        // the fresh variant is held back until the test releases it
        var release = new java.util.concurrent.CountDownLatch(1);
        answerGeneration(r -> {
            try {
                release.await(20, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return FakeLlmProvider.text(validTask("C1"));
        });
        generationCalls.clear();
        submitNewAttempt(taskId, false);
        awaitStatus(taskId, "REWORK");
        await().atMost(Duration.ofSeconds(20)).until(() -> !generationCalls.isEmpty());
        JsonNode waiting = studentGet("/api/student/tasks/" + taskId);
        assertThat(waiting.path("variantPending").asBoolean()).isTrue();
        assertThat(waiting.path("allowedActions")).isEmpty();
        assertThat(code(studentPost("/api/student/tasks/" + taskId + "/start", null, HttpStatus.CONFLICT)))
                .isEqualTo("EXAM_VARIANT_PENDING");
        String prompt = FakeLlm.allText(generationCalls.getFirst());
        assertThat(prompt).contains("новий варіант").contains(firstText);

        release.countDown();
        await().atMost(Duration.ofSeconds(20)).until(() -> itemIds(taskId, 2).size() == firstItems.size());
        JsonNode ready = studentGet("/api/student/tasks/" + taskId);
        assertThat(ready.path("variantPending").asBoolean()).isFalse();
        assertThat(texts(ready.path("allowedActions"))).containsExactly("START");
        JsonNode attempt = studentPost("/api/student/tasks/" + taskId + "/start", null, HttpStatus.OK);
        assertThat(attempt.path("items").findValues("id").stream().map(JsonNode::asString))
                .containsExactlyElementsOf(itemIds(taskId, 2))
                .doesNotContainAnyElementsOf(firstItems);
        assertThat(jdbc.sql("select variant_no from work.task_attempt where id = :a")
                        .param(
                                "a",
                                UUID.fromString(attempt.at("/attempt/attemptId").asString()))
                        .query(Integer.class)
                        .single())
                .isEqualTo(2);

        // the parent sees every variant with its keys; the earlier one is kept unchanged (W5, W6)
        JsonNode detail = get("/api/parent/tasks/" + taskId);
        assertThat(detail.path("items").findValues("variantNo").stream().map(JsonNode::asInt))
                .containsOnly(1, 2)
                .hasSize(firstItems.size() * 2);
        assertThat(detail.at("/task/itemCount").asInt()).isEqualTo(firstItems.size());
        // each attempt says which variant it answered, so the parent's review shows only those items
        assertThat(detail.path("attempts").findValues("variantNo").stream().map(JsonNode::asInt))
                .containsExactlyInAnyOrder(1, 2);
        assertThatThrownBy(() -> jdbc.sql("update work.task_item set points = 9 where task_id = :t and variant_no = 2")
                        .param("t", UUID.fromString(taskId))
                        .update())
                .hasMessageContaining("frozen");
    }

    // ------------------------------------------------------------------ hints (T-08.4.2)

    @Test
    void trainerHintsAreGradedNeverRevealTheAnswerAndLowerIndependence() throws Exception {
        String taskId = generatedTask();
        awaitStatus(taskId, "TO_DO");
        JsonNode attempt = studentPost("/api/student/tasks/" + taskId + "/start", null, HttpStatus.OK);
        String attemptId = attempt.at("/attempt/attemptId").asString();
        List<String> ids = attempt.path("items").findValues("id").stream()
                .map(JsonNode::asString)
                .toList();
        assertThat(attempt.path("hintsAllowed").asBoolean()).isTrue();
        assertThat(attempt.path("hints")).isEmpty();
        String hintsUri = "/api/student/attempts/" + attemptId + "/hints";
        studentPut(
                "/api/student/attempts/" + attemptId + "/responses/" + ids.get(3),
                Map.of("text", "Олеся думає, що корінь — це кінець слова"),
                HttpStatus.OK);

        // three levels for the open question, then no more
        for (int level = 1; level <= 3; level++) {
            JsonNode hint = studentPost(hintsUri, Map.of("itemId", ids.get(3)), HttpStatus.CREATED);
            assertThat(hint.path("level").asInt()).isEqualTo(level);
            assertThat(hint.path("itemId").asString()).isEqualTo(ids.get(3));
            assertThat(hint.path("content").asString()).startsWith("Подумай");
        }
        assertThat(code(studentPost(hintsUri, Map.of("itemId", ids.get(3)), HttpStatus.CONFLICT)))
                .isEqualTo("HINT_LIMIT_REACHED");
        String prompt = FakeLlm.allText(hintCalls.getFirst());
        assertThat(prompt)
                .contains("Поясни, що таке корінь слова.", "корінь — це кінець слова", "рівня 1")
                .doesNotContain("Дерево росте з кореня", "Олеся", "Коваль"); // no answer key, no name (D-65, X6)
        assertThat(hintCalls.getFirst().system())
                .as("item-hint/v2: gender-neutral (D-120)")
                .contains("gender is unknown", "«у тебе вийшло»");
        assertThat(FakeLlm.allText(hintCalls.get(2))).contains("<earlier_hints", "рівня 3");

        // a hint that names the correct option is asked for once more, then refused and not stored
        hintCalls.clear();
        hintResponder = r -> FakeLlmProvider.text("Правильна відповідь — «Лісник».");
        assertThat(code(studentPost(hintsUri, Map.of("itemId", ids.get(0)), HttpStatus.SERVICE_UNAVAILABLE)))
                .isEqualTo("HINT_UNAVAILABLE");
        assertThat(hintCalls).hasSize(2);
        JsonNode view = studentGet("/api/student/attempts/" + attemptId);
        assertThat(view.path("hints").findValues("level").stream().map(JsonNode::asInt))
                .containsExactly(1, 2, 3);
        assertThat(jdbc.sql("select hints_used from work.task_attempt where id = :a")
                        .param("a", UUID.fromString(attemptId))
                        .query(Integer.class)
                        .single())
                .isEqualTo(3);

        // the worked-step hint costs 0.75 of the open question's share of the points (D-112)
        String base = "/api/student/attempts/" + attemptId + "/responses/";
        studentPut(base + ids.get(3), Map.of("text", ""), HttpStatus.OK); // left open: graded by code only
        studentPut(base + ids.get(0), Map.of("selectedOptions", List.of(1)), HttpStatus.OK);
        studentPut(base + ids.get(1), Map.of("blanks", List.of("ліс")), HttpStatus.OK);
        studentPut(base + ids.get(2), Map.of("number", 3), HttpStatus.OK);
        studentPost("/api/student/attempts/" + attemptId + "/submit", null, HttpStatus.ACCEPTED);
        assertThat(code(studentPost(hintsUri, Map.of("itemId", ids.get(0)), HttpStatus.CONFLICT)))
                .isEqualTo("INVALID_STATE");
        await().atMost(Duration.ofSeconds(30)).until(() -> evidenceCount() >= 1);
        assertThat(jdbc.sql("select independence from knowledge.competency_evidence where student_id = :s")
                        .param("s", student)
                        .query(BigDecimal.class)
                        .list())
                .allSatisfy(i -> assertThat(i.doubleValue()).isCloseTo(1 - 0.75 * itemShare(taskId, 4), within(0.001)));
        assertThat(get("/api/parent/tasks/" + taskId).at("/attempts/0/hints").findValues("level").stream()
                        .map(JsonNode::asInt))
                .containsExactly(1, 2, 3);
    }

    @Test
    void examinerTasksRefuseHints() throws Exception {
        answerGeneration(r -> FakeLlmProvider.text(validTask("C1")));
        String id = post(
                        "/api/parent/students/" + student + "/task-generations",
                        Map.of("enrollmentId", enrollment, "lessonMaterialId", lesson, "mode", "EXAMINER"),
                        HttpStatus.ACCEPTED)
                .path("id")
                .asString();
        String taskId = awaitFinished(id).path("taskId").asString();
        awaitStatus(taskId, "TO_DO");
        JsonNode attempt = studentPost("/api/student/tasks/" + taskId + "/start", null, HttpStatus.OK);
        String attemptId = attempt.at("/attempt/attemptId").asString();
        String itemId = attempt.at("/items/0/id").asString();
        assertThat(attempt.path("hintsAllowed").asBoolean()).isFalse();
        assertThat(code(studentPost(
                        "/api/student/attempts/" + attemptId + "/hints",
                        Map.of("itemId", itemId),
                        HttpStatus.CONFLICT)))
                .isEqualTo("HINTS_NOT_ALLOWED");
        assertThat(hintCalls).isEmpty();
        assertThatThrownBy(() -> jdbc.sql(
                                "insert into work.hint_event (id, attempt_id, task_item_id, hint_level, content_uk, requested_at)"
                                        + " values (:id, :a, :i, 1, 'x', now())")
                        .param("id", UUID.randomUUID())
                        .param("a", UUID.fromString(attemptId))
                        .param("i", UUID.fromString(itemId))
                        .update())
                .hasMessageContaining("A5");
    }

    /** The share of the task's points carried by the item with this ordinal. */
    private double itemShare(String taskId, int ordinal) {
        var row = jdbc.sql(
                        "select sum(points) filter (where ordinal = :o) as item, sum(points) as total from work.task_item where task_id = :t and variant_no = 1")
                .param("t", UUID.fromString(taskId))
                .param("o", ordinal)
                .query()
                .singleRow();
        return ((BigDecimal) row.get("item")).doubleValue() / ((BigDecimal) row.get("total")).doubleValue();
    }

    @Test
    void overdueIsDerivedFromTheDeadline() throws Exception {
        String taskId = generatedTask();
        awaitStatus(taskId, "TO_DO");
        String board = get("/api/parent/tasks/" + taskId).at("/task/boardId").asString();
        assertThat(studentGet("/api/student/boards/" + board + "/tasks").findValues("overdue").stream()
                        .map(JsonNode::asBoolean))
                .containsOnly(false);
        jdbc.sql("update work.learning_task set deadline = now() - interval '1 hour' where id = :t")
                .param("t", UUID.fromString(taskId))
                .update();
        assertThat(studentGet("/api/student/tasks/" + taskId)
                        .at("/card/overdue")
                        .asBoolean())
                .isTrue();
        assertThat(get("/api/parent/students/" + student + "/tasks").findValues("overdue").stream()
                        .map(JsonNode::asBoolean))
                .containsOnly(true);
    }

    private List<String> itemIds(String taskId, int variantNo) {
        return jdbc.sql("select id::text from work.task_item where task_id = :t and variant_no = :v order by ordinal")
                .param("t", UUID.fromString(taskId))
                .param("v", variantNo)
                .query(String.class)
                .list();
    }

    // ------------------------------------------------------------------ grading (E-07)

    @Test
    void keyCheckedAnswersAreGradedByCodeWithoutTheModel() throws Exception {
        String queue = listen("assessment.evaluation.completed");
        String taskId = generatedTask();
        String attemptId = submitNewAttempt(taskId, true);
        awaitStatus(taskId, "DONE");
        assertThat(evaluationCalls).isEmpty();

        JsonNode result = studentGet("/api/student/attempts/" + attemptId + "/evaluation");
        assertThat(result.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(result.path("totalScore").asDouble()).isEqualTo(75.0);
        assertThat(result.path("grade12").asInt()).isEqualTo(8);
        assertThat(result.path("outcome").asString()).isEqualTo("PASS");
        assertThat(result.path("recommendedNextAction").asString()).isEqualTo("ADVANCE");
        assertThat(result.path("explanation").asString()).contains("3 з 4");
        assertThat(result.path("items").findValues("correct").stream().map(JsonNode::asBoolean))
                .containsExactly(true, true, true, false);
        assertThat(result.toString()).doesNotContain("answerKey", "Дерево росте", "justification");

        JsonNode evaluation = get("/api/parent/tasks/" + taskId).at("/attempts/0/evaluation");
        assertThat(evaluation.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(evaluation.path("confidence").asDouble()).isEqualTo(1.0);
        assertThat(evaluation.path("retryable").asBoolean()).isFalse();
        assertThat(evaluation.at("/criteria/0/code").asString()).isEqualTo("RESULT");
        assertThat(evaluation.at("/criteria/0/points").asDouble()).isEqualTo(75.0);
        assertThat(evaluation.at("/criteria/0/source").asString()).isEqualTo("COMPUTED");
        assertThat(evaluation.path("items").findValues("source").stream().map(JsonNode::asString))
                .containsExactly("DETERMINISTIC", "DETERMINISTIC", "DETERMINISTIC", "AI");

        JsonNode event = received(queue);
        assertThat(event.at("/payload/outcome").asString()).isEqualTo("PASS");
        assertThat(event.at("/payload/grade12").asInt()).isEqualTo(8);
        assertThat(event.at("/payload/evidenceInputs/0/score").asDouble()).isEqualTo(0.75);
        assertThat(event.toString()).doesNotContain("Олеся", "Коваль");
        admin.deleteQueue(queue);
    }

    @Test
    void anOpenAnswerIsGradedByTheModelWithVerifiedQuotesAndNoNames() throws Exception {
        String taskId = generatedTask();
        answerEvaluation(r -> FakeLlmProvider.text(proposal(2, 0.9, "спільна частина", "UKR.SPELLING", "звати")));
        String attemptId = submitNewAttempt(taskId, true, "Корінь — це спільна частина слів. Мене звати Олеся.");
        awaitStatus(taskId, "DONE");

        assertThat(evaluationCalls).hasSize(1);
        LlmProvider.Request call = evaluationCalls.getFirst();
        String prompt = FakeLlm.allText(call) + call.featureContext();
        assertThat(prompt).contains("<student_response", "дитина", "Поясни, що таке корінь слова.", "UKR.SPELLING");
        assertThat(prompt).doesNotContain("Олеся", "Коваль", "лісник", "учень");
        assertThat(call.system()).as("evaluate-answer/v2 (D-120)").contains("gender is unknown", "«тобі вдалося»");

        JsonNode result = studentGet("/api/student/attempts/" + attemptId + "/evaluation");
        assertThat(result.path("totalScore").asDouble()).isEqualTo(100.0);
        assertThat(result.path("grade12").asInt()).isEqualTo(12);
        assertThat(result.path("explanation").asString()).contains("4 з 4", "Молодець");
        assertThat(result.at("/errors/0/name").asString()).isEqualTo("Орфографічна помилка");
        assertThat(result.at("/errors/0/quote").asString()).isEqualTo("звати");

        JsonNode evaluation = get("/api/parent/tasks/" + taskId).at("/attempts/0/evaluation");
        assertThat(evaluation.path("promptVersion").asString()).isEqualTo("evaluate-answer/v2");
        assertThat(evaluation.path("rechecked").asBoolean()).isFalse();
        assertThat(evaluation.at("/items/3/source").asString()).isEqualTo("AI");
        assertThat(evaluation.at("/items/3/justification").asString()).isEqualTo("Пояснення правильне.");
        assertThat(evaluation.at("/items/3/evidenceQuotes/0").asString()).isEqualTo("спільна частина");
        assertThat(evaluation.at("/errors/0/severity").asString()).isEqualTo("MINOR");
        assertThat(jdbc.sql("select count(*) from assessment.evaluation_error e join assessment.evaluation v"
                                + " on v.id = e.evaluation_id where v.task_attempt_id = :a")
                        .param("a", UUID.fromString(attemptId))
                        .query(Integer.class)
                        .single())
                .isEqualTo(1);
    }

    @Test
    void invalidProposalsFailTechnicallyAndTheParentCanAskAgain() throws Exception {
        String queue = listen("assessment.evaluation.inconclusive");
        String taskId = generatedTask();
        answerEvaluation(r -> FakeLlmProvider.text(proposal(2, 0.9, "цього немає у відповіді", null, null)));
        String attemptId = submitNewAttempt(taskId, true, "Корінь — спільна частина.");
        await().atMost(Duration.ofSeconds(20)).until(() -> "FAILED_TECHNICAL".equals(evaluationStatus(attemptId)));
        assertThat(evaluationCalls).hasSize(2);
        assertThat(FakeLlm.allText(evaluationCalls.get(1))).contains("QUOTE_NOT_FOUND");
        assertThat(received(queue).at("/payload/reason").asString()).isEqualTo("TECHNICAL");
        assertThat(studentGet("/api/student/tasks/" + taskId).at("/card/status").asString())
                .isEqualTo("REVIEW");
        assertThat(studentGet("/api/student/attempts/" + attemptId + "/evaluation")
                        .path("status")
                        .asString())
                .isEqualTo("FAILED_TECHNICAL");
        JsonNode evaluation = get("/api/parent/tasks/" + taskId).at("/attempts/0/evaluation");
        assertThat(evaluation.path("failureCode").asString()).isEqualTo("INVALID_OUTPUT");
        assertThat(evaluation.path("retryable").asBoolean()).isTrue();

        answerEvaluation(r -> FakeLlmProvider.text(proposal(1, 0.9, "спільна частина", null, null)));
        post("/api/parent/attempts/" + attemptId + "/evaluations", null, HttpStatus.ACCEPTED);
        awaitStatus(taskId, "DONE"); // 7 of 8 points = 87.5
        assertThat(get("/api/parent/tasks/" + taskId)
                        .at("/attempts/0/evaluation/grade12")
                        .asInt())
                .isEqualTo(10);
        assertThat(code(post("/api/parent/attempts/" + attemptId + "/evaluations", null, HttpStatus.CONFLICT)))
                .isEqualTo("EVALUATION_NOT_RETRYABLE");
        assertThat(code(post("/api/parent/attempts/" + UUID.randomUUID() + "/evaluations", null, HttpStatus.NOT_FOUND)))
                .isEqualTo("NOT_FOUND");
        admin.deleteQueue(queue);
    }

    @Test
    void lowConfidenceTriggersAnIndependentRecheck() throws Exception {
        String taskId = generatedTask();
        // primary unsure; three recheck samples within 10 points of the total (0.5 of 8 points = 6.25)
        java.util.concurrent.atomic.AtomicInteger n = new java.util.concurrent.atomic.AtomicInteger();
        double[] points = {2, 1.5, 2, 2};
        double[] confidence = {0.5, 0.9, 0.8, 0.85};
        answerEvaluation(r -> {
            int i = Math.min(n.getAndIncrement(), 3);
            return FakeLlmProvider.text(proposal(points[i], confidence[i], "спільна частина", null, null));
        });
        String attemptId = submitNewAttempt(taskId, true, "Корінь — спільна частина слів.");
        awaitStatus(taskId, "DONE");
        assertThat(evaluationCalls).hasSize(4);
        assertThat(evaluationCalls.subList(1, 4)).allMatch(c -> "xhigh".equalsIgnoreCase(c.effort()));
        JsonNode evaluation = get("/api/parent/tasks/" + taskId).at("/attempts/0/evaluation");
        assertThat(evaluation.path("rechecked").asBoolean()).isTrue();
        assertThat(evaluation.path("sampleCount").asInt()).isEqualTo(3);
        assertThat(evaluation.path("sampleSpread").asDouble()).isEqualTo(6.25);
        assertThat(evaluation.path("confidence").asDouble()).isEqualTo(0.85);
        assertThat(evaluation.at("/items/3/points").asDouble()).isEqualTo(2.0); // median of 1.5, 2, 2

        // samples that disagree leave the task in REVIEW: inconclusive, the parent can ask again
        String other = generatedTask();
        n.set(0);
        double[] apart = {1, 0, 2, 1};
        answerEvaluation(r -> {
            int i = Math.min(n.getAndIncrement(), 3);
            return FakeLlmProvider.text(proposal(apart[i], 0.5, "спільна частина", null, null));
        });
        String second = submitNewAttempt(other, true, "Корінь — спільна частина слів.");
        await().atMost(Duration.ofSeconds(20)).until(() -> "INCONCLUSIVE".equals(evaluationStatus(second)));
        assertThat(studentGet("/api/student/tasks/" + other).at("/card/status").asString())
                .isEqualTo("REVIEW");
        assertThat(get("/api/parent/tasks/" + other)
                        .at("/attempts/0/evaluation/retryable")
                        .asBoolean())
                .isTrue();
        assertThat(attemptId).isNotEqualTo(second);
    }

    // ------------------------------------------------------------------ knowledge (E-06)

    @Test
    void aGradedTaskBecomesEvidenceAndTheMapShowsTheLevel() throws Exception {
        String queue = listen("knowledge.mastery.changed");
        String taskId = generatedTask();
        submitNewAttempt(taskId, true); // 75 points → evidence score 0.75
        awaitStatus(taskId, "DONE");
        await().atMost(Duration.ofSeconds(20)).until(() -> evidenceCount() == 1);

        var row = jdbc.sql("""
                        select source_type, score, independence, exercise_type, inputs_version, status
                        from knowledge.competency_evidence where student_id = :s""").param("s", student).query().singleRow();
        assertThat(row.get("source_type")).isEqualTo("TASK_EVALUATION");
        assertThat(((BigDecimal) row.get("score")).doubleValue()).isEqualTo(0.75);
        assertThat(((BigDecimal) row.get("independence")).doubleValue()).isEqualTo(1.0);
        assertThat(row.get("inputs_version")).isEqualTo("2");
        assertThat(row.get("status")).isEqualTo("ACTIVE");

        // one result: score 0.75 but confidence 1 − e^(−1/3) ≈ 0.28 → DEVELOPING, held back by confidence only
        JsonNode changed = received(queue);
        assertThat(changed.at("/payload/fromLevel").asString()).isEqualTo("NOT_ASSESSED");
        assertThat(changed.at("/payload/toLevel").asString()).isEqualTo("DEVELOPING");
        assertThat(changed.at("/payload/subjectCode").asString()).isEqualTo("UKR_LANGUAGE");
        assertThat(changed.toString()).doesNotContain("Олеся", "Коваль");
        admin.deleteQueue(queue);

        JsonNode map = get("/api/parent/students/" + student + "/knowledge-map");
        JsonNode cell = map.path("cells").get(0);
        assertThat(map.path("algorithmVersion").asString()).isEqualTo("v1");
        assertThat(cell.path("code").asString()).isEqualTo("UKR-3-07");
        assertThat(cell.path("level").asString()).isEqualTo("DEVELOPING");
        assertThat(cell.path("masteryScore").asDouble()).isEqualTo(0.75);
        assertThat(studentGet("/api/student/knowledge-map").at("/cells/0/level").asString())
                .isEqualTo("DEVELOPING");

        JsonNode detail = get("/api/parent/students/" + student + "/competencies/" + competency);
        assertThat(detail.path("confidence").asDouble()).isCloseTo(0.283, org.assertj.core.data.Offset.offset(0.001));
        assertThat(detail.path("reasons").findValues("code").stream().map(JsonNode::asString))
                .containsExactly("CONFIDENCE");
        assertThat(detail.path("evidence")).hasSize(1);
        assertThat(detail.at("/history/0/cause").asString()).isEqualTo("EVIDENCE");
        assertThat(studentGet("/api/student/competencies/" + competency)
                        .path("level")
                        .asString())
                .isEqualTo("DEVELOPING");
    }

    @Test
    void evidenceIsAppendOnlyIdempotentAndRevokedWhenSuperseded() throws Exception {
        UUID first = UUID.randomUUID();
        UUID message = UUID.randomUUID();
        var event = evidenceEvent(message, first, null, 1.0, Instant.now());
        asParent(() -> knowledge.onEvaluationCompleted(event));
        asParent(() -> knowledge.onEvaluationCompleted(event)); // duplicate delivery
        asParent(() ->
                knowledge.onEvaluationCompleted(evidenceEvent(UUID.randomUUID(), first, null, 1.0, Instant.now())));
        assertThat(evidenceCount()).isEqualTo(1);

        // K1: no edits, no deletes
        assertThatThrownBy(() -> jdbc.sql("update knowledge.competency_evidence set score = 0 where student_id = :s")
                        .param("s", student)
                        .update())
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.sql("delete from knowledge.competency_evidence where student_id = :s")
                        .param("s", student)
                        .update())
                .hasMessageContaining("append-only");

        // a re-evaluation supersedes the first: its evidence is revoked, the new one counts
        UUID second = UUID.randomUUID();
        asParent(() ->
                knowledge.onEvaluationCompleted(evidenceEvent(UUID.randomUUID(), second, first, 0.2, Instant.now())));
        var rows = jdbc.sql("""
                        select source_id, status, revoked_reason, revoked_by_source_id
                        from knowledge.competency_evidence where student_id = :s order by created_at""").param("s", student).query().listOfRows();
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get("status")).isEqualTo("REVOKED");
        assertThat(rows.get(0).get("revoked_reason")).isEqualTo("SUPERSEDED");
        assertThat(rows.get(0).get("revoked_by_source_id")).isEqualTo(second);
        assertThat(rows.get(1).get("status")).isEqualTo("ACTIVE");
        JsonNode detail = get("/api/parent/students/" + student + "/competencies/" + competency);
        assertThat(detail.path("masteryScore").asDouble()).isEqualTo(0.2);
        assertThat(detail.path("evidence").findValues("status").stream().map(JsonNode::asString))
                .containsExactlyInAnyOrder("ACTIVE", "REVOKED");
        assertThatThrownBy(() -> jdbc.sql(
                                "update knowledge.competency_evidence set status = 'ACTIVE' where source_id = :e")
                        .param("e", first)
                        .update())
                .hasMessageContaining("append-only");
    }

    @Test
    void aRebuildGivesTheIncrementalResultAndFadingSkillsAreFlagged() throws Exception {
        String decaying = listen("knowledge.competency.decaying");
        // six perfect results 15 days ago: proficient, but retention 0.5^(15/14) < 0.5
        Instant old = Instant.now().minus(Duration.ofDays(15));
        for (int i = 0; i < 6; i++) {
            var e = evidenceEvent(UUID.randomUUID(), UUID.randomUUID(), null, 1.0, old);
            asParent(() -> knowledge.onEvaluationCompleted(e));
        }
        var before = projectionRow();
        assertThat(before.get("level")).isEqualTo("PROFICIENT");
        assertThat(before.get("decaying")).isEqualTo(true);
        JsonNode event = received(decaying);
        assertThat(event.at("/payload/level").asString()).isEqualTo("PROFICIENT");
        admin.deleteQueue(decaying);

        assertThat(knowledge.rebuild(student)).isEqualTo(1);
        var after = projectionRow();
        for (String column : List.of("level", "decaying", "success_count", "distinct_success_days"))
            assertThat(after.get(column)).as(column).isEqualTo(before.get(column));
        assertThat(((BigDecimal) after.get("mastery_score")))
                .isEqualByComparingTo((BigDecimal) before.get("mastery_score"));
        assertThat(jdbc.sql(
                                "select count(*) from knowledge.student_competency_history where student_id = :s and cause = 'REBUILD'")
                        .param("s", student)
                        .query(Integer.class)
                        .single())
                .isEqualTo(1);
        assertThat(knowledge.decay()).isGreaterThanOrEqualTo(1);
        assertThat(projectionRow().get("decaying")).isEqualTo(true);
    }

    // ------------------------------------------------------------------ diagnostic (S-07.6)

    /** A key-checked diagnostic question, a new one for each earlier item of its competency: option 0 is right. */
    private static String diagnosticItem(int variant) {
        if (variant == 0) return """
                    {"item": {"type": "SINGLE_CHOICE", "text": "Яке слово спільнокореневе до слова «ліс»?",
                      "options": ["лісовий", "лиса", "ліжко"], "correctOptions": [0], "blankAnswers": [],
                      "numericAnswer": null, "tolerance": 0}}""";
        return """
                {"item": {"type": "SINGLE_CHOICE", "text": "Яке слово спільнокореневе до слова «вода» (#)?",
                  "options": ["водяний #", "водій #", "вогонь #"], "correctOptions": [0], "blankAnswers": [],
                  "numericAnswer": null, "tolerance": 0}}""".replace("#", String.valueOf(variant));
    }

    /** How many earlier items of the competency the request lists. */
    private static int askedBefore(LlmProvider.Request r) {
        return FakeLlm.allText(r).split("\n- Питання: ", -1).length - 1;
    }

    private JsonNode awaitDiagnosticItem() {
        await().atMost(Duration.ofSeconds(20))
                .until(() -> studentGet("/api/student/diagnostics/current")
                        .at("/session/item")
                        .isObject());
        try {
            return studentGet("/api/student/diagnostics/current").path("session");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private JsonNode answerDiagnostic(JsonNode session, int option) throws Exception {
        return studentPost(
                "/api/student/diagnostics/" + session.path("sessionId").asString() + "/items/"
                        + session.at("/item/id").asString() + "/answer",
                Map.of("answer", Map.of("selectedOptions", List.of(option))),
                HttpStatus.OK);
    }

    @Test
    void theDiagnosticProbesDownOnFailureAndBecomesEvidence() throws Exception {
        answerGeneration(r -> FakeLlmProvider.text("{}"));
        // the model first repeats the earlier item, as in the M1 demo; told so, it writes a new one (UATCHR-0045)
        diagnosticResponder = r -> FakeLlmProvider.text(
                diagnosticItem(FakeLlm.allText(r).contains("REPEATS_PREVIOUS_QUESTION") ? askedBefore(r) : 0));
        UUID prerequisite = competency("UKR-2-04", "Розрізняє корінь і закінчення", UUID.randomUUID());
        requires(competency, prerequisite);

        JsonNode started = post(
                "/api/parent/students/" + student + "/diagnostics",
                Map.of("enrollmentId", enrollment),
                HttpStatus.CREATED);
        assertThat(started.path("status").asString()).isEqualTo("IN_PROGRESS");
        assertThat(started.path("itemBudget").asInt()).isEqualTo(12);

        // step 1: the self-report offers the grade's topics and only chooses where to start
        JsonNode session = studentGet("/api/student/diagnostics/current").path("session");
        assertThat(session.path("needsSelfReport").asBoolean()).isTrue();
        assertThat(session.path("topics").findValues("title").stream().map(JsonNode::asString))
                .containsExactly("Будова слова");
        String id = session.path("sessionId").asString();
        session = studentPost(
                "/api/student/diagnostics/" + id + "/self-report",
                Map.of("nodeIds", List.of(fixtureNode)),
                HttpStatus.OK);
        assertThat(session.path("needsSelfReport").asBoolean()).isFalse();
        assertThat(session.path("generating").asBoolean()).isTrue();

        // the grade-level competency first, at middle difficulty; no names and no keys reach the student or the model
        session = awaitDiagnosticItem();
        assertThat(session.at("/item/options").size()).isEqualTo(3);
        assertThat(session.path("item").has("correctOptions")).isFalse();
        assertThat(session.path("item").toString()).doesNotContain("correct", "answerKey");
        LlmProvider.Request first = diagnosticCalls.getFirst();
        assertThat(first.featureContext()).contains("[UKR-3-07]", "Складність: 3 з 5", "Клас: 3");
        String content = FakeLlm.allText(first);
        assertThat(content).contains("<lesson_material kind=\"LESSON\"");
        assertThat(content + first.featureContext()).doesNotContain("Олеся", "Коваль");

        // two wrong answers settle it as failed: the REQUIRED prerequisite is probed next, one step easier
        answerDiagnostic(session, 1);
        session = awaitDiagnosticItem();
        String followUp = FakeLlm.allText(diagnosticCalls.get(1));
        assertThat(followUp)
                .contains("Уже поставлені питання", "не бери з них слова")
                .contains("- Питання: Яке слово спільнокореневе до слова «ліс»?")
                .contains("Варіанти: лісовий; лиса; ліжко")
                .doesNotContain("correctOptions");
        assertThat(FakeLlm.allText(diagnosticCalls.get(2)))
                .as("the repeat is rejected and regenerated with the problems named")
                .contains("REPEATS_PREVIOUS_QUESTION", "REUSES_PREVIOUS_OPTIONS");
        assertThat(session.at("/item/text").asString()).contains("«вода»");
        answerDiagnostic(session, 2);
        session = awaitDiagnosticItem();
        assertThat(diagnosticCalls.getLast().featureContext()).contains("[UKR-2-04]", "Складність: 2 з 5");
        answerDiagnostic(session, 0);
        session = awaitDiagnosticItem();
        JsonNode done = answerDiagnostic(session, 0);
        assertThat(done.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(done.path("itemsAnswered").asInt()).isEqualTo(4);
        assertThat(studentGet("/api/student/diagnostics/current").has("session"))
                .isFalse();

        // the parent sees the result per competency
        JsonNode result =
                get("/api/parent/students/" + student + "/diagnostics").path(0);
        assertThat(result.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(result.path("itemsPassed").asInt()).isEqualTo(2);
        assertThat(result.at("/competencies/0/code").asString()).isEqualTo("UKR-3-07");
        assertThat(result.at("/competencies/0/verdict").asString()).isEqualTo("FAILED");
        assertThat(result.at("/competencies/1/code").asString()).isEqualTo("UKR-2-04");
        assertThat(result.at("/competencies/1/verdict").asString()).isEqualTo("PASSED");

        // every answer is an evaluation of its item and DIAGNOSTIC evidence on the knowledge map
        assertThat(jdbc.sql(
                                "select count(*) from assessment.evaluation where household_id = :h and subject_kind = 'DIAGNOSTIC_ITEM' and status = 'COMPLETED'")
                        .param("h", H)
                        .query(Integer.class)
                        .single())
                .isEqualTo(4);
        await().atMost(Duration.ofSeconds(20))
                .until(() -> jdbc.sql(
                                        "select count(*) from knowledge.competency_evidence where household_id = :h and source_type = 'DIAGNOSTIC'")
                                .param("h", H)
                                .query(Integer.class)
                                .single()
                        == 4);
        await().atMost(Duration.ofSeconds(20)).until(() -> "GAP".equals(projectionLevel(competency)));
        assertThat(projectionLevel(prerequisite)).isNotIn(null, "NOT_ASSESSED", "GAP");
    }

    @Test
    void aFailedQuestionCanBeRetriedAndARestartAbandonsTheOpenSession() throws Exception {
        diagnosticResponder = r -> FakeLlmProvider.text("{}");
        answerGeneration(r -> FakeLlmProvider.text("{}"));
        String id = post(
                        "/api/parent/students/" + student + "/diagnostics",
                        Map.of("enrollmentId", enrollment),
                        HttpStatus.CREATED)
                .path("sessionId")
                .asString();
        studentPost("/api/student/diagnostics/" + id + "/self-report", Map.of("nodeIds", List.of()), HttpStatus.OK);
        await().atMost(Duration.ofSeconds(20))
                .until(() -> studentGet("/api/student/diagnostics/current")
                        .at("/session/failed")
                        .asBoolean());
        assertThat(get("/api/parent/students/" + student + "/diagnostics")
                        .at("/0/failureCode")
                        .asString())
                .isEqualTo("GENERATION_INVALID");

        diagnosticResponder = r -> FakeLlmProvider.text(diagnosticItem(askedBefore(r)));
        studentPost("/api/student/diagnostics/" + id + "/resume", null, HttpStatus.OK);
        JsonNode session = awaitDiagnosticItem();
        assertThat(session.path("failed").asBoolean()).isFalse();
        // an empty answer is refused, a second self-report too
        studentPost(
                "/api/student/diagnostics/" + id + "/items/"
                        + session.at("/item/id").asString() + "/answer",
                Map.of("answer", Map.of()),
                HttpStatus.BAD_REQUEST);
        studentPost(
                "/api/student/diagnostics/" + id + "/self-report", Map.of("nodeIds", List.of()), HttpStatus.CONFLICT);

        // the parent restarts: the open session is abandoned and can no longer be answered
        String second = post(
                        "/api/parent/students/" + student + "/diagnostics",
                        Map.of("enrollmentId", enrollment),
                        HttpStatus.CREATED)
                .path("sessionId")
                .asString();
        JsonNode list = get("/api/parent/students/" + student + "/diagnostics");
        assertThat(list.findValues("status").stream().map(JsonNode::asString))
                .containsExactly("IN_PROGRESS", "ABANDONED");
        assertThat(studentGet("/api/student/diagnostics/current")
                        .at("/session/sessionId")
                        .asString())
                .isEqualTo(second);
        studentPost(
                "/api/student/diagnostics/" + id + "/items/"
                        + session.at("/item/id").asString() + "/answer",
                Map.of("answer", Map.of("selectedOptions", List.of(0))),
                HttpStatus.CONFLICT);
    }

    // ------------------------------------------------------------------ planner (E-15)

    @Test
    void thePlannerSchedulesOpenTasksInsideTheWindowAndIsIdempotent() throws Exception {
        String first = generatedTask();
        String second = generatedTask();
        // a BACKLOG task that gets time moves to TO_DO (T-15.2.4)
        jdbc.sql("update work.learning_task set status = 'BACKLOG' where id = :t")
                .param("t", UUID.fromString(second))
                .update();

        JsonNode run = post("/api/parent/students/" + student + "/plan-runs", null, HttpStatus.OK);
        assertThat(run.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(run.path("trigger").asString()).isEqualTo("PARENT_COMMAND");
        assertThat(run.path("itemsCreated").asInt()).isGreaterThanOrEqualTo(2);
        assertThat(run.path("unscheduledTasks").asInt()).isZero();
        JsonNode coverage = run.at("/coverage/0");
        assertThat(coverage.path("totalCompetencies").asInt()).isEqualTo(1);
        assertThat(coverage.path("notAssessed").asInt()).isEqualTo(1);
        assertThat(coverage.has("deviation")).isTrue();
        assertThat(jdbc.sql("select status from work.learning_task where id = :t")
                        .param("t", UUID.fromString(second))
                        .query(String.class)
                        .single())
                .isEqualTo("TO_DO");

        JsonNode schedule = get("/api/parent/students/" + student + "/schedule");
        List<JsonNode> work = new ArrayList<>();
        schedule.path("items").forEach(i -> {
            if ("TASK_WORK".equals(i.path("itemType").asString())) work.add(i);
        });
        assertThat(work).extracting(i -> i.path("taskId").asString()).containsExactlyInAnyOrder(first, second);
        assertThat(work)
                .allMatch(i ->
                        i.path("taskTitle").isString() && i.path("subjectName").isString());
        Instant previousEnd = Instant.MIN;
        for (JsonNode i : schedule.path("items")) {
            Instant start = Instant.parse(i.path("startsAt").asString());
            Instant end = Instant.parse(i.path("endsAt").asString());
            var local = start.atZone(java.time.ZoneId.of("Europe/Kyiv")).toLocalTime();
            var localEnd = end.atZone(java.time.ZoneId.of("Europe/Kyiv")).toLocalTime();
            assertThat(local).isAfterOrEqualTo(java.time.LocalTime.of(8, 0));
            assertThat(localEnd).isBeforeOrEqualTo(java.time.LocalTime.of(21, 0));
            assertThat(start).isAfterOrEqualTo(previousEnd);
            previousEnd = end;
        }
        assertThat(studentGet("/api/student/schedule"))
                .hasSize(schedule.path("items").size());

        // P3: same inputs → the same run, nothing re-planned
        JsonNode again = post("/api/parent/students/" + student + "/plan-runs", null, HttpStatus.OK);
        assertThat(again.path("planRunId").asString())
                .isEqualTo(run.path("planRunId").asString());
        // the answer says so and counts this call, not the run that stands (UATCHR-0049)
        assertThat(run.path("itemsCreated").asInt()).isPositive();
        assertThat(run.path("unchanged").isMissingNode()
                        || run.path("unchanged").isNull())
                .isTrue();
        assertThat(again.path("unchanged").asBoolean()).isTrue();
        assertThat(again.path("itemsCreated").asInt()).isZero();
        assertThat(again.path("supplyRequested").asInt()).isZero();
        assertThat(again.path("coverage")).isEqualTo(run.path("coverage"));
        JsonNode stored = get("/api/parent/plan-runs/" + run.path("planRunId").asString());
        assertThat(stored.path("itemsCreated").asInt())
                .isEqualTo(run.path("itemsCreated").asInt());
        assertThat(stored.path("unchanged").isMissingNode()
                        || stored.path("unchanged").isNull())
                .isTrue();
    }

    @Test
    void aMissedItemIsKeptAndItsTaskGetsANewSlot() throws Exception {
        String taskId = generatedTask();
        JsonNode run = post("/api/parent/students/" + student + "/plan-runs", null, HttpStatus.OK);
        // the student did not do yesterday's planned work
        UUID missed = UUID.randomUUID();
        Instant yesterday = Instant.now().minus(Duration.ofDays(1));
        sql(
                """
                insert into planning.schedule_item (id, household_id, student_id, item_type, task_id, starts_at, ends_at,
                    status, created_by_plan_run_id)
                values (:id, :h, :s, 'TASK_WORK', :t, :from, :to, 'PLANNED', :run)""",
                Map.of(
                        "id",
                        missed,
                        "h",
                        H,
                        "s",
                        student,
                        "t",
                        UUID.fromString(taskId),
                        "from",
                        java.sql.Timestamp.from(yesterday),
                        "to",
                        java.sql.Timestamp.from(yesterday.plus(Duration.ofMinutes(20))),
                        "run",
                        UUID.fromString(run.path("planRunId").asString())));

        JsonNode next = post("/api/parent/students/" + student + "/plan-runs", null, HttpStatus.OK);
        assertThat(next.path("planRunId").asString())
                .isNotEqualTo(run.path("planRunId").asString());
        assertThat(next.path("missedItems").asInt()).isEqualTo(1);
        assertThat(jdbc.sql("select status from planning.schedule_item where id = :i")
                        .param("i", missed)
                        .query(String.class)
                        .single())
                .isEqualTo("MISSED");
        assertThat(jdbc.sql("""
                        select count(*) from planning.schedule_item
                        where rescheduled_from_id = :i and status = 'PLANNED' and task_id = :t""")
                        .param("i", missed)
                        .param("t", UUID.fromString(taskId))
                        .query(Integer.class)
                        .single())
                .isEqualTo(1);
        // P2: the past item can be neither moved nor deleted; the earlier run's future items are CANCELLED, not deleted
        assertThatThrownBy(() -> jdbc.sql(
                                "update planning.schedule_item set starts_at = starts_at + interval '1 hour' where id = :i")
                        .param("i", missed)
                        .update())
                .hasMessageContaining("P2");
        assertThat(jdbc.sql(
                                "select count(*) from planning.schedule_item where created_by_plan_run_id = :r and status = 'CANCELLED'")
                        .param("r", UUID.fromString(run.path("planRunId").asString()))
                        .query(Integer.class)
                        .single())
                .isGreaterThanOrEqualTo(1);
    }

    @Test
    void aGapWithoutATaskGetsARemedialTaskRequestedOnce() throws Exception {
        answerGeneration(r -> FakeLlmProvider.text(validTask("C1")));
        for (double score : new double[] {0.1, 0.2}) {
            var e = evidenceEvent(UUID.randomUUID(), UUID.randomUUID(), null, score, Instant.now());
            asParent(() -> knowledge.onEvaluationCompleted(e));
        }
        assertThat(projectionLevel(competency)).isEqualTo("GAP");

        JsonNode run = post("/api/parent/students/" + student + "/plan-runs", null, HttpStatus.OK);
        assertThat(run.path("supplyRequested").asInt()).isEqualTo(1);
        var request = jdbc.sql(
                        "select id, origin, difficulty, lesson_material_id from work.task_generation_request where student_id = :s")
                .param("s", student)
                .query()
                .singleRow();
        assertThat(request.get("origin")).isEqualTo("REMEDIAL");
        assertThat(((Number) request.get("difficulty")).intValue()).isEqualTo(2);
        assertThat(request.get("lesson_material_id")).isEqualTo(lesson);
        JsonNode done = awaitFinished(request.get("id").toString());
        assertThat(done.path("status").asString()).isEqualTo("SUCCEEDED");
        // the remedial task now covers the gap and comes first; no second request
        JsonNode next = post("/api/parent/students/" + student + "/plan-runs", null, HttpStatus.OK);
        assertThat(next.path("supplyRequested").asInt()).isZero();
        assertThat(jdbc.sql("select count(*) from work.task_generation_request where student_id = :s")
                        .param("s", student)
                        .query(Integer.class)
                        .single())
                .isEqualTo(1);
        JsonNode firstWork = null;
        for (JsonNode i : get("/api/parent/students/" + student + "/schedule").path("items"))
            if (firstWork == null && "TASK_WORK".equals(i.path("itemType").asString())) firstWork = i;
        assertThat(firstWork.path("taskId").asString())
                .isEqualTo(done.path("taskId").asString());
    }

    /** T-15.2.6, P5: untouched competencies get new material in textbook order, up to the open-task target. */
    @Test
    void aStudentWithoutTasksGetsNewMaterialInTextbookOrder() throws Exception {
        answerGeneration(r -> FakeLlmProvider.text(validTask(
                FakeLlm.allText(r).contains("Склади.")
                        ? FakeLlm.refOf(r, "Ділить слова на склади")
                        : FakeLlm.refOf(r, "Добирає спільнокореневі слова"))));
        UUID second = UUID.randomUUID();
        UUID third = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        sql(
                """
                insert into curriculum.competency (id, curriculum_subject_id, node_id, code, statement, grade, lineage_key,
                    source_document_version_id, source_page, source_quote, status)
                values (:comp, :cs, :n, 'UKR-3-08', 'Ділить слова на склади', 3, :lk, :v, 2, 'ділить', 'ACTIVE')""",
                Map.of(
                        "comp",
                        other,
                        "cs",
                        fixtureSubject,
                        "n",
                        fixtureNode,
                        "lk",
                        UUID.randomUUID(),
                        "v",
                        fixtureVersion));
        for (var l : List.of(Map.of("id", second, "ord", 2), Map.of("id", third, "ord", 3))) {
            sql("""
                    insert into content.learning_material (id, household_id, document_version_id, subject_id, grade,
                        kind, title, label, ordinal, first_page, last_page, text_content, status)
                    values (:id, :h, :v, :ukr, 3, 'LESSON', 'Склад', '§6', :ord, 12, 13, 'Склади.', 'ACTIVE')""", Map.of("id", l.get("id"), "v", fixtureVersion, "ord", l.get("ord")));
            sql(
                    "insert into content.material_competency (material_id, competency_id) values (:m, :comp)",
                    Map.of("m", l.get("id"), "comp", other));
        }

        JsonNode run = post("/api/parent/students/" + student + "/plan-runs", null, HttpStatus.OK);
        assertThat(run.path("supplyRequested").asInt()).isEqualTo(2);
        var requests = jdbc.sql("""
                        select id, origin, difficulty, lesson_material_id from work.task_generation_request
                        where student_id = :s order by created_at, lesson_material_id""").param("s", student).query().listOfRows();
        assertThat(requests).extracting(r -> r.get("lesson_material_id")).containsExactlyInAnyOrder(lesson, second);
        assertThat(requests).allSatisfy(r -> {
            assertThat(r.get("origin")).isEqualTo("PLANNER");
            assertThat(((Number) r.get("difficulty")).intValue()).isEqualTo(3);
        });
        // still being generated: the target is met, nothing more is requested, and the answer says so (UATCHR-0049)
        JsonNode again = post("/api/parent/students/" + student + "/plan-runs", null, HttpStatus.OK);
        assertThat(again.path("supplyRequested").asInt()).isZero();
        assertThat(requestCount()).isEqualTo(2);
        for (var r : requests) {
            JsonNode finished = awaitFinished(r.get("id").toString());
            assertThat(finished.path("status").asString())
                    .as(finished.toString())
                    .isEqualTo("SUCCEEDED");
        }

        // two open tasks: the third lesson waits until one of them is done
        post("/api/parent/students/" + student + "/plan-runs", null, HttpStatus.OK);
        assertThat(requestCount()).isEqualTo(2);
        jdbc.sql(
                        "update work.learning_task set status = 'DONE' where student_id = :s and id = (select id from work.learning_task where student_id = :s order by created_at limit 1)")
                .param("s", student)
                .update();
        assertThat(post("/api/parent/students/" + student + "/plan-runs", null, HttpStatus.OK)
                        .path("supplyRequested")
                        .asInt())
                .isEqualTo(1);
        assertThat(jdbc.sql(
                                "select count(*) from work.task_generation_request where student_id = :s and lesson_material_id = :l")
                        .param("s", student)
                        .param("l", third)
                        .query(Integer.class)
                        .single())
                .isEqualTo(1);
    }

    @Test
    void taskEventsTriggerAPlannerRun() throws Exception {
        planningTriggers.setEnabled(true);
        try {
            String taskId = generatedTask();
            await().atMost(Duration.ofSeconds(20))
                    .until(() -> jdbc.sql("""
                            select count(*) from planning.schedule_item
                            where student_id = :s and task_id = :t and status = 'PLANNED'""")
                                    .param("s", student)
                                    .param("t", UUID.fromString(taskId))
                                    .query(Integer.class)
                                    .single()
                            == 1);
            assertThat(jdbc.sql(
                                    "select trigger from planning.plan_run where student_id = :s order by started_at limit 1")
                            .param("s", student)
                            .query(String.class)
                            .single())
                    .isIn("TASK_CREATED", "TASK_STATUS_CHANGED");
        } finally {
            planningTriggers.setEnabled(false);
        }
        Thread.sleep(500); // let a run started by the last event finish before the cleanup
    }

    // ------------------------------------------------------------------ gating (S-06.5)

    @Test
    void aTaskWithAnUnmetPrerequisiteIsBlockedAndReopensWhenItIsMet() throws Exception {
        UUID prerequisite = competency("UKR-2-04", "Розрізняє корінь і закінчення", UUID.randomUUID());
        requires(competency, prerequisite);
        String gaps = listen("knowledge.gap.detected");

        String taskId = generatedTask();
        awaitStatus(taskId, "BLOCKED");
        assertThat(jdbc.sql("select blocked_reason from work.learning_task where id = :t")
                        .param("t", UUID.fromString(taskId))
                        .query(String.class)
                        .single())
                .isEqualTo("PREREQUISITE_GAP");
        JsonNode gate = get("/api/parent/tasks/" + taskId + "/gating");
        assertThat(gate.path("canStart").asBoolean()).isFalse();
        assertThat(gate.at("/unmet/0/prerequisiteCode").asString()).isEqualTo("UKR-2-04");
        assertThat(gate.at("/unmet/0/competencyCode").asString()).isEqualTo("UKR-3-07");
        assertThat(gate.at("/unmet/0/level").asString()).isEqualTo("NOT_ASSESSED");
        JsonNode gap = received(gaps);
        assertThat(gap.at("/payload/competencyId").asString()).isEqualTo(prerequisite.toString());
        assertThat(gap.at("/payload/isPrerequisiteOf/0").asString()).isEqualTo(competency.toString());
        admin.deleteQueue(gaps);

        // three perfect results on the prerequisite make it PROFICIENT; the task reopens by itself
        for (int i = 0; i < 3; i++) {
            var e = evidenceEvent(UUID.randomUUID(), UUID.randomUUID(), null, 1.0, Instant.now(), prerequisite);
            asParent(() -> knowledge.onEvaluationCompleted(e));
        }
        assertThat(projectionLevel(prerequisite)).isEqualTo("PROFICIENT");
        awaitStatus(taskId, "TO_DO");
        assertThat(get("/api/parent/tasks/" + taskId).path("history").findValues("reason").stream()
                        .map(JsonNode::asString))
                .containsExactly("CREATED", "GATING_BLOCK", "UNBLOCKED");
        assertThat(get("/api/parent/tasks/" + taskId + "/gating")
                        .path("canStart")
                        .asBoolean())
                .isTrue();
    }

    @Test
    void theParentCanUnblockWithAnAuditedOverrideThatNeverChangesMastery() throws Exception {
        UUID prerequisite = competency("UKR-2-04", "Розрізняє корінь і закінчення", UUID.randomUUID());
        requires(competency, prerequisite);
        String taskId = generatedTask();
        awaitStatus(taskId, "BLOCKED");

        assertThat(code(post(
                        "/api/parent/students/" + student + "/gating-overrides",
                        Map.of("competencyId", competency.toString(), "reason", " "),
                        HttpStatus.BAD_REQUEST)))
                .isEqualTo("VALIDATION_FAILED");
        JsonNode created = post(
                "/api/parent/students/" + student + "/gating-overrides",
                Map.of("competencyId", competency.toString(), "reason", "Вивчали це в школі восени"),
                HttpStatus.CREATED);
        assertThat(created.path("active").asBoolean()).isTrue();
        assertThat(created.path("competencyCode").asString()).isEqualTo("UKR-3-07");
        awaitStatus(taskId, "TO_DO");

        // access only: the prerequisite is still not assessed
        assertThat(projectionLevel(prerequisite)).isNull();
        assertThat(get("/api/parent/students/" + student + "/competencies/" + prerequisite)
                        .path("level")
                        .asString())
                .isEqualTo("NOT_ASSESSED");
        String audit = jdbc.sql(
                        "select details::text from platform.audit_log where action = 'GATING_OVERRIDE_CREATED' and entity_id = :o")
                .param("o", UUID.fromString(created.path("overrideId").asString()))
                .query(String.class)
                .single();
        assertThat(audit).contains(competency.toString()).doesNotContain("школі");

        assertThat(code(post(
                        "/api/parent/students/" + student + "/gating-overrides",
                        Map.of("competencyId", competency.toString(), "reason", "ще раз"),
                        HttpStatus.CONFLICT)))
                .isEqualTo("GATING_OVERRIDE_EXISTS");
        String id = created.path("overrideId").asString();
        assertThat(post("/api/parent/gating-overrides/" + id + "/revoke", null, HttpStatus.OK)
                        .path("active")
                        .asBoolean())
                .isFalse();
        assertThat(code(post("/api/parent/gating-overrides/" + id + "/revoke", null, HttpStatus.CONFLICT)))
                .isEqualTo("GATING_OVERRIDE_REVOKED");
        JsonNode list = get("/api/parent/students/" + student + "/gating-overrides");
        assertThat(list).hasSize(1);
        assertThat(list.at("/0/revokedAt").isMissingNode()).isFalse();
        // a revoked override does not pull an unblocked task back
        assertThat(jdbc.sql("select status from work.learning_task where id = :t")
                        .param("t", UUID.fromString(taskId))
                        .query(String.class)
                        .single())
                .isEqualTo("TO_DO");
    }

    @Test
    void progressOnAnEquivalentEditionCountsEvenWhenDecaying() throws Exception {
        UUID lineage = UUID.randomUUID();
        UUID older = competency("UKR-2-04-OLD", "Розрізняє корінь і закінчення (попереднє видання)", lineage);
        UUID prerequisite = competency("UKR-2-04", "Розрізняє корінь і закінчення", lineage);
        requires(competency, prerequisite);
        // six perfect results on the older edition, 15 days ago: PROFICIENT but DECAYING
        for (int i = 0; i < 6; i++) {
            var e = evidenceEvent(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    null,
                    1.0,
                    Instant.now().minus(Duration.ofDays(15)),
                    older);
            asParent(() -> knowledge.onEvaluationCompleted(e));
        }
        String taskId = generatedTask();
        awaitStatus(taskId, "TO_DO");
        assertThat(get("/api/parent/tasks/" + taskId + "/gating")
                        .path("canStart")
                        .asBoolean())
                .isTrue();
    }

    private UUID competency(String code, String statement, UUID lineage) {
        UUID id = UUID.randomUUID();
        sql(
                """
                insert into curriculum.competency (id, curriculum_subject_id, node_id, code, statement, grade, lineage_key,
                    source_document_version_id, source_page, source_quote, status)
                values (:id, :cs, :n, :code, :st, 2, :lk, :v, 1, 'корінь', 'ACTIVE')""",
                Map.of(
                        "id",
                        id,
                        "cs",
                        fixtureSubject,
                        "n",
                        fixtureNode,
                        "code",
                        code,
                        "st",
                        statement,
                        "lk",
                        lineage,
                        "v",
                        fixtureVersion));
        return id;
    }

    private void requires(UUID dependent, UUID prerequisite) {
        sql("""
                insert into curriculum.competency_dependency (id, competency_id, prerequisite_id, strength, origin)
                values (:id, :c, :p, 'REQUIRED', 'PROGRAM_EXPLICIT')""", Map.of("id", UUID.randomUUID(), "c", dependent, "p", prerequisite));
    }

    private String projectionLevel(UUID competencyId) {
        return jdbc.sql("select level from knowledge.student_competency where student_id = :s and competency_id = :c")
                .param("s", student)
                .param("c", competencyId)
                .query(String.class)
                .optional()
                .orElse(null);
    }

    private KnowledgeService.EvaluationCompleted evidenceEvent(
            UUID messageId, UUID evaluationId, UUID supersedes, double score, Instant at, UUID competencyId) {
        return new KnowledgeService.EvaluationCompleted(
                messageId,
                evaluationId,
                student,
                "TASK",
                supersedes,
                at,
                1,
                List.of(new KnowledgeService.EvidenceInput(
                        competencyId, BigDecimal.valueOf(score), 3, BigDecimal.ONE, "PRACTICE", true)));
    }

    private KnowledgeService.EvaluationCompleted evidenceEvent(
            UUID messageId, UUID evaluationId, UUID supersedes, double score, Instant at) {
        return new KnowledgeService.EvaluationCompleted(
                messageId,
                evaluationId,
                student,
                "TASK",
                supersedes,
                at,
                1,
                List.of(new KnowledgeService.EvidenceInput(
                        competency, BigDecimal.valueOf(score), 3, BigDecimal.ONE, "PRACTICE", true)));
    }

    private void asParent(Runnable body) {
        RequestContext.runAs(new RequestContext.Context(Actor.system("knowledge-it"), H, UUID.randomUUID()), body);
    }

    private int evidenceCount() {
        return jdbc.sql("select count(*) from knowledge.competency_evidence where student_id = :s")
                .param("s", student)
                .query(Integer.class)
                .single();
    }

    private Map<String, Object> projectionRow() {
        return jdbc.sql("select * from knowledge.student_competency where student_id = :s and competency_id = :c")
                .param("s", student)
                .param("c", competency)
                .query()
                .singleRow();
    }

    private String generatedTask() throws Exception {
        answerGeneration(r -> FakeLlmProvider.text(validTask("C1")));
        String id = post(
                        "/api/parent/students/" + student + "/task-generations",
                        Map.of("enrollmentId", enrollment, "lessonMaterialId", lesson),
                        HttpStatus.ACCEPTED)
                .path("id")
                .asString();
        JsonNode done = awaitFinished(id);
        assertThat(done.path("status").asString()).isEqualTo("SUCCEEDED");
        return done.path("taskId").asString();
    }

    private String submitNewAttempt(String taskId, boolean answerKeyed) throws Exception {
        return submitNewAttempt(taskId, answerKeyed, null);
    }

    /** Starts an attempt; answers the three key-checked items right if asked, and the open question if given. */
    private String submitNewAttempt(String taskId, boolean answerKeyed, String openAnswer) throws Exception {
        JsonNode attempt = studentPost("/api/student/tasks/" + taskId + "/start", null, HttpStatus.OK);
        String attemptId = attempt.at("/attempt/attemptId").asString();
        List<String> ids = attempt.path("items").findValues("id").stream()
                .map(JsonNode::asString)
                .toList();
        String base = "/api/student/attempts/" + attemptId + "/responses/";
        if (answerKeyed) {
            studentPut(base + ids.get(0), Map.of("selectedOptions", List.of(1)), HttpStatus.OK);
            studentPut(base + ids.get(1), Map.of("blanks", List.of("ліс")), HttpStatus.OK);
            studentPut(base + ids.get(2), Map.of("number", 3), HttpStatus.OK);
        }
        if (openAnswer != null) studentPut(base + ids.get(3), Map.of("text", openAnswer), HttpStatus.OK);
        studentPost("/api/student/attempts/" + attemptId + "/submit", null, HttpStatus.ACCEPTED);
        return attemptId;
    }

    /** Publishes {@code assessment.evaluation.completed} as the assessment module will (D-48); returns its id. */
    private UUID evaluated(String taskId, String attemptId, String outcome, UUID supersedes) {
        UUID evaluationId = UUID.randomUUID();
        Map<String, Object> payload = new java.util.HashMap<>(Map.of(
                "evaluationId",
                evaluationId.toString(),
                "studentId",
                student.toString(),
                "purpose",
                "TASK",
                "taskId",
                taskId,
                "attemptId",
                attemptId,
                "outcome",
                outcome));
        if (supersedes != null) payload.put("supersedesEvaluationId", supersedes.toString());
        rabbit.convertAndSend(
                Topology.EVENTS,
                MessageTypes.EVALUATION_COMPLETED,
                new IntegrationMessage(
                        UUID.randomUUID(),
                        MessageTypes.EVALUATION_COMPLETED,
                        1,
                        java.time.Instant.now(),
                        H,
                        Actor.system("assessment"),
                        UUID.randomUUID(),
                        null,
                        new IntegrationMessage.Aggregate("Evaluation", evaluationId, 1),
                        payload,
                        IntegrationMessage.Kind.EVENT));
        return evaluationId;
    }

    private void awaitStatus(String taskId, String status) {
        await().atMost(Duration.ofSeconds(20))
                .pollInterval(Duration.ofMillis(100))
                .until(() -> status.equals(jdbc.sql("select status from work.learning_task where id = :t")
                        .param("t", UUID.fromString(taskId))
                        .query(String.class)
                        .single()));
    }

    private String evaluationStatus(String attemptId) {
        return jdbc.sql(
                        "select status from assessment.evaluation where task_attempt_id = :a order by started_at desc limit 1")
                .param("a", UUID.fromString(attemptId))
                .query(String.class)
                .optional()
                .orElse(null);
    }

    private String listen(String routingKey) {
        String queue = "test.grading." + UUID.randomUUID();
        admin.declareQueue(new Queue(queue, true, false, false));
        admin.declareBinding(BindingBuilder.bind(new Queue(queue))
                .to(new TopicExchange(Topology.EVENTS))
                .with(routingKey));
        return queue;
    }

    private JsonNode received(String queue) {
        var m = rabbit.receive(queue, 20_000);
        assertThat(m).as("message on " + queue).isNotNull();
        return JSON.readTree(new String(m.getBody(), java.nio.charset.StandardCharsets.UTF_8));
    }

    /** An evaluation proposal for the open question Q4 (2 points). */
    private static String proposal(
            double points, double confidence, String quote, String errorCode, String errorQuote) {
        List<Object> errors = errorCode == null
                ? List.of()
                : List.of(Map.of(
                        "itemRef", "Q4",
                        "code", errorCode,
                        "quote", errorQuote,
                        "correction", "звуть",
                        "explanationUk", "Перевір написання.",
                        "severity", "MINOR"));
        return json(Map.of(
                "items",
                List.of(Map.of(
                        "itemRef",
                        "Q4",
                        "points",
                        points,
                        "justification",
                        "Пояснення правильне.",
                        "evidenceQuotes",
                        List.of(quote))),
                "errors",
                errors,
                "demonstratesUnderstanding",
                true,
                "confidence",
                confidence,
                "recommendedNextAction",
                "ADVANCE",
                "feedbackUk",
                "Молодець, ти правильно пояснив, що таке корінь."));
    }

    private int failures(String taskId) {
        return jdbc.sql("select consecutive_failures from work.learning_task where id = :t")
                .param("t", UUID.fromString(taskId))
                .query(Integer.class)
                .single();
    }

    private static List<String> texts(JsonNode array) {
        List<String> out = new ArrayList<>();
        array.forEach(n -> out.add(n.asString()));
        return out;
    }

    // ------------------------------------------------------------------ model answers

    private void answerGeneration(Function<LlmProvider.Request, LlmProvider.Response> responder) {
        generationResponder = responder;
        fake.respondWith(r -> {
            if (r.system().startsWith("You write practice tasks")) {
                generationCalls.add(r);
                return generationResponder.apply(r);
            }
            if (r.system().startsWith("You are the assessment engine")) {
                evaluationCalls.add(r);
                return evaluationResponder.apply(r);
            }
            if (r.system().startsWith("You are the AI teacher in Trainer mode")) {
                hintCalls.add(r);
                return hintResponder.apply(r);
            }
            if (r.system().startsWith("You write diagnostic questions")) {
                diagnosticCalls.add(r);
                return diagnosticResponder.apply(r);
            }
            return FakeLlmProvider.text("{}");
        });
    }

    private void answerEvaluation(Function<LlmProvider.Request, LlmProvider.Response> responder) {
        evaluationResponder = responder;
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
        fixtureSubject = cs;
        fixtureNode = node;
        fixtureVersion = version;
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
        jdbc.sql("alter table work.hint_event disable trigger hint_event_checked")
                .update();
        jdbc.sql("alter table planning.schedule_item disable trigger schedule_item_past_frozen")
                .update();
        jdbc.sql("alter table work.attempt_item_response disable trigger attempt_item_response_draft_only")
                .update();
        jdbc.sql("alter table knowledge.competency_evidence disable trigger competency_evidence_append_only")
                .update();
        jdbc.sql(
                        "alter table knowledge.student_competency_history disable trigger student_competency_history_append_only")
                .update();
        try {
            for (String sql : List.of(
                    "delete from planning.schedule_item where household_id = :h",
                    "delete from planning.plan_run where household_id = :h",
                    "delete from work.task_generation_request where household_id = :h",
                    "delete from assessment.evaluation_error where evaluation_id in (select id from assessment.evaluation where household_id = :h)",
                    "delete from assessment.evaluation_criterion_score where evaluation_id in (select id from assessment.evaluation where household_id = :h)",
                    "delete from assessment.evaluation where household_id = :h",
                    "delete from assessment.diagnostic_item where session_id in (select id from assessment.diagnostic_session where household_id = :h)",
                    "delete from assessment.diagnostic_session where household_id = :h",
                    "delete from work.hint_event where attempt_id in (select id from work.task_attempt where task_id in "
                            + tasks + ")",
                    "delete from work.attempt_item_response where attempt_id in (select id from work.task_attempt where task_id in "
                            + tasks + ")",
                    "delete from work.task_attempt where task_id in " + tasks,
                    "delete from work.task_status_history where task_id in " + tasks,
                    "delete from work.task_item where task_id in " + tasks,
                    "delete from work.task_competency where task_id in " + tasks,
                    "delete from work.task_material where task_id in " + tasks,
                    "delete from work.learning_task where household_id = :h",
                    "delete from work.subject_board where household_id = :h",
                    "delete from knowledge.gating_override where household_id = :h",
                    "delete from knowledge.student_competency_history where student_id in " + students,
                    "delete from knowledge.student_competency where student_id in " + students,
                    "delete from knowledge.competency_evidence where household_id = :h",
                    "delete from curriculum.enrollment where student_id in " + students,
                    "delete from profile.student where id in " + students,
                    "delete from content.material_competency where material_id in " + materials,
                    "delete from content.learning_material where id in " + materials
                            + " and parent_material_id is not null",
                    "delete from content.learning_material where id in " + materials,
                    "delete from curriculum.competency_dependency where competency_id in (select id from curriculum.competency where code like 'UKR-%' and curriculum_subject_id in (select cs.id from curriculum.curriculum_subject cs join curriculum.curriculum_version cv on cv.id = cs.curriculum_version_id join curriculum.curriculum c on c.id = cv.curriculum_id where c.name = 'Програма для тесту'))",
                    "delete from curriculum.competency where code like 'UKR-%' and curriculum_subject_id in (select cs.id from curriculum.curriculum_subject cs join curriculum.curriculum_version cv on cv.id = cs.curriculum_version_id join curriculum.curriculum c on c.id = cv.curriculum_id where c.name = 'Програма для тесту')",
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
            jdbc.sql("alter table planning.schedule_item enable trigger schedule_item_past_frozen")
                    .update();
            jdbc.sql("alter table work.hint_event enable trigger hint_event_checked")
                    .update();
            jdbc.sql("alter table work.task_item enable trigger task_item_frozen")
                    .update();
            jdbc.sql("alter table work.attempt_item_response enable trigger attempt_item_response_draft_only")
                    .update();
            jdbc.sql("alter table knowledge.competency_evidence enable trigger competency_evidence_append_only")
                    .update();
            jdbc.sql(
                            "alter table knowledge.student_competency_history enable trigger student_competency_history_append_only")
                    .update();
        }
        generationCalls.clear();
        evaluationCalls.clear();
        evaluationResponder = r -> FakeLlmProvider.text("{}");
    }

    // ------------------------------------------------------------------ http

    private int requestCount() {
        return jdbc.sql("select count(*) from work.task_generation_request where student_id = :s")
                .param("s", student)
                .query(Integer.class)
                .single();
    }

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

    private JsonNode studentPost(String uri, Object body, HttpStatus expected) throws Exception {
        var req = mvc.post().uri(uri).header(TestLogin.STUDENT, student.toString());
        if (body != null) req = req.contentType(MediaType.APPLICATION_JSON).content(json(body));
        var r = req.exchange();
        assertThat(r).hasStatus(expected);
        return JSON.readTree(r.getResponse().getContentAsString());
    }

    private JsonNode studentPut(String uri, Object body, HttpStatus expected) throws Exception {
        var r = mvc.put()
                .uri(uri)
                .header(TestLogin.STUDENT, student.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(body))
                .exchange();
        assertThat(r).hasStatus(expected);
        return JSON.readTree(r.getResponse().getContentAsString());
    }

    private JsonNode post(String uri, Object body, HttpStatus expected) throws Exception {
        var req = mvc.post().uri(uri);
        if (body != null) req = req.contentType(MediaType.APPLICATION_JSON).content(json(body));
        var r = req.exchange();
        assertThat(r).hasStatus(expected);
        String content = r.getResponse().getContentAsString();
        return content.isEmpty() ? JSON.missingNode() : JSON.readTree(content);
    }

    private static String code(JsonNode problem) {
        return problem.path("code").asString();
    }
}
