package ua.uateacher.common.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;

/** Approves every clean pending proposal at or above the confidence. */
public record BulkApproveRequest(
        @DecimalMin("0") @DecimalMax("1") Double minConfidence) {}
