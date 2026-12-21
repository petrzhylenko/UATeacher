package ua.uateacher.persistence.config;

import java.util.List;
import java.util.Objects;
import javax.sql.DataSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * One Flyway run per module schema, each with its own history table and migration folder
 * {@code db/<module>/} (E1, T-01.2.2). Modules run in dependency order (ARCH-01 §2.2), so a module's
 * migrations may reference upstream schemas only (E2).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SchemaMigrationConfig.Props.class)
@RequiredArgsConstructor
@Slf4j
public class SchemaMigrationConfig implements InitializingBean {

    /** Dependency order. A module without a folder yet is skipped. */
    public static final List<String> ORDER = List.of(
            "platform",
            "iam",
            "profile",
            "curriculum",
            "content",
            "knowledge",
            "assessment",
            "work",
            "tutoring",
            "planning",
            "device",
            "comms",
            "ai");

    @ConfigurationProperties("uat.db.migrations")
    public record Props(Boolean enabled, Boolean cleanBeforeMigrate) {
        public boolean on() {
            return Objects.isNull(enabled) || enabled;
        }
    }

    private final DataSource dataSource;
    private final Props props;

    @Override
    public void afterPropertiesSet() {
        if (!props.on()) return;
        for (String module : ORDER) {
            Flyway flyway = Flyway.configure()
                    .dataSource(dataSource)
                    .schemas(module)
                    .createSchemas(true)
                    .table("flyway_history")
                    .locations("classpath:db/" + module)
                    .failOnMissingLocations(false)
                    .cleanDisabled(!Boolean.TRUE.equals(props.cleanBeforeMigrate()))
                    .load();
            if (Boolean.TRUE.equals(props.cleanBeforeMigrate())) flyway.clean();
            var result = flyway.migrate();
            if (result.migrationsExecuted > 0)
                log.info("Schema {}: {} migration(s) applied", module, result.migrationsExecuted);
        }
    }
}
