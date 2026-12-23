package ua.uateacher.common.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * Merges EXTRACT_TEXTBOOK lessons across page chunks and turns them into LEARNING_MATERIAL candidates (S-04.4).
 * A lesson cut by a chunk boundary (CONTINUES_AFTER / STARTS_BEFORE) is joined with its continuation.
 */
public final class TextbookCandidates {
    public static final String CONTINUES_AFTER = "CONTINUES_AFTER";
    public static final String STARTS_BEFORE = "STARTS_BEFORE";
    public static final String QUOTE_NOT_FOUND = "QUOTE_NOT_FOUND";
    public static final String UNKNOWN_REF = "UNKNOWN_REF";
    /** Links kept per lesson (UATCHR-0050): the outcomes it is mainly about. */
    public static final int MAX_REFS = 3;

    /** A lesson being assembled from one or more chunks. */
    public static final class Lesson {
        String title;
        String label;
        int firstPage;
        int lastPage;
        final List<Map<String, Object>> materials = new ArrayList<>();
        /** Ref → how many parts of the lesson named it, in first-named order. */
        final LinkedHashMap<String, Integer> refs = new LinkedHashMap<>();

        final LinkedHashSet<String> issues = new LinkedHashSet<>();
        Double confidence;
        UUID invocationId;
    }

    private final List<Lesson> lessons = new ArrayList<>();

    /** Adds one chunk's output, in page order. */
    public void add(JsonNode output, List<Integer> chunkPages, UUID invocationId) {
        int min = chunkPages.getFirst();
        int max = chunkPages.getLast();
        for (JsonNode l : output.path("lessons")) {
            Lesson x = new Lesson();
            x.title = l.path("title").asString("").strip();
            x.label = l.path("label").asString("").strip();
            x.firstPage = clamp(l.path("firstPage").asInt(min), min, max);
            x.lastPage = clamp(l.path("lastPage").asInt(x.firstPage), x.firstPage, max);
            for (JsonNode m : l.path("materials")) {
                Map<String, Object> mat = new LinkedHashMap<>();
                mat.put("kind", m.path("kind").asString("THEORY"));
                mat.put("label", m.path("label").asString("").strip());
                mat.put("page", clamp(m.path("page").asInt(x.firstPage), x.firstPage, x.lastPage));
                mat.put("summaryUk", m.path("summaryUk").asString("").strip());
                mat.put("quote", m.path("quote").asString("").strip());
                x.materials.add(mat);
            }
            l.path("competencyRefs").forEach(r -> x.refs.putIfAbsent(r.asString(), 1));
            l.path("issues").forEach(i -> x.issues.add(i.asString()));
            x.confidence =
                    l.path("confidence").isNumber() ? l.path("confidence").asDouble() : null;
            x.invocationId = invocationId;
            if (x.title.isEmpty() && x.materials.isEmpty()) continue;
            merge(x);
        }
    }

    private void merge(Lesson x) {
        Lesson prev = lessons.isEmpty() ? null : lessons.getLast();
        boolean continuation = Objects.nonNull(prev)
                && (prev.issues.contains(CONTINUES_AFTER) || x.issues.contains(STARTS_BEFORE))
                && (x.title.isEmpty() || same(prev.title, x.title) || x.issues.contains(STARTS_BEFORE))
                && x.firstPage <= prev.lastPage + 1;
        if (!continuation) {
            x.issues.remove(STARTS_BEFORE); // a lesson cut at the first chunk start is still a lesson
            lessons.add(x);
            return;
        }
        prev.lastPage = Math.max(prev.lastPage, x.lastPage);
        prev.materials.addAll(x.materials);
        x.refs.keySet().forEach(r -> prev.refs.merge(r, 1, Integer::sum));
        prev.issues.remove(CONTINUES_AFTER);
        x.issues.remove(STARTS_BEFORE);
        prev.issues.addAll(x.issues);
        if (prev.title.isEmpty()) prev.title = x.title;
        if (prev.label.isEmpty()) prev.label = x.label;
        if (Objects.nonNull(x.confidence))
            prev.confidence = Objects.isNull(prev.confidence) ? x.confidence : Math.min(prev.confidence, x.confidence);
    }

    /**
     * @param refToCompetency C1, C2, … → competency id of the outcome list given to the model
     * @param grade the document's grade (single-grade textbooks), or null
     */
    public List<Candidate> candidates(Pages pages, Map<String, UUID> refToCompetency, Integer grade) {
        List<Candidate> out = new ArrayList<>();
        for (Lesson l : lessons) {
            List<String> issues = new ArrayList<>(l.issues);
            boolean allVerified = !l.materials.isEmpty();
            for (Map<String, Object> m : l.materials) {
                boolean ok = pages.quoteOn((Integer) m.get("page"), (String) m.get("quote"));
                m.put("quoteVerified", ok);
                allVerified &= ok;
            }
            if (!allVerified && !l.materials.isEmpty()) issues.add(QUOTE_NOT_FOUND);
            List<String> ids = new ArrayList<>();
            List<String> refs = new ArrayList<>();
            // a lesson split across chunks gets each part's links: keep those most parts named, then the first part's
            // order (the model puts the main outcome first), at most MAX_REFS
            List<String> ranked = new ArrayList<>(l.refs.keySet());
            ranked.sort(Comparator.comparingInt((String r) -> -l.refs.get(r)));
            for (String r : ranked) {
                if (refs.size() >= MAX_REFS) break;
                UUID id = refToCompetency.get(r);
                if (Objects.isNull(id)) {
                    if (!issues.contains(UNKNOWN_REF)) issues.add(UNKNOWN_REF);
                } else if (!ids.contains(id.toString())) {
                    ids.add(id.toString());
                    refs.add(r);
                }
            }
            String title = l.title.isEmpty() ? "Урок на с. " + l.firstPage : l.title;
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("title", title);
            payload.put("label", l.label);
            payload.put("firstPage", l.firstPage);
            payload.put("lastPage", l.lastPage);
            payload.put("grade", grade);
            payload.put("materials", l.materials);
            payload.put("competencyIds", ids);
            payload.put("competencyRefs", refs);
            String quote = l.materials.isEmpty()
                    ? title
                    : (String) l.materials.getFirst().get("quote");
            out.add(new Candidate(
                    "LEARNING_MATERIAL",
                    l.firstPage,
                    quote,
                    allVerified,
                    l.confidence,
                    issues,
                    payload,
                    l.invocationId));
        }
        return out;
    }

    private static boolean same(String a, String b) {
        return QuoteMatcher.normalize(a)
                .toLowerCase(Locale.ROOT)
                .equals(QuoteMatcher.normalize(b).toLowerCase(Locale.ROOT));
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
