package ua.kpi.comsys.polyglot.java;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ThreadLocalRandom;

import org.jspecify.annotations.Nullable;

public class JavaRateRepository {
    public static final String MODULE_CODE = "FX-RISK-25";

    private final Map<CurrencyPair, BigDecimal> rates = Map.of(
            new CurrencyPair("USD", "EUR"), new BigDecimal("0.92"),
            new CurrencyPair("EUR", "USD"), new BigDecimal("1.08"),
            new CurrencyPair("USD", "UAH"), new BigDecimal("41.50"),
            new CurrencyPair("EUR", "UAH"), new BigDecimal("45.20"),
            new CurrencyPair("GBP", "EUR"), new BigDecimal("1.17"),
            new CurrencyPair("UAH", "USD"), new BigDecimal("0.024")
    );

    public @Nullable BigDecimal findExchangeRate(String from, String to) {
        Objects.requireNonNull(from, "Source currency required");
        Objects.requireNonNull(to, "Target currency required");

        try {
            Thread.sleep(ThreadLocalRandom.current().nextInt(150, 251));
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            var cancelled = new CancellationException("Exchange rate lookup interrupted");
            cancelled.initCause(failure);
            throw cancelled;
        }

        return rates.get(new CurrencyPair(from, to));
    }

    public RateFeePolicy getFeePolicy(String clientTier) {
        return new RateFeePolicy(new BigDecimal("0.01"), "VIP".equalsIgnoreCase(clientTier));
    }

    private record CurrencyPair(String from, String to) {
    }
}
