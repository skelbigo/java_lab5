package ua.kpi.comsys.polyglot.java;

import java.math.BigDecimal;
import java.util.Objects;

public record RateFeePolicy(BigDecimal feePercent, boolean isVip) {
    public RateFeePolicy {
        Objects.requireNonNull(feePercent, "Fee percent required");
        if (feePercent.signum() < 0) {
            throw new IllegalArgumentException("Fee percent must be non-negative");
        }
    }
}
