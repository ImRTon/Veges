package tw.taipei.veges.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.math.RoundingMode
import tw.taipei.veges.domain.ItemPriceDirection
import tw.taipei.veges.domain.ItemPriceDirectionEvaluation
import tw.taipei.veges.domain.ItemPriceDirectionStatus
import tw.taipei.veges.domain.MarketBasis

internal val RadarRisingRed = Color(0xFFE5484D)
internal val RadarFallingGreen = Color(0xFF00A86B)

@Composable
internal fun actualChangeAccentColor(changePercent: BigDecimal?): Color? {
    val sign = changePercent?.setScale(1, RoundingMode.HALF_UP)?.signum() ?: 0
    return when {
        sign > 0 -> RadarRisingRed
        sign < 0 -> RadarFallingGreen
        else -> null
    }
}

@Composable
internal fun radarSignalAccentColor(evaluation: ItemPriceDirectionEvaluation?): Color? =
    when (evaluation?.outlook?.direction) {
        ItemPriceDirection.RISING -> RadarRisingRed
        ItemPriceDirection.FALLING -> RadarFallingGreen
        null -> null
    }

@Composable
internal fun dualZoneBorderBrush(
    topSignalColor: Color?,
    bottomSignalColor: Color?,
): Brush {
    val neutral = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val top = topSignalColor?.copy(alpha = 0.52f) ?: neutral
    val bottom = bottomSignalColor?.copy(alpha = 0.44f) ?: neutral
    val mid = when {
        topSignalColor != null && bottomSignalColor != null ->
            Color(
                red = (topSignalColor.red + bottomSignalColor.red) * 0.5f,
                green = (topSignalColor.green + bottomSignalColor.green) * 0.5f,
                blue = (topSignalColor.blue + bottomSignalColor.blue) * 0.5f,
                alpha = 0.24f,
            )
        topSignalColor != null -> topSignalColor.copy(alpha = 0.24f)
        bottomSignalColor != null -> bottomSignalColor.copy(alpha = 0.20f)
        else -> neutral
    }
    return Brush.verticalGradient(
        0.0f to top,
        0.66f to mid,
        1.0f to bottom,
    )
}

internal fun dualZoneBackgroundBrush(
    topSignalColor: Color?,
    bottomSignalColor: Color?,
): Brush {
    val topStrong = topSignalColor?.copy(alpha = 0.22f) ?: Color.Transparent
    val topSoft = topSignalColor?.copy(alpha = 0.08f) ?: Color.Transparent
    val bottomSoft = bottomSignalColor?.copy(alpha = 0.06f) ?: Color.Transparent
    val bottomStrong = bottomSignalColor?.copy(alpha = 0.16f) ?: Color.Transparent
    // Top real-price zone occupies ~70% of the visual height; bottom forecast occupies ~30%.
    return Brush.verticalGradient(
        0.0f to topStrong,
        0.48f to topSoft,
        0.66f to Color.Transparent,
        0.78f to bottomSoft,
        1.0f to bottomStrong,
    )
}

@Composable
fun ItemPriceDirectionRadarCard(
    householdName: String,
    basis: MarketBasis,
    evaluation: ItemPriceDirectionEvaluation?,
    modifier: Modifier = Modifier,
) {
    val presentation = evaluation.toRadarPresentation()
    val signalAccent = radarSignalAccentColor(evaluation)
    val accent = signalAccent ?: MaterialTheme.colorScheme.onSurfaceVariant
    val hasSignal = signalAccent != null
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = radarAccessibilityText(
                    householdName = householdName,
                    basis = basis,
                    evaluation = evaluation,
                )
            }
            .padding(start = 22.dp, top = 8.dp, end = 22.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (hasSignal) {
                    accent.copy(alpha = 0.16f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
            ) {
                Text(
                    "7–14 日預估",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            Text(
                presentation.symbol,
                style = MaterialTheme.typography.labelLarge,
                color = accent,
                fontWeight = FontWeight.Black,
                maxLines = 1,
            )
            Text(
                presentation.title,
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (hasSignal) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f))
            evaluation?.outlook?.let { outlook ->
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        "預估",
                        modifier = Modifier.padding(bottom = 1.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Text(
                        outlook.projectedChangePercent.signedPercent(),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Black,
                        color = accent,
                        maxLines = 1,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                presentation.body,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val secondaryReason = evaluation?.outlook?.reasons?.drop(1)?.firstOrNull()
            if (secondaryReason != null) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.22f)),
                ) {
                    Text(
                        secondaryReason.shortLabel,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private data class RadarPresentation(
    val symbol: String,
    val title: String,
    val body: String,
)

private fun ItemPriceDirectionEvaluation?.toRadarPresentation(): RadarPresentation = when {
    this == null -> RadarPresentation(
        symbol = "…",
        title = "分析準備中",
        body = "正在整理近期批發行情。",
    )

    status == ItemPriceDirectionStatus.INSUFFICIENT_HISTORY -> RadarPresentation(
        symbol = "…",
        title = "資料累積中",
        body = "已有 $validTradingDayCount/10 個有效交易日，累積完成後即可判讀。",
    )

    status == ItemPriceDirectionStatus.STALE_DATA -> RadarPresentation(
        symbol = "!",
        title = "行情需要更新",
        body = "最新資料已超過 4 日，暫不提供方向推估。",
    )

    status == ItemPriceDirectionStatus.NO_CLEAR_SIGNAL -> RadarPresentation(
        symbol = "—",
        title = "目前方向不明顯",
        body = "近期價量尚無一致漲跌訊號。",
    )

    outlook?.direction == ItemPriceDirection.RISING -> RadarPresentation(
        symbol = "↗",
        title = "漲價訊號偏強",
        body = requireNotNull(outlook).reasons.firstOrNull()?.headline ?: "近期價量偏向上行。",
    )

    else -> RadarPresentation(
        symbol = "↘",
        title = "降價訊號偏強",
        body = outlook?.reasons?.firstOrNull()?.headline ?: "近期價量偏向下行。",
    )
}

private fun radarAccessibilityText(
    householdName: String,
    basis: MarketBasis,
    evaluation: ItemPriceDirectionEvaluation?,
): String {
    val presentation = evaluation.toRadarPresentation()
    val signal = evaluation?.outlook?.let { outlook ->
        val direction = if (outlook.direction == ItemPriceDirection.RISING) "上漲" else "下跌"
        val reasons = outlook.reasons.take(3).joinToString("、") { it.shortLabel }
        "$direction，預估 ${outlook.projectedChangePercent.signedPercent()}，" +
            "訊號強度 ${outlook.strengthScore} 分，原因 $reasons"
    } ?: presentation.body
    return "$householdName 個別價格雷達，${basis.radarLabel()}，預測 7 至 14 日。" +
        "${presentation.title}，$signal。"
}

private fun MarketBasis.radarLabel(): String = when (this) {
    MarketBasis.TAIPEI_COMBINED -> "台北合併"
    MarketBasis.TAIPEI_FIRST -> "台北一"
    MarketBasis.TAIPEI_SECOND -> "台北二"
}

private fun BigDecimal.signedPercent(): String {
    val rounded = setScale(1, RoundingMode.HALF_UP).toPlainString()
    return if (signum() > 0) "+$rounded%" else "$rounded%"
}
