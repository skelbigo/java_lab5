package ua.kpi.comsys.polyglot

import java.math.BigDecimal
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import ua.kpi.comsys.polyglot.java.ConversionRequest
import ua.kpi.comsys.polyglot.java.JavaRateRepository
import ua.kpi.comsys.polyglot.kotlin.CurrencyRiskProcessor
import ua.kpi.comsys.polyglot.kotlin.formattedHeader

@Timeout(5)
class CurrencyRiskProcessorTest {
    @Test
    fun `Kotlin calls the extension and suspending service with Java records`() {
        val repository = JavaRateRepository()
        val requests = listOf(
            ConversionRequest("EUR", "UAH", BigDecimal("2")),
            ConversionRequest("EUR", "CAD", BigDecimal("3"))
        )

        assertEquals("[PROVIDER: FX-RISK-25]", repository.formattedHeader())
        CurrencyRiskProcessor(repository).use { processor ->
            val results = runBlocking {
                processor.processBatchConversions(requests, BigDecimal("4"))
            }
            assertEquals(listOf(BigDecimal("91.3040"), BigDecimal("12.12")), results)
        }
    }
}
