package ua.uateacher.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

import java.util.List;
import java.util.UUID;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import ua.uateacher.common.domain.ActorType;
import ua.uateacher.common.security.AuthenticatedUser;

/**
 * Integration tests act as the dev parent (with a valid CSRF token) unless a request carries {@value #ANONYMOUS}:
 * then it goes through the real login, session and CSRF handling (see {@code AuthIT}). A request with
 * {@value #STUDENT}{@code : <studentId>} acts as that student of the dev household, on the student connector.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestLogin {
    public static final String ANONYMOUS = "X-Test-Anonymous";
    public static final String STUDENT = "X-Test-Student";
    public static final int STUDENT_PORT = 8080;
    public static final UUID HOUSEHOLD = UUID.fromString("0193f000-0000-7000-8000-000000000001");
    public static final UUID PARENT = UUID.fromString("0193f000-0000-7000-8000-000000000002");

    @Bean
    MockMvcBuilderCustomizer devParentByDefault() {
        AuthenticatedUser parent = new AuthenticatedUser(PARENT, PARENT, ActorType.PARENT, HOUSEHOLD);
        var token = UsernamePasswordAuthenticationToken.authenticated(
                parent, null, List.of(new SimpleGrantedAuthority("ROLE_PARENT")));
        RequestPostProcessor auth = authentication(token);
        // a real double-submit token (cookie + header); spring-security-test's csrf() would replace the app's
        // cookie token repository for all later requests
        RequestPostProcessor xsrf = request -> {
            String xsrfToken = UUID.randomUUID().toString();
            var cookies = new java.util.ArrayList<>(java.util.Arrays.asList(
                    java.util.Objects.requireNonNullElse(request.getCookies(), new jakarta.servlet.http.Cookie[0])));
            cookies.add(new jakarta.servlet.http.Cookie("XSRF-TOKEN", xsrfToken));
            request.setCookies(cookies.toArray(jakarta.servlet.http.Cookie[]::new));
            request.addHeader("X-XSRF-TOKEN", xsrfToken);
            return request;
        };
        RequestPostProcessor unlessAnonymous = request -> {
            if (request.getHeader(ANONYMOUS) != null) return request;
            String student = request.getHeader(STUDENT);
            if (student == null) return xsrf.postProcessRequest(auth.postProcessRequest(request));
            UUID id = UUID.fromString(student);
            var user = new AuthenticatedUser(id, id, ActorType.STUDENT, HOUSEHOLD);
            request.setLocalPort(STUDENT_PORT);
            request.setServerPort(STUDENT_PORT);
            return xsrf.postProcessRequest(authentication(UsernamePasswordAuthenticationToken.authenticated(
                            user, null, List.of(new SimpleGrantedAuthority("ROLE_STUDENT"))))
                    .postProcessRequest(request));
        };
        return builder -> builder.defaultRequest(MockMvcRequestBuilders.get("/").with(unlessAnonymous));
    }
}
