package ua.uateacher.service.mapper;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.mapstruct.Mapper;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.contract.model.CoverageResponse;
import ua.uateacher.contract.model.PlanRunResponse;
import ua.uateacher.contract.model.ScheduleItemResponse;
import ua.uateacher.persistence.jpa.entity.PlanRun;
import ua.uateacher.persistence.jpa.entity.ScheduleItem;

/** Planner runs and schedule items; the run's counts and coverage live in its summary JSON. */
@Mapper
public interface PlanningMapper {
    JsonMapper JSON = JsonMapper.shared();

    default PlanRunResponse run(PlanRun r) {
        JsonNode s = r.getSummary();
        List<CoverageResponse> coverage = s.has("coverage")
                ? Arrays.asList(JSON.treeToValue(s.get("coverage"), CoverageResponse[].class))
                : List.of();
        return new PlanRunResponse(
                r.getId(),
                r.getStudentId(),
                r.getTrigger(),
                r.getStatus(),
                r.getHorizonFrom(),
                r.getHorizonTo(),
                r.getStartedAt(),
                r.getFinishedAt(),
                s.path("itemsCreated").asInt(0),
                s.path("unscheduledTaskIds").size(),
                s.path("missedItems").asInt(0),
                s.path("supply").size(),
                coverage,
                null);
    }

    /**
     * The earlier run that stands when the inputs had not changed (P3): this call created and missed nothing, and
     * {@code supplied} is what it requested (UATCHR-0049).
     */
    default PlanRunResponse unchanged(PlanRun r, int supplied) {
        PlanRunResponse run = run(r);
        return new PlanRunResponse(
                run.planRunId(),
                run.studentId(),
                run.trigger(),
                run.status(),
                run.horizonFrom(),
                run.horizonTo(),
                run.startedAt(),
                run.finishedAt(),
                0,
                run.unscheduledTasks(),
                0,
                supplied,
                run.coverage(),
                true);
    }

    default ScheduleItemResponse parentItem(ScheduleItem i) {
        return new ScheduleItemResponse(
                i.getId(),
                i.getItemType(),
                i.getStatus(),
                i.getStartsAt(),
                i.getEndsAt(),
                i.getTaskId(),
                Objects.isNull(i.getTask()) ? null : i.getTask().getTitleUk(),
                i.getSubjectId(),
                Objects.isNull(i.getSubject()) ? null : i.getSubject().getNameUk(),
                i.getRescheduledFromId(),
                i.isLockedByParent());
    }

    default ua.uateacher.contract.student.model.ScheduleItemResponse studentItem(ScheduleItem i) {
        return new ua.uateacher.contract.student.model.ScheduleItemResponse(
                i.getId(),
                i.getItemType(),
                i.getStatus(),
                i.getStartsAt(),
                i.getEndsAt(),
                i.getTaskId(),
                Objects.isNull(i.getTask()) ? null : i.getTask().getTitleUk(),
                i.getSubjectId(),
                Objects.isNull(i.getSubject()) ? null : i.getSubject().getNameUk(),
                i.getRescheduledFromId(),
                i.isLockedByParent());
    }
}
