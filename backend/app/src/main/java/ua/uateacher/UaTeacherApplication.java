package ua.uateacher;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * The backend application (base package {@code ua.uateacher}). Every other Gradle module has its own base
 * package {@code ua.uateacher.<module>} below it, so component scanning picks all of them up.
 */
@SpringBootApplication
public class UaTeacherApplication {
    public static void main(String[] args) {
        SpringApplication.run(UaTeacherApplication.class, args);
    }
}
