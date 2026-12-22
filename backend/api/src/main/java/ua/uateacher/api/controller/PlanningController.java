package ua.uateacher.api.controller;

import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.contract.api.PlanningApi;
import ua.uateacher.contract.model.PlanRunResponse;
import ua.uateacher.contract.model.ScheduleResponse;
import ua.uateacher.service.PlannerService;

/** The parent's planner: manual replan, runs and the schedule (E-15). */
@RestController
@RequiredArgsConstructor
public class PlanningController implements PlanningApi {
    private final PlannerService planner;

    @Override
    public PlanRunResponse runPlanner(UUID id) {
        return planner.runForParent(id);
    }

    @Override
    public PlanRunResponse getPlanRun(UUID id) {
        return planner.get(id);
    }

    @Override
    public ScheduleResponse getSchedule(UUID id, LocalDate from, LocalDate to) {
        return planner.schedule(id, from, to);
    }
}
