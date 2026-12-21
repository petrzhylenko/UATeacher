package ua.uateacher.common.util;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import lombok.experimental.UtilityClass;

/**
 * UUIDv7 generator (RFC 9562, X1). IDs from one generator are strictly increasing: within the same
 * millisecond the 12-bit counter (rand_a) is incremented, and the timestamp is bumped when it overflows.
 */
@UtilityClass
public class Ids {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final AtomicLong LAST = new AtomicLong(); // (millis << 12) | counter
    private static volatile Clock clock = Clock.systemUTC();

    public static UUID next() {
        long now = clock.millis();
        long state;
        long prev;
        do {
            prev = LAST.get();
            long prevMillis = prev >>> 12;
            state = now > prevMillis ? (now << 12) | (RANDOM.nextInt(1 << 10)) : prev + 1;
        } while (!LAST.compareAndSet(prev, state));
        long millis = state >>> 12;
        long counter = state & 0xFFF;
        long msb = (millis << 16) | 0x7000L | counter;
        long lsb = (RANDOM.nextLong() & 0x3FFFFFFFFFFFFFFFL) | 0x8000000000000000L;
        return new UUID(msb, lsb);
    }

    /** Milliseconds since the epoch encoded in a UUIDv7. */
    public static long timestampOf(UUID id) {
        if (id.version() != 7) throw new IllegalArgumentException("Not a UUIDv7: " + id);
        return id.getMostSignificantBits() >>> 16;
    }

    /** For tests only. */
    public static void useClock(Clock c) {
        clock = c;
    }
}
