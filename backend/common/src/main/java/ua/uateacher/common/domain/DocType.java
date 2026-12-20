package ua.uateacher.common.domain;

public enum DocType {
    PROGRAM,
    TEXTBOOK,
    WORKBOOK,
    READER,
    OTHER;

    /** Which extraction a document of this type gets; null = none (stored for viewing only). */
    public ExtractionKind extraction() {
        return switch (this) {
            case PROGRAM -> ExtractionKind.PROGRAM;
            case TEXTBOOK, WORKBOOK, READER -> ExtractionKind.TEXTBOOK;
            case OTHER -> null;
        };
    }
}
