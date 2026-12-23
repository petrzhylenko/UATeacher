package ua.uateacher.common.domain;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** Turns EXTRACT_PROGRAM outcomes into COMPETENCY candidates with deterministic checks (S-04.3). */
public final class ProgramCandidates {
    public static final String QUOTE_NOT_FOUND = "QUOTE_NOT_FOUND";
    public static final String DUPLICATE = "DUPLICATE";
    public static final String AMBIGUOUS_GRADE = "AMBIGUOUS_GRADE";
    public static final String PAGE_OUT_OF_CHUNK = "PAGE_OUT_OF_CHUNK";
    /** Informational: the outcome had no headings and took the section in force from the outcomes before it. */
    public static final String SECTION_INHERITED = "SECTION_INHERITED";

    private final Pages pages;
    private final int gradeFrom;
    private final int gradeTo;
    private final Set<String> seen = new HashSet<>();
    private List<String> currentPath = List.of();

    public ProgramCandidates(Pages pages, int gradeFrom, int gradeTo) {
        this.pages = pages;
        this.gradeFrom = gradeFrom;
        this.gradeTo = gradeTo;
    }

    public List<Candidate> from(JsonNode output, List<Integer> chunkPages, UUID invocationId) {
        List<Candidate> out = new ArrayList<>();
        for (JsonNode o : output.path("outcomes")) {
            String text = o.path("outcomeText").asString("").strip();
            if (text.isEmpty()) continue;
            String code = o.path("code").asString("").strip();
            int page = o.path("sourcePage").asInt(0);
            String quote = o.path("sourceQuote").asString("").strip();
            List<String> issues = new ArrayList<>();
            o.path("issues").forEach(i -> issues.add(i.asString()));
            if (!chunkPages.contains(page)) {
                issues.add(PAGE_OUT_OF_CHUNK);
                page = chunkPages.getFirst();
            }
            boolean verified = pages.quoteOn(page, quote);
            if (!verified) issues.add(QUOTE_NOT_FOUND);
            int grade = o.path("grade").asInt(0);
            if (grade < gradeFrom || grade > gradeTo) {
                if (!issues.contains(AMBIGUOUS_GRADE)) issues.add(AMBIGUOUS_GRADE);
                grade = gradeFrom == gradeTo ? gradeFrom : 0;
            }
            // a program gives one expected-result code to several outcomes, so the code alone is no duplicate: the same
            // outcome text for the same grade is (chunk overlaps, repeated tables)
            String key = grade + "|" + duplicateKey(text);
            if (!seen.add(key) && !issues.contains(DUPLICATE)) issues.add(DUPLICATE);
            List<String> nodePath = new ArrayList<>();
            o.path("nodePath").forEach(n -> {
                String t = n.asString("").strip();
                if (!t.isEmpty()) nodePath.add(t);
            });
            Map<String, Object> payload = new LinkedHashMap<>();
            // a chunk that starts inside a section has no heading on its pages: programs print outcomes in order, so
            // the section in force is the one of the outcome before (UATCHR-0043)
            if (nodePath.isEmpty() && !currentPath.isEmpty()) {
                nodePath.addAll(currentPath);
                issues.add(SECTION_INHERITED);
            } else if (!nodePath.isEmpty()) currentPath = List.copyOf(nodePath);
            payload.put("code", code);
            payload.put("nodePath", nodePath);
            payload.put("statement", text);
            payload.put("grade", grade);
            out.add(new Candidate(
                    "COMPETENCY",
                    page,
                    quote.isEmpty() ? text : quote,
                    verified,
                    o.path("confidence").isNumber() ? o.path("confidence").asDouble() : null,
                    List.copyOf(issues),
                    payload,
                    invocationId));
        }
        return out;
    }

    /** The headings in force after the outcomes seen so far; empty before the first heading. */
    public List<String> currentPath() {
        return currentPath;
    }

    /** Normalized, lower-case text without punctuation, for spotting the same outcome extracted twice. */
    static String duplicateKey(String text) {
        return QuoteMatcher.normalize(text)
                .toLowerCase(Locale.ROOT)
                .replaceAll("[\\p{P}\\p{S}&&[^']]+", " ")
                .replaceAll("\\s+", " ")
                .strip();
    }
}
