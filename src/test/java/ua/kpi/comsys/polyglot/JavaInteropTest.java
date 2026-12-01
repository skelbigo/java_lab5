package ua.kpi.comsys.polyglot;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import ua.kpi.comsys.polyglot.java.ConversionRequest;
import ua.kpi.comsys.polyglot.java.JavaRateRepository;
import ua.kpi.comsys.polyglot.java.RateFeePolicy;
import ua.kpi.comsys.polyglot.kotlin.CurrencyRiskProcessor;
import ua.kpi.comsys.polyglot.kotlin.RateRepositoryExtensionsKt;

@Timeout(10)
class JavaInteropTest {
    private static final ConversionRequest KNOWN = new ConversionRequest("USD", "EUR", new BigDecimal("100"));
    private static final ConversionRequest UNKNOWN = new ConversionRequest("USD", "JPY", new BigDecimal("50"));

    @Test
    void validatesRecordComponents() {
        assertAll(
                () -> assertThrows(NullPointerException.class, () -> new ConversionRequest(null, "EUR", BigDecimal.ONE)),
                () -> assertThrows(NullPointerException.class, () -> new ConversionRequest("USD", null, BigDecimal.ONE)),
                () -> assertThrows(IllegalArgumentException.class, () -> new ConversionRequest("USD", "EUR", null)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ConversionRequest("USD", "EUR", BigDecimal.ZERO)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ConversionRequest("USD", "EUR", new BigDecimal("-1"))),
                () -> assertThrows(NullPointerException.class, () -> new RateFeePolicy(null, false)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new RateFeePolicy(new BigDecimal("-0.01"), true)),
                () -> assertEquals(BigDecimal.ZERO, new RateFeePolicy(BigDecimal.ZERO, false).feePercent())
        );
    }

    @Test
    void looksUpKnownAndUnknownRatesAndReturnsFeePolicy() {
        var repository = new JavaRateRepository();
        assertAll(
                () -> assertEquals(new BigDecimal("0.92"), repository.findExchangeRate("USD", "EUR")),
                () -> assertNull(repository.findExchangeRate("USD", "JPY")),
                () -> assertThrows(NullPointerException.class, () -> repository.findExchangeRate("USD", null)),
                () -> assertEquals(new RateFeePolicy(new BigDecimal("0.01"), true), repository.getFeePolicy("vip")),
                () -> assertEquals(new RateFeePolicy(new BigDecimal("0.01"), false), repository.getFeePolicy("STANDARD"))
        );
    }

    @Test
    void callsTheKotlinExtensionAsAStaticJavaMethod() {
        assertEquals("[PROVIDER: FX-RISK-25]", RateRepositoryExtensionsKt.formattedHeader(new JavaRateRepository()));
    }

    @Test
    void callsStaticAndInstanceOverloadsWithoutCompanionAndPreservesOrder() throws Exception {
        try (var processor = new CurrencyRiskProcessor(new JavaRateRepository())) {
            List<ConversionRequest> requests = List.of(UNKNOWN, KNOWN);
            List<BigDecimal> standard = List.of(new BigDecimal("50.50"), new BigDecimal("92.9200"));
            List<BigDecimal> custom = List.of(new BigDecimal("126.2500"), new BigDecimal("92.9200"));
            BigDecimal fallback = new BigDecimal("2.50");

            assertEquals(standard, CurrencyRiskProcessor.convertBatchAsync(processor, requests).get(3, TimeUnit.SECONDS));
            assertEquals(standard, processor.convertBatchAsync(requests).get(3, TimeUnit.SECONDS));
            assertEquals(custom, CurrencyRiskProcessor.convertBatchAsync(processor, requests, fallback)
                    .get(3, TimeUnit.SECONDS));
            assertEquals(custom, processor.convertBatchAsync(requests, fallback).get(3, TimeUnit.SECONDS));
            assertEquals(custom, CurrencyRiskProcessor.convertBatchAsync(processor, requests, fallback, "VIP")
                    .get(3, TimeUnit.SECONDS));
            assertEquals(custom, processor.convertBatchAsync(requests, fallback, "VIP").get(3, TimeUnit.SECONDS));
        }
    }

    @Test
    void forwardsTheDefaultAndExplicitClientTier() throws Exception {
        var repository = new JavaRateRepository() {
            @Override
            public RateFeePolicy getFeePolicy(String clientTier) {
                RateFeePolicy policy = super.getFeePolicy(clientTier);
                return policy.isVip() ? new RateFeePolicy(BigDecimal.ZERO, true) : policy;
            }
        };

        try (var processor = new CurrencyRiskProcessor(repository)) {
            assertEquals(List.of(new BigDecimal("92.9200")),
                    CurrencyRiskProcessor.convertBatchAsync(processor, List.of(KNOWN)).get(3, TimeUnit.SECONDS));
            assertEquals(List.of(new BigDecimal("92.00")),
                    CurrencyRiskProcessor.convertBatchAsync(processor, List.of(KNOWN), BigDecimal.ONE, "VIP")
                            .get(3, TimeUnit.SECONDS));
        }
    }

    @Test
    void rejectsInvalidFallbackSynchronouslyAndAcceptsEmptyBatch() throws Exception {
        try (var processor = new CurrencyRiskProcessor(new JavaRateRepository())) {
            assertThrows(IllegalArgumentException.class,
                    () -> CurrencyRiskProcessor.convertBatchAsync(processor, List.of(KNOWN), BigDecimal.ZERO));
            assertThrows(IllegalArgumentException.class,
                    () -> processor.convertBatchAsync(List.of(KNOWN), new BigDecimal("-1")));
            assertEquals(List.of(), processor.convertBatchAsync(List.of()).get(3, TimeUnit.SECONDS));
        }
    }

    @Test
    void completesFutureExceptionallyAndCanProcessAnotherBatch() throws Exception {
        var failure = new IllegalStateException("Repository unavailable");
        var repository = new JavaRateRepository() {
            @Override
            public @Nullable BigDecimal findExchangeRate(String from, String to) {
                if ("JPY".equals(to)) {
                    throw failure;
                }
                return BigDecimal.ONE;
            }
        };

        try (var processor = new CurrencyRiskProcessor(repository)) {
            var failed = processor.convertBatchAsync(List.of(UNKNOWN));
            var wrapped = assertThrows(ExecutionException.class, () -> failed.get(3, TimeUnit.SECONDS));
            var cause = assertInstanceOf(IllegalStateException.class, wrapped.getCause());
            assertEquals(failure.getMessage(), cause.getMessage());
            assertEquals(List.of(new BigDecimal("101.00")),
                    processor.convertBatchAsync(List.of(KNOWN)).get(3, TimeUnit.SECONDS));
        }
    }

    @Test
    void performsLookupsInParallelOnVirtualThreads() throws Exception {
        var started = new CountDownLatch(3);
        var release = new CountDownLatch(1);
        var virtualLookups = new AtomicInteger();
        var repository = new JavaRateRepository() {
            @Override
            public @Nullable BigDecimal findExchangeRate(String from, String to) {
                if (Thread.currentThread().isVirtual()) {
                    virtualLookups.incrementAndGet();
                }
                started.countDown();
                awaitRelease(release);
                return BigDecimal.ONE;
            }
        };

        try (var processor = new CurrencyRiskProcessor(repository)) {
            var result = processor.convertBatchAsync(List.of(KNOWN, KNOWN, KNOWN));
            try {
                assertTrue(started.await(3, TimeUnit.SECONDS), "All lookups must start before any lookup returns");
                assertEquals(3, virtualLookups.get());
                assertFalse(result.isDone());
            } finally {
                release.countDown();
            }
            assertEquals(3, result.get(3, TimeUnit.SECONDS).size());
        }
    }

    @Test
    void repositoryPreservesTheInterruptAndReportsCancellation() throws Exception {
        var repository = new JavaRateRepository();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            executor.submit(() -> {
                Thread.currentThread().interrupt();
                var failure = assertThrows(CancellationException.class,
                        () -> repository.findExchangeRate("USD", "EUR"));
                assertInstanceOf(InterruptedException.class, failure.getCause());
                assertTrue(Thread.currentThread().isInterrupted());
            }).get(3, TimeUnit.SECONDS);
        }
    }

    @Test
    void cancellationFromJavaInterruptsBlockingLookup() throws Exception {
        var repository = new InterruptibleRepository();

        try (var processor = new CurrencyRiskProcessor(repository)) {
            var result = processor.convertBatchAsync(List.of(KNOWN));
            assertTrue(repository.started.await(3, TimeUnit.SECONDS));
            assertTrue(result.cancel(true));
            assertTrue(repository.interrupted.await(3, TimeUnit.SECONDS));
            assertThrows(CancellationException.class, result::join);
        }
    }

    @Test
    void closingTheProcessorCancelsActiveWorkAndRejectsNewCalls() throws Exception {
        var repository = new InterruptibleRepository();

        try (var processor = new CurrencyRiskProcessor(repository)) {
            var result = processor.convertBatchAsync(List.of(KNOWN));
            assertTrue(repository.started.await(3, TimeUnit.SECONDS));
            processor.close();

            assertTrue(repository.interrupted.await(3, TimeUnit.SECONDS));
            assertThrows(CancellationException.class, () -> result.get(3, TimeUnit.SECONDS));
            assertThrows(IllegalStateException.class, () -> processor.convertBatchAsync(List.of(KNOWN)));
        }
    }

    private static void awaitRelease(CountDownLatch release) {
        try {
            if (!release.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Lookup did not receive release signal");
            }
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Lookup interrupted", failure);
        }
    }

    private static final class InterruptibleRepository extends JavaRateRepository {
        private final CountDownLatch started = new CountDownLatch(1);
        private final CountDownLatch interrupted = new CountDownLatch(1);

        @Override
        public @Nullable BigDecimal findExchangeRate(String from, String to) {
            started.countDown();
            try {
                Thread.sleep(5_000);
                return BigDecimal.ONE;
            } catch (InterruptedException failure) {
                interrupted.countDown();
                Thread.currentThread().interrupt();
                var cancelled = new CancellationException("Lookup interrupted");
                cancelled.initCause(failure);
                throw cancelled;
            }
        }
    }
}
