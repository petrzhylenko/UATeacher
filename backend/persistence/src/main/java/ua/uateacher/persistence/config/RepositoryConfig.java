package ua.uateacher.persistence.config;

import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.data.mongodb.repository.config.EnableMongoRepositories;

/** PostgreSQL (JPA) and MongoDB live in separate packages, so each store scans only its own. */
@Configuration(proxyBeanMethods = false)
@EntityScan("ua.uateacher.persistence.jpa.entity")
@EnableJpaRepositories("ua.uateacher.persistence.jpa.repository")
@EnableMongoRepositories("ua.uateacher.persistence.mongo.repository")
public class RepositoryConfig {}
