package ua.uateacher.service.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import ua.uateacher.service.config.properties.AuthProperties;
import ua.uateacher.service.config.properties.ContentProperties;
import ua.uateacher.service.config.properties.DiagnosticProperties;
import ua.uateacher.service.config.properties.PlanningProperties;
import ua.uateacher.service.config.properties.ReportProperties;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({
    ReportProperties.class,
    ContentProperties.class,
    AuthProperties.class,
    PlanningProperties.class,
    DiagnosticProperties.class
})
class ServiceConfig {}
