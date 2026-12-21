package ua.uateacher.api.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.experimental.UtilityClass;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.api.filter.CorrelationIdFilter;

/** Problem details written by filters, before any controller (same shape as {@code ProblemHandler}). */
@UtilityClass
class ProblemWriter {
    void write(HttpServletRequest req, HttpServletResponse res, int status, String code, String detail)
            throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put(
                "type", "urn:uateacher:problem:" + code.toLowerCase(Locale.ROOT).replace('_', '-'));
        body.put("title", HttpStatus.valueOf(status).getReasonPhrase());
        body.put("status", status);
        body.put("detail", detail);
        body.put("instance", req.getRequestURI());
        body.put("code", code);
        if (req.getAttribute(CorrelationIdFilter.ATTRIBUTE) instanceof UUID corr)
            body.put("correlationId", corr.toString());
        res.setStatus(status);
        res.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        res.setCharacterEncoding(StandardCharsets.UTF_8.name());
        res.getWriter().write(JsonMapper.shared().writeValueAsString(body));
        Objects.requireNonNull(res.getWriter()).flush();
    }
}
