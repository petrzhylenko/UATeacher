package ua.uateacher.common.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import ua.uateacher.common.domain.DiagnosticSelector.Competency;
import ua.uateacher.common.domain.DiagnosticSelector.Edge;
import ua.uateacher.common.domain.DiagnosticSelector.Pick;
import ua.uateacher.common.domain.DiagnosticSelector.Reason;
import ua.uateacher.common.domain.DiagnosticSelector.Result;
import ua.uateacher.common.domain.DiagnosticSelector.Verdict;

class DiagnosticSelectorTest {
    // grade 2: P1 ← (required by) G1 ; grade 3: G1, G2 ; grade 4: U1 builds on G1
    static final UUID P1 = id(1), G1 = id(2), G2 = id(3), U1 = id(4), P0 = id(5);
    static final List<Competency> DAG = List.of(
            new Competency(P0, 1, 0),
            new Competency(P1, 2, 1),
            new Competency(G1, 3, 2),
            new Competency(G2, 3, 3),
            new Competency(U1, 4, 4));
    static final List<Edge> EDGES = List.of(new Edge(G1, P1), new Edge(P1, P0), new Edge(U1, G1));

    static UUID id(int n) {
        return UUID.fromString("00000000-0000-0000-0000-00000000000" + n);
    }

    static Optional<Pick> next(List<Result> results) {
        return DiagnosticSelector.next(DAG, EDGES, 3, Set.of(), results, 12);
    }

    static Result pass(UUID id) {
        return new Result(id, true);
    }

    static Result fail(UUID id) {
        return new Result(id, false);
    }

    @Test
    void startsAtTheStudentsGradeInCurriculumOrder() {
        assertThat(next(List.of())).contains(new Pick(G1, 3, Reason.START));
    }

    @Test
    void selfReportedTopicsComeFirst() {
        assertThat(DiagnosticSelector.next(DAG, EDGES, 3, Set.of(G2), List.of(), 12))
                .contains(new Pick(G2, 3, Reason.START));
    }

    @Test
    void oneResultIsConfirmedOnTheSameCompetency() {
        assertThat(next(List.of(pass(G1)))).contains(new Pick(G1, 3, Reason.CONFIRM));
        assertThat(next(List.of(fail(G1)))).contains(new Pick(G1, 3, Reason.CONFIRM));
    }

    @Test
    void twoFailuresProbeTheRequiredPrerequisiteOneStepEasier() {
        assertThat(next(List.of(fail(G1), fail(G1)))).contains(new Pick(P1, 2, Reason.DOWN_ON_FAIL));
        // and further down while it keeps failing
        assertThat(next(List.of(fail(G1), fail(G1), fail(P1), fail(P1))))
                .contains(new Pick(P0, 2, Reason.DOWN_ON_FAIL));
        // a passed prerequisite returns to the grade-level queue
        assertThat(next(List.of(fail(G1), fail(G1), pass(P1), pass(P1)))).contains(new Pick(G2, 3, Reason.START));
    }

    @Test
    void twoPassesMoveOnAndQueueDependentsAfterTheStartSet() {
        assertThat(next(List.of(pass(G1), pass(G1)))).contains(new Pick(G2, 3, Reason.START));
        assertThat(next(List.of(pass(G1), pass(G1), pass(G2), pass(G2)))).contains(new Pick(U1, 3, Reason.UP_ON_PASS));
        assertThat(next(List.of(pass(G1), pass(G1), pass(G2), pass(G2), pass(U1), pass(U1))))
                .isEmpty();
    }

    @Test
    void aDisagreementIsDecidedByAThirdItem() {
        assertThat(next(List.of(pass(G1), fail(G1)))).contains(new Pick(G1, 3, Reason.CONFIRM));
        assertThat(next(List.of(pass(G1), fail(G1), fail(G1)))).contains(new Pick(P1, 2, Reason.DOWN_ON_FAIL));
        assertThat(next(List.of(pass(G1), fail(G1), pass(G1)))).contains(new Pick(G2, 3, Reason.START));
    }

    @Test
    void verdictRules() {
        assertThat(DiagnosticSelector.verdict(List.of())).isEqualTo(Verdict.OPEN);
        assertThat(DiagnosticSelector.verdict(List.of(true))).isEqualTo(Verdict.OPEN);
        assertThat(DiagnosticSelector.verdict(List.of(true, true))).isEqualTo(Verdict.PASSED);
        assertThat(DiagnosticSelector.verdict(List.of(false, false))).isEqualTo(Verdict.FAILED);
        assertThat(DiagnosticSelector.verdict(List.of(false, true))).isEqualTo(Verdict.OPEN);
        assertThat(DiagnosticSelector.verdict(List.of(false, true, true))).isEqualTo(Verdict.PASSED);
        assertThat(DiagnosticSelector.verdict(List.of(true, false, false))).isEqualTo(Verdict.FAILED);
    }

    @Test
    void stopsAtTheBudget() {
        assertThat(DiagnosticSelector.next(DAG, EDGES, 3, Set.of(), List.of(pass(G1), pass(G1)), 2))
                .isEmpty();
    }

    @Test
    void withoutCompetenciesOfTheGradeAllAreStartingPoints() {
        assertThat(DiagnosticSelector.next(DAG, EDGES, 7, Set.of(), List.of(), 12))
                .contains(new Pick(P0, 3, Reason.START));
        assertThat(DiagnosticSelector.next(List.of(), List.of(), 3, Set.of(), List.of(), 12))
                .isEmpty();
    }

    /** Random DAGs and answers: always terminates, never asks more than 3 items per competency or past the budget. */
    @RepeatedTest(200)
    void propertiesHoldOnRandomGraphs() {
        Random rnd = new Random();
        int n = 1 + rnd.nextInt(15);
        List<Competency> comps = new ArrayList<>();
        for (int i = 0; i < n; i++) comps.add(new Competency(UUID.randomUUID(), 2 + rnd.nextInt(3), i));
        List<Edge> edges = new ArrayList<>();
        for (int i = 1; i < n; i++)
            for (int j = 0; j < i; j++)
                if (rnd.nextInt(4) == 0)
                    edges.add(new Edge(comps.get(i).id(), comps.get(j).id()));
        int budget = 1 + rnd.nextInt(30);
        List<Result> results = new ArrayList<>();
        Optional<Pick> pick;
        while ((pick = DiagnosticSelector.next(comps, edges, 3, Set.of(), results, budget)).isPresent()) {
            UUID c = pick.get().competencyId();
            assertThat(results.stream().filter(r -> r.competencyId().equals(c))).hasSizeLessThan(3);
            assertThat(pick.get().difficulty()).isBetween(1, 5);
            // deterministic: asking again gives the same pick
            assertThat(DiagnosticSelector.next(comps, edges, 3, Set.of(), results, budget))
                    .isEqualTo(pick);
            results.add(new Result(c, rnd.nextBoolean()));
        }
        assertThat(results).hasSizeLessThanOrEqualTo(Math.min(budget, 3 * n));
    }
}
