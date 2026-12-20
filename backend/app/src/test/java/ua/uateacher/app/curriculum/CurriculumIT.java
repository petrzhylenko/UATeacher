package ua.uateacher.app.curriculum;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.support.IntegrationTest;
import ua.uateacher.support.TestPdfs;

/** S-03.1, S-03.2: DRAFT-only editing, level order, DAG cycles, activation rules (C3, C4, C6). */
@IntegrationTest
class CurriculumIT {
    static final JsonMapper JSON = JsonMapper.shared();

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JdbcClient jdbc;

    @Test
    void draftEditingDagAndActivation() throws Exception {
        String u = UUID.randomUUID().toString().substring(0, 6);
        String curriculum = post("/api/parent/curricula", Map.of("name", "Програма " + u, "kind", "MODEL_PROGRAM"));
        String v1 = post("/api/parent/curricula/" + curriculum + "/versions", Map.of("editionLabel", "2025"));
        // empty version cannot be activated
        assertThat(mvc.post()
                        .uri("/api/parent/curriculum-versions/{id}/activate", v1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":0}"))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .extractingPath("$.code")
                .isEqualTo("VERSION_NOT_VALID");
        String cs = post(
                "/api/parent/curriculum-versions/" + v1 + "/subjects",
                Map.of("subjectCode", "MATH", "gradeFrom", 4, "gradeTo", 4));
        String topic = post(
                "/api/parent/curriculum-versions/" + v1 + "/nodes",
                Map.of("curriculumSubjectId", cs, "nodeType", "TOPIC", "title", "Числа"));
        assertThat(mvc.post()
                        .uri("/api/parent/curriculum-versions/{id}/nodes", v1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(Map.of(
                                "curriculumSubjectId", cs, "parentId", topic, "nodeType", "SECTION", "title", "x"))))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyJson()
                .extractingPath("$.code")
                .isEqualTo("NODE_LEVEL_ORDER");
        String doc = seedDocumentVersion(u);
        String a = competency(topic, "4 МАТ 1", doc);
        String b = competency(topic, "4 МАТ 2", doc);
        String c = competency(topic, "4 МАТ 3", doc);
        assertThat(mvc.post()
                        .uri("/api/parent/curriculum-nodes/{id}/competencies", topic)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(Map.of(
                                "code",
                                "4 МАТ 1",
                                "statement",
                                "x",
                                "grade",
                                4,
                                "sourceDocumentVersionId",
                                doc,
                                "sourcePage",
                                1,
                                "sourceQuote",
                                "q"))))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.code")
                .isEqualTo("COMPETENCY_CODE_EXISTS");
        post("/api/parent/competencies/" + b + "/dependencies", Map.of("prerequisiteId", a, "strength", "REQUIRED"));
        post("/api/parent/competencies/" + c + "/dependencies", Map.of("prerequisiteId", b, "strength", "RECOMMENDED"));
        assertThat(mvc.post()
                        .uri("/api/parent/competencies/{id}/dependencies", a)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(Map.of("prerequisiteId", c, "strength", "REQUIRED"))))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.code")
                .isEqualTo("DAG_CYCLE");

        JsonNode version = get("/api/parent/curriculum-versions/" + v1);
        assertThat(version.path("dependencies").size()).isEqualTo(2);
        assertThat(mvc.post()
                        .uri("/api/parent/curriculum-versions/{id}/activate", v1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":99}"))
                .hasStatus(HttpStatus.PRECONDITION_FAILED);
        assertThat(mvc.post()
                        .uri("/api/parent/curriculum-versions/{id}/activate", v1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + version.path("version").asInt() + "}"))
                .hasStatusOk();
        // ACTIVE is immutable
        assertThat(mvc.patch()
                        .uri("/api/parent/competencies/{id}", a)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"statement\":\"інше\"}"))
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.code")
                .isEqualTo("CURRICULUM_VERSION_IMMUTABLE");

        // a second edition retires the first on activation
        String v2 = post("/api/parent/curricula/" + curriculum + "/versions", Map.of("editionLabel", "2026"));
        String cs2 = post(
                "/api/parent/curriculum-versions/" + v2 + "/subjects",
                Map.of("subjectCode", "MATH", "gradeFrom", 4, "gradeTo", 4));
        String t2 = post(
                "/api/parent/curriculum-versions/" + v2 + "/nodes",
                Map.of("curriculumSubjectId", cs2, "nodeType", "TOPIC", "title", "Числа"));
        competency(t2, "4 МАТ 1", doc);
        assertThat(mvc.post()
                        .uri("/api/parent/curriculum-versions/{id}/activate", v2)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":"
                                + get("/api/parent/curriculum-versions/" + v2)
                                        .path("version")
                                        .asInt() + "}"))
                .hasStatusOk();
        assertThat(get("/api/parent/curriculum-versions/" + v1).path("status").asString())
                .isEqualTo("RETIRED");
        assertThat(jdbc.sql("SELECT status FROM curriculum.competency WHERE id = :id")
                        .param("id", UUID.fromString(a))
                        .query(String.class)
                        .single())
                .isEqualTo("RETIRED");
        JsonNode list = get("/api/parent/curricula");
        assertThat(list.toString()).contains("Програма " + u);
    }

    private String competency(String node, String code, String doc) throws Exception {
        return post(
                "/api/parent/curriculum-nodes/" + node + "/competencies",
                Map.of(
                        "code",
                        code,
                        "statement",
                        "уміє " + code,
                        "grade",
                        4,
                        "sourceDocumentVersionId",
                        doc,
                        "sourcePage",
                        1,
                        "sourceQuote",
                        "уміє"));
    }

    private String seedDocumentVersion(String u) throws Exception {
        var r = mvc.post()
                .uri("/api/parent/documents")
                .multipart()
                .file(new MockMultipartFile(
                        "file",
                        "s.pdf",
                        "application/pdf",
                        TestPdfs.pdf(java.util.List.of(java.util.List.of("джерело " + u)))))
                .param("docType", "OTHER")
                .param("title", "джерело")
                .exchange();
        return JSON.readTree(r.getResponse().getContentAsString())
                .path("documentVersionId")
                .asString();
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
        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        return JSON.readTree(r.getResponse().getContentAsString());
    }
}
