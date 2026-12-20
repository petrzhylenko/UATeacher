package ua.uateacher.app.content.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class TextQualityTest {
    static String mojibake(String ukrainian) {
        return new String(ukrainian.getBytes(Charset.forName("windows-1251")), StandardCharsets.ISO_8859_1);
    }

    @Test
    void repairsCp1251ReadAsLatin1AndKeepsCorrectText() {
        String broken = mojibake("Кіт сидить на вікні і дивиться на пташок у саду.") + " Ця частина вже правильна.";
        assertThat(TextQuality.cyrillicShare(broken)).isLessThan(0.6);
        String fixed = TextQuality.repairCp1251Mojibake(broken);
        assertThat(fixed).isEqualTo("Кіт сидить на вікні і дивиться на пташок у саду. Ця частина вже правильна.");
        assertThat(TextQuality.cyrillicShare(fixed)).isEqualTo(1.0);
    }

    @Test
    void leavesNormalTextAndOccasionalAccentsAlone() {
        String text = "Прочитай вірш. Café — французьке слово, а кав'ярня — українське.";
        assertThat(TextQuality.repairCp1251Mojibake(text)).isEqualTo(text);
    }
}
