package ua.uateacher.common.domain;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.experimental.UtilityClass;

/** C4: the prerequisite graph is a DAG. Pure function over an adjacency map (dependent → prerequisites). */
@UtilityClass
public class DependencyGraph {

    /** True if adding "dependent requires prerequisite" closes a cycle. */
    public static boolean createsCycle(Map<UUID, Set<UUID>> prerequisitesOf, UUID dependent, UUID prerequisite) {
        if (dependent.equals(prerequisite)) return true;
        Deque<UUID> stack = new ArrayDeque<>();
        Set<UUID> seen = new HashSet<>();
        stack.push(prerequisite);
        while (!stack.isEmpty()) {
            UUID n = stack.pop();
            if (n.equals(dependent)) return true;
            if (seen.add(n)) prerequisitesOf.getOrDefault(n, Set.of()).forEach(stack::push);
        }
        return false;
    }
}
