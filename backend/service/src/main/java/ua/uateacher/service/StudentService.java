package ua.uateacher.service;

import ua.uateacher.contract.student.model.StudentMeResponse;

/** The signed-in student's own data (student connector). */
public interface StudentService {
    StudentMeResponse me();
}
