package ua.uateacher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.integration.llm.FakeLlmProvider;
import ua.uateacher.integration.llm.LlmProvider;
import ua.uateacher.support.FakeLlm;
import ua.uateacher.support.IntegrationTest;
import ua.uateacher.support.TestPdfs;

/**
 * S-04.1–S-04.6 end to end with the fake model: upload → parse (text layer + vision fallback) → extraction →
 * review → apply into the curriculum and into learning materials → page viewer.
 */
@IntegrationTest
class ContentPipelineIT {
    private static final JsonMapper JSON = JsonMapper.shared();

    @Autowired
    MockMvcTester mvc;

    @Autowired
    LlmProvider provider;

    @Autowired
    JdbcClient jdbc;

    FakeLlmProvider fake;

    /**
     * Other tests upload documents that are processed in the background and also call the fake model; wait until
     * none is in flight, so the requests counted here are this test's own.
     */
    @BeforeEach
    void setUp() throws InterruptedException {
        fake = (FakeLlmProvider) provider;
        long deadline = System.currentTimeMillis() + 30_000;
        while (jdbc.sql("select count(*) from platform.document_version where status in ('UPLOADED','PROCESSING')")
                                .query(Long.class)
                                .single()
                        > 0
                && System.currentTimeMillis() < deadline) Thread.sleep(100);
        fake.reset();
    }

    // ------------------------------------------------------------------ program → curriculum
    @Test
    void programIsExtractedReviewedAndAppliedToADraftCurriculum() throws Exception {
        String unique = UUID.randomUUID().toString().substring(0, 6);
        byte[] pdf = TestPdfs.pdf(List.of(
                List.of(
                        "Навчальна програма " + unique,
                        "Українська мова. 2 клас",
                        "Пояснювальна записка про мету навчання."),
                List.of(
                        "Розділ 1. Взаємодія з іншими особами усно",
                        "[2 МОВ 1.1] сприймає монологічне і діалогічне мовлення",
                        "[2 МОВ 1.2] переказує почуту інформацію своїми словами"),
                List.of(
                        "Розділ 2. Читання",
                        "[2 МОВ 2.1] читає вголос правильно і виразно тексти різних видів",
                        "Цей рядок не є результатом навчання.")));
        fake.respondWith(r -> {
            if (!FakeLlm.isProgram(r)) return FakeLlmProvider.text("{}");
            List<Integer> pages = FakeLlm.pages(r);
            StringBuilder out = new StringBuilder("{\"outcomes\":[");
            if (pages.contains(2)) {
                out.append(outcome(
                                "2 МОВ 1.1",
                                "Взаємодія з іншими особами усно",
                                "сприймає монологічне і діалогічне мовлення",
                                2,
                                2,
                                "сприймає монологічне і діалогічне мовлення",
                                0.95))
                        .append(',');
                out.append(outcome(
                                "2 МОВ 1.2",
                                "Взаємодія з іншими особами усно",
                                "переказує почуту інформацію своїми словами",
                                2,
                                2,
                                "переказує почуту інформацію своїми словами",
                                0.92))
                        .append(',');
            }
            if (pages.contains(3)) {
                out.append(outcome(
                                "2 МОВ 2.1",
                                "Читання",
                                "читає вголос правильно і виразно тексти різних видів",
                                2,
                                3,
                                "читає вголос правильно і виразно",
                                0.97))
                        .append(',');
                // a hallucinated quote: must be flagged
                out.append(outcome("2 МОВ 2.9", "Читання", "пише вірші", 2, 3, "пише вірші українською", 0.99))
                        .append(',');
            }
            if (out.charAt(out.length() - 1) == ',') out.setLength(out.length() - 1);
            return FakeLlmProvider.text(out.append("]}").toString());
        });

        var uploaded = upload(pdf, "PROGRAM", "Програма " + unique, "UKR_LANGUAGE", 2);
        UUID versionId = UUID.fromString(uploaded.path("documentVersionId").asString());
        awaitStatus(versionId, "EXTRACTED");

        JsonNode status = json(mvc.get().uri("/api/parent/document-versions/{id}", versionId));
        assertThat(status.at("/version/pageCount").asInt()).isEqualTo(3);
        assertThat(status.at("/version/hasTextLayer").asBoolean()).isTrue();
        assertThat(status.at("/proposalCounts/PENDING").asInt()).isEqualTo(4);
        assertThat(status.at("/runs/0/status").asString()).isEqualTo("SUCCEEDED");
        // three text pages, chunks of 3 → one call; no vision call for pages with a text layer
        assertThat(fake.requests().stream().filter(FakeLlm::isProgram)).hasSize(1);
        assertThat(fake.requests().stream()
                        .filter(FakeLlm::isTranscription)
                        .filter(r -> FakeLlm.allText(r).contains("Сторінка 2")))
                .isEmpty();
        assertThat(FakeLlm.allText(fake.requests().stream()
                        .filter(FakeLlm::isProgram)
                        .findFirst()
                        .orElseThrow()))
                .contains("<document_page number=\"2\"");

        JsonNode proposals = json(mvc.get().uri("/api/parent/document-versions/{id}/proposals", versionId));
        assertThat(proposals.size()).isEqualTo(4);
        JsonNode hallucinated = find(proposals, "/payload/code", "2 МОВ 2.9");
        assertThat(hallucinated.path("quoteVerified").asBoolean()).isFalse();
        assertThat(hallucinated.path("issues").toString()).contains("QUOTE_NOT_FOUND");
        assertThat(find(proposals, "/payload/code", "2 МОВ 1.1")
                        .path("quoteVerified")
                        .asBoolean())
                .isTrue();

        // bulk-approve skips the flagged one
        JsonNode bulk = json(mvc.post()
                .uri("/api/parent/document-versions/{id}/proposals/bulk-approve", versionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"minConfidence\":0.93}"));
        assertThat(bulk.path("approved").asInt()).isEqualTo(2); // 0.95 and 0.97; 0.92 below threshold
        // edit the 0.92 one, reject the hallucinated one
        JsonNode p12 = find(
                json(mvc.get().uri("/api/parent/document-versions/{id}/proposals", versionId)),
                "/payload/code",
                "2 МОВ 1.2");
        var edited = JSON.createObjectNode();
        edited.put("code", "2 МОВ 1.2");
        edited.putArray("nodePath").add("Взаємодія з іншими особами усно");
        edited.put("statement", "переказує почуту інформацію");
        edited.put("grade", 2);
        assertThat(mvc.post()
                        .uri("/api/parent/proposals/{id}/edit", p12.path("id").asString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(
                                Map.of("version", p12.path("version").asInt(), "payload", edited))))
                .hasStatusOk();
        // stale version → 412
        assertThat(mvc.post()
                        .uri(
                                "/api/parent/proposals/{id}/approve",
                                p12.path("id").asString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + p12.path("version").asInt() + "}"))
                .hasStatus(HttpStatus.PRECONDITION_FAILED);
        // an invalid edit → 400 with field errors
        assertThat(mvc.post()
                        .uri(
                                "/api/parent/proposals/{id}/edit",
                                hallucinated.path("id").asString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":0,\"payload\":{\"statement\":\"\",\"grade\":7,\"nodePath\":[]}}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .extractingPath("$.errors.length()")
                .isEqualTo(2);
        // completing with an undecided proposal is refused
        assertThat(mvc.post().uri("/api/parent/document-versions/{id}/complete-review", versionId))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.code")
                .isEqualTo("PENDING_PROPOSALS");
        assertThat(mvc.post()
                        .uri(
                                "/api/parent/proposals/{id}/reject",
                                hallucinated.path("id").asString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + hallucinated.path("version").asInt() + "}"))
                .hasStatusOk();

        JsonNode done = json(mvc.post().uri("/api/parent/document-versions/{id}/complete-review", versionId));
        assertThat(done.path("applied").asInt()).isEqualTo(3);
        String curriculumVersionId = done.path("curriculumVersionId").asString();

        JsonNode cv = json(mvc.get().uri("/api/parent/curriculum-versions/{id}", curriculumVersionId));
        assertThat(cv.path("status").asString()).isEqualTo("DRAFT");
        JsonNode nodes = cv.at("/subjects/0/nodes");
        assertThat(nodes.size()).isEqualTo(2);
        assertThat(nodes.get(0).path("title").asString()).isEqualTo("Взаємодія з іншими особами усно");
        assertThat(nodes.get(0).path("competencies").size()).isEqualTo(2);
        assertThat(nodes.get(0).at("/competencies/1/statement").asString()).isEqualTo("переказує почуту інформацію");
        assertThat(nodes.get(0).at("/competencies/0/sourcePage").asInt()).isEqualTo(2);
        assertThat(json(mvc.get().uri("/api/parent/document-versions/{id}", versionId))
                        .at("/version/status")
                        .asString())
                .isEqualTo("ACTIVE");

        // the parent activates the curriculum version
        assertThat(mvc.post()
                        .uri("/api/parent/curriculum-versions/{id}/activate", curriculumVersionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + cv.path("version").asInt() + "}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(json(mvc.get().uri("/api/parent/curriculum-versions/{id}", curriculumVersionId))
                        .path("status")
                        .asString())
                .isEqualTo("ACTIVE");
        assertThat(jdbc.sql(
                                "SELECT count(*) FROM platform.audit_log WHERE action = 'DOCUMENT_REVIEW_COMPLETED' AND entity_id = :d")
                        .param("d", UUID.fromString(uploaded.path("documentId").asString()))
                        .query(Integer.class)
                        .single())
                .isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM ai.model_invocation WHERE related_entity_id = :v AND status = 'OK'")
                        .param("v", versionId)
                        .query(Integer.class)
                        .single())
                .isEqualTo(1);

        // the same file again → 409 with the existing document
        assertThat(mvc.post()
                        .uri("/api/parent/documents")
                        .multipart()
                        .file(new MockMultipartFile("file", "p.pdf", "application/pdf", pdf))
                        .param("docType", "PROGRAM")
                        .param("title", "again")
                        .param("subjectCode", "UKR_LANGUAGE")
                        .param("gradeFrom", "2"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.code")
                .isEqualTo("DUPLICATE_DOCUMENT");
    }

    /** D-118: prerequisite links are proposed after the outcomes, reviewed, and applied between applied outcomes. */
    @Test
    void prerequisiteLinksAreProposedReviewedAndApplied() throws Exception {
        String unique = UUID.randomUUID().toString().substring(0, 6);
        byte[] pdf = TestPdfs.pdf(List.of(
                List.of("Навчальна програма " + unique, "Українська мова. 2 клас"),
                List.of("Розділ 1. Читання", "[2 МОВ 2.1] розрізняє звуки і букви", "[2 МОВ 2.2] читає склади і слова"),
                List.of("[2 МОВ 2.3] читає вголос короткі тексти")));
        fake.respondWith(r -> {
            if (FakeLlm.isDependencies(r)) return FakeLlmProvider.text("""
                        {"dependencies":[
                          {"competencyRef":"P2","prerequisiteRef":"P1","strength":"REQUIRED","rationale":"Склади читають за звуками.","confidence":0.95},
                          {"competencyRef":"P3","prerequisiteRef":"P2","strength":"RECOMMENDED","rationale":"Текст читають словами.","confidence":0.9},
                          {"competencyRef":"P1","prerequisiteRef":"P3","strength":"REQUIRED","rationale":"Замикає коло.","confidence":0.3}]}
                        """);
            if (!FakeLlm.isProgram(r)) return FakeLlmProvider.text("{}");
            return FakeLlmProvider.text("{\"outcomes\":["
                    + outcome("2 МОВ 2.1", "Читання", "розрізняє звуки і букви", 2, 2, "розрізняє звуки і букви", 0.95)
                    + "," + outcome("2 МОВ 2.2", "Читання", "читає склади і слова", 2, 2, "читає склади і слова", 0.95)
                    + ","
                    + outcome(
                            "2 МОВ 2.3",
                            "Читання",
                            "читає вголос короткі тексти",
                            2,
                            3,
                            "читає вголос короткі тексти",
                            0.95)
                    + "]}");
        });

        var uploaded = upload(pdf, "PROGRAM", "Програма " + unique, "UKR_LANGUAGE", 2);
        UUID versionId = UUID.fromString(uploaded.path("documentVersionId").asString());
        awaitStatus(versionId, "EXTRACTED");

        var call = fake.requests().stream().filter(FakeLlm::isDependencies).toList();
        assertThat(call).hasSize(1);
        assertThat(FakeLlm.allText(call.getFirst()))
                .contains("<program_outcomes")
                .contains("P1 [2 МОВ 2.1] (2 клас, Читання) розрізняє звуки і букви")
                .contains("P3 [2 МОВ 2.3]");

        JsonNode proposals = json(mvc.get().uri("/api/parent/document-versions/{id}/proposals", versionId));
        List<JsonNode> links = new java.util.ArrayList<>();
        proposals.forEach(p -> {
            if ("COMPETENCY_DEPENDENCY".equals(p.path("type").asString())) links.add(p);
        });
        assertThat(links).as("the cyclic link is dropped").hasSize(2);
        JsonNode first = links.getFirst();
        JsonNode p1 = find(proposals, "/payload/code", "2 МОВ 2.1");
        JsonNode p2 = find(proposals, "/payload/code", "2 МОВ 2.2");
        JsonNode p3 = find(proposals, "/payload/code", "2 МОВ 2.3");
        assertThat(first.at("/payload/competencyProposalId").asString())
                .isEqualTo(p2.path("id").asString());
        assertThat(first.at("/payload/prerequisiteProposalId").asString())
                .isEqualTo(p1.path("id").asString());
        assertThat(first.at("/payload/prerequisiteStatement").asString()).isEqualTo("розрізняє звуки і букви");
        assertThat(first.at("/payload/strength").asString()).isEqualTo("REQUIRED");
        assertThat(first.path("ordinal").asInt())
                .isGreaterThan(p3.path("ordinal").asInt());

        // a link is approved or rejected as proposed
        assertThat(mvc.post()
                        .uri("/api/parent/proposals/{id}/edit", first.path("id").asString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(
                                Map.of("version", first.path("version").asInt(), "payload", first.path("payload")))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .isEqualTo("NOT_EDITABLE");

        JsonNode bulk = json(mvc.post()
                .uri("/api/parent/document-versions/{id}/proposals/bulk-approve", versionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"minConfidence\":0.9}"));
        assertThat(bulk.path("approved").asInt()).isEqualTo(5);
        // the parent drops the third outcome: its link cannot be applied
        JsonNode p3now = find(
                json(mvc.get().uri("/api/parent/document-versions/{id}/proposals", versionId)),
                "/payload/code",
                "2 МОВ 2.3");
        assertThat(mvc.post()
                        .uri(
                                "/api/parent/proposals/{id}/reject",
                                p3now.path("id").asString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + p3now.path("version").asInt() + "}"))
                .hasStatusOk();

        json(mvc.post().uri("/api/parent/document-versions/{id}/complete-review", versionId));
        var edges = jdbc.sql("""
                        SELECT c.statement AS dependent, p.statement AS prerequisite, d.strength, d.origin,
                               d.approved_by_parent_id IS NOT NULL AS approved
                        FROM curriculum.competency_dependency d
                        JOIN curriculum.competency c ON c.id = d.competency_id
                        JOIN curriculum.competency p ON p.id = d.prerequisite_id
                        WHERE c.source_document_version_id = :v""").param("v", versionId).query().listOfRows();
        assertThat(edges).hasSize(1);
        assertThat(edges.getFirst())
                .containsEntry("dependent", "читає склади і слова")
                .containsEntry("prerequisite", "розрізняє звуки і букви")
                .containsEntry("strength", "REQUIRED")
                .containsEntry("origin", "AI_PROPOSED_APPROVED")
                .containsEntry("approved", true);
        JsonNode after = json(mvc.get().uri("/api/parent/document-versions/{id}/proposals", versionId));
        assertThat(find(after, "/id", first.path("id").asString())
                        .path("status")
                        .asString())
                .isEqualTo("APPLIED");
        assertThat(find(after, "/id", links.get(1).path("id").asString())
                        .path("status")
                        .asString())
                .isEqualTo("APPROVED");
    }

    // ------------------------------------------------------------------ textbook → materials
    /** UATCHR-0043: a chunk that starts inside a section keeps it, and the model is told which headings are in force. */
    @Test
    void aSectionContinuesIntoTheNextChunk() throws Exception {
        String unique = UUID.randomUUID().toString().substring(0, 6);
        byte[] pdf = TestPdfs.pdf(List.of(
                List.of("Навчальна програма " + unique, "Українська мова. 2 клас"),
                List.of("Розділ 1. Взаємодія з іншими особами усно", "[2 МОВ 1.1] сприймає монологічне мовлення"),
                List.of("[2 МОВ 1.2] переказує почуту інформацію своїми словами"),
                List.of("[2 МОВ 1.3] ставить запитання до почутого"),
                List.of("Розділ 2. Читання", "[2 МОВ 2.1] читає вголос правильно і виразно")));
        fake.respondWith(r -> {
            if (!FakeLlm.isProgram(r)) return FakeLlmProvider.text("{}");
            List<Integer> pages = FakeLlm.pages(r);
            if (pages.contains(2))
                return FakeLlmProvider.text("{\"outcomes\":["
                        + outcome(
                                "2 МОВ 1.1",
                                "Взаємодія з іншими особами усно",
                                "сприймає монологічне мовлення",
                                2,
                                2,
                                "сприймає монологічне мовлення",
                                0.95)
                        + ","
                        + outcome(
                                "2 МОВ 1.2",
                                "Взаємодія з іншими особами усно",
                                "переказує почуту інформацію своїми словами",
                                2,
                                3,
                                "переказує почуту інформацію",
                                0.95)
                        + "]}");
            // chunk 4–5: page 4 has no heading, so the model gives no path for it
            return FakeLlmProvider.text("{\"outcomes\":["
                    + outcome(
                                    "2 МОВ 1.3",
                                    "",
                                    "ставить запитання до почутого",
                                    2,
                                    4,
                                    "ставить запитання до почутого",
                                    0.95)
                            .replace("[\"\"]", "[]")
                    + ","
                    + outcome(
                            "2 МОВ 2.1",
                            "Читання",
                            "читає вголос правильно і виразно",
                            2,
                            5,
                            "читає вголос правильно і виразно",
                            0.95)
                    + "]}");
        });

        var uploaded = upload(pdf, "PROGRAM", "Програма " + unique, "UKR_LANGUAGE", 2);
        UUID versionId = UUID.fromString(uploaded.path("documentVersionId").asString());
        awaitStatus(versionId, "EXTRACTED");

        var calls = fake.requests().stream().filter(FakeLlm::isProgram).toList();
        assertThat(calls).hasSize(2);
        assertThat(calls.get(0).featureContext()).doesNotContain("Заголовки, що діють");
        assertThat(calls.get(1).featureContext())
                .contains("Заголовки, що діють на початку цих сторінок")
                .endsWith(": Взаємодія з іншими особами усно");

        JsonNode proposals = json(mvc.get().uri("/api/parent/document-versions/{id}/proposals", versionId));
        JsonNode inherited = find(proposals, "/payload/code", "2 МОВ 1.3");
        assertThat(inherited.at("/payload/nodePath/0").asString()).isEqualTo("Взаємодія з іншими особами усно");
        assertThat(inherited.path("issues").toString()).contains("SECTION_INHERITED");
        assertThat(find(proposals, "/payload/code", "2 МОВ 2.1")
                        .at("/payload/nodePath/0")
                        .asString())
                .isEqualTo("Читання");

        // the inherited section is informational: bulk approve still takes it
        JsonNode bulk = json(mvc.post()
                .uri("/api/parent/document-versions/{id}/proposals/bulk-approve", versionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"minConfidence\":0.9}"));
        assertThat(bulk.path("approved").asInt()).isEqualTo(4);
    }

    @Test
    void textbookBecomesLessonsWithMaterialsAndCompetencyLinks() throws Exception {
        String unique = UUID.randomUUID().toString().substring(0, 6);
        UUID competencyId = activeCompetency(unique);
        byte[] pdf = TestPdfs.pdf(List.of(
                List.of("Підручник " + unique, "Українська мова, 2 клас"),
                List.of(
                        "§1. Звуки і букви", "Запам'ятай! Звуки ми чуємо і вимовляємо, а букви бачимо і пишемо.",
                        "1. Прочитай слова. Назви перший звук у кожному слові.", "Мак, сом, ліс, кіт."),
                List.of(), // a page that is only a picture → vision transcription
                List.of(
                        "§2. Голосні звуки",
                        "Запам'ятай! Голосні звуки утворюються голосом.",
                        "5. Спиши слова, підкресли голосні.")));
        fake.respondWith(r -> {
            if (FakeLlm.isTranscription(r)) {
                return FakeLlmProvider.text(
                        "2. Розглянь малюнок. Склади речення про те, що бачиш на малюнку з весною.");
            }
            if (!FakeLlm.isTextbook(r)) return FakeLlmProvider.text("{}");
            String ref = FakeLlm.refOf(r, "розрізняє звуки і букви " + unique);
            List<Integer> pages = FakeLlm.pages(r);
            if (pages.contains(2)) {
                // chunk 1–2 (chunk size 2 below): lesson 1 continues after the chunk
                return FakeLlmProvider.text("""
                        {"lessons":[{"title":"Звуки і букви","label":"§1","firstPage":2,"lastPage":2,
                          "materials":[
                            {"kind":"THEORY","label":"","page":2,"summaryUk":"Звуки чуємо, букви бачимо.","quote":"Звуки ми чуємо і вимовляємо"},
                            {"kind":"EXERCISE","label":"1","page":2,"summaryUk":"Назвати перший звук.","quote":"Прочитай слова. Назви перший звук"}],
                          "competencyRefs":["REF","C99"],"issues":["CONTINUES_AFTER"],"confidence":0.9}]}
                        """.replace("REF", ref));
            }
            return FakeLlmProvider.text("""
                    {"lessons":[
                      {"title":"Звуки і букви","label":"§1","firstPage":3,"lastPage":3,
                       "materials":[{"kind":"EXERCISE","label":"2","page":3,"summaryUk":"Скласти речення за малюнком.","quote":"Розглянь малюнок. Склади речення"}],
                       "competencyRefs":["REF"],"issues":["STARTS_BEFORE"],"confidence":0.85},
                      {"title":"Голосні звуки","label":"§2","firstPage":4,"lastPage":4,
                       "materials":[
                         {"kind":"THEORY","label":"","page":4,"summaryUk":"Голосні утворюються голосом.","quote":"Голосні звуки утворюються голосом"},
                         {"kind":"EXERCISE","label":"5","page":4,"summaryUk":"Списати і підкреслити голосні.","quote":"Спиши слова, підкресли голосні"}],
                       "competencyRefs":[],"issues":[],"confidence":0.95}]}
                    """.replace("REF", ref));
        });

        var uploaded = upload(pdf, "TEXTBOOK", "Підручник " + unique, "UKR_LANGUAGE", 2);
        UUID versionId = UUID.fromString(uploaded.path("documentVersionId").asString());
        awaitStatus(versionId, "EXTRACTED");

        long transcriptions =
                fake.requests().stream().filter(FakeLlm::isTranscription).count();
        assertThat(transcriptions)
                .as("only the picture page and the short title page go to vision")
                .isEqualTo(2);
        JsonNode pages = json(mvc.get().uri("/api/parent/document-versions/{id}/pages", versionId));
        assertThat(pages.size()).isEqualTo(4);
        assertThat(pages.get(2).path("source").asString()).isEqualTo("VISION");
        assertThat(pages.get(1).path("source").asString()).isEqualTo("TEXT_LAYER");
        // the textbook prompt received the outcome list with refs (cached feature context)
        var textbookCall =
                fake.requests().stream().filter(FakeLlm::isTextbook).findFirst().orElseThrow();
        assertThat(textbookCall.featureContext()).contains("C1 [").contains("розрізняє звуки і букви " + unique);

        JsonNode proposals = json(mvc.get().uri("/api/parent/document-versions/{id}/proposals", versionId));
        assertThat(proposals.size())
                .as("lesson 1 merged across the chunk boundary")
                .isEqualTo(2);
        JsonNode lesson1 = proposals.get(0);
        assertThat(lesson1.at("/payload/firstPage").asInt()).isEqualTo(2);
        assertThat(lesson1.at("/payload/lastPage").asInt()).isEqualTo(3);
        assertThat(lesson1.at("/payload/materials").size()).isEqualTo(3);
        assertThat(lesson1.at("/payload/competencyIds/0").asString()).isEqualTo(competencyId.toString());
        assertThat(lesson1.path("issues").toString()).contains("UNKNOWN_REF").doesNotContain("CONTINUES_AFTER");
        assertThat(lesson1.path("quoteVerified").asBoolean()).isTrue();

        assertThat(mvc.post()
                        .uri("/api/parent/document-versions/{id}/proposals/bulk-approve", versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"minConfidence\":0.9}"))
                .hasStatusOk();
        JsonNode done = json(mvc.post()
                .uri("/api/parent/document-versions/{id}/complete-review", versionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"rejectRemaining\":true}"));
        assertThat(done.path("applied").asInt())
                .as("lesson 1 has UNKNOWN_REF → not bulk-approved, rejected at completion")
                .isEqualTo(1);

        // approve lesson 1 too: reprocessing is not needed — start again with a fresh document for lesson coverage
        JsonNode lessons = json(mvc.get().uri("/api/parent/materials?document={v}", versionId));
        assertThat(lessons.size()).isEqualTo(1);
        assertThat(lessons.at("/0/lesson/title").asString()).isEqualTo("Голосні звуки");
        assertThat(lessons.at("/0/childCount").asInt()).isEqualTo(2);
        JsonNode detail = json(mvc.get()
                .uri("/api/parent/materials/{id}", lessons.at("/0/lesson/id").asString()));
        assertThat(detail.at("/children/0/material/kind").asString()).isEqualTo("THEORY");
        assertThat(detail.at("/children/0/textContent").asString())
                .startsWith("Голосні звуки утворюються голосом.")
                .doesNotContain("Спиши");
        assertThat(detail.at("/children/1/textContent").asString())
                .startsWith("5. Спиши слова")
                .isNotEmpty();
        assertThat(detail.at("/children/1/material/title").asString()).isEqualTo("Вправа 5");

        // page viewer
        MvcTestResult image = mvc.get()
                .uri("/api/parent/document-versions/{id}/pages/{n}", versionId, 2)
                .exchange();
        assertThat(image).hasStatusOk().hasContentType(MediaType.IMAGE_PNG);
        byte[] png = image.getResponse().getContentAsByteArray();
        assertThat(png).startsWith((byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G');
        assertThat(json(mvc.get().uri("/api/parent/document-versions/{id}/pages/{n}/text", versionId, 3))
                        .path("text")
                        .asString())
                .contains("Розглянь малюнок");
        assertThat(mvc.get().uri("/api/parent/document-versions/{id}/pages/{n}", versionId, 99))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void lessonWithCompetencyLinkIsApplied() throws Exception {
        String unique = UUID.randomUUID().toString().substring(0, 6);
        UUID competencyId = activeCompetency(unique);
        byte[] pdf = TestPdfs.pdf(List.of(List.of(
                "§7. Наголос " + unique,
                "Запам'ятай! Наголос — це сильніше вимовляння складу в слові.",
                "12. Постав наголос у словах.")));
        fake.respondWith(r -> FakeLlm.isTextbook(r)
                ? FakeLlmProvider.text(("""
                {"lessons":[{"title":"Наголос","label":"§7","firstPage":1,"lastPage":1,
                  "materials":[{"kind":"THEORY","label":"","page":1,"summaryUk":"Наголос.","quote":"Наголос - це сильніше вимовляння"},
                               {"kind":"EXERCISE","label":"12","page":1,"summaryUk":"Поставити наголос.","quote":"Постав наголос у словах"}],
                  "competencyRefs":["REF"],"issues":[],"confidence":0.97}]}
                """).replace("REF", FakeLlm.refOf(r, "розрізняє звуки і букви " + unique)))
                : FakeLlmProvider.text("{}"));
        UUID versionId = UUID.fromString(upload(pdf, "TEXTBOOK", "Наголос " + unique, "UKR_LANGUAGE", 2)
                .path("documentVersionId")
                .asString());
        awaitStatus(versionId, "EXTRACTED");
        JsonNode p = json(mvc.get().uri("/api/parent/document-versions/{id}/proposals", versionId))
                .get(0);
        assertThat(p.path("quoteVerified").asBoolean())
                .as("em dash vs hyphen normalized")
                .isTrue();
        assertThat(mvc.post()
                        .uri("/api/parent/proposals/{id}/approve", p.path("id").asString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + p.path("version").asInt() + "}"))
                .hasStatusOk();
        assertThat(json(mvc.post().uri("/api/parent/document-versions/{id}/complete-review", versionId))
                        .path("materialsCreated")
                        .asInt())
                .isEqualTo(3);
        JsonNode lesson = json(mvc.get().uri("/api/parent/materials?document={v}", versionId))
                .get(0);
        JsonNode detail = json(mvc.get()
                .uri("/api/parent/materials/{id}", lesson.at("/lesson/id").asString()));
        assertThat(detail.at("/competencies/0/id").asString()).isEqualTo(competencyId.toString());
        assertThat(detail.at("/competencies/0/nodePath/0").asString()).isEqualTo("Фонетика " + unique);
    }

    @Test
    void invalidModelOutputIsRetriedOnceThenTheVersionFailsAndCanBeReprocessed() throws Exception {
        String unique = UUID.randomUUID().toString().substring(0, 6);
        byte[] pdf = TestPdfs.pdf(List.of(
                List.of("Програма " + unique, "[3 МОВ 1.1] слухає і розуміє співрозмовника уважно і доброзичливо")));
        fake.respondWith(r -> FakeLlmProvider.text("{\"outcomes\": \"not a list\"}"));
        UUID versionId = UUID.fromString(upload(pdf, "PROGRAM", "Програма " + unique, "UKR_LANGUAGE", 3)
                .path("documentVersionId")
                .asString());
        awaitStatus(versionId, "FAILED");
        JsonNode status = json(mvc.get().uri("/api/parent/document-versions/{id}", versionId));
        assertThat(status.at("/version/statusReason").asString()).isEqualTo("EXTRACTION_FAILED");
        assertThat(fake.requests().stream().filter(FakeLlm::isProgram)).hasSize(2); // identical retry (D-61)
        assertThat(jdbc.sql(
                                "SELECT count(*) FROM ai.model_invocation WHERE related_entity_id = :v AND status = 'INVALID_OUTPUT'")
                        .param("v", versionId)
                        .query(Integer.class)
                        .single())
                .isEqualTo(2);

        fake.respondWith(r -> FakeLlmProvider.text("""
                {"outcomes":[{"code":"3 МОВ 1.1","nodePath":["Слухання"],"outcomeText":"слухає і розуміє співрозмовника",
                  "grade":3,"sourcePage":1,"sourceQuote":"слухає і розуміє співрозмовника","issues":[],"confidence":0.9}]}
                """));
        assertThat(mvc.post().uri("/api/parent/document-versions/{id}/reprocess", versionId))
                .hasStatus(HttpStatus.ACCEPTED);
        awaitStatus(versionId, "EXTRACTED");
        assertThat(json(mvc.get().uri("/api/parent/document-versions/{id}", versionId))
                        .at("/proposalCounts/PENDING")
                        .asInt())
                .isEqualTo(1);
    }

    @Test
    void uploadValidation() {
        assertThat(mvc.post()
                        .uri("/api/parent/documents")
                        .multipart()
                        .file(new MockMultipartFile("file", "x.pdf", "application/pdf", "hello".getBytes()))
                        .param("docType", "TEXTBOOK")
                        .param("title", "x")
                        .param("subjectCode", "UKR_LANGUAGE")
                        .param("gradeFrom", "2"))
                .hasStatus(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .bodyJson()
                .extractingPath("$.code")
                .isEqualTo("NOT_A_PDF");
        assertThat(mvc.post()
                        .uri("/api/parent/documents")
                        .multipart()
                        .file(new MockMultipartFile(
                                "file", "x.pdf", "application/pdf", TestPdfs.pdf(List.of(List.of("a")))))
                        .param("docType", "TEXTBOOK")
                        .param("title", "x"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .extractingPath("$.errors[0].field")
                .isEqualTo("subjectCode");
        assertThat(mvc.post()
                        .uri("/api/parent/documents")
                        .multipart()
                        .file(new MockMultipartFile(
                                "file", "x.pdf", "application/pdf", TestPdfs.pdf(List.of(List.of("b")))))
                        .param("docType", "MAGAZINE")
                        .param("title", "x"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .extractingPath("$.errors[0].code")
                .isEqualTo("UNKNOWN");
    }

    // ------------------------------------------------------------------ helpers
    /** An ACTIVE curriculum version with one competency for UKR_LANGUAGE grade 2, through the curriculum API. */
    private UUID activeCompetency(String unique) throws Exception {
        String curriculumId = json(mvc.post()
                        .uri("/api/parent/curricula")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Типова " + unique + "\",\"kind\":\"MODEL_PROGRAM\"}"))
                .path("id")
                .asString();
        String versionId = json(mvc.post()
                        .uri("/api/parent/curricula/{id}/versions", curriculumId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"editionLabel\":\"2026\"}"))
                .path("id")
                .asString();
        String csId = json(mvc.post()
                        .uri("/api/parent/curriculum-versions/{id}/subjects", versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"subjectCode\":\"UKR_LANGUAGE\",\"gradeFrom\":1,\"gradeTo\":2}"))
                .path("id")
                .asString();
        String nodeId = json(mvc.post()
                        .uri("/api/parent/curriculum-versions/{id}/nodes", versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"curriculumSubjectId\":\"" + csId
                                + "\",\"nodeType\":\"TOPIC\",\"title\":\"Фонетика " + unique + "\"}"))
                .path("id")
                .asString();
        String docVersion = jdbc.sql("SELECT id::text FROM platform.document_version LIMIT 1")
                .query(String.class)
                .optional()
                .orElseGet(() -> seedDocumentVersion());
        String competencyId = json(mvc.post()
                        .uri("/api/parent/curriculum-nodes/{id}/competencies", nodeId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(Map.of(
                                "code",
                                "2 МОВ " + unique,
                                "statement",
                                "розрізняє звуки і букви " + unique,
                                "grade",
                                2,
                                "sourceDocumentVersionId",
                                docVersion,
                                "sourcePage",
                                1,
                                "sourceQuote",
                                "розрізняє звуки і букви"))))
                .path("id")
                .asString();
        int v = json(mvc.get().uri("/api/parent/curriculum-versions/{id}", versionId))
                .path("version")
                .asInt();
        assertThat(mvc.post()
                        .uri("/api/parent/curriculum-versions/{id}/activate", versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + v + "}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        return UUID.fromString(competencyId);
    }

    private String seedDocumentVersion() {
        try {
            String unique = UUID.randomUUID().toString();
            return upload(TestPdfs.pdf(List.of(List.of("seed " + unique))), "OTHER", "seed", null, null)
                    .path("documentVersionId")
                    .asString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private JsonNode upload(byte[] pdf, String type, String title, String subject, Integer grade) throws Exception {
        var req = mvc.post()
                .uri("/api/parent/documents")
                .multipart()
                .file(new MockMultipartFile("file", "doc.pdf", "application/pdf", pdf))
                .param("docType", type)
                .param("title", title);
        if (subject != null) req = req.param("subjectCode", subject);
        if (grade != null) req = req.param("gradeFrom", grade.toString());
        MvcTestResult r = req.exchange();
        assertThat(r).hasStatus(HttpStatus.CREATED);
        return JSON.readTree(r.getResponse().getContentAsString());
    }

    private void awaitStatus(UUID versionId, String status) {
        await().atMost(Duration.ofSeconds(60))
                .pollInterval(Duration.ofMillis(200))
                .untilAsserted(() -> assertThat(json(mvc.get().uri("/api/parent/document-versions/{id}", versionId))
                                .at("/version/status")
                                .asString())
                        .isEqualTo(status));
    }

    private JsonNode json(MockMvcTester.MockMvcRequestBuilder req) throws Exception {
        MvcTestResult r = req.exchange();
        assertThat(r.getResponse().getStatus())
                .as(r.getResponse().getContentAsString())
                .isLessThan(300);
        return JSON.readTree(r.getResponse().getContentAsString());
    }

    private static JsonNode find(JsonNode array, String pointer, String value) {
        for (JsonNode n : array) if (value.equals(n.at(pointer).asString())) return n;
        throw new AssertionError("no element with " + pointer + " = " + value);
    }

    private static String outcome(
            String code, String node, String text, int grade, int page, String quote, double conf) {
        return JSON.writeValueAsString(Map.of(
                "code",
                code,
                "nodePath",
                List.of(node),
                "outcomeText",
                text,
                "grade",
                grade,
                "sourcePage",
                page,
                "sourceQuote",
                quote,
                "issues",
                List.of(),
                "confidence",
                conf));
    }
}
