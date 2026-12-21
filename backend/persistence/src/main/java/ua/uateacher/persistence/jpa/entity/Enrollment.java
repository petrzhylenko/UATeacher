package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import ua.uateacher.common.domain.EnrollmentStatus;

@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
/** A student in a subject for a school year (ARCH-02 §6); no curriculum subject while pending (D-72). */
@Entity
@Table(schema = "curriculum", name = "enrollment")
public class Enrollment {
    @Id
    private UUID id;

    @Column(name = "household_id")
    private UUID householdId;

    @Column(name = "student_id")
    private UUID studentId;

    @Column(name = "curriculum_subject_id")
    private UUID curriculumSubjectId;

    @Column(name = "subject_id")
    private UUID subjectId;

    private Integer grade;
    private String academicYear;

    @Enumerated(EnumType.STRING)
    private EnrollmentStatus status;

    @Column(name = "textbook_document_id")
    private UUID textbookDocumentId;

    @Column(name = "selected_by_parent_id")
    private UUID selectedByParentId;

    private LocalDate startedOn;
    private LocalDate endedOn;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    @Version
    private Integer version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", insertable = false, updatable = false)
    private Student student;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "subject_id", insertable = false, updatable = false)
    private Subject subject;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "curriculum_subject_id", insertable = false, updatable = false)
    private CurriculumSubject curriculumSubject;
}
