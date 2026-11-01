package tw.taipei.veges.home

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tw.taipei.veges.domain.Estimate
import tw.taipei.veges.domain.HomeItem
import tw.taipei.veges.domain.MarketBasis
import tw.taipei.veges.domain.PriceUnit
import tw.taipei.veges.domain.ProduceCategory
import tw.taipei.veges.domain.ProduceConcept
import tw.taipei.veges.domain.ProduceConceptId
import tw.taipei.veges.domain.ScaledPrice
import tw.taipei.veges.domain.previousChangePercent

class HomeOrderTest {
    @Test
    fun movePlacesDraggedItemAtTargetPosition() {
        assertEquals(listOf("b", "c", "a"), listOf("a", "b", "c").move("a", "c"))
        assertEquals(listOf("c", "a", "b"), listOf("a", "b", "c").move("c", "a"))
    }

    @Test
    fun moveIgnoresUnknownOrSameTarget() {
        assertNull(listOf("a", "b").move("missing", "b"))
        assertNull(listOf("a", "b").move("a", "a"))
    }

    @Test
    fun savedOrderKeepsNewTrackedItemsAtTheEnd() {
        val items = listOf(homeItem("a"), homeItem("b"), homeItem("new"))

        assertEquals(
            listOf("b", "a", "new"),
            items.orderedBySavedIds(listOf("b", "a")).map { it.concept.id.value },
        )
    }

    @Test
    fun snapshotRoundTripPreservesTrackedDisplayStateForInstantStartup() {
        val items = listOf(
            HomeItem(
                concept = ProduceConcept(
                    id = ProduceConceptId("vegetable.cabbage"),
                    householdName = "高麗菜",
                    aliases = emptyList(),
                    category = ProduceCategory.VEGETABLE,
                    published = true,
                    illustrationAsset = "illustrations/catalog/vegetable-cabbage.webp",
                    officialVariants = emptyList(),
                ),
                latestEstimate = Estimate(
                    conceptId = ProduceConceptId("vegetable.cabbage"),
                    basis = MarketBasis.TAIPEI_COMBINED,
                    modelVersion = "v1",
                    wholesaleSourceDates = listOf(LocalDate.parse("2026-09-29")),
                    calibrationCutoff = LocalDate.parse("2026-07-26"),
                    calculatedAt = Instant.parse("2026-09-29T08:00:00Z"),
                    point = ScaledPrice(BigDecimal("36.0"), PriceUnit.NTD_PER_TAI_JIN),
                    intervalLower = null,
                    intervalUpper = null,
                    confidence = null,
                    unavailableReason = null,
                ),
                previousEstimate = Estimate(
                    conceptId = ProduceConceptId("vegetable.cabbage"),
                    basis = MarketBasis.TAIPEI_COMBINED,
                    modelVersion = "v1",
                    wholesaleSourceDates = listOf(LocalDate.parse("2026-09-28")),
                    calibrationCutoff = LocalDate.parse("2026-07-26"),
                    calculatedAt = Instant.parse("2026-09-28T08:00:00Z"),
                    point = ScaledPrice(BigDecimal("30.0"), PriceUnit.NTD_PER_TAI_JIN),
                    intervalLower = null,
                    intervalUpper = null,
                    confidence = null,
                    unavailableReason = null,
                ),
                activeAlertCount = 2,
                unavailableReason = null,
            ),
        )

        val restored = decodeHomeSnapshot(encodeHomeSnapshot(items))

        assertEquals(1, restored.size)
        val item = restored.single()
        assertEquals("vegetable.cabbage", item.concept.id.value)
        assertEquals("高麗菜", item.concept.householdName)
        assertEquals("illustrations/catalog/vegetable-cabbage.webp", item.concept.illustrationAsset)
        assertEquals(BigDecimal("36.0"), item.latestEstimate?.point?.amount)
        assertEquals(0, BigDecimal("20").compareTo(item.previousChangePercent()))
        assertEquals(LocalDate.parse("2026-09-29"), restored.latestTrackedPriceDate())
        assertEquals(2, item.activeAlertCount)
    }

    private fun homeItem(id: String) = HomeItem(
        concept = ProduceConcept(
            id = ProduceConceptId(id),
            householdName = id,
            aliases = emptyList(),
            category = ProduceCategory.VEGETABLE,
            published = true,
            illustrationAsset = null,
            officialVariants = emptyList(),
        ),
        latestEstimate = null,
        unavailableReason = null,
    )
}
