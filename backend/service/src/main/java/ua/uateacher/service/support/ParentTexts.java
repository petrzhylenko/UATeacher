package ua.uateacher.service.support;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import lombok.experimental.UtilityClass;
import org.springframework.util.StringUtils;
import ua.uateacher.contract.model.DailyReportFacts;

/**
 * Ukrainian texts sent to parents in Telegram. Plain text only (no parse mode, ARCH-09 §8.6); the student appears by
 * first name only (OQ-27); never raw answers, keys or full evaluations (ARCH-05 §7.2).
 */
@UtilityClass
public class ParentTexts {
    /** Telegram's limit is 4096 characters. */
    public static final int MAX_LENGTH = 4000;

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    public static final String UNKNOWN_USER =
            "Цей бот надсилає сповіщення лише батькам, які підключили його в консолі UATeacher. Щоб підключитися, "
                    + "отримайте код у консолі (розділ «Telegram») і надішліть його сюди.";
    public static final String GROUP_REFUSED = "Цей бот працює лише в особистих повідомленнях.";
    public static final String CODE_INVALID = "Код не підійшов або вже недійсний. Отримайте новий код у консолі.";
    public static final String TOO_MANY_ATTEMPTS = "Забагато невдалих спроб. Спробуйте пізніше.";
    public static final String BOUND =
            "Готово! Сюди надходитимуть сповіщення і щоденний звіт UATeacher. Вимкнути можна в консолі.";
    public static final String HELP_BOUND =
            "Я надсилаю сповіщення і щоденний звіт. Керування навчанням — у батьківській консолі UATeacher.";

    public static String contentReview(int proposals) {
        return "📄 Документ оброблено. Пропозицій на перевірку: " + proposals
                + ". Перегляньте їх у батьківській консолі.";
    }

    public static String evaluationInconclusive(String firstName, String taskTitle, String reason) {
        String why = switch (Objects.requireNonNullElse(reason, "")) {
            case "LOW_CONFIDENCE" -> "ШІ не впевнений в оцінці";
            case "SAMPLES_DISAGREE" -> "повторні перевірки дали різні оцінки";
            case "TECHNICAL" -> "під час перевірки сталася технічна помилка";
            default -> "оцінку не вдалося визначити";
        };
        return "⚠️ " + firstName + ": завдання «" + taskTitle + "» потребує вашого погляду — " + why
                + ". Відкрийте його в консолі.";
    }

    public static String taskBlocked(String firstName, String taskTitle) {
        return "⛔ " + firstName + ": завдання «" + taskTitle
                + "» чекає, доки будуть опановані попередні вміння. За потреби його можна дозволити в консолі.";
    }

    public static String channelBound(String parentName) {
        return "🔗 До сповіщень UATeacher підключено ще один Telegram: " + parentName
                + ". Якщо це не ви або не член родини — вимкніть його в консолі.";
    }

    public static String dailyReport(String firstName, DailyReportFacts f, String narrative) {
        StringBuilder b = new StringBuilder();
        b.append("📘 Звіт за ")
                .append(date(f.date()))
                .append(" — ")
                .append(firstName)
                .append("\n\n");
        if (f.attemptsSubmitted() == 0 && f.tasksDone() == 0) b.append("Сьогодні навчальної активності не було.\n");
        else
            b.append("⏱ Навчання: ")
                    .append(f.learningMinutes())
                    .append(" хв · здано спроб: ")
                    .append(f.attemptsSubmitted())
                    .append(" · завершено завдань: ")
                    .append(f.tasksDone())
                    .append('\n');
        if (!f.grades().isEmpty()) {
            b.append("\n📝 Оцінки:\n");
            f.grades()
                    .forEach(g -> b.append("• ")
                            .append(g.subjectName())
                            .append(" — «")
                            .append(g.taskTitle())
                            .append("»: ")
                            .append(g.grade12())
                            .append("PASS".equals(g.outcome()) ? " (зараховано)" : " (не зараховано)")
                            .append('\n'));
        }
        if (!f.newGaps().isEmpty()) {
            b.append("\n⚠️ Нові прогалини:\n");
            f.newGaps()
                    .forEach(c -> b.append("• ")
                            .append(c.code())
                            .append(' ')
                            .append(c.statement())
                            .append('\n'));
        }
        if (f.overdueTasks() > 0)
            b.append("\n⏰ Прострочених завдань: ").append(f.overdueTasks()).append('\n');
        if (!f.coverageBehind().isEmpty()) {
            b.append("\n📉 Відставання від програми:\n");
            f.coverageBehind()
                    .forEach(c -> b.append("• ")
                            .append(c.subjectName())
                            .append(": опановано ")
                            .append(c.coveragePercent())
                            .append("%, минуло ")
                            .append(c.yearPercent())
                            .append("% навчального року\n"));
        }
        if (!f.overridesGranted().isEmpty()) {
            b.append("\n🔓 Надані дозволи без передумов:\n");
            f.overridesGranted()
                    .forEach(c -> b.append("• ")
                            .append(c.code())
                            .append(' ')
                            .append(c.statement())
                            .append('\n'));
        }
        if (StringUtils.hasText(narrative))
            b.append("\n💬 ").append(narrative.strip()).append('\n');
        if (StringUtils.hasText(f.auditChainHead()))
            b.append("\n🔐 Контрольний код журналу дій: ")
                    .append(f.auditChainHead())
                    .append('\n');
        return truncate(b.toString().strip());
    }

    public static String truncate(String text) {
        return text.length() <= MAX_LENGTH ? text : text.substring(0, MAX_LENGTH - 1) + "…";
    }

    private static String date(LocalDate d) {
        return d.format(DATE);
    }
}
