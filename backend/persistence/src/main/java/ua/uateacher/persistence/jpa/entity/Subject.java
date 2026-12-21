package ua.uateacher.persistence.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(schema = "curriculum", name = "subject")
@Getter
@Setter
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class Subject {
    @Id
    private UUID id;

    private String code;
    private String nameUk;

    @Column(name = "successor_subject_id")
    private UUID successorSubjectId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "successor_subject_id", insertable = false, updatable = false)
    private Subject successor;
}
