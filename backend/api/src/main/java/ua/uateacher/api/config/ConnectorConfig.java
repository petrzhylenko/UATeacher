package ua.uateacher.api.config;

import lombok.extern.slf4j.Slf4j;
import org.apache.catalina.connector.Connector;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Adds the student connector next to the parent one (D-30); both listen on the loopback address only. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(WebProperties.class)
@Slf4j
public class ConnectorConfig {
    @Bean
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> studentConnector(WebProperties web) {
        return factory -> {
            if (web.studentPort() == web.parentPort() || web.studentPort() <= 0) return;
            Connector connector = new Connector(TomcatServletWebServerFactory.DEFAULT_PROTOCOL);
            connector.setPort(web.studentPort());
            connector.setProperty("address", web.address());
            factory.addAdditionalConnectors(connector);
            log.info("Student connector on {}:{}", web.address(), web.studentPort());
        };
    }
}
