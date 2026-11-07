package tw.taipei.veges.domain

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EstimationMathTest {
    @Test
    fun weightedMedianIgnoresMinorityPremiumVariety() {
        // The common variety dominates volume; the imported premium one is a small share.
        val values = listOf(
            BigDecimal("80") to BigDecimal("700"),
            BigDecimal("90") to BigDecimal("200"),
            BigDecimal("400") to BigDecimal("100"),
        )

        assertEquals(BigDecimal("80.00000000"), EstimationMath.weightedMedian(values))
        assertEquals(BigDecimal("114.00000000"), EstimationMath.weightedAverage(values))
    }

    @Test
    fun weightedMedianAveragesNeighboursOnExactHalf() {
        val values = listOf(
            BigDecimal("60") to BigDecimal("50"),
            BigDecimal("40") to BigDecimal("50"),
        )

        assertEquals(BigDecimal("50.00000000"), EstimationMath.weightedMedian(values))
    }

    @Test
    fun weightedMedianRejectsEmptyOrNonPositiveWeights() {
        assertEquals(null, EstimationMath.weightedMedian(emptyList()))
        assertEquals(null, EstimationMath.weightedMedian(listOf(BigDecimal("10") to BigDecimal.ZERO)))
    }

    @Test
    fun normalizesKilogramToTaiJinWithDecimalRounding() {
        assertEquals(BigDecimal("16.67"), EstimationMath.kilogramsToTaiJin(BigDecimal("10")))
    }

    @Test
    fun combinesSameDateMarketsByTransactionVolume() {
        val result = combineTaipeiWholesale(
            first = MarketWholesaleInput(
                MarketBasis.TAIPEI_FIRST,
                LocalDate.parse("2026-07-14"),
                BigDecimal("40"), BigDecimal("30"), BigDecimal("50"), BigDecimal("100"),
            ),
            second = MarketWholesaleInput(
                MarketBasis.TAIPEI_SECOND,
                LocalDate.parse("2026-07-14"),
                BigDecimal("60"), BigDecimal("50"), BigDecimal("70"), BigDecimal("300"),
            ),
        )

        assertEquals(BigDecimal("55.00000000"), (result as CombinedWholesaleResult.Success).averageNtdPerKg)
        assertEquals(BigDecimal("400"), result.volumeKg)
    }

    @Test
    fun combinedBasisDoesNotSubstituteMissingMarket() {
        val result = combineTaipeiWholesale(null, null)

        assertTrue(result is CombinedWholesaleResult.Unavailable)
        assertEquals(UnavailableReason.MISSING_SOURCE_DATA, (result as CombinedWholesaleResult.Unavailable).reason)
    }
}
