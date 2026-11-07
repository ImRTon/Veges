package tw.taipei.veges.domain

import java.math.BigDecimal
import java.math.RoundingMode

object EstimationMath {
    val TAI_JIN_PER_KILOGRAM = BigDecimal("1.6666666666666667")
    val KILOGRAMS_PER_TAI_JIN = BigDecimal("0.6")

    fun kilogramsToTaiJin(value: BigDecimal): BigDecimal =
        value.multiply(TAI_JIN_PER_KILOGRAM).setScale(2, RoundingMode.HALF_UP)

    fun ntdPerKilogramToNtdPerTaiJin(value: BigDecimal): BigDecimal =
        value.multiply(KILOGRAMS_PER_TAI_JIN).setScale(8, RoundingMode.HALF_UP)

    fun weightedAverage(
        values: List<Pair<BigDecimal, BigDecimal>>,
    ): BigDecimal? {
        if (values.isEmpty() || values.any { it.second <= BigDecimal.ZERO }) return null
        val totalWeight = values.fold(BigDecimal.ZERO) { total, (_, weight) -> total + weight }
        if (totalWeight <= BigDecimal.ZERO) return null
        return values.fold(BigDecimal.ZERO) { total, (value, weight) -> total + value * weight }
            .divide(totalWeight, 8, RoundingMode.HALF_UP)
    }

    /**
     * Volume-weighted median: the price at which half of the traded volume is cheaper and half is
     * more expensive. Unlike [weightedAverage], a premium variety with a minority of the volume
     * cannot pull the result away from what most of the volume traded at. When the cumulative
     * weight lands exactly on the halfway point, the two neighbouring prices are averaged.
     */
    fun weightedMedian(
        values: List<Pair<BigDecimal, BigDecimal>>,
    ): BigDecimal? {
        if (values.isEmpty() || values.any { it.second <= BigDecimal.ZERO }) return null
        val sorted = values.sortedBy { it.first }
        val totalWeight = sorted.fold(BigDecimal.ZERO) { total, (_, weight) -> total + weight }
        val half = totalWeight.divide(BigDecimal(2), 8, RoundingMode.HALF_UP)
        var cumulative = BigDecimal.ZERO
        sorted.forEachIndexed { index, (value, weight) ->
            cumulative += weight
            val comparison = cumulative.compareTo(half)
            if (comparison > 0) return value.setScale(8, RoundingMode.HALF_UP)
            if (comparison == 0) {
                val next = sorted.getOrNull(index + 1)?.first ?: value
                return (value + next).divide(BigDecimal(2), 8, RoundingMode.HALF_UP)
            }
        }
        return sorted.last().first.setScale(8, RoundingMode.HALF_UP)
    }
}
