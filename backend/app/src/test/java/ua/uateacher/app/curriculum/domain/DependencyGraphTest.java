package ua.uateacher.app.curriculum.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DependencyGraphTest {
    final UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();

    @Test
    void detectsCyclesIncludingSelfLoops() {
        Map<UUID, Set<UUID>> g = Map.of(a, Set.of(b), b, Set.of(c)); // a needs b, b needs c
        assertThat(DependencyGraph.createsCycle(g, c, a)).isTrue();
        assertThat(DependencyGraph.createsCycle(g, a, c)).isFalse();
        assertThat(DependencyGraph.createsCycle(g, a, a)).isTrue();
    }

    @Test
    void nodeLevelsCanBeSkippedButNotReversed() {
        assertThat(NodeType.SECTION.canContain(NodeType.SUBTOPIC)).isTrue();
        assertThat(NodeType.TOPIC.canContain(NodeType.SECTION)).isFalse();
        assertThat(NodeType.forDepth(0, 1)).isEqualTo(NodeType.TOPIC);
        assertThat(NodeType.forDepth(2, 3)).isEqualTo(NodeType.SUBTOPIC);
    }
}
