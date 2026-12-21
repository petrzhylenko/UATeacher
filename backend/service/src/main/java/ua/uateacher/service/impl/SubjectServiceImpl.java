package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.invalid;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.contract.model.SubjectResponse;
import ua.uateacher.persistence.jpa.entity.Subject;
import ua.uateacher.persistence.jpa.repository.SubjectRepository;
import ua.uateacher.service.SubjectService;
import ua.uateacher.service.mapper.CurriculumMapper;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SubjectServiceImpl implements SubjectService {
    private final SubjectRepository subjects;
    private final CurriculumMapper mapper;

    @Override
    public List<SubjectResponse> subjects() {
        return mapper.subjects(subjects.findAllByOrderByNameUk());
    }

    @Override
    public Optional<Subject> find(UUID id) {
        return subjects.findById(id);
    }

    @Override
    public Optional<Subject> findByCode(String code) {
        return subjects.findByCode(code);
    }

    @Override
    public Subject requireByCode(String code, String field) {
        return subjects.findByCode(code.strip()).orElseThrow(() -> invalid(field, "UNKNOWN"));
    }
}
