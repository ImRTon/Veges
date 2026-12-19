package tw.taipei.veges.data.sync

import java.math.BigDecimal
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import tw.taipei.veges.data.estimation.TemporaryFactorArtifactLoader
import tw.taipei.veges.data.local.EstimateEntity
import tw.taipei.veges.data.local.SourceObservationEntity
import tw.taipei.veges.data.local.TaxonomyConceptWithDetails
import tw.taipei.veges.data.local.VegesDatabase
import tw.taipei.veges.data.repository.toEntity
import tw.taipei.veges.domain.EmptyRetailCalibrationRepository
import tw.taipei.veges.domain.EstimationMath
import tw.taipei.veges.domain.EstimatorFeatureSet
import tw.taipei.veges.domain.EstimatorRegistry
import tw.taipei.veges.domain.MarketBasis
import tw.taipei.veges.domain.PriceUnit
import tw.taipei.veges.domain.ProduceConceptId
import tw.taipei.veges.domain.RetailCalibrationRegression
import tw.taipei.veges.domain.RetailCalibrationRepository
import tw.taipei.veges.domain.RuntimeEstimateResult

fun interface EstimateRefreshCoordinator {
    suspend fun calculateNewEstimates(): List<EstimateEntity>

    suspend fun calculateNewEstimates(onProgress: (Float) -> Unit): List<EstimateEntity> =
        calculateNewEstimates()
}

class RoomTemporaryFactorEstimateRefreshCoordinator @Inject constructor(
    private val database: VegesDatabase,
    private val artifactLoader: TemporaryFactorArtifactLoader,
    private val clock: Clock,
    private val calibrationRepository: RetailCalibrationRepository,
) : EstimateRefreshCoordinator {
    constructor(
        database: VegesDatabase,
        artifactLoader: TemporaryFactorArtifactLoader,
        clock: Clock,
    ) : this(
        database = database,
        artifactLoader = artifactLoader,
        clock = clock,
        calibrationRepository = EmptyRetailCalibrationRepository,
    )

    override suspend fun calculateNewEstimates(): List<EstimateEntity> =
        calculateNewEstimates(onProgress = {})

    override suspend fun calculateNewEstimates(
        onProgress: (Float) -> Unit,
    ): List<EstimateEntity> {
        val artifact = artifactLoader.load()
        val registry = EstimatorRegistry(clock = clock)
        val userSamples = calibrationRepository.allReports().map { it.toSample() }
        val today = LocalDate.now(clock)
        val concepts = database.taxonomyDao().publishedConceptsWithDetails()
        val recentObservations = database.sourceDao().validWholesaleObservationsSince(
            from = today.minusDays(OBSERVATION_LOOKBACK_DAYS),
        )
        val observationsByMarketAndCode = recentObservations.groupBy { it.market to it.commodityCode }
        val totalConcepts = concepts.size.coerceAtLeast(1)
        val estimates = concepts.flatMapIndexed { index, concept ->
            val conceptId = ProduceConceptId(concept.concept.stableId)
            val linearParams = RetailCalibrationRegression.parametersForConcept(
                conceptId = conceptId,
                category = concept.concept.category,
                commodityCodes = concept.variants.map { it.commodityCode },
                samples = userSamples,
                referenceDate = today,
            )
            val conceptArtifact = artifact.copy(
                parameters = artifact.parameters + mapOf(
                    "wholesaleToMarketFactor" to linearParams.slopeK,
                    "retailFixedMarkupNtdPerTaiJin" to linearParams.interceptC,
                ),
            )
            val byMarket = observationsForConcept(concept, observationsByMarketAndCode)
            val conceptEstimates = MarketBasis.entries.flatMap { basis ->
                aggregationsForBasis(basis, byMarket).mapNotNull { input ->
                    val result = registry.estimate(
                        artifact = conceptArtifact,
                        conceptId = conceptId,
                        basis = basis,
                        sourceDate = input.sourceDate,
                        sourceDates = input.rows.map { it.observedOn }.distinct().sorted(),
                        features = EstimatorFeatureSet(
                            wholesaleAverageNtdPerKg = input.averageNtdPerKg,
                            wholesaleLowerNtdPerKg = input.lowerNtdPerKg,
                            wholesaleUpperNtdPerKg = input.upperNtdPerKg,
                            transactionVolumeKg = input.volumeKg,
                            monthOfYear = input.sourceDate.monthValue,
                            marketBasis = basis,
                        ),
                        sourceRetrievedAt = input.rows.minOf { it.retrievedAt },
                    )
                    val estimate = (result as? RuntimeEstimateResult.Available)?.estimate
                        ?: return@mapNotNull null
                    estimate.toEntity(
                        estimateId = stableEstimateId(
                            concept.concept.stableId,
                            basis,
                            input.sourceDate,
                            artifact.modelVersion,
                        ),
                        pairedCalibrationPeriods = 0,
                    )
                }
            }
            if ((index + 1) % PROGRESS_REPORT_STEP == 0 || index + 1 == totalConcepts) {
                onProgress((index + 1).toFloat() / totalConcepts)
            }
            conceptEstimates
        }
        if (estimates.isNotEmpty()) {
            database.estimateDao().replaceEstimates(estimates)
        }
        return estimates
    }

    private fun observationsForConcept(
        concept: TaxonomyConceptWithDetails,
        observationsByMarketAndCode: Map<Pair<MarketBasis, String>, List<SourceObservationEntity>>,
    ): Map<MarketBasis, List<SourceObservationEntity>> =
        listOf(MarketBasis.TAIPEI_FIRST, MarketBasis.TAIPEI_SECOND).associateWith { market ->
            concept.variants
                .asSequence()
                .filter { it.market == market }
                .map { it.commodityCode }
                .distinct()
                .flatMap { code -> observationsByMarketAndCode[market to code].orEmpty().asSequence() }
                .toList()
        }

    private fun aggregationsForBasis(
        basis: MarketBasis,
        byMarket: Map<MarketBasis, List<SourceObservationEntity>>,
    ): List<AggregatedWholesale> = when (basis) {
        MarketBasis.TAIPEI_FIRST,
        MarketBasis.TAIPEI_SECOND,
        -> validAggregations(byMarket.getValue(basis))

        MarketBasis.TAIPEI_COMBINED -> {
            val firstByDate = byMarket.getValue(MarketBasis.TAIPEI_FIRST).groupBy { it.observedOn }
            val secondByDate = byMarket.getValue(MarketBasis.TAIPEI_SECOND).groupBy { it.observedOn }
            (firstByDate.keys intersect secondByDate.keys)
                .sortedDescending()
                .mapNotNull { date ->
                    aggregate(firstByDate.getValue(date) + secondByDate.getValue(date))
                }
                .take(MAX_ESTIMATE_TRADING_DAYS)
        }
    }

    private fun validAggregations(rows: List<SourceObservationEntity>): List<AggregatedWholesale> =
        rows.groupBy { it.observedOn }
            .toSortedMap(reverseOrder())
            .values
            .mapNotNull(::aggregate)
            .take(MAX_ESTIMATE_TRADING_DAYS)

    private fun aggregate(rows: List<SourceObservationEntity>): AggregatedWholesale? {
        if (rows.isEmpty() ||
            rows.any {
                it.priceUnit != PriceUnit.NTD_PER_KILOGRAM ||
                    it.averagePrice == null ||
                    it.lowerPrice == null ||
                    it.upperPrice == null ||
                    it.volume == null ||
                    it.averagePrice <= BigDecimal.ZERO ||
                    it.lowerPrice <= BigDecimal.ZERO ||
                    it.upperPrice <= BigDecimal.ZERO ||
                    it.volume <= BigDecimal.ZERO
            }
        ) {
            return null
        }
        // Varieties of one produce item can differ several-fold in price; the volume-weighted
        // median follows what most of the volume traded at instead of being pulled up by a
        // premium minority variety.
        val typicalPrice = EstimationMath.weightedMedian(
            rows.map { requireNotNull(it.averagePrice) to requireNotNull(it.volume) },
        ) ?: return null
        val weightedLower = EstimationMath.weightedAverage(
            rows.map { requireNotNull(it.lowerPrice) to requireNotNull(it.volume) },
        ) ?: return null
        val weightedUpper = EstimationMath.weightedAverage(
            rows.map { requireNotNull(it.upperPrice) to requireNotNull(it.volume) },
        ) ?: return null
        return AggregatedWholesale(
            sourceDate = rows.first().observedOn,
            averageNtdPerKg = typicalPrice,
            lowerNtdPerKg = weightedLower.min(typicalPrice),
            upperNtdPerKg = weightedUpper.max(typicalPrice),
            volumeKg = rows.sumOf { requireNotNull(it.volume) },
            rows = rows,
        )
    }

    private fun stableEstimateId(
        conceptId: String,
        basis: MarketBasis,
        sourceDate: LocalDate,
        modelVersion: String,
    ): String {
        val input = "$conceptId|${basis.name}|$sourceDate|$modelVersion"
        return MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val MAX_ESTIMATE_TRADING_DAYS = 31
        const val OBSERVATION_LOOKBACK_DAYS = 90L
        const val PROGRESS_REPORT_STEP = 5
    }
}

private data class AggregatedWholesale(
    val sourceDate: LocalDate,
    val averageNtdPerKg: BigDecimal,
    val lowerNtdPerKg: BigDecimal,
    val upperNtdPerKg: BigDecimal,
    val volumeKg: BigDecimal,
    val rows: List<SourceObservationEntity>,
)
