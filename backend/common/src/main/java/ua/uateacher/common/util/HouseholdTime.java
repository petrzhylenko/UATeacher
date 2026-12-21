package ua.uateacher.common.util;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import lombok.experimental.UtilityClass;

/** Conversions in the household timezone, DST-aware (X2). Default zone Europe/Kyiv. */
@UtilityClass
public class HouseholdTime {
    public static final ZoneId DEFAULT_ZONE = ZoneId.of("Europe/Kyiv");

    public static LocalDate today(Instant now, ZoneId zone) {
        return now.atZone(zone).toLocalDate();
    }

    /** Resolves a local date-time; in the spring-forward gap it moves forward, in the overlap it takes the earlier offset. */
    public static Instant toInstant(LocalDateTime local, ZoneId zone) {
        return ZonedDateTime.ofLocal(local, zone, null).toInstant();
    }

    /** "2026/2027" style school year: a new year starts on 1 August. */
    public static String academicYear(LocalDate date) {
        int start = date.getMonthValue() >= 8 ? date.getYear() : date.getYear() - 1;
        return start + "/" + (start + 1);
    }
}
