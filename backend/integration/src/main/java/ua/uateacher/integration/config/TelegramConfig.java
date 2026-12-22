package ua.uateacher.integration.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;
import ua.uateacher.integration.config.properties.TelegramProperties;
import ua.uateacher.integration.telegram.FakeTelegramClient;
import ua.uateacher.integration.telegram.HttpTelegramClient;
import ua.uateacher.integration.telegram.TelegramClient;

/** The Telegram client for {@code uat.telegram.mode}; with {@code off} there is no client and nothing is sent. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TelegramProperties.class)
class TelegramConfig {
    @Bean
    @ConditionalOnProperty(name = "uat.telegram.mode", havingValue = "bot")
    TelegramClient telegramClient(TelegramProperties props) {
        if (!StringUtils.hasText(props.token()))
            throw new IllegalStateException("uat.telegram.mode=bot needs uat.telegram.token (UAT_TELEGRAM_TOKEN)");
        return new HttpTelegramClient(props.apiUrlOrDefault(), props.token());
    }

    @Bean
    @ConditionalOnProperty(name = "uat.telegram.mode", havingValue = "fake")
    TelegramClient fakeTelegramClient() {
        return new FakeTelegramClient();
    }
}
