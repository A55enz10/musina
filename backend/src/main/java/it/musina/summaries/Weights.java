package it.musina.summaries;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.List;

/**
 * Pesi interi di sola presentazione (somma 1.000.000) per grafici e percentuali; gli importi restano decimali esatti.
 * Gli importi devono essere positivi e sommare a {@code total}.
 */
public final class Weights {
    private Weights() {}

    public static int[] of(List<BigDecimal> amounts, BigDecimal total) {
        int[] weights = amounts.stream()
                .mapToInt(amount -> amount.multiply(BigDecimal.valueOf(1_000_000))
                        .divide(total, 0, RoundingMode.DOWN)
                        .intValueExact())
                .toArray();
        int remainder = 1_000_000 - Arrays.stream(weights).sum();
        for (int i = 0; i < remainder; i++) weights[i]++;
        return weights;
    }
}
