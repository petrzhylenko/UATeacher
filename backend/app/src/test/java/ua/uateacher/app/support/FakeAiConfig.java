package ua.uateacher.app.support;

import org.springframework.boot.test.context.TestConfiguration;

/** Placeholder for test-only AI wiring; the fake provider is selected by {@code uat.ai.provider=fake}. */
@TestConfiguration(proxyBeanMethods = false)
public class FakeAiConfig {}
