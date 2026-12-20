package ua.uateacher.common.dto;

/** A material with its text from the textbook. */
public record MaterialWithTextResponse(
        MaterialResponse material,
        String textContent) {}
