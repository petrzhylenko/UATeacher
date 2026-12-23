package ua.uateacher.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import ua.uateacher.service.DiagnosticItemGenerator.Asked;
import ua.uateacher.service.model.GeneratedTaskOutput;

/** UATCHR-0045: a follow-up diagnostic item must not show the student the earlier item again. */
class DiagnosticRepeatsTest {
    static GeneratedTaskOutput.Item item(String text, List<String> options) {
        return new GeneratedTaskOutput.Item(
                "MULTI_CHOICE", text, options, List.of(0), null, null, 0, null, 1, null, null);
    }

    final List<Asked> asked =
            List.of(new Asked("Які слова записано правильно?", List.of("просьба", "боротьба", "нігті", "легко")));

    @Test
    void theSameQuestionOrItsOptionsAgainAreRepeats() {
        assertThat(DiagnosticItemGeneratorImpl.repeats(
                        item("Які слова записано ПРАВИЛЬНО", List.of("Просьба.", "НІГТІ", "кігті")), asked))
                .containsExactly("REPEATS_PREVIOUS_QUESTION", "REUSES_PREVIOUS_OPTIONS");
    }

    @Test
    void aNewQuestionMayShareItsWordingOrOneOptionButNotMore() {
        assertThat(DiagnosticItemGeneratorImpl.repeats(
                        item(
                                "Які слова записано правильно? Правильних відповідей кілька.",
                                List.of("легко", "кігті", "молотьба")),
                        asked))
                .isEmpty();
        assertThat(DiagnosticItemGeneratorImpl.repeats(item("Будь-що", List.of()), List.of()))
                .isEmpty();
    }
}
