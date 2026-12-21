package ua.uateacher.common.security;

import java.io.Serial;
import java.io.Serializable;
import java.security.Principal;
import java.util.UUID;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.ActorType;

/**
 * Who is logged in, as kept in the server-side session (ARCH-05 §5.1). {@code actorId} is the parent's or the
 * student's id; {@code role} is {@code PARENT}, {@code ADMIN} or {@code STUDENT}. Holds no personal data.
 */
public record AuthenticatedUser(UUID accountId, UUID actorId, ActorType role, UUID householdId)
        implements Serializable, Principal {
    @Serial
    private static final long serialVersionUID = 1L;

    /** The session's principal name: the account id, never a name or e-mail. */
    @Override
    public String getName() {
        return accountId.toString();
    }

    public Actor actor() {
        return new Actor(role, actorId.toString());
    }
}
