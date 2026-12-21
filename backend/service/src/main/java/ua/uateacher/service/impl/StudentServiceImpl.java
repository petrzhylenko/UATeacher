package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.contract.student.model.StudentMeResponse;
import ua.uateacher.persistence.jpa.entity.Household;
import ua.uateacher.persistence.jpa.entity.Student;
import ua.uateacher.persistence.jpa.repository.HouseholdRepository;
import ua.uateacher.persistence.jpa.repository.StudentRepository;
import ua.uateacher.service.StudentService;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StudentServiceImpl implements StudentService {
    private final StudentRepository students;
    private final HouseholdRepository households;

    @Override
    public StudentMeResponse me() {
        var ctx = RequestContext.require();
        Student s = students.findByIdAndHouseholdId(ctx.actor().uuid(), ctx.householdId())
                .orElseThrow(() -> notFound("Student"));
        Household h = households.findById(ctx.householdId()).orElseThrow(() -> notFound("Household"));
        return new StudentMeResponse(s.getId(), s.getFirstName(), s.getCurrentGrade(), h.getTimezone(), h.getLocale());
    }
}
