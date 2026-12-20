package ua.uateacher.app.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.mongodb.MongoDBContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;

/** The four stores as Testcontainers, same images as deploy/stores/compose.yaml (ARCH-08 §5). */
@TestConfiguration(proxyBeanMethods = false)
public class TestStores {
    static final String POSTGRES = "postgres:19.0-trixie";
    static final String MONGO = "mongo:8.3.18-noble";
    static final String RABBIT = "rabbitmq:4.4.2-management-alpine";
    static final String SEAWEED = "chrislusf/seaweedfs:4.58";
    static final String S3_CONFIG = """
            {"identities":[{"name":"uat","credentials":[{"accessKey":"testkey","secretKey":"testsecret"}],
              "actions":["Admin","Read","Write","List","Tagging"]}]}
            """;

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(POSTGRES).withDatabaseName("uateacher");
    }

    @Bean
    @ServiceConnection
    MongoDBContainer mongoContainer() {
        return new MongoDBContainer(MONGO);
    }

    @Bean
    @ServiceConnection
    RabbitMQContainer rabbitContainer() {
        return new RabbitMQContainer(RABBIT);
    }

    @Bean
    GenericContainer<?> objectStoreContainer() {
        return new GenericContainer<>(SEAWEED)
                .withCopyToContainer(Transferable.of(S3_CONFIG), "/etc/seaweedfs/s3.json")
                .withCommand(
                        "server",
                        "-dir=/data",
                        "-ip.bind=0.0.0.0",
                        "-s3",
                        "-s3.port=8333",
                        "-s3.config=/etc/seaweedfs/s3.json",
                        "-master.volumeSizeLimitMB=64")
                .withExposedPorts(8333)
                .waitingFor(Wait.forHttp("/healthz").forPort(8333).forStatusCode(200));
    }

    @Bean
    DynamicPropertyRegistrar s3Properties(GenericContainer<?> objectStoreContainer) {
        return r -> r.add(
                "uat.s3.endpoint",
                () -> "http://" + objectStoreContainer.getHost() + ":" + objectStoreContainer.getMappedPort(8333));
    }
}
