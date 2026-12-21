package ua.uateacher.api.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;
import org.springframework.web.filter.OncePerRequestFilter;
import ua.uateacher.api.config.WebProperties;
import ua.uateacher.common.security.AuthMode;
import ua.uateacher.service.config.properties.AuthProperties;

/**
 * Web security (ARCH-05 §5): server-side sessions in Postgres (Spring Session JDBC), CSRF double-submit cookie
 * ({@code XSRF-TOKEN} → {@code X-XSRF-TOKEN}), roles per API family, problem-details answers for 401/403.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {
    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    SecurityFilterChain apiSecurity(
            HttpSecurity http, SecurityContextRepository contexts, AuthProperties auth, Environment env)
            throws Exception {
        http.securityMatcher("/api/**")
                .securityContext(c -> c.securityContextRepository(contexts))
                .csrf(c -> c.spa())
                .authorizeHttpRequests(
                        a -> a.requestMatchers(HttpMethod.POST, "/api/parent/auth/**", "/api/student/auth/**")
                                .permitAll()
                                .requestMatchers("/api/parent/**")
                                .hasAnyRole("PARENT", "ADMIN")
                                .requestMatchers("/api/student/**")
                                .hasRole("STUDENT")
                                .anyRequest()
                                .denyAll())
                .exceptionHandling(e -> e.authenticationEntryPoint((req, res, ex) ->
                                ProblemWriter.write(req, res, 401, "UNAUTHENTICATED", "Login required"))
                        .accessDeniedHandler((req, res, ex) -> {
                            boolean csrf = ex instanceof CsrfException;
                            ProblemWriter.write(
                                    req,
                                    res,
                                    403,
                                    csrf ? "CSRF_INVALID" : "FORBIDDEN",
                                    csrf ? "Missing or invalid CSRF token" : "Not allowed");
                        }))
                .sessionManagement(s -> s.sessionFixation(f -> f.changeSessionId()))
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
                .addFilterAfter(new RequestContextBindingFilter(), AuthorizationFilter.class);
        if (auth.mode() == AuthMode.DEV_STUB) {
            if (List.of(env.getActiveProfiles()).contains("prod"))
                throw new IllegalStateException("uat.auth.mode=DEV_STUB is not allowed in the prod profile");
            var dev = Objects.requireNonNull(auth.dev(), "uat.auth.dev");
            http.addFilterBefore(
                    new DevStubAuthenticationFilter(
                            DevStubAuthenticationFilter.parent(dev.householdId(), dev.parentId())),
                    AuthorizationFilter.class);
        }
        return http.build();
    }

    /**
     * One session cookie per connector, so the student's and a parent's sessions never mix in one browser:
     * HttpOnly, {@code SameSite=Strict}, path {@code /}.
     */
    @Bean
    CookieSerializer sessionCookies(WebProperties web) {
        DefaultCookieSerializer parent = cookie("UAT_PARENT_SESSION");
        DefaultCookieSerializer student = cookie("UAT_STUDENT_SESSION");
        return new CookieSerializer() {
            @Override
            public void writeCookieValue(CookieValue value) {
                pick(value.getRequest()).writeCookieValue(value);
            }

            @Override
            public List<String> readCookieValues(HttpServletRequest request) {
                return pick(request).readCookieValues(request);
            }

            private DefaultCookieSerializer pick(HttpServletRequest request) {
                return request.getLocalPort() == web.studentPort() ? student : parent;
            }
        };
    }

    private static DefaultCookieSerializer cookie(String name) {
        DefaultCookieSerializer s = new DefaultCookieSerializer();
        s.setCookieName(name);
        s.setCookiePath("/");
        s.setUseHttpOnlyCookie(true);
        s.setSameSite("Strict");
        return s;
    }

    /** Loads the deferred CSRF token on every request, so the {@code XSRF-TOKEN} cookie is always set. */
    static final class CsrfCookieFilter extends OncePerRequestFilter {
        @Override
        protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
                throws ServletException, IOException {
            if (req.getAttribute(CsrfToken.class.getName()) instanceof CsrfToken token) token.getToken();
            chain.doFilter(req, res);
        }
    }
}
