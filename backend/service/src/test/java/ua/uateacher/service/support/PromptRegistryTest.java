package ua.uateacher.service.support;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** T-05.2.3: published prompts are immutable — the manifest hash must match every template. */
class PromptRegistryTest {
    @Test
    void everyPromptMatchesItsManifestHashAndNamesAnExistingSchema() {
        PromptRegistry registry = new PromptRegistry(); // throws on any mismatch
        assertThat(registry.all())
                .extracting(PromptRegistry.Prompt::id)
                .contains("extract-program/v1", "extract-textbook/v1", "extract-textbook/v2", "transcribe-page/v1");
        for (var p : registry.all()) {
            if (p.schema() != null) {
                assertThat(getClass().getResource("/contracts/" + p.schema()))
                        .as(p.schema())
                        .isNotNull();
            }
        }
    }
}
