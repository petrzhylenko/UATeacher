package ua.uateacher.common.domain;

import java.util.Objects;
import java.util.UUID;

/** Who causes a change (X4). {@code id} is a user id, an agent name or a device id. */
public record Actor(ActorType type, String id) {
    public Actor {
        Objects.requireNonNull(type, "type");
    }

    public static Actor parent(UUID parentId) {
        return new Actor(ActorType.PARENT, parentId.toString());
    }

    public static Actor student(UUID studentId) {
        return new Actor(ActorType.STUDENT, studentId.toString());
    }

    public static Actor system(String component) {
        return new Actor(ActorType.SYSTEM, component);
    }

    public static Actor aiAgent(String agent) {
        return new Actor(ActorType.AI_AGENT, agent);
    }

    public UUID uuid() {
        return UUID.fromString(id);
    }
}
