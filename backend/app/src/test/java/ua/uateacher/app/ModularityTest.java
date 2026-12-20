package ua.uateacher.app;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/** ARCH-01 §2.2: module boundaries and allowed dependencies are verified on every build (T-01.3.x). */
class ModularityTest {
    static final ApplicationModules MODULES = ApplicationModules.of(UaTeacherApplication.class);

    @Test
    void modulesRespectTheirBoundaries() {
        MODULES.verify();
    }
}
