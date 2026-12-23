package ua.uateacher.common.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/**
 * Turns PROPOSE_DEPENDENCIES links into COMPETENCY_DEPENDENCY candidates (D-118). Outcomes are referenced as
 * {@code P<n>}, their 1-based position in the run's COMPETENCY candidates. Unknown refs, self-links, repeated pairs and
 * links that would close a cycle are dropped, the most confident first kept, so the approved links always form a DAG.
 * The payload keeps the candidate indexes ({@link #COMPETENCY_INDEX}, {@link #PREREQUISITE_INDEX}) for the caller to
 * replace with proposal ids, and both statements for review.
 */
public final class DependencyCandidates {
    public static final String TYPE = "COMPETENCY_DEPENDENCY";
    public static final String COMPETENCY_INDEX = "competencyIndex";
    public static final String PREREQUISITE_INDEX = "prerequisiteIndex";
    private static final Pattern REF = Pattern.compile("P(\\d+)");

    private DependencyCandidates() {}

    /** The model's input: one line per outcome, {@code P<n> [code] (grade, section) statement}. */
    public static String outcomes(List<Candidate> competencies) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < competencies.size(); i++) {
            Map<String, Object> pl = competencies.get(i).payload();
            sb.append('P').append(i + 1).append(' ');
            String code = String.valueOf(pl.getOrDefault("code", ""));
            if (!code.isBlank()) sb.append('[').append(code).append("] ");
            sb.append('(')
                    .append(pl.get("grade"))
                    .append(" клас, ")
                    .append(String.join(" › ", path(pl)))
                    .append(") ")
                    .append(pl.get("statement"))
                    .append('\n');
        }
        return sb.toString();
    }

    /** The links as candidates; {@code competencies} must be the list given to {@link #outcomes}. */
    public static List<Candidate> from(JsonNode output, List<Candidate> competencies, UUID invocationId) {
        record Link(int competency, int prerequisite, String strength, String rationale, double confidence) {}
        List<Link> links = new ArrayList<>();
        Set<String> pairs = new HashSet<>();
        for (JsonNode d : output.path("dependencies")) {
            int c = index(d.path("competencyRef").asString(""), competencies.size());
            int p = index(d.path("prerequisiteRef").asString(""), competencies.size());
            if (c < 0 || p < 0 || c == p) continue;
            if (!pairs.add(c + ">" + p)) continue;
            String strength = "REQUIRED".equals(d.path("strength").asString("")) ? "REQUIRED" : "RECOMMENDED";
            links.add(new Link(
                    c,
                    p,
                    strength,
                    d.path("rationale").asString("").strip(),
                    d.path("confidence").isNumber() ? d.path("confidence").asDouble() : 0.0));
        }
        links.sort(Comparator.comparingDouble(Link::confidence).reversed());
        Map<Integer, Set<Integer>> graph = new HashMap<>();
        List<Candidate> out = new ArrayList<>();
        for (Link l : links) {
            if (reaches(graph, l.prerequisite(), l.competency())) continue;
            graph.computeIfAbsent(l.competency(), k -> new HashSet<>()).add(l.prerequisite());
            Candidate dependent = competencies.get(l.competency());
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put(COMPETENCY_INDEX, l.competency());
            payload.put(PREREQUISITE_INDEX, l.prerequisite());
            payload.put("strength", l.strength());
            payload.put("rationale", l.rationale());
            payload.put("competencyStatement", dependent.payload().get("statement"));
            payload.put(
                    "prerequisiteStatement",
                    competencies.get(l.prerequisite()).payload().get("statement"));
            out.add(new Candidate(
                    TYPE,
                    dependent.sourcePage(),
                    dependent.sourceQuote(),
                    dependent.quoteVerified(),
                    l.confidence(),
                    List.of(),
                    payload,
                    invocationId));
        }
        // program order of the dependent, then of the prerequisite, for review
        out.sort(Comparator.comparingInt((Candidate c) -> (int) c.payload().get(COMPETENCY_INDEX))
                .thenComparingInt(c -> (int) c.payload().get(PREREQUISITE_INDEX)));
        return out;
    }

    private static int index(String ref, int size) {
        Matcher m = REF.matcher(ref.strip());
        if (!m.matches()) return -1;
        int n = Integer.parseInt(m.group(1));
        return n >= 1 && n <= size ? n - 1 : -1;
    }

    /** Whether {@code to} is reachable from {@code from} along prerequisite edges. */
    private static boolean reaches(Map<Integer, Set<Integer>> graph, int from, int to) {
        List<Integer> stack = new ArrayList<>(List.of(from));
        Set<Integer> seen = new HashSet<>();
        while (!stack.isEmpty()) {
            int n = stack.removeLast();
            if (n == to) return true;
            if (seen.add(n)) stack.addAll(graph.getOrDefault(n, Set.of()));
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private static List<String> path(Map<String, Object> payload) {
        Object p = payload.get("nodePath");
        return p instanceof List<?> l ? (List<String>) l : List.of();
    }
}
