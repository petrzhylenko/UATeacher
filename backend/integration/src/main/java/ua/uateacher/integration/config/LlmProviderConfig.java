package ua.uateacher.integration.config;

import java.util.List;
import java.util.Objects;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import ua.uateacher.integration.config.properties.AiProperties;
import ua.uateacher.integration.llm.ClaudeCliProvider;
import ua.uateacher.integration.llm.ClaudeProvider;
import ua.uateacher.integration.llm.FakeLlmProvider;
import ua.uateacher.integration.llm.LlmProvider;
import ua.uateacher.integration.llm.ProcessRunner;

/**
 * {@code uat.ai.provider}: {@code claude} (default), {@code fake} (tests, offline development) or {@code claude-cli}
 * (the developer's local Claude Code CLI; refused in the prod profile, D-113).
 */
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

    @Bean
    @ConditionalOnProperty(name = "uat.ai.provider", havingValue = "claude-cli")
    LlmProvider claudeCliProvider(AiProperties props, Environment env) {
        if (List.of(env.getActiveProfiles()).contains("prod"))
            throw new IllegalStateException("uat.ai.provider=claude-cli is not allowed in the prod profile");
        var cli = Objects.requireNonNullElse(props.claudeCli(), new AiProperties.ClaudeCli(null, null));
        return new ClaudeCliProvider(cli, ProcessRunner.system());
    }
}
