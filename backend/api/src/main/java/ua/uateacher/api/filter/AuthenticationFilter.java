package ua.uateacher.api.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import ua.uateacher.common.security.AuthMode;
import ua.uateacher.service.config.properties.AuthProperties;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.api.filter.CorrelationIdFilter;

/**
 * Establishes the actor and household of an {@code /api/**} request. With {@code DEV_STUB} the actor is the
 * configured dev parent; {@code SESSION} (E-02) is not implemented yet, so such requests get 401.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@RequiredArgsConstructor
public class AuthenticationFilter extends OncePerRequestFilter {
    private final AuthProperties props;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        try {
            filter(req, res, chain);
        } catch (ServletException | IOException | RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new ServletException(e);
        }
    }

    private void filter(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws Exception {
        if (props.mode() != AuthMode.DEV_STUB) {
            res.setStatus(401);
            res.setContentType("application/problem+json");
            res.getWriter().write("{\"status\":401,\"code\":\"UNAUTHENTICATED\",\"title\":\"Unauthorized\"}");
            return;
        }
        if (req.getRequestURI().startsWith("/api/student/")) {
            res.setStatus(403);
            res.setContentType("application/problem+json");
            res.getWriter().write("{\"status\":403,\"code\":\"ROLE_NOT_ALLOWED\",\"title\":\"Forbidden\"}");
            return;
        }
        var dev = props.dev();
        UUID corr = (UUID) req.getAttribute(CorrelationIdFilter.ATTRIBUTE);
        var ctx = new RequestContext.Context(Actor.parent(dev.parentId()), dev.householdId(), corr);
        RequestContext.<Void, Exception>callAs(ctx, () -> {
            chain.doFilter(req, res);
            return null;
        });
    }
}
