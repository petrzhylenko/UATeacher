package ua.uateacher.persistence.jpa.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.StudentProfile;

public interface StudentProfileRepository extends JpaRepository<StudentProfile, UUID>, WithInsert<StudentProfile> {}
