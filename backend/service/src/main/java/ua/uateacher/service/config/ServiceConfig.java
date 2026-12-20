package ua.uateacher.service.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import ua.uateacher.service.config.properties.AuthProperties;
import ua.uateacher.service.config.properties.ContentProperties;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({ContentProperties.class, AuthProperties.class})
class ServiceConfig {}
