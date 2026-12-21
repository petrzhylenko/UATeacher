package ua.uateacher.api.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import ua.uateacher.api.config.WebProperties;

/**
 * Each connector serves only its own API family (D-30, ARCH-06 §2): the student port only {@code /api/student},
 * the parent port everything else. A path of the other family answers 404, revealing nothing.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 5)
@RequiredArgsConstructor
public class ConnectorFilter extends OncePerRequestFilter {
    private final WebProperties web;

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String path = req.getRequestURI();
        int port = req.getLocalPort();
        boolean studentPath = path.startsWith("/api/student/");
        boolean otherApi = path.startsWith("/api/") && !studentPath || path.startsWith("/actuator");
        boolean wrong = port == web.studentPort() ? otherApi : port == web.parentPort() && studentPath;
        if (wrong) {
            ProblemWriter.write(req, res, 404, "NOT_FOUND", "Not found");
            return;
        }
        chain.doFilter(req, res);
    }
}
