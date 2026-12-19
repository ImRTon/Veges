package tw.taipei.veges.data.repository

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test
import tw.taipei.veges.data.local.EstimateEntity
import tw.taipei.veges.domain.MarketBasis
import tw.taipei.veges.domain.PriceUnit

class PreferredLatestEstimateSelectionTest {
    @Test
    fun prefersCombinedBasisOverLaterCalculatedSingleMarketOnSameDate() {
        val combined = entity(
            basis = MarketBasis.TAIPEI_COMBINED,
            sourceDate = "2026-07-14",
            calculatedAt = "2026-07-14T08:00:00.001Z",
            price = "64.40",
        )
        val second = entity(
            basis = MarketBasis.TAIPEI_SECOND,
            sourceDate = "2026-07-14",
            calculatedAt = "2026-07-14T08:00:00.050Z",
            price = "71.20",
        )

        assertEquals(combined, selectPreferredLatestEstimate(listOf(second, combined)))
    }

    @Test
    fun prefersCombinedBasisEvenWhenSingleMarketHasNewerDate() {
        val combined = entity(
            basis = MarketBasis.TAIPEI_COMBINED,
            sourceDate = "2026-07-14",
            calculatedAt = "2026-07-14T08:00:00Z",
            price = "64.40",
        )
        val secondNewer = entity(
            basis = MarketBasis.TAIPEI_SECOND,
            sourceDate = "2026-07-15",
            calculatedAt = "2026-07-15T08:00:00Z",
            price = "113.00",
        )

        assertEquals(combined, selectPreferredLatestEstimate(listOf(secondNewer, combined)))
    }

    @Test
    fun fallsBackToTaipeiFirstThenSecondWhenCombinedMissing() {
        val first = entity(
            basis = MarketBasis.TAIPEI_FIRST,
            sourceDate = "2026-07-14",
            calculatedAt = "2026-07-14T08:00:00Z",
            price = "48.20",
        )
        val second = entity(
            basis = MarketBasis.TAIPEI_SECOND,
            sourceDate = "2026-07-14",
            calculatedAt = "2026-07-14T08:00:01Z",
            price = "55.00",
        )

        assertEquals(first, selectPreferredLatestEstimate(listOf(second, first)))
    }

    private fun entity(
        basis: MarketBasis,
        sourceDate: String,
        calculatedAt: String,
        price: String,
    ) = EstimateEntity(
        estimateId = "${basis.name}-$sourceDate",
        conceptId = "vegetable.cabbage",
        basis = basis,
        modelVersion = "test",
        sourceDate = LocalDate.parse(sourceDate),
        sourceDatesJson = "[\"$sourceDate\"]",
        calibrationCutoff = LocalDate.parse("2026-07-01"),
        estimatorApprovedOn = LocalDate.parse("2026-07-01"),
        formula = "test",
        pairedCalibrationPeriods = 0,
        calculatedAt = Instant.parse(calculatedAt),
        pointValue = BigDecimal(price),
        pointUnit = PriceUnit.NTD_PER_TAI_JIN,
        intervalLower = null,
        intervalUpper = null,
        confidence = null,
        unavailableReason = null,
        disclosureShortTag = "估算",
        disclosureFullLabel = "Taipei retail reference estimate",
    )
}
