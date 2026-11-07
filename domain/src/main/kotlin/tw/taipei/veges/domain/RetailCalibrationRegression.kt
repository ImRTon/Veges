package tw.taipei.veges.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.pow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Linear retail reference model in NTD/台斤:
 *   retailNtdPerTaiJin = wholesaleNtdPerTaiJin * slopeK + interceptC
 */
data class RetailLinearParameters(
    val slopeK: BigDecimal,
    val interceptC: BigDecimal,
) {
    fun estimateFromWholesaleTaiJin(wholesaleNtdPerTaiJin: BigDecimal): BigDecimal =
        wholesaleNtdPerTaiJin.multiply(slopeK)
            .add(interceptC)
            .setScale(2, RoundingMode.HALF_UP)

    fun estimateFromWholesaleKg(wholesaleNtdPerKg: BigDecimal): BigDecimal =
        EstimationMath.ntdPerKilogramToNtdPerTaiJin(wholesaleNtdPerKg)
            .multiply(slopeK)
            .add(interceptC)
            .setScale(2, RoundingMode.HALF_UP)
}

enum class ProduceMarkupGroup(
    val defaultParameters: RetailLinearParameters,
) {
    SPROUT(RetailLinearParameters(BigDecimal("2.0"), BigDecimal("10.0"))),
    MUSHROOM(RetailLinearParameters(BigDecimal("1.8"), BigDecimal("8.0"))),
    LEAFY(RetailLinearParameters(BigDecimal("1.8"), BigDecimal("5.0"))),
    FRUITING(RetailLinearParameters(BigDecimal("1.7"), BigDecimal("5.0"))),
    ROOT(RetailLinearParameters(BigDecimal("1.6"), BigDecimal("4.0"))),
    OTHER_VEGETABLE(RetailLinearParameters(BigDecimal("1.7"), BigDecimal("5.0"))),
    FRUIT(RetailLinearParameters(BigDecimal("1.6"), BigDecimal("5.0")));

    companion object {
        fun classify(
            category: ProduceCategory,
            commodityCodes: Collection<String>,
        ): ProduceMarkupGroup {
            if (category == ProduceCategory.FRUIT) return FRUIT
            val normalizedCodes = commodityCodes
                .map { it.trim().uppercase() }
                .filter { it.isNotEmpty() }
            if (normalizedCodes.any { it.startsWith("SX") }) return SPROUT
            return when (normalizedCodes.firstOrNull()?.firstOrNull()) {
                'M' -> MUSHROOM
                'L' -> LEAFY
                'F' -> FRUITING
                'S' -> ROOT
                else -> OTHER_VEGETABLE
            }
        }
    }
}

enum class RetailWeightUnit(val gramsPerUnit: BigDecimal) {
    TAI_JIN(BigDecimal("600")),
    GRAM(BigDecimal.ONE),
    KILOGRAM(BigDecimal("1000"));

    fun toTaiJin(amount: BigDecimal): BigDecimal =
        amount.multiply(gramsPerUnit).divide(TAI_JIN.gramsPerUnit, 8, RoundingMode.HALF_UP)
}

data class RetailCalibrationSample(
    val conceptId: ProduceConceptId,
    val group: ProduceMarkupGroup,
    val observedOn: LocalDate,
    val wholesaleNtdPerTaiJin: BigDecimal,
    val retailNtdPerTaiJin: BigDecimal,
) {
    companion object {
        fun fromWeightPurchase(
            conceptId: ProduceConceptId,
            group: ProduceMarkupGroup,
            observedOn: LocalDate,
            wholesaleNtdPerTaiJin: BigDecimal,
            paidTotalNtd: BigDecimal,
            weightAmount: BigDecimal,
            weightUnit: RetailWeightUnit,
        ): RetailCalibrationSample? {
            if (wholesaleNtdPerTaiJin <= BigDecimal.ZERO ||
                paidTotalNtd <= BigDecimal.ZERO ||
                weightAmount <= BigDecimal.ZERO
            ) {
                return null
            }
            val taiJin = weightUnit.toTaiJin(weightAmount)
            if (taiJin <= BigDecimal.ZERO) return null
            val retailPerTaiJin = paidTotalNtd.divide(taiJin, 8, RoundingMode.HALF_UP)
            return RetailCalibrationSample(
                conceptId = conceptId,
                group = group,
                observedOn = observedOn,
                wholesaleNtdPerTaiJin = wholesaleNtdPerTaiJin,
                retailNtdPerTaiJin = retailPerTaiJin,
            )
        }
    }
}

/**
 * Zero-dependency Prior-Centered Weighted Ridge Regression with Huber IRLS outlier protection.
 *
 * Solves the 2x2 closed-form system in O(N) time and O(1) auxiliary memory:
 *   min_{k, c} Σ w_i (y_i - (k x_i + c))^2 + λ_k (k - k_0)^2 + λ_c (c - c_0)^2
 *
 * Two-tier hierarchy:
 * 1. Category tier: updates the group baseline (k_cat, c_cat) from (k_0, c_0) using all samples
 *    in the same [ProduceMarkupGroup].
 * 2. Concept tier: updates the individual produce item's (k_item, c_item) starting from
 *    (k_cat, c_cat) using that concept's samples.
 */
object RetailCalibrationRegression {
    private const val HALF_LIFE_DAYS = 30.0
    private const val HUBER_DELTA_NTD = 12.0
    private const val IRLS_ITERATIONS = 3
    private const val MIN_SLOPE = 1.0
    private const val MAX_SLOPE = 4.5
    private const val MIN_INTERCEPT = 0.0
    private const val MAX_INTERCEPT = 40.0

    fun parametersForConcept(
        conceptId: ProduceConceptId,
        category: ProduceCategory,
        commodityCodes: Collection<String>,
        samples: List<RetailCalibrationSample> = emptyList(),
        referenceDate: LocalDate = LocalDate.now(),
    ): RetailLinearParameters {
        val group = ProduceMarkupGroup.classify(category, commodityCodes)
        if (samples.isEmpty()) return group.defaultParameters

        val groupSamples = samples.filter { it.group == group }
        val groupPrior = if (groupSamples.isEmpty()) {
            group.defaultParameters
        } else {
            fitRidgeHuber(
                prior = group.defaultParameters,
                samples = groupSamples,
                referenceDate = referenceDate,
                lambdaSlope = 12.0,
                lambdaIntercept = 6.0,
            )
        }

        val itemSamples = groupSamples.filter { it.conceptId == conceptId }
        return if (itemSamples.isEmpty()) {
            groupPrior
        } else {
            fitRidgeHuber(
                prior = groupPrior,
                samples = itemSamples,
                referenceDate = referenceDate,
                lambdaSlope = 6.0,
                lambdaIntercept = 1.5,
            )
        }
    }

    fun fitRidgeHuber(
        prior: RetailLinearParameters,
        samples: List<RetailCalibrationSample>,
        referenceDate: LocalDate,
        lambdaSlope: Double = 6.0,
        lambdaIntercept: Double = 1.5,
    ): RetailLinearParameters {
        val valid = samples.filter {
            it.wholesaleNtdPerTaiJin > BigDecimal.ZERO &&
                it.retailNtdPerTaiJin > BigDecimal.ZERO
        }
        if (valid.isEmpty()) return prior

        val k0 = prior.slopeK.toDouble()
        val c0 = prior.interceptC.toDouble()
        val baseWeights = DoubleArray(valid.size) { index ->
            val ageDays = ChronoUnit.DAYS.between(valid[index].observedOn, referenceDate)
                .coerceAtLeast(0L)
                .toDouble()
            0.5.pow(ageDays / HALF_LIFE_DAYS)
        }

        var k = k0
        var c = c0
        repeat(IRLS_ITERATIONS) { iteration ->
            var sxx = lambdaSlope
            var sx = 0.0
            var syy = lambdaIntercept
            var sxy = lambdaSlope * k0
            var sy = lambdaIntercept * c0

            for (i in valid.indices) {
                val x = valid[i].wholesaleNtdPerTaiJin.toDouble()
                val y = valid[i].retailNtdPerTaiJin.toDouble()
                val huber = if (iteration == 0) {
                    1.0
                } else {
                    val residual = abs(y - (k * x + c))
                    if (residual <= HUBER_DELTA_NTD) 1.0 else HUBER_DELTA_NTD / residual
                }
                val w = baseWeights[i] * huber
                sxx += w * x * x
                sx += w * x
                syy += w
                sxy += w * x * y
                sy += w * y
            }

            val det = sxx * syy - sx * sx
            if (det > 1e-9) {
                k = ((sxy * syy - sy * sx) / det).coerceIn(MIN_SLOPE, MAX_SLOPE)
                c = ((sxx * sy - sx * sxy) / det).coerceIn(MIN_INTERCEPT, MAX_INTERCEPT)
            }
        }

        return RetailLinearParameters(
            slopeK = BigDecimal.valueOf(k).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros(),
            interceptC = BigDecimal.valueOf(c).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros(),
        )
    }
}

data class UserRetailPriceReport(
    val reportId: String,
    val conceptId: ProduceConceptId,
    val group: ProduceMarkupGroup,
    val observedOn: LocalDate,
    val wholesaleNtdPerTaiJin: BigDecimal,
    val paidTotalNtd: BigDecimal,
    val weightAmount: BigDecimal,
    val weightUnit: RetailWeightUnit,
    val retailNtdPerTaiJin: BigDecimal,
) {
    fun toSample(): RetailCalibrationSample = RetailCalibrationSample(
        conceptId = conceptId,
        group = group,
        observedOn = observedOn,
        wholesaleNtdPerTaiJin = wholesaleNtdPerTaiJin,
        retailNtdPerTaiJin = retailNtdPerTaiJin,
    )
}

interface RetailCalibrationRepository {
    fun observeReports(): Flow<List<UserRetailPriceReport>>

    suspend fun allReports(): List<UserRetailPriceReport>

    suspend fun saveReport(report: UserRetailPriceReport)

    suspend fun deleteReport(reportId: String)
}

object EmptyRetailCalibrationRepository : RetailCalibrationRepository {
    override fun observeReports(): Flow<List<UserRetailPriceReport>> = flowOf(emptyList())

    override suspend fun allReports(): List<UserRetailPriceReport> = emptyList()

    override suspend fun saveReport(report: UserRetailPriceReport) = Unit

    override suspend fun deleteReport(reportId: String) = Unit
}
