package ua.uateacher.persistence.jpa.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.common.domain.OnboardingRunStatus;
import ua.uateacher.persistence.jpa.entity.OnboardingRun;

public interface OnboardingRunRepository extends JpaRepository<OnboardingRun, UUID>, WithInsert<OnboardingRun> {
    Optional<OnboardingRun> findByHouseholdIdAndStatus(UUID householdId, OnboardingRunStatus status);
}
