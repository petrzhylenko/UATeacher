package ua.uateacher.persistence.jpa.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The facts of a student's daily report (S-18.2), read across work, assessment, knowledge and planning. Native SQL:
 * interval arithmetic, a lateral "previous level" lookup and the planner's coverage JSON (jsonb) are Postgres features.
 */
@Repository
@RequiredArgsConstructor
public class ReportFactsRepository {
    /** Time on attempts submitted in the period, each capped (a forgotten open tab is not two hours of learning). */
    public record Attempts(int count, int minutes) {}

    public record Grade(String subjectName, String taskTitle, int grade12, String outcome) {}

    public record CompetencyRef(String code, String statement) {}

    public record Coverage(String subjectName, int coveragePercent, int yearPercent) {}

    private final JdbcClient jdbc;

    public Attempts attempts(UUID studentId, Instant from, Instant to, int capMinutes) {
        return jdbc.sql("""
                        select count(*) as n,
                               coalesce(sum(least(extract(epoch from a.submitted_at - a.started_at), :cap * 60)), 0) as seconds
                        from work.task_attempt a
                        join work.learning_task t on t.id = a.task_id
                        where t.student_id = :s and a.submitted_at >= :from and a.submitted_at < :to""")
                .param("s", studentId)
                .param("from", ts(from))
                .param("to", ts(to))
                .param("cap", capMinutes)
                .query((rs, i) -> new Attempts(rs.getInt("n"), (int) Math.round(rs.getDouble("seconds") / 60)))
                .single();
    }

    public int tasksDone(UUID studentId, Instant from, Instant to) {
        return jdbc.sql("""
                        select count(distinct h.task_id)
                        from work.task_status_history h
                        join work.learning_task t on t.id = h.task_id
                        where t.student_id = :s and h.to_status = 'DONE' and h.occurred_at >= :from and h.occurred_at < :to""")
                .param("s", studentId)
                .param("from", ts(from))
                .param("to", ts(to))
                .query(Integer.class)
                .single();
    }

    /** Completed task evaluations of the period, in order. */
    public List<Grade> grades(UUID studentId, Instant from, Instant to) {
        return jdbc.sql("""
                        select s.name_uk, t.title_uk, e.grade12, e.outcome
                        from assessment.evaluation e
                        join work.task_attempt a on a.id = e.task_attempt_id
                        join work.learning_task t on t.id = a.task_id
                        join curriculum.enrollment en on en.id = t.enrollment_id
                        join curriculum.subject s on s.id = en.subject_id
                        where e.student_id = :s and e.status = 'COMPLETED' and e.subject_kind = 'TASK_ATTEMPT'
                          and e.completed_at >= :from and e.completed_at < :to
                        order by e.completed_at""")
                .param("s", studentId)
                .param("from", ts(from))
                .param("to", ts(to))
                .query((rs, i) -> new Grade(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getString(4)))
                .list();
    }

    /** Competencies that became GAP in the period (not those already GAP before). */
    public List<CompetencyRef> newGaps(UUID studentId, Instant from, Instant to) {
        return jdbc.sql("""
                        select distinct c.code, c.statement
                        from knowledge.student_competency_history h
                        join curriculum.competency c on c.id = h.competency_id
                        left join lateral (
                            select p.level from knowledge.student_competency_history p
                            where p.student_id = h.student_id and p.competency_id = h.competency_id
                              and p.recorded_at < h.recorded_at
                            order by p.recorded_at desc limit 1) prev on true
                        where h.student_id = :s and h.level = 'GAP' and h.cause <> 'REBUILD'
                          and h.recorded_at >= :from and h.recorded_at < :to
                          and prev.level is distinct from 'GAP'
                        order by c.code""")
                .param("s", studentId)
                .param("from", ts(from))
                .param("to", ts(to))
                .query((rs, i) -> new CompetencyRef(rs.getString(1), rs.getString(2)))
                .list();
    }

    public int overdueTasks(UUID studentId, Instant at) {
        return jdbc.sql("""
                        select count(*) from work.learning_task
                        where student_id = :s and deadline < :at and status not in ('DONE', 'CANCELLED')""")
                .param("s", studentId)
                .param("at", ts(at))
                .query(Integer.class)
                .single();
    }

    /** Subjects behind the year in the student's latest completed plan run (ARCH-01 §9 P5). */
    public List<Coverage> coverageBehind(UUID studentId) {
        return jdbc.sql("""
                        select x->>'subjectName',
                               round((x->>'coverageProgress')::numeric * 100)::int,
                               round((x->>'yearProgress')::numeric * 100)::int
                        from (select summary from planning.plan_run
                              where student_id = :s and status = 'COMPLETED'
                              order by started_at desc limit 1) r,
                             jsonb_array_elements(coalesce(r.summary->'coverage', '[]'::jsonb)) x
                        where (x->>'deviation')::boolean""")
                .param("s", studentId)
                .query((rs, i) -> new Coverage(rs.getString(1), rs.getInt(2), rs.getInt(3)))
                .list();
    }

    /** Gating overrides granted in the period: every grant is listed to all parents (ARCH-05 TP3). */
    public List<CompetencyRef> overridesGranted(UUID studentId, Instant from, Instant to) {
        return jdbc.sql("""
                        select c.code, c.statement
                        from knowledge.gating_override g
                        join curriculum.competency c on c.id = g.competency_id
                        where g.student_id = :s and g.valid_from >= :from and g.valid_from < :to
                        order by g.valid_from""")
                .param("s", studentId)
                .param("from", ts(from))
                .param("to", ts(to))
                .query((rs, i) -> new CompetencyRef(rs.getString(1), rs.getString(2)))
                .list();
    }

    private static java.sql.Timestamp ts(Instant i) {
        return java.sql.Timestamp.from(i);
    }
}
