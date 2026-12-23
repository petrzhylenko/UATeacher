package ua.uateacher.common.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class GenderedFormsTest {
    @Test
    void gendersTheStudentInEitherDirection() {
        assertThat(GenderedForms.count("Ти правильно визначив корінь.")).isEqualTo(1);
        assertThat(GenderedForms.count("Молодець, ти вже написала два слова, і ти впорався з наголосом."))
                .isEqualTo(2);
        assertThat(GenderedForms.count("Ти був уважний, ти уважна.")).isEqualTo(2);
        assertThat(GenderedForms.count("Учень правильно визначив корінь.")).isEqualTo(1);
    }

    @Test
    void neutralWordingIsNotCounted() {
        assertThat(
                        GenderedForms.count(
                                "У тебе вийшло знайти корінь. Тобі вдалося пояснити правило, а в третьому слові є помилка."
                                        + " Спробуй ще раз: ти впораєшся! Подивись, що ти знаєш про корінь, і ти побачиш відповідь."))
                .isZero();
        assertThat(GenderedForms.count(null)).isZero();
    }
}
