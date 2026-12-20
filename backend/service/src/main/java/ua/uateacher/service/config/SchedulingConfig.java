package ua.uateacher.service.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Scheduled jobs run on the single backend instance (ShedLock is not needed until a second instance, D-84). */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "uat.jobs.scheduling", havingValue = "true", matchIfMissing = true)
class SchedulingConfig {}
