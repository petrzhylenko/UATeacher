package ua.uateacher;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.service.security.Base32;
import ua.uateacher.service.security.PasswordHashing;
import ua.uateacher.service.security.Totp;
import ua.uateacher.support.IntegrationTest;
import ua.uateacher.support.TestLogin;

/**
 * S-02.2 (ARCH-05 §5.1, ARCH-06 §4): real login through sessions, CSRF and the connector rules. Each request here
 * is anonymous at first and carries only the cookies a browser would have.
 */
@IntegrationTest
class AuthIT {
    static final JsonMapper JSON = JsonMapper.shared();
    static final String PARENT_EMAIL = "parent@test.local";
    static final String PARENT_PASSWORD = "test-parent-password";
    static final int STUDENT_PORT = 8080;
    static final int PARENT_PORT = 80;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    PasswordHashing hashing;

    @BeforeEach
    @AfterEach
    void resetDevParent() {
        jdbc.sql("""
                        update iam.user_account set totp_secret_enc = null, totp_last_step = null,
                          failed_login_count = 0, lockout_level = 0, locked_until = null where id = :id""").param("id", TestLogin.PARENT).update();
    }

    @Test
    void parentSetsUpTotpAtFirstLoginThenLogsInWithIt() throws Exception {
        Browser b = new Browser(PARENT_PORT);
        assertThat(b.get("/api/parent/me").getStatus()).isEqualTo(401);
        assertThat(b.cookies).containsKey("XSRF-TOKEN");

        // unsafe requests need the CSRF token
        var noToken = mvc.perform(MockMvcRequestBuilders.post("/api/parent/auth/login")
                        .header(TestLogin.ANONYMOUS, "1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(login(PARENT_EMAIL, PARENT_PASSWORD)))
                .andReturn()
                .getResponse();
        assertThat(code(noToken)).isEqualTo("CSRF_INVALID");

        assertThat(code(b.post("/api/parent/auth/login", login(PARENT_EMAIL, "wrong-password"))))
                .isEqualTo("INVALID_CREDENTIALS");
        assertThat(code(b.post("/api/parent/auth/login", login("nobody@test.local", PARENT_PASSWORD))))
                .isEqualTo("INVALID_CREDENTIALS");

        JsonNode challenge = body(b.post("/api/parent/auth/login", login(" Parent@Test.local ", PARENT_PASSWORD)));
        assertThat(challenge.path("totpSetupRequired").asBoolean()).isTrue();
        assertThat(challenge.path("totpRequired").asBoolean()).isFalse();
        String id = challenge.path("challengeId").asString();
        String preLoginSession = b.cookies.get("UAT_PARENT_SESSION");

        JsonNode setup = body(b.post("/api/parent/auth/totp-setup", "{\"challengeId\":\"" + id + "\"}"));
        assertThat(setup.path("otpauthUri").asString())
                .startsWith("otpauth://totp/UATeacher:")
                .doesNotContain("test.local");
        byte[] secret = Base32.decode(setup.path("secret").asString());
        long step = Totp.step(Instant.now());

        assertThat(code(b.post("/api/parent/auth/totp-setup/confirm", totp(id, "000000"))))
                .isIn("INVALID_TOTP");
        var confirmed = b.post("/api/parent/auth/totp-setup/confirm", totp(id, Totp.code(secret, step)));
        assertThat(confirmed.getStatus()).as(confirmed.getContentAsString()).isEqualTo(200);
        assertThat(body(confirmed).path("parentId").asString()).isEqualTo(TestLogin.PARENT.toString());
        assertThat(b.cookies.get("UAT_PARENT_SESSION"))
                .as("new session id after login")
                .isNotEqualTo(preLoginSession);
        assertThat(setCookie(confirmed, "UAT_PARENT_SESSION"))
                .contains("HttpOnly")
                .contains("SameSite=Strict");
        assertThat(jdbc.sql("select totp_secret_enc is not null from iam.user_account where id = :id")
                        .param("id", TestLogin.PARENT)
                        .query(Boolean.class)
                        .single())
                .isTrue();

        assertThat(body(b.get("/api/parent/me")).path("roles").get(0).asString())
                .isEqualTo("PARENT");
        assertThat(b.get("/api/parent/documents").getStatus()).isEqualTo(200);

        // the parent session does not exist on the student connector, and parent paths are not there at all
        Browser sameBrowserStudentPort = b.onPort(STUDENT_PORT);
        assertThat(sameBrowserStudentPort.get("/api/student/me").getStatus()).isEqualTo(401);
        assertThat(sameBrowserStudentPort.get("/api/parent/me").getStatus()).isEqualTo(404);

        assertThat(b.post("/api/parent/auth/logout", null).getStatus()).isEqualTo(204);
        assertThat(b.get("/api/parent/me").getStatus()).isEqualTo(401);

        // second login: TOTP now; a code already used is refused
        challenge = body(b.post("/api/parent/auth/login", login(PARENT_EMAIL, PARENT_PASSWORD)));
        assertThat(challenge.path("totpRequired").asBoolean()).isTrue();
        id = challenge.path("challengeId").asString();
        assertThat(code(b.post("/api/parent/auth/totp", totp(id, Totp.code(secret, step)))))
                .isEqualTo("INVALID_TOTP");
        assertThat(b.post("/api/parent/auth/totp", totp(id, Totp.code(secret, step + 1)))
                        .getStatus())
                .isEqualTo(200);
        assertThat(b.get("/api/parent/me").getStatus()).isEqualTo(200);
        assertThat(audit("LOGIN_SUCCEEDED")).isGreaterThanOrEqualTo(2);
        assertThat(audit("TOTP_ENROLLED")).isGreaterThanOrEqualTo(1);
    }

    @Test
    void fiveFailuresLockTheAccount() throws Exception {
        Browser b = new Browser(PARENT_PORT);
        b.get("/api/parent/me");
        for (int i = 1; i <= 4; i++)
            assertThat(code(b.post("/api/parent/auth/login", login(PARENT_EMAIL, "wrong-" + i))))
                    .isEqualTo("INVALID_CREDENTIALS");
        var fifth = b.post("/api/parent/auth/login", login(PARENT_EMAIL, "wrong-5"));
        assertThat(fifth.getStatus()).isEqualTo(429);
        assertThat(code(fifth)).isEqualTo("LOGIN_LOCKED");
        assertThat(code(b.post("/api/parent/auth/login", login(PARENT_EMAIL, PARENT_PASSWORD))))
                .as("even the right password while locked")
                .isEqualTo("LOGIN_LOCKED");
        assertThat(audit("LOGIN_LOCKED")).isGreaterThanOrEqualTo(1);
    }

    @Test
    void studentLogsInOnTheStudentConnectorOnly() throws Exception {
        String username = "uchen" + UUID.randomUUID().toString().substring(0, 6);
        UUID household = UUID.randomUUID();
        UUID account = UUID.randomUUID();
        UUID student = UUID.randomUUID();
        jdbc.sql("insert into iam.household (id, name) values (:id, 'Інша родина')")
                .param("id", household)
                .update();
        jdbc.sql("""
                        insert into iam.user_account (id, household_id, username, password_hash, role, status)
                        values (:id, :h, :u, :p, 'STUDENT', 'ACTIVE')""")
                .param("id", account)
                .param("h", household)
                .param("u", username)
                .param("p", hashing.hash("1234-sonechko"))
                .update();
        jdbc.sql("""
                        insert into profile.student (id, household_id, user_account_id, first_name, current_grade)
                        values (:id, :h, :a, 'Тарас', 4)""")
                .param("id", student)
                .param("h", household)
                .param("a", account)
                .update();

        Browser parentPort = new Browser(PARENT_PORT);
        parentPort.get("/api/parent/me");
        assertThat(parentPort
                        .post("/api/student/auth/login", studentLogin(username))
                        .getStatus())
                .as("student login does not exist on the parent connector")
                .isEqualTo(404);

        Browser b = new Browser(STUDENT_PORT);
        assertThat(b.get("/api/student/me").getStatus()).isEqualTo(401);
        assertThat(code(b.post("/api/student/auth/login", "{\"username\":\"" + username + "\",\"password\":\"x\"}")))
                .isEqualTo("INVALID_CREDENTIALS");
        var ok = b.post("/api/student/auth/login", studentLogin(username));
        assertThat(ok.getStatus()).as(ok.getContentAsString()).isEqualTo(200);
        assertThat(body(ok).path("firstName").asString()).isEqualTo("Тарас");
        assertThat(b.cookies).containsKey("UAT_STUDENT_SESSION");
        JsonNode me = body(b.get("/api/student/me"));
        assertThat(me.path("studentId").asString()).isEqualTo(student.toString());
        assertThat(me.path("grade").asInt()).isEqualTo(4);
        // a parent login with the student's account is refused
        assertThat(code(parentPort.post("/api/parent/auth/login", login(username, "1234-sonechko"))))
                .isEqualTo("INVALID_CREDENTIALS");
        assertThat(b.post("/api/student/auth/logout", null).getStatus()).isEqualTo(204);
        assertThat(b.get("/api/student/me").getStatus()).isEqualTo(401);
    }

    // ------------------------------------------------------------------ helpers

    /** Keeps cookies between requests like a browser, sends the CSRF header, and arrives on one connector. */
    final class Browser {
        final Map<String, String> cookies;
        final int port;

        Browser(int port) {
            this(port, new LinkedHashMap<>());
        }

        private Browser(int port, Map<String, String> cookies) {
            this.port = port;
            this.cookies = cookies;
        }

        Browser onPort(int other) {
            return new Browser(other, cookies);
        }

        MockHttpServletResponse get(String uri) throws Exception {
            return send(MockMvcRequestBuilders.get(uri));
        }

        MockHttpServletResponse post(String uri, String json) throws Exception {
            var request = MockMvcRequestBuilders.post(uri);
            if (json != null) request.contentType(MediaType.APPLICATION_JSON).content(json);
            return send(request);
        }

        private MockHttpServletResponse send(MockHttpServletRequestBuilder request) throws Exception {
            request.header(TestLogin.ANONYMOUS, "1").with(r -> {
                r.setLocalPort(port);
                return r;
            });
            if (!cookies.isEmpty())
                request.cookie(cookies.entrySet().stream()
                        .map(e -> new jakarta.servlet.http.Cookie(e.getKey(), e.getValue()))
                        .toArray(jakarta.servlet.http.Cookie[]::new));
            if (cookies.containsKey("XSRF-TOKEN")) request.header("X-XSRF-TOKEN", cookies.get("XSRF-TOKEN"));
            MockHttpServletResponse response = mvc.perform(request).andReturn().getResponse();
            for (String header : response.getHeaders("Set-Cookie")) {
                String pair = header.split(";", 2)[0];
                String name = pair.substring(0, pair.indexOf('='));
                String value = pair.substring(pair.indexOf('=') + 1);
                if (value.isEmpty() || header.contains("Max-Age=0")) cookies.remove(name);
                else cookies.put(name, value);
            }
            return response;
        }
    }

    private static String setCookie(MockHttpServletResponse response, String name) {
        return response.getHeaders("Set-Cookie").stream()
                .filter(h -> h.startsWith(name + "="))
                .findFirst()
                .orElse("");
    }

    private long audit(String action) {
        return jdbc.sql("select count(*) from platform.audit_log where action = :a")
                .param("a", action)
                .query(Long.class)
                .single();
    }

    private static String login(String email, String password) {
        return JSON.writeValueAsString(Map.of("email", email, "password", password));
    }

    private static String studentLogin(String username) {
        return JSON.writeValueAsString(Map.of("username", username, "password", "1234-sonechko"));
    }

    private static String totp(String challengeId, String code) {
        return JSON.writeValueAsString(Map.of("challengeId", challengeId, "code", code));
    }

    private static JsonNode body(MockHttpServletResponse response) throws Exception {
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(200);
        return JSON.readTree(response.getContentAsString());
    }

    private static String code(MockHttpServletResponse response) throws Exception {
        return JSON.readTree(response.getContentAsString()).path("code").asString();
    }
}
