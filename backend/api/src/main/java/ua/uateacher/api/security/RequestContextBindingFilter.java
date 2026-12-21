package ua.uateacher.api.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import ua.uateacher.api.filter.CorrelationIdFilter;
import ua.uateacher.common.security.AuthenticatedUser;
import ua.uateacher.common.security.RequestContext;

/**
 * Binds the logged-in user as the {@link RequestContext} (actor, household) for the rest of the request. Runs
 * last in the security chain, so only authorized requests reach it; login endpoints run without a context.
 */
class RequestContextBindingFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof AuthenticatedUser user)) {
            chain.doFilter(req, res);
            return;
        }
        UUID corr = (UUID) req.getAttribute(CorrelationIdFilter.ATTRIBUTE);
        var ctx = new RequestContext.Context(user.actor(), user.householdId(), corr);
        try {
            RequestContext.<Void, Exception>callAs(ctx, () -> {
                chain.doFilter(req, res);
                return null;
            });
        } catch (ServletException | IOException | RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new ServletException(e);
        }
    }
}
