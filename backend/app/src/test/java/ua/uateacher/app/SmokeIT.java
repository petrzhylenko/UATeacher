package ua.uateacher.app;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import ua.uateacher.support.IntegrationTest;

@IntegrationTest
class SmokeIT {
    @Autowired
    MockMvcTester mvc;

    @Test
    void startsAndServesTheDevParent() {
        assertThat(mvc.get().uri("/api/parent/me"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.displayName")
                .isEqualTo("Батьки (тест)");
        assertThat(mvc.get().uri("/api/parent/subjects"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.length()")
                .isEqualTo(6);
        assertThat(mvc.get().uri("/api/parent/nope")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.get().uri("/actuator/health")).hasStatusOk();
    }
}
