package ua.uateacher.common.dto;

import java.util.UUID;

/** A school subject of the catalog. */
public record SubjectResponse(
        UUID id,
        String code,
        String nameUk) {}
