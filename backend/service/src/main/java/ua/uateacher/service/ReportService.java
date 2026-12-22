package ua.uateacher.service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import ua.uateacher.contract.model.ReportResponse;
import ua.uateacher.contract.model.ReportSummaryResponse;

/** Reports to parents (S-18.2): facts from Postgres, an optional AI narrative, sent through the parent channel. */
public interface ReportService {
    /** Builds the daily report of every student whose household's local time is the report hour at {@code now}. */
    int runDue(Instant now);

    /** The student's daily report for {@code date} (household time zone), built once; needs a household context. */
    ReportResponse buildDaily(UUID studentId, LocalDate date);

    List<ReportSummaryResponse> list(Integer limit);

    ReportResponse get(UUID reportId);
}
