package ua.uateacher.common.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class DependencyCandidatesTest {
    static final JsonMapper JSON = JsonMapper.shared();

    static Candidate outcome(String code, String statement, int page) {
        return new Candidate(
                "COMPETENCY",
                page,
                statement,
                true,
                0.9,
                List.of(),
                Map.of("code", code, "nodePath", List.of("Читання"), "statement", statement, "grade", 2),
                UUID.randomUUID());
    }

    final List<Candidate> outcomes = List.of(
            outcome("2 МОВ 1.1", "розрізняє звуки і букви", 2),
            outcome("", "читає склади", 3),
            outcome("2 МОВ 1.3", "читає слова вголос", 4));

    @Test
    void outcomesAreListedWithRefsCodesGradesAndSections() {
        assertThat(DependencyCandidates.outcomes(outcomes)).isEqualTo("""
                        P1 [2 МОВ 1.1] (2 клас, Читання) розрізняє звуки і букви
                        P2 (2 клас, Читання) читає склади
                        P3 [2 МОВ 1.3] (2 клас, Читання) читає слова вголос
                        """);
    }

    @Test
    void invalidRepeatedAndCyclicLinksAreDroppedTheMostConfidentKept() {
        var out = DependencyCandidates.from(JSON.readTree("""
                {"dependencies":[
                  {"competencyRef":"P3","prerequisiteRef":"P2","strength":"RECOMMENDED","rationale":"Слова читають складами.","confidence":0.8},
                  {"competencyRef":"P2","prerequisiteRef":"P1","strength":"REQUIRED","rationale":"Склад складається зі звуків.","confidence":0.9},
                  {"competencyRef":"P1","prerequisiteRef":"P3","strength":"REQUIRED","rationale":"цикл","confidence":0.4},
                  {"competencyRef":"P2","prerequisiteRef":"P1","strength":"REQUIRED","rationale":"повтор","confidence":0.7},
                  {"competencyRef":"P2","prerequisiteRef":"P2","strength":"REQUIRED","rationale":"сам на себе","confidence":0.9},
                  {"competencyRef":"P9","prerequisiteRef":"P1","strength":"REQUIRED","rationale":"немає такого","confidence":0.9},
                  {"competencyRef":"C1","prerequisiteRef":"P1","strength":"MAYBE","rationale":"не той формат","confidence":0.9}]}
                """), outcomes, UUID.randomUUID());

        assertThat(out).hasSize(2);
        Candidate first = out.getFirst();
        assertThat(first.type()).isEqualTo("COMPETENCY_DEPENDENCY");
        assertThat(first.payload())
                .containsEntry(DependencyCandidates.COMPETENCY_INDEX, 1)
                .containsEntry(DependencyCandidates.PREREQUISITE_INDEX, 0)
                .containsEntry("strength", "REQUIRED")
                .containsEntry("rationale", "Склад складається зі звуків.")
                .containsEntry("competencyStatement", "читає склади")
                .containsEntry("prerequisiteStatement", "розрізняє звуки і букви");
        assertThat(first.sourcePage()).as("the dependent's page and quote").isEqualTo(3);
        assertThat(first.sourceQuote()).isEqualTo("читає склади");
        assertThat(first.confidence()).isEqualTo(0.9);
        assertThat(out.get(1).payload())
                .containsEntry(DependencyCandidates.COMPETENCY_INDEX, 2)
                .containsEntry("strength", "RECOMMENDED");
    }

    @Test
    void anUnknownStrengthIsRecommended() {
        var out = DependencyCandidates.from(JSON.readTree("""
                {"dependencies":[{"competencyRef":"P2","prerequisiteRef":"P1","strength":"MAYBE","rationale":"","confidence":0.5}]}
                """), outcomes, UUID.randomUUID());
        assertThat(out.getFirst().payload()).containsEntry("strength", "RECOMMENDED");
    }
}
