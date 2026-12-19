package tw.taipei.veges.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.lifecycle.HiltViewModel
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import tw.taipei.veges.domain.Estimate
import tw.taipei.veges.domain.HomeItem
import tw.taipei.veges.domain.HomeRepository
import tw.taipei.veges.domain.MarketBasis
import tw.taipei.veges.domain.MarketItem
import tw.taipei.veges.domain.MarketPriceSurgeOutlook
import tw.taipei.veges.domain.MarketShockRepository
import tw.taipei.veges.domain.PriceRefresh
import tw.taipei.veges.domain.PriceRefreshKind
import tw.taipei.veges.domain.PriceRefreshOutcome
import tw.taipei.veges.domain.PriceSurgePredictor
import tw.taipei.veges.domain.PriceUnit
import tw.taipei.veges.domain.ProductionAreaWeatherRisk
import tw.taipei.veges.domain.ProductionAreaWeatherRiskEvaluator
import tw.taipei.veges.domain.ProduceCategory
import tw.taipei.veges.domain.ProduceConcept
import tw.taipei.veges.domain.ProduceConceptId
import tw.taipei.veges.domain.ProduceRepository
import tw.taipei.veges.domain.ScaledPrice
import tw.taipei.veges.domain.UnavailableReason
import tw.taipei.veges.domain.averageChangePercent

data class HomeUiState(
    val tracked: List<HomeItem> = emptyList(),
    val isTrackedLoaded: Boolean = true,
    val decliners: List<MarketItem> = emptyList(),
    val declinerLookbackDays: Int = 7,
    val declinerEligibleCount: Int = 0,
    val marketPriceSurgeOutlook: MarketPriceSurgeOutlook? = null,
    val productionAreaWeatherRisk: ProductionAreaWeatherRisk? = null,
    val predictionEligibleCount: Int = 0,
    val priceRefresh: PriceRefresh = PriceRefresh(),
    val latestPriceDate: LocalDate? = null,
    val manualRefreshPending: Boolean = false,
)

private data class TrackedRefreshAndOrder(
    val tracked: List<HomeItem>,
    val priceRefresh: PriceRefresh,
    val manualPending: Boolean,
    val savedOrder: List<String>,
)

private data class MarketSummary(
    val decliners: List<MarketItem> = emptyList(),
    val declinerLookbackDays: Int = 7,
    val declinerEligibleCount: Int = 0,
    val marketPriceSurgeOutlook: MarketPriceSurgeOutlook? = null,
    val productionAreaWeatherRisk: ProductionAreaWeatherRisk? = null,
    val predictionEligibleCount: Int = 0,
    val latestPriceDate: LocalDate? = null,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: HomeRepository,
    produceRepository: ProduceRepository,
    private val marketShockRepository: MarketShockRepository,
    private val orderStore: HomeOrderStore,
) : ViewModel() {
    private val declinerLookbackDays = MutableStateFlow(7)
    private val predictor = PriceSurgePredictor()
    private val refreshNotices = Channel<PriceRefreshOutcome>(Channel.BUFFERED)
    val refreshNotice = refreshNotices.receiveAsFlow()
    private var manualRefreshAfterVersion: Long? = null
    private var manualRefreshTimeoutJob: Job? = null
    private val manualRefreshPending = MutableStateFlow(false)
    private val productionAreaWeatherRiskEvaluator = ProductionAreaWeatherRiskEvaluator()
    private val vegetableMarket = produceRepository.observeMarket(ProduceCategory.VEGETABLE)
    private val allProduceMarket = combine(
        vegetableMarket,
        produceRepository.observeMarket(ProduceCategory.FRUIT),
    ) { vegetables, fruit ->
        vegetables + fruit
    }
    private val savedOrder = MutableStateFlow(orderStore.load())
    private val initialTracked = orderStore.loadSnapshot().orderedBySavedIds(savedOrder.value)
    private val trackedAndRefresh = combine(
        repository.observeHome(),
        repository.observePriceRefresh(),
        manualRefreshPending,
    ) { tracked, priceRefresh, manualPending ->
        Triple(tracked, priceRefresh, manualPending)
    }
    private val trackedRefreshAndOrder = combine(trackedAndRefresh, savedOrder) {
        (tracked, priceRefresh, manualPending), savedOrder ->
        TrackedRefreshAndOrder(
            tracked = tracked.orderedBySavedIds(savedOrder),
            priceRefresh = priceRefresh,
            manualPending = manualPending,
            savedOrder = savedOrder,
        )
    }.onEach { (orderedTracked, _, _, _) ->
        orderStore.saveSnapshot(orderedTracked)
    }
    private val marketSummary = combine(
        vegetableMarket,
        allProduceMarket,
        declinerLookbackDays,
        marketShockRepository.signals,
    ) { vegetables, allProduce, lookbackDays, shockSignals ->
        val ranked = vegetables.mapNotNull { item ->
            item.averageChangePercent(lookbackDays)?.let { change -> item to change }
        }
        val predictionEvaluation = predictor.evaluate(allProduce, shockSignals)
        val productionAreaWeatherRisk = productionAreaWeatherRiskEvaluator.evaluate(shockSignals)
        MarketSummary(
            decliners = ranked
                .filter { (_, change) -> change.signum() < 0 }
                .sortedBy { (_, change) -> change }
                .take(10)
                .map { (item, _) -> item },
            declinerLookbackDays = lookbackDays,
            declinerEligibleCount = ranked.size,
            marketPriceSurgeOutlook = predictionEvaluation.marketOutlook,
            productionAreaWeatherRisk = productionAreaWeatherRisk,
            predictionEligibleCount = predictionEvaluation.eligibleItemCount,
            latestPriceDate = allProduce.asSequence()
                .mapNotNull { item ->
                    item.latestEstimate?.takeIf { it.point != null }
                        ?.wholesaleSourceDates?.maxOrNull()
                }
                .maxOrNull(),
        )
    }
        .flowOn(Dispatchers.Default)
        .onStart { emit(MarketSummary(declinerLookbackDays = declinerLookbackDays.value)) }

    val state: StateFlow<HomeUiState> = combine(
        trackedRefreshAndOrder,
        marketSummary,
    ) { (orderedTracked, priceRefresh, manualPending, _), market ->
        HomeUiState(
            tracked = orderedTracked,
            isTrackedLoaded = true,
            decliners = market.decliners,
            declinerLookbackDays = market.declinerLookbackDays,
            declinerEligibleCount = market.declinerEligibleCount,
            marketPriceSurgeOutlook = market.marketPriceSurgeOutlook,
            productionAreaWeatherRisk = market.productionAreaWeatherRisk,
            predictionEligibleCount = market.predictionEligibleCount,
            priceRefresh = priceRefresh,
            manualRefreshPending = manualPending,
            latestPriceDate = listOfNotNull(
                market.latestPriceDate,
                orderedTracked.latestTrackedPriceDate(),
            ).maxOrNull(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(
            tracked = initialTracked,
            isTrackedLoaded = initialTracked.isNotEmpty(),
            latestPriceDate = initialTracked.latestTrackedPriceDate(),
        ),
    )

    init {
        viewModelScope.launch {
            repository.observePriceRefresh().collect { refresh ->
                val requestedAfter = manualRefreshAfterVersion ?: return@collect
                if (refresh.isRunning && refresh.kind == PriceRefreshKind.LATEST) {
                    scheduleManualRefreshStallTimeout()
                }
                if (!refresh.isRunning && refresh.kind == PriceRefreshKind.LATEST &&
                    refresh.completionVersion > requestedAfter
                ) {
                    manualRefreshAfterVersion = null
                    manualRefreshPending.value = false
                    manualRefreshTimeoutJob?.cancel()
                    refresh.outcome?.let { refreshNotices.send(it) }
                }
            }
        }
        viewModelScope.launch { marketShockRepository.refresh() }
    }

    fun refresh() {
        if (manualRefreshAfterVersion != null) return
        manualRefreshAfterVersion = repository.observePriceRefresh().value.completionVersion
        manualRefreshPending.value = true
        scheduleManualRefreshStallTimeout()
        viewModelScope.launch {
            val enqueued = try {
                repository.requestRefresh()
            } catch (failure: Exception) {
                false
            }
            if (!enqueued) {
                manualRefreshAfterVersion = null
                manualRefreshPending.value = false
                manualRefreshTimeoutJob?.cancel()
                refreshNotices.send(PriceRefreshOutcome.FAILED)
            }
        }
        viewModelScope.launch { marketShockRepository.refresh() }
    }

    private fun scheduleManualRefreshStallTimeout() {
        manualRefreshTimeoutJob?.cancel()
        manualRefreshTimeoutJob = viewModelScope.launch {
            delay(MANUAL_REFRESH_WAIT_LIMIT_MILLIS)
            if (manualRefreshAfterVersion != null) {
                manualRefreshAfterVersion = null
                manualRefreshPending.value = false
                refreshNotices.send(PriceRefreshOutcome.FAILED)
            }
        }
    }

    fun setDeclinerLookbackDays(value: Int) {
        if (value in DECLINER_LOOKBACK_OPTIONS) {
            declinerLookbackDays.value = value
        }
    }

    fun moveTrackedItem(draggedConceptId: String, targetConceptId: String) {
        val currentTracked = state.value.tracked
        val reorderedIds = currentTracked
            .orderedBySavedIds(savedOrder.value)
            .map { it.concept.id.value }
            .move(draggedConceptId, targetConceptId)
            ?: return
        orderStore.save(reorderedIds)
        orderStore.saveSnapshot(currentTracked.orderedBySavedIds(reorderedIds))
        savedOrder.value = reorderedIds
    }

    private companion object {
        val DECLINER_LOOKBACK_OPTIONS = setOf(1, 3, 7, 14, 30)
        const val MANUAL_REFRESH_WAIT_LIMIT_MILLIS = 30_000L
    }
}

class HomeOrderStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun load(): List<String> = preferences.getString(ORDER_KEY, null)
        ?.lineSequence()
        ?.filter(String::isNotBlank)
        ?.toList()
        .orEmpty()

    fun save(conceptIds: List<String>) {
        preferences.edit()
            .putString(ORDER_KEY, conceptIds.joinToString("\n"))
            .apply()
    }

    fun loadSnapshot(): List<HomeItem> =
        decodeHomeSnapshot(preferences.getString(SNAPSHOT_KEY, null))

    fun saveSnapshot(items: List<HomeItem>) {
        preferences.edit()
            .putString(SNAPSHOT_KEY, encodeHomeSnapshot(items))
            .apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "home-order"
        const val ORDER_KEY = "tracked-concepts"
        const val SNAPSHOT_KEY = "tracked-snapshot-v1"
    }
}

internal fun List<HomeItem>.latestTrackedPriceDate(): LocalDate? = asSequence()
    .mapNotNull { item ->
        item.latestEstimate?.takeIf { it.point != null }
            ?.wholesaleSourceDates?.maxOrNull()
    }
    .maxOrNull()

internal fun encodeHomeSnapshot(items: List<HomeItem>): String =
    items.joinToString("\n") { item ->
        val latest = item.latestEstimate
        val previous = item.previousEstimate
        listOf(
            item.concept.id.value.sanitizeSnapshotField(),
            item.concept.householdName.sanitizeSnapshotField(),
            item.concept.category.name,
            item.concept.illustrationAsset.orEmpty().sanitizeSnapshotField(),
            latest?.point?.amount?.toPlainString().orEmpty(),
            previous?.point?.amount?.toPlainString().orEmpty(),
            latest?.wholesaleSourceDates?.maxOrNull()?.toString().orEmpty(),
            (latest?.basis ?: MarketBasis.TAIPEI_COMBINED).name,
            item.activeAlertCount.toString(),
            item.unavailableReason?.name.orEmpty(),
        ).joinToString("\t")
    }

internal fun decodeHomeSnapshot(raw: String?): List<HomeItem> {
    if (raw.isNullOrBlank()) return emptyList()
    return raw.lineSequence()
        .filter(String::isNotBlank)
        .mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size < 10) return@mapNotNull null
            val conceptId = parts[0].takeIf(String::isNotBlank) ?: return@mapNotNull null
            val householdName = parts[1].takeIf(String::isNotBlank) ?: return@mapNotNull null
            val category = runCatching { ProduceCategory.valueOf(parts[2]) }.getOrNull()
                ?: return@mapNotNull null
            val illustrationAsset = parts[3].takeIf(String::isNotBlank)
            val latestAmount = parts[4].takeIf(String::isNotBlank)?.toBigDecimalOrNull()
            val previousAmount = parts[5].takeIf(String::isNotBlank)?.toBigDecimalOrNull()
            val latestDate = parts[6].takeIf(String::isNotBlank)?.let {
                runCatching { LocalDate.parse(it) }.getOrNull()
            }
            val basis = runCatching { MarketBasis.valueOf(parts[7]) }
                .getOrDefault(MarketBasis.TAIPEI_COMBINED)
            val activeAlertCount = parts[8].toIntOrNull() ?: 0
            val unavailableReason = parts[9].takeIf(String::isNotBlank)?.let {
                runCatching { UnavailableReason.valueOf(it) }.getOrNull()
            }
            val produceConceptId = ProduceConceptId(conceptId)
            val latestEstimate = if (latestAmount != null || latestDate != null) {
                val fallbackDate = latestDate ?: LocalDate.ofEpochDay(0)
                Estimate(
                    conceptId = produceConceptId,
                    basis = basis,
                    modelVersion = "cached",
                    wholesaleSourceDates = listOfNotNull(latestDate),
                    calibrationCutoff = fallbackDate,
                    calculatedAt = Instant.EPOCH,
                    point = latestAmount?.let { ScaledPrice(it, PriceUnit.NTD_PER_TAI_JIN) },
                    intervalLower = null,
                    intervalUpper = null,
                    confidence = null,
                    unavailableReason = unavailableReason,
                )
            } else {
                null
            }
            val previousEstimate = previousAmount?.let { amount ->
                val fallbackDate = (latestDate ?: LocalDate.ofEpochDay(0)).minusDays(1)
                Estimate(
                    conceptId = produceConceptId,
                    basis = basis,
                    modelVersion = "cached",
                    wholesaleSourceDates = listOf(fallbackDate),
                    calibrationCutoff = fallbackDate,
                    calculatedAt = Instant.EPOCH,
                    point = ScaledPrice(amount, PriceUnit.NTD_PER_TAI_JIN),
                    intervalLower = null,
                    intervalUpper = null,
                    confidence = null,
                    unavailableReason = null,
                )
            }
            HomeItem(
                concept = ProduceConcept(
                    id = produceConceptId,
                    householdName = householdName,
                    aliases = emptyList(),
                    category = category,
                    published = true,
                    illustrationAsset = illustrationAsset,
                    officialVariants = emptyList(),
                ),
                latestEstimate = latestEstimate,
                previousEstimate = previousEstimate,
                activeAlertCount = activeAlertCount,
                unavailableReason = unavailableReason,
            )
        }
        .toList()
}

private fun String.sanitizeSnapshotField(): String =
    replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

internal fun List<HomeItem>.orderedBySavedIds(savedIds: List<String>): List<HomeItem> {
    if (savedIds.isEmpty()) return this
    val order = savedIds.withIndex().associate { (index, id) -> id to index }
    return withIndex()
        .sortedWith(
            compareBy<IndexedValue<HomeItem>>(
                { order[it.value.concept.id.value] ?: Int.MAX_VALUE },
                IndexedValue<HomeItem>::index,
            ),
        )
        .map(IndexedValue<HomeItem>::value)
}

internal fun List<String>.move(draggedId: String, targetId: String): List<String>? {
    val fromIndex = indexOf(draggedId)
    val targetIndex = indexOf(targetId)
    if (fromIndex == -1 || targetIndex == -1 || fromIndex == targetIndex) return null
    return toMutableList().apply {
        add(targetIndex, removeAt(fromIndex))
    }
}
