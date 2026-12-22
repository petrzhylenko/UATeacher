package ua.uateacher.api.controller;

import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.contract.student.api.StudentPlanningApi;
import ua.uateacher.contract.student.model.ScheduleItemResponse;
import ua.uateacher.service.PlannerService;

/** The student's own schedule (E-15). */
@RestController
@RequiredArgsConstructor
public class StudentPlanningController implements StudentPlanningApi {
    private final PlannerService planner;

    @Override
    public List<ScheduleItemResponse> getMySchedule(LocalDate from, LocalDate to) {
        return planner.studentSchedule(from, to);
    }
}
