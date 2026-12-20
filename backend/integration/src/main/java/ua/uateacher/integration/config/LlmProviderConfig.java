package ua.uateacher.integration.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ua.uateacher.integration.config.properties.AiProperties;
import ua.uateacher.integration.llm.ClaudeProvider;
import ua.uateacher.integration.llm.FakeLlmProvider;
import ua.uateacher.integration.llm.LlmProvider;

/** {@code uat.ai.provider}: {@code claude} (default) or {@code fake} (tests, offline development). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AiProperties.class)
class LlmProviderConfig {
    @Bean
    @ConditionalOnProperty(name = "uat.ai.provider", havingValue = "claude", matchIfMissing = true)
    LlmProvider claudeProvider(AiProperties props) {
        return new ClaudeProvider(props.claude());
    }

    @Bean
    @ConditionalOnProperty(name = "uat.ai.provider", havingValue = "fake")
    LlmProvider fakeProvider() {
        return new FakeLlmProvider();
    }
}
