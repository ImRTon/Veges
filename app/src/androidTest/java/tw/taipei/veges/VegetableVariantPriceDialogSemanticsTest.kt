package tw.taipei.veges

import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import tw.taipei.veges.designsystem.VegesTheme
import tw.taipei.veges.detail.DetailScreen
import tw.taipei.veges.detail.DetailUiState
import tw.taipei.veges.domain.MarketBasis
import tw.taipei.veges.domain.OfficialCommodityCode
import tw.taipei.veges.domain.PriceUnit
import tw.taipei.veges.domain.ProduceCategory
import tw.taipei.veges.domain.ProduceConcept
import tw.taipei.veges.domain.ProduceConceptId
import tw.taipei.veges.domain.ScaledPrice
import tw.taipei.veges.domain.VariantMarketPrice

@RunWith(AndroidJUnit4::class)
class VegetableVariantPriceDialogSemanticsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun referenceBlockOpensVarietyEstimatesWithDatesAndDismisses() {
        showDetail(
            listOf(
                variant("LA1", "初秋", "16.25"),
                variant("LA2", "改良種", "23.456"),
                variant("LA3", "其他", null),
            ),
        )
        composeRule.onAllNodesWithText("初秋").assertCountEquals(0)
        openPrices()
        composeRule.onNodeWithText("高麗菜各品種參考價").assertIsDisplayed()
        composeRule.onNodeWithText("台北合併・元 / 台斤").assertIsDisplayed()
        composeRule.onNodeWithText("初秋").assertIsDisplayed()
        composeRule.onNodeWithText("34.25").assertIsDisplayed()
        composeRule.onNodeWithText("改良種").assertIsDisplayed()
        composeRule.onNodeWithText("47.22").assertIsDisplayed()
        composeRule.onNodeWithText("其他").assertIsDisplayed()
        composeRule.onNodeWithText("目前無行情").assertIsDisplayed()
        composeRule.onNode(hasText("—") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        composeRule.onAllNodesWithText("行情日期 2026/10/2").assertCountEquals(2)
        composeRule.onAllNodesWithText("LA1", substring = true).assertCountEquals(0)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        File(context.getExternalFilesDir(null), "vegetable-variant-prices.png").outputStream().use {
            composeRule.onNode(isDialog()).captureToImage().asAndroidBitmap()
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }

        composeRule.onNodeWithText("關閉").performClick()
        composeRule.onAllNodesWithText("高麗菜各品種參考價").assertCountEquals(0)
        openPrices()
        pressBack()
        composeRule.onAllNodesWithText("高麗菜各品種參考價").assertCountEquals(0)
    }

    @Test
    fun singleVarietyUsesTheSelectedMarket() {
        val state = mutableStateOf(
            DetailUiState(
                concept = cabbage(),
                selectedBasis = MarketBasis.TAIPEI_FIRST,
                variantPrices = listOf(variant("LA1", "初秋", "16.25", MarketBasis.TAIPEI_FIRST)),
            ),
        )
        composeRule.setContent {
            VegesTheme {
                DetailScreen(
                    state = state.value,
                    onBasisSelected = { basis ->
                        state.value = state.value.copy(
                            selectedBasis = basis,
                            variantPrices = listOf(variant("LA1", "初秋", "20", basis)),
                        )
                    },
                    onToggleTracked = {},
                    onToggleMethodology = {},
                )
            }
        }
        openPrices()
        composeRule.onNodeWithText("台北一・元 / 台斤").assertIsDisplayed()
        composeRule.onNodeWithText("34.25").assertIsDisplayed()
        composeRule.onNodeWithText("關閉").performClick()
        composeRule.onNodeWithText("台北二").performScrollTo().performClick()
        openPrices()
        composeRule.onNodeWithText("台北二・元 / 台斤").assertIsDisplayed()
        composeRule.onNodeWithText("41.00").assertIsDisplayed()
    }

    @Test
    fun missingVarietyDataShowsAnEmptyState() {
        showDetail(emptyList())
        openPrices()
        composeRule.onNodeWithText("目前無品種行情").assertIsDisplayed()
        composeRule.onNodeWithText("關閉").performClick()
        composeRule.onAllNodesWithText("目前無品種行情").assertCountEquals(0)
    }

    @Test
    fun previousMarketPricesAreNotShownUnderTheSelectedMarket() {
        showDetail(listOf(variant("LA1", "初秋", "16.25", MarketBasis.TAIPEI_FIRST)))
        openPrices()
        composeRule.onNodeWithText("台北合併・元 / 台斤").assertIsDisplayed()
        composeRule.onNodeWithText("目前無品種行情").assertIsDisplayed()
        composeRule.onAllNodesWithText("34.25").assertCountEquals(0)
    }

    @Test
    fun allVarietiesRemainReachableInALongList() {
        showDetail((1..20).map { variant("LA$it", "品種 $it", it.toString()) })
        openPrices()
        composeRule.onNodeWithTag("variant-price-list").performScrollToNode(hasText("品種 20"))
        composeRule.onNodeWithText("品種 20").assertIsDisplayed()
        composeRule.onNodeWithText("41.00").assertIsDisplayed()
        composeRule.onNodeWithText("關閉").assertIsDisplayed()
    }

    private fun showDetail(prices: List<VariantMarketPrice>) {
        composeRule.setContent {
            VegesTheme {
                DetailScreen(
                    state = DetailUiState(concept = cabbage(), variantPrices = prices),
                    onBasisSelected = {},
                    onToggleTracked = {},
                    onToggleMethodology = {},
                )
            }
        }
    }

    private fun openPrices() {
        composeRule.onNodeWithTag("market-reference-price").performScrollTo().performClick()
    }

    private fun cabbage() = ProduceConcept(
        id = ProduceConceptId("vegetable.cabbage"),
        householdName = "高麗菜",
        aliases = emptyList(),
        category = ProduceCategory.VEGETABLE,
        published = true,
        illustrationAsset = null,
        officialVariants = emptyList(),
    )

    private fun variant(
        code: String,
        name: String,
        amount: String?,
        basis: MarketBasis = MarketBasis.TAIPEI_COMBINED,
    ) = VariantMarketPrice(
        commodityCode = OfficialCommodityCode(code),
        officialName = "高麗菜-$name",
        basis = basis,
        observedOn = amount?.let { LocalDate.parse("2026-10-02") },
        wholesaleAverage = amount?.let { ScaledPrice(BigDecimal(it), PriceUnit.NTD_PER_TAI_JIN) },
        volumeKg = amount?.let { BigDecimal("100") },
    )
}
