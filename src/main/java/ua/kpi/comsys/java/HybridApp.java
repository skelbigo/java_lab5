package ua.kpi.comsys.java;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import ua.kpi.comsys.polyglot.java.ConversionRequest;
import ua.kpi.comsys.polyglot.java.JavaRateRepository;
import ua.kpi.comsys.polyglot.kotlin.CurrencyRiskProcessor;
import ua.kpi.comsys.polyglot.kotlin.RateRepositoryExtensionsKt;

public final class HybridApp {
    private HybridApp() {
    }

    public static void main(String[] args) {
        System.out.println("=== Java 25 - Kotlin Polyglot Interop Application ===");

        var repository = new JavaRateRepository();
        String header = RateRepositoryExtensionsKt.formattedHeader(repository);
        System.out.println("Extension result: " + header);

        var requests = List.of(
                new ConversionRequest("USD", "EUR", new BigDecimal("100")),
                new ConversionRequest("USD", "JPY", new BigDecimal("50"))
        );

        try (var processor = new CurrencyRiskProcessor(repository)) {
            CompletableFuture<List<BigDecimal>> future = CurrencyRiskProcessor.convertBatchAsync(processor, requests);
            System.out.println("Processed result (default fallback 1): " + future.join());

            var custom = processor.convertBatchAsync(requests, new BigDecimal("2.50"), "VIP");
            System.out.println("Processed result (custom fallback 2.50, VIP): " + custom.join());
        }
    }
}
