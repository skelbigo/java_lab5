package ua.kpi.comsys.polyglot.kotlin

import java.math.BigDecimal
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.future.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runInterruptible
import ua.kpi.comsys.polyglot.java.ConversionRequest
import ua.kpi.comsys.polyglot.java.JavaRateRepository

class CurrencyRiskProcessor(
    private val repository: JavaRateRepository
) : AutoCloseable {
    private val loomDispatcher = Executors.newVirtualThreadPerTaskExecutor().asCoroutineDispatcher()
    private val javaScope = CoroutineScope(SupervisorJob() + loomDispatcher)

    suspend fun processBatchConversions(
        requests: List<ConversionRequest>,
        fallbackRate: BigDecimal,
        clientTier: String = "STANDARD"
    ): List<BigDecimal> = coroutineScope {
        validateFallbackRate(fallbackRate)
        check(javaScope.isActive) { "CurrencyRiskProcessor is closed" }

        val feePolicy = repository.getFeePolicy(clientTier)
        val feeMultiplier = BigDecimal.ONE.add(feePolicy.feePercent())

        requests.map { request ->
            async(loomDispatcher) {
                val rate: BigDecimal = runInterruptible {
                    repository.findExchangeRate(request.sourceCurrency(), request.targetCurrency())
                } ?: fallbackRate
                request.amount().multiply(rate).multiply(feeMultiplier)
            }
        }.awaitAll()
    }

    @JvmOverloads
    @Throws(IllegalArgumentException::class)
    fun convertBatchAsync(
        requests: List<ConversionRequest>,
        fallbackRate: BigDecimal = BigDecimal.ONE,
        clientTier: String = "STANDARD"
    ): CompletableFuture<List<BigDecimal>> {
        validateFallbackRate(fallbackRate)
        check(javaScope.isActive) { "CurrencyRiskProcessor is closed" }
        val snapshot = java.util.List.copyOf(requests)
        return javaScope.future {
            processBatchConversions(snapshot, fallbackRate, clientTier)
        }
    }

    override fun close() {
        javaScope.cancel()
        loomDispatcher.close()
    }

    private fun validateFallbackRate(fallbackRate: BigDecimal) {
        require(fallbackRate.signum() > 0) { "Fallback rate must be positive" }
    }

    companion object {
        @JvmStatic
        @JvmOverloads
        @Throws(IllegalArgumentException::class)
        fun convertBatchAsync(
            processor: CurrencyRiskProcessor,
            requests: List<ConversionRequest>,
            fallbackRate: BigDecimal = BigDecimal.ONE,
            clientTier: String = "STANDARD"
        ): CompletableFuture<List<BigDecimal>> =
            processor.convertBatchAsync(requests, fallbackRate, clientTier)
    }
}
