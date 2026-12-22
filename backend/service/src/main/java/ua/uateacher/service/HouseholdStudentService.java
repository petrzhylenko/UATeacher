package ua.uateacher.service;

import java.util.List;
import ua.uateacher.contract.model.HouseholdStudentResponse;

/** The household's students as the parent console lists them. */
public interface HouseholdStudentService {
    List<HouseholdStudentResponse> list();
}
