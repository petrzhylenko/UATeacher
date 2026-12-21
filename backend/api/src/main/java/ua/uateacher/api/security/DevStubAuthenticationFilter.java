package ua.uateacher.api.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import ua.uateacher.common.domain.ActorType;
import ua.uateacher.common.security.AuthenticatedUser;

/**
 * {@code uat.auth.mode=DEV_STUB} (dev profile only, refused in prod): a parent request without a session acts as
 * the configured dev parent. Nothing is stored in a session.
 */
@RequiredArgsConstructor
class DevStubAuthenticationFilter extends OncePerRequestFilter {
    private final AuthenticatedUser devParent;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/parent/")
                || request.getRequestURI().startsWith("/api/parent/auth/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        var current = SecurityContextHolder.getContext().getAuthentication();
        if (current == null || !current.isAuthenticated() || !(current.getPrincipal() instanceof AuthenticatedUser)) {
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(SessionLogin.token(devParent));
            SecurityContextHolder.setContext(context);
        }
        chain.doFilter(req, res);
    }

    static AuthenticatedUser parent(java.util.UUID householdId, java.util.UUID parentId) {
        return new AuthenticatedUser(parentId, parentId, ActorType.PARENT, householdId);
    }
}
