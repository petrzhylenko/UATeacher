package ua.uateacher.support;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import ua.uateacher.integration.llm.ContentPart;
import ua.uateacher.integration.llm.LlmProvider;

/** Helpers to read what the gateway sent to the fake provider. */
public final class FakeLlm {
    private static final Pattern PAGE = Pattern.compile("<document_page number=\"(\\d+)\"");

    private FakeLlm() {}

    public static boolean isTranscription(LlmProvider.Request r) {
        return r.outputSchemaJson() == null && r.content().stream().anyMatch(p -> p instanceof ContentPart.Image);
    }

    public static boolean isDependencies(LlmProvider.Request r) {
        return r.system().startsWith("You propose prerequisite links");
    }

    public static boolean isProgram(LlmProvider.Request r) {
        return r.system().startsWith("You extract expected learning outcomes");
    }

    public static boolean isTextbook(LlmProvider.Request r) {
        return r.system().startsWith("You extract learning materials");
    }

    public static List<Integer> pages(LlmProvider.Request r) {
        List<Integer> out = new ArrayList<>();
        for (ContentPart p : r.content()) {
            if (p instanceof ContentPart.Text t) {
                Matcher m = PAGE.matcher(t.text());
                while (m.find()) out.add(Integer.parseInt(m.group(1)));
            }
        }
        return out;
    }

    /** The ref (C1, C2, …) the feature context gives to the outcome with this statement. */
    public static String refOf(LlmProvider.Request r, String statement) {
        for (String line : r.featureContext().split("\n")) {
            if (line.endsWith(statement)) return line.substring(0, line.indexOf(' '));
        }
        return "C0";
    }

    public static String allText(LlmProvider.Request r) {
        StringBuilder sb = new StringBuilder();
        for (ContentPart p : r.content())
            if (p instanceof ContentPart.Text t) sb.append(t.text()).append('\n');
        return sb.toString();
    }
}
