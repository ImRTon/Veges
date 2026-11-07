package tw.taipei.veges.domain

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RetailCalibrationRegressionTest {
    private val today = LocalDate.parse("2026-08-27")

    @Test
    fun beanSproutDefaultCategoryFormulaMaps7Point5WholesaleTo25Retail() {
        val params = RetailCalibrationRegression.parametersForConcept(
            conceptId = ProduceConceptId("vegetable.moa.sx1"),
            category = ProduceCategory.VEGETABLE,
            commodityCodes = listOf("SX1"),
            referenceDate = today,
        )

        assertEquals(BigDecimal("2.0"), params.slopeK)
        assertEquals(BigDecimal("10.0"), params.interceptC)
        assertEquals(
            BigDecimal("25.00"),
            params.estimateFromWholesaleTaiJin(BigDecimal("7.5")),
        )
    }

    @Test
    fun weightPurchaseConvertsGramsAndKilogramsToNtdPerTaiJin() {
        val sampleFromGrams = RetailCalibrationSample.fromWeightPurchase(
            conceptId = ProduceConceptId("vegetable.moa.sx1"),
            group = ProduceMarkupGroup.SPROUT,
            observedOn = today,
            wholesaleNtdPerTaiJin = BigDecimal("7.5"),
            paidTotalNtd = BigDecimal("15"),
            weightAmount = BigDecimal("300"),
            weightUnit = RetailWeightUnit.GRAM,
        )

        assertEquals(BigDecimal("30.00000000"), sampleFromGrams?.retailNtdPerTaiJin)
    }

    @Test
    fun twoTierRidgeRegressionRefinesIndividualConceptWhileSharingGroupSignal() {
        val mungBeanSprout = ProduceConceptId("vegetable.moa.sx1")
        val soyBeanSprout = ProduceConceptId("vegetable.moa.sx2")
        val samples = listOf(
            RetailCalibrationSample(
                conceptId = mungBeanSprout,
                group = ProduceMarkupGroup.SPROUT,
                observedOn = today.minusDays(2),
                wholesaleNtdPerTaiJin = BigDecimal("7.5"),
                retailNtdPerTaiJin = BigDecimal("28.0"),
            ),
            RetailCalibrationSample(
                conceptId = mungBeanSprout,
                group = ProduceMarkupGroup.SPROUT,
                observedOn = today.minusDays(1),
                wholesaleNtdPerTaiJin = BigDecimal("10.0"),
                retailNtdPerTaiJin = BigDecimal("33.0"),
            ),
            // Outlier typo (e.g. 280 instead of 28) is dampened by Huber IRLS.
            RetailCalibrationSample(
                conceptId = mungBeanSprout,
                group = ProduceMarkupGroup.SPROUT,
                observedOn = today,
                wholesaleNtdPerTaiJin = BigDecimal("7.5"),
                retailNtdPerTaiJin = BigDecimal("280.0"),
            ),
        )

        val mungParams = RetailCalibrationRegression.parametersForConcept(
            conceptId = mungBeanSprout,
            category = ProduceCategory.VEGETABLE,
            commodityCodes = listOf("SX1"),
            samples = samples,
            referenceDate = today,
        )
        val soyParams = RetailCalibrationRegression.parametersForConcept(
            conceptId = soyBeanSprout,
            category = ProduceCategory.VEGETABLE,
            commodityCodes = listOf("SX2"),
            samples = samples,
            referenceDate = today,
        )

        val mungEstimate = mungParams.estimateFromWholesaleTaiJin(BigDecimal("7.5"))
        val soyEstimate = soyParams.estimateFromWholesaleTaiJin(BigDecimal("7.5"))

        // Mung bean sprout moves upward from 25 toward ~28, without being blown up by the 280 outlier.
        assertTrue(mungEstimate > BigDecimal("25.50") && mungEstimate < BigDecimal("40.00"))
        // Unreported soy bean sprout in the same sprout group gets a gentler upward adjustment.
        assertTrue(soyEstimate > BigDecimal("25.00") && soyEstimate < mungEstimate)
    }
}
