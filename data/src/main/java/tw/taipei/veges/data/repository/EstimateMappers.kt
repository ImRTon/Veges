package tw.taipei.veges.data.repository

import java.time.LocalDate
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import tw.taipei.veges.data.local.EstimateEntity
import tw.taipei.veges.domain.Estimate
import tw.taipei.veges.domain.EstimateDisclosure
import tw.taipei.veges.domain.MarketBasis
import tw.taipei.veges.domain.ProduceConceptId
import tw.taipei.veges.domain.ScaledPrice

private val datesJson = Json { explicitNulls = false }

fun Estimate.toEntity(estimateId: String, pairedCalibrationPeriods: Int): EstimateEntity {
    val pointValue = point?.amount
    return EstimateEntity(
        estimateId = estimateId,
        conceptId = conceptId.value,
        basis = basis,
        modelVersion = modelVersion,
        sourceDate = wholesaleSourceDates.maxOrNull() ?: calibrationCutoff,
        sourceDatesJson = datesJson.encodeToString(wholesaleSourceDates.map(LocalDate::toString)),
        calibrationCutoff = calibrationCutoff,
        estimatorApprovedOn = estimatorApprovedOn,
        formula = formula,
        pairedCalibrationPeriods = pairedCalibrationPeriods,
        calculatedAt = calculatedAt,
        pointValue = pointValue,
        pointUnit = point?.unit,
        intervalLower = intervalLower?.amount,
        intervalUpper = intervalUpper?.amount,
        confidence = confidence,
        unavailableReason = unavailableReason,
        disclosureShortTag = disclosure.shortTag,
        disclosureFullLabel = disclosure.fullLabel,
    )
}

fun EstimateEntity.toDomain(): Estimate {
    val dates = runCatching { datesJson.decodeFromString<List<String>>(sourceDatesJson) }
        .getOrDefault(listOf(sourceDate.toString()))
        .map(LocalDate::parse)
    return Estimate(
        conceptId = ProduceConceptId(conceptId),
        basis = basis,
        modelVersion = modelVersion,
        wholesaleSourceDates = dates,
        calibrationCutoff = calibrationCutoff,
        estimatorApprovedOn = estimatorApprovedOn,
        formula = formula,
        calculatedAt = calculatedAt,
        point = pointValue?.let { ScaledPrice(it, requireNotNull(pointUnit)) },
        intervalLower = intervalLower?.let { ScaledPrice(it, requireNotNull(pointUnit)) },
        intervalUpper = intervalUpper?.let { ScaledPrice(it, requireNotNull(pointUnit)) },
        confidence = confidence,
        unavailableReason = unavailableReason,
        disclosure = EstimateDisclosure(disclosureShortTag, disclosureFullLabel),
    )
}

/**
 * Selects the headline estimate for list/cover surfaces so it matches the detail screen's
 * default `TAIPEI_COMBINED` basis whenever a combined estimate exists, falling back to
 * single-market estimates only if no combined estimate is available.
 */
internal fun selectPreferredLatestEstimate(rows: List<EstimateEntity>): EstimateEntity? {
    if (rows.isEmpty()) return null
    val validRows = rows.filter { it.pointValue != null && it.unavailableReason == null }
    val candidates = validRows.ifEmpty { rows }
    val combined = candidates
        .filter { it.basis == MarketBasis.TAIPEI_COMBINED }
        .maxWithOrNull(compareBy(EstimateEntity::sourceDate, EstimateEntity::calculatedAt))
    if (combined != null) return combined
    return candidates.maxWithOrNull(
        compareBy<EstimateEntity>(
            EstimateEntity::sourceDate,
            { it.basis.fallbackPriority() },
            EstimateEntity::calculatedAt,
        ),
    )
}

private fun MarketBasis.fallbackPriority(): Int = when (this) {
    MarketBasis.TAIPEI_COMBINED -> 2
    MarketBasis.TAIPEI_FIRST -> 1
    MarketBasis.TAIPEI_SECOND -> 0
}
