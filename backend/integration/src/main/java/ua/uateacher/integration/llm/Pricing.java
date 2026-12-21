package ua.uateacher.integration.llm;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.Objects;
import lombok.experimental.UtilityClass;

/** USD per million tokens (input, output, cache read, cache write) for cost telemetry (R9). */
@UtilityClass
public class Pricing {
    private record Price(double in, double out, double cacheRead, double cacheWrite) {}

    private static final Map<String, Price> PRICES = Map.of(
            "claude-opus-5-5", new Price(4.00, 20.00, 0.20, 5.00),
            "claude-sonnet-5-5", new Price(2.00, 10.00, 0.10, 2.50),
            "claude-haiku-5-5", new Price(0.10, 0.50, 0.01, 0.125),
            "claude-opus-4-8", new Price(5.00, 25.00, 0.50, 6.25));

    public static BigDecimal cost(String model, Long in, Long out, Long cacheRead, Long cacheWrite) {
        Price p = Objects.isNull(model) ? null : PRICES.get(model);
        if (Objects.isNull(p)) return null;
        double usd = (n(in) * p.in + n(out) * p.out + n(cacheRead) * p.cacheRead + n(cacheWrite) * p.cacheWrite)
                / 1_000_000d;
        return BigDecimal.valueOf(usd).setScale(6, RoundingMode.HALF_UP);
    }

    private static long n(Long v) {
        return Objects.requireNonNullElse(v, 0L);
    }
}
