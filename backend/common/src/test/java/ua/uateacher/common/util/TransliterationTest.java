package ua.uateacher.common.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** КМУ №55 (2010) examples, incl. word-initial Є/Ї/Й/Ю/Я, "зг", the soft sign and apostrophes. */
class TransliterationTest {
    @ParameterizedTest
    @CsvSource({
        "Олеся, olesia",
        "Алушта, alushta",
        "Згорани, zghorany",
        "Розгон, rozghon",
        "Єнакієве, yenakiieve",
        "Гаєвич, haievych",
        "Їжакевич, yizhakevych",
        "Кадиївка, kadyivka",
        "Йосипівка, yosypivka",
        "Стрий, stryi",
        "Щербухи, shcherbukhy",
        "Юрій, yurii",
        "Корюківка, koriukivka",
        "Яготин, yahotyn",
        "Ічня, ichnia",
        "Ґорґани, gorgany",
        "Мар'яна, mariana",
        "Знам'янка, znamianka",
        "Марʼяна, mariana",
        "Львів, lviv",
        "Анна-Марія, anna-mariia",
    })
    void transliteratesByTheOfficialTable(String uk, String latin) {
        assertThat(Transliteration.toLatin(uk)).isEqualTo(latin);
    }
}
