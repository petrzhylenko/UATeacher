package ua.uateacher;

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
                .hasStatus(HttpStatus.NO_CONTENT);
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
                .hasStatus(HttpStatus.NO_CONTENT);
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

    @Test
    void newEditionCopiesAnActiveVersionAndEditsStayInTheCopy() throws Exception {
        String u = UUID.randomUUID().toString().substring(0, 6);
        String curriculum = post("/api/parent/curricula", Map.of("name", "Копія " + u, "kind", "MODEL_PROGRAM"));
        String v1 = post("/api/parent/curricula/" + curriculum + "/versions", Map.of("editionLabel", "2025"));
        String cs = post(
                "/api/parent/curriculum-versions/" + v1 + "/subjects",
                Map.of("subjectCode", "MATH", "gradeFrom", 3, "gradeTo", 4));
        String section = post(
                "/api/parent/curriculum-versions/" + v1 + "/nodes",
                Map.of("curriculumSubjectId", cs, "nodeType", "SECTION", "title", "Числа"));
        String topic = post(
                "/api/parent/curriculum-versions/" + v1 + "/nodes",
                Map.of("curriculumSubjectId", cs, "parentId", section, "nodeType", "TOPIC", "title", "Додавання"));
        String doc = seedDocumentVersion(u);
        String a = competency(topic, "4 МАТ 1", doc);
        String b = competency(topic, "4 МАТ 2", doc);
        post("/api/parent/competencies/" + b + "/dependencies", Map.of("prerequisiteId", a, "strength", "REQUIRED"));
        activate(v1);
        assertThat(get("/api/parent/curriculum-versions/" + v1).path("editable").asBoolean())
                .isFalse();

        String v2 = post(
                "/api/parent/curricula/" + curriculum + "/versions",
                Map.of("editionLabel", "2026", "copyFromVersionId", v1));
        JsonNode copy = get("/api/parent/curriculum-versions/" + v2);
        assertThat(copy.path("status").asString()).isEqualTo("DRAFT");
        assertThat(copy.path("editable").asBoolean()).isTrue();
        JsonNode copiedSection = copy.at("/subjects/0/nodes/0");
        assertThat(copy.at("/subjects/0/gradeFrom").asInt()).isEqualTo(3);
        assertThat(copiedSection.path("title").asString()).isEqualTo("Числа");
        assertThat(copiedSection.path("id").asString()).isNotEqualTo(section);
        JsonNode copiedTopic = copiedSection.at("/children/0");
        assertThat(copiedTopic.path("competencies").size()).isEqualTo(2);
        assertThat(copy.path("dependencies").size()).isEqualTo(1);
        String copiedA = copiedTopic.at("/competencies/0/id").asString();
        assertThat(copiedA).isNotEqualTo(a);
        assertThat(jdbc.sql("SELECT count(DISTINCT lineage_key) FROM curriculum.competency WHERE id IN (:a, :c)")
                        .param("a", UUID.fromString(a))
                        .param("c", UUID.fromString(copiedA))
                        .query(Integer.class)
                        .single())
                .as("the copy keeps the lineage")
                .isEqualTo(1);

        assertThat(mvc.patch()
                        .uri("/api/parent/competencies/{id}", copiedA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"statement\":\"уміє додавати\"}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(get("/api/parent/curriculum-versions/" + v1).toString()).doesNotContain("уміє додавати");
        activate(v2);
        assertThat(get("/api/parent/curriculum-versions/" + v1).path("status").asString())
                .isEqualTo("RETIRED");

        // a version of another curriculum cannot be the source
        String other = post("/api/parent/curricula", Map.of("name", "Інша " + u, "kind", "MODEL_PROGRAM"));
        assertThat(mvc.post()
                        .uri("/api/parent/curricula/{id}/versions", other)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(Map.of("editionLabel", "x", "copyFromVersionId", v1))))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void nodesAreReorderedWithTheirSubtrees() throws Exception {
        String u = UUID.randomUUID().toString().substring(0, 6);
        String curriculum = post("/api/parent/curricula", Map.of("name", "Порядок " + u, "kind", "MODEL_PROGRAM"));
        String v = post("/api/parent/curricula/" + curriculum + "/versions", Map.of("editionLabel", "1"));
        String cs = post(
                "/api/parent/curriculum-versions/" + v + "/subjects",
                Map.of("subjectCode", "MATH", "gradeFrom", 2, "gradeTo", 2));
        String a = node(v, cs, null, "SECTION", "А");
        node(v, cs, a, "TOPIC", "А.1");
        node(v, cs, a, "TOPIC", "А.2");
        String b = node(v, cs, null, "SECTION", "Б");
        node(v, cs, b, "TOPIC", "Б.1");

        move(b, "UP");
        JsonNode nodes = get("/api/parent/curriculum-versions/" + v).at("/subjects/0/nodes");
        assertThat(nodes.at("/0/title").asString()).isEqualTo("Б");
        assertThat(nodes.at("/0/children/0/title").asString()).isEqualTo("Б.1");
        assertThat(nodes.at("/1/title").asString()).isEqualTo("А");
        assertThat(nodes.at("/1/children/1/title").asString()).isEqualTo("А.2");
        move(b, "UP"); // already first: no change
        assertThat(get("/api/parent/curriculum-versions/" + v)
                        .at("/subjects/0/nodes/0/title")
                        .asString())
                .isEqualTo("Б");
        String a2 = nodes.at("/1/children/1/id").asString();
        move(a2, "UP");
        assertThat(get("/api/parent/curriculum-versions/" + v)
                        .at("/subjects/0/nodes/1/children/0/title")
                        .asString())
                .isEqualTo("А.2");
        // every path stays under its parent's path
        assertThat(jdbc.sql("""
                                SELECT count(*) FROM curriculum.curriculum_node c
                                JOIN curriculum.curriculum_node p ON p.id = c.parent_id
                                WHERE c.curriculum_subject_id = :cs AND c.path NOT LIKE p.path || '.%'""")
                        .param("cs", UUID.fromString(cs))
                        .query(Integer.class)
                        .single())
                .isZero();
    }

    private String node(String version, String cs, String parent, String type, String title) throws Exception {
        Map<String, Object> body =
                new java.util.HashMap<>(Map.of("curriculumSubjectId", cs, "nodeType", type, "title", title));
        if (parent != null) body.put("parentId", parent);
        return post("/api/parent/curriculum-versions/" + version + "/nodes", body);
    }

    private void move(String node, String direction) {
        assertThat(mvc.post()
                        .uri("/api/parent/curriculum-nodes/{id}/move", node)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"direction\":\"" + direction + "\"}"))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    private void activate(String versionId) throws Exception {
        int version = get("/api/parent/curriculum-versions/" + versionId)
                .path("version")
                .asInt();
        assertThat(mvc.post()
                        .uri("/api/parent/curriculum-versions/{id}/activate", versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + version + "}"))
                .hasStatus(HttpStatus.NO_CONTENT);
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
