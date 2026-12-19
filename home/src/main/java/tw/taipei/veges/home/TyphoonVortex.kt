package tw.taipei.veges.home

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

private const val TAU = (PI * 2.0).toFloat()
private const val SPIRAL_SEGMENTS = 26
private const val FILAMENT_SEGMENTS = 16

/**
 * Renders a satellite-style tropical cyclone with true differential counterclockwise rotation:
 * outer rainbands turn at 1×, the mid cloud deck at 2×, and the inner eyewall at 3×.
 *
 * Because each concentric band is an integer harmonic of [rotationProgress], the animation loops
 * seamlessly with no cross-fade ghosting or mesh distortion.
 */
@Composable
internal fun TyphoonVortex(
    rotationProgress: Float,
    modifier: Modifier = Modifier,
) {
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val palette = remember(isDarkTheme) {
        if (isDarkTheme) DarkTyphoonPalette else LightTyphoonPalette
    }
    val renderer = remember { TyphoonRenderer() }

    Canvas(modifier = modifier) {
        renderer.draw(
            scope = this,
            progress = rotationProgress,
            palette = palette,
        )
    }
}

private data class TyphoonPalette(
    val atmosphereCore: Color,
    val atmosphereMid: Color,
    val atmosphereEdge: Color,
    val outerBandInner: Color,
    val outerBandOuter: Color,
    val midMistInner: Color,
    val midMistOuter: Color,
    val midBandInner: Color,
    val midBandOuter: Color,
    val eyewallMist: Color,
    val eyewallInner: Color,
    val eyewallOuter: Color,
    val eyewallGlow: Color,
    val eyeCenter: Color,
    val eyeEdge: Color,
    val filament: Color,
)

private val LightTyphoonPalette = TyphoonPalette(
    atmosphereCore = Color(0xFF234B6B).copy(alpha = 0.72f),
    atmosphereMid = Color(0xFF427399).copy(alpha = 0.30f),
    atmosphereEdge = Color(0xFF5A8BB0).copy(alpha = 0f),
    outerBandInner = Color(0xFF8EC0E3).copy(alpha = 0.72f),
    outerBandOuter = Color(0xFF5A91BA).copy(alpha = 0.14f),
    midMistInner = Color(0xFFDCEFFB).copy(alpha = 0.45f),
    midMistOuter = Color(0xFF8ABCE0).copy(alpha = 0.08f),
    midBandInner = Color(0xFFF6FBFF).copy(alpha = 0.92f),
    midBandOuter = Color(0xFFA7D2EE).copy(alpha = 0.26f),
    eyewallMist = Color(0xFFEAF6FF).copy(alpha = 0.52f),
    eyewallInner = Color(0xFFFFFFFF).copy(alpha = 0.96f),
    eyewallOuter = Color(0xFFD6ECFA).copy(alpha = 0.34f),
    eyewallGlow = Color(0xFFEBF7FF).copy(alpha = 0.48f),
    eyeCenter = Color(0xFF214360).copy(alpha = 0.88f),
    eyeEdge = Color(0xFF396588).copy(alpha = 0.42f),
    filament = Color(0xFF467496).copy(alpha = 0.26f),
)

private val DarkTyphoonPalette = TyphoonPalette(
    atmosphereCore = Color(0xFF0C1F30).copy(alpha = 0.90f),
    atmosphereMid = Color(0xFF1D415E).copy(alpha = 0.48f),
    atmosphereEdge = Color(0xFF2E5B7D).copy(alpha = 0f),
    outerBandInner = Color(0xFF82BBE0).copy(alpha = 0.64f),
    outerBandOuter = Color(0xFF457CA3).copy(alpha = 0.12f),
    midMistInner = Color(0xFFB5DCF5).copy(alpha = 0.36f),
    midMistOuter = Color(0xFF5A94BC).copy(alpha = 0.06f),
    midBandInner = Color(0xFFE2F2FC).copy(alpha = 0.90f),
    midBandOuter = Color(0xFF7CB5DB).copy(alpha = 0.22f),
    eyewallMist = Color(0xFFCDE8FA).copy(alpha = 0.44f),
    eyewallInner = Color(0xFFF7FBFF).copy(alpha = 0.96f),
    eyewallOuter = Color(0xFFB4DCF5).copy(alpha = 0.32f),
    eyewallGlow = Color(0xFFCDE9FC).copy(alpha = 0.38f),
    eyeCenter = Color(0xFF0C1B29).copy(alpha = 0.92f),
    eyeEdge = Color(0xFF214563).copy(alpha = 0.45f),
    filament = Color(0xFFA0D0EE).copy(alpha = 0.24f),
)

private class TyphoonRenderer {
    // Reusable buffers to avoid per-frame allocations at 60/120fps.
    private val ribbonPath = Path()
    private val filamentPath = Path()
    private val outerEdgeX = FloatArray(SPIRAL_SEGMENTS + 1)
    private val outerEdgeY = FloatArray(SPIRAL_SEGMENTS + 1)
    private val innerEdgeX = FloatArray(SPIRAL_SEGMENTS + 1)
    private val innerEdgeY = FloatArray(SPIRAL_SEGMENTS + 1)

    fun draw(
        scope: DrawScope,
        progress: Float,
        palette: TyphoonPalette,
    ) {
        val unit = scope.size.minDimension
        if (unit <= 0f) return
        val center = Offset(scope.size.width / 2f, scope.size.height / 2f)

        val breath = 1f + sin(progress * TAU) * 0.024f
        val outerAngle = -progress * TAU
        val midAngle = -progress * TAU * 2f
        val innerAngle = -progress * TAU * 3f

        // 1. Soft barometric storm backdrop so cloud bands stay legible on light and dark cards.
        scope.drawCircle(
            brush = Brush.radialGradient(
                0f to palette.atmosphereCore,
                0.52f to palette.atmosphereMid,
                1f to palette.atmosphereEdge,
                center = center,
                radius = unit * 0.47f * breath,
            ),
            radius = unit * 0.47f * breath,
            center = center,
        )

        // 2. Outer rainbands (slowest: 1× counterclockwise).
        val outerBrush = Brush.radialGradient(
            0.32f to palette.outerBandInner,
            1f to palette.outerBandOuter,
            center = center,
            radius = unit * 0.45f,
        )
        repeat(2) { arm ->
            buildTaperedSpiralRibbon(
                center = center,
                startAngle = outerAngle + arm * PI.toFloat() + 0.35f,
                sweepRadians = 2.75f,
                innerRadius = unit * 0.195f,
                outerRadius = unit * 0.44f,
                maxHalfWidth = unit * 0.056f,
            )
            scope.drawPath(path = ribbonPath, brush = outerBrush)
        }

        // 3. Delicate peripheral wind filaments (2× counterclockwise).
        repeat(3) { index ->
            drawWindFilament(
                scope = scope,
                center = center,
                startAngle = midAngle + index * (TAU / 3f) + 0.55f,
                sweepRadians = 0.72f,
                innerRadius = unit * 0.385f,
                outerRadius = unit * 0.445f,
                strokeWidth = unit * 0.013f,
                color = palette.filament,
            )
        }

        // 4. Mid-level spiral cloud deck (medium: 2× counterclockwise) with soft mist halo.
        val midMistBrush = Brush.radialGradient(
            0.25f to palette.midMistInner,
            1f to palette.midMistOuter,
            center = center,
            radius = unit * 0.40f,
        )
        val midBrush = Brush.radialGradient(
            0.26f to palette.midBandInner,
            1f to palette.midBandOuter,
            center = center,
            radius = unit * 0.38f,
        )
        repeat(3) { arm ->
            val armAngle = midAngle + arm * (TAU / 3f)
            buildTaperedSpiralRibbon(
                center = center,
                startAngle = armAngle - 0.06f,
                sweepRadians = 3.15f,
                innerRadius = unit * 0.125f,
                outerRadius = unit * 0.385f,
                maxHalfWidth = unit * 0.064f,
            )
            scope.drawPath(path = ribbonPath, brush = midMistBrush)

            buildTaperedSpiralRibbon(
                center = center,
                startAngle = armAngle,
                sweepRadians = 3.05f,
                innerRadius = unit * 0.125f,
                outerRadius = unit * 0.37f,
                maxHalfWidth = unit * 0.046f,
            )
            scope.drawPath(path = ribbonPath, brush = midBrush)
        }

        // 5. Luminous eyewall glow + fast inner eyewall spirals (3× counterclockwise).
        scope.drawCircle(
            brush = Brush.radialGradient(
                0.32f to palette.eyewallGlow,
                0.76f to palette.eyewallGlow.copy(alpha = palette.eyewallGlow.alpha * 0.32f),
                1f to Color.Transparent,
                center = center,
                radius = unit * 0.215f * breath,
            ),
            radius = unit * 0.215f * breath,
            center = center,
        )

        val eyewallMistBrush = Brush.radialGradient(
            0.35f to palette.eyewallMist,
            1f to Color.Transparent,
            center = center,
            radius = unit * 0.23f,
        )
        val eyewallBrush = Brush.radialGradient(
            0.36f to palette.eyewallInner,
            1f to palette.eyewallOuter,
            center = center,
            radius = unit * 0.215f,
        )
        repeat(2) { arm ->
            val armAngle = innerAngle + arm * PI.toFloat()
            buildTaperedSpiralRibbon(
                center = center,
                startAngle = armAngle - 0.08f,
                sweepRadians = 3.25f,
                innerRadius = unit * 0.076f,
                outerRadius = unit * 0.225f,
                maxHalfWidth = unit * 0.044f,
            )
            scope.drawPath(path = ribbonPath, brush = eyewallMistBrush)

            buildTaperedSpiralRibbon(
                center = center,
                startAngle = armAngle,
                sweepRadians = 3.1f,
                innerRadius = unit * 0.078f,
                outerRadius = unit * 0.21f,
                maxHalfWidth = unit * 0.030f,
            )
            scope.drawPath(path = ribbonPath, brush = eyewallBrush)
        }

        // 6. Calm typhoon eye softly recessed inside the luminous eyewall.
        scope.drawCircle(
            brush = Brush.radialGradient(
                0f to palette.eyeCenter,
                0.62f to palette.eyeCenter,
                0.92f to palette.eyeEdge,
                1f to Color.Transparent,
                center = center,
                radius = unit * 0.072f,
            ),
            radius = unit * 0.072f,
            center = center,
        )
    }

    /**
     * Builds a smooth, tapered cloud-band ribbon spiraling outward clockwise from [innerRadius]
     * to [outerRadius], so counterclockwise storm rotation makes the leading inner edge curl
     * forward and the tail trail gracefully behind.
     */
    private fun buildTaperedSpiralRibbon(
        center: Offset,
        startAngle: Float,
        sweepRadians: Float,
        innerRadius: Float,
        outerRadius: Float,
        maxHalfWidth: Float,
    ) {
        val radiusSpan = outerRadius - innerRadius
        for (i in 0..SPIRAL_SEGMENTS) {
            val t = i.toFloat() / SPIRAL_SEGMENTS
            // Slightly accelerated radial expansion gives a natural logarithmic cyclone curve.
            val radialT = t.pow(1.22f)
            val r = innerRadius + radiusSpan * radialT
            val theta = startAngle + sweepRadians * t
            val envelope = sin(t * PI).toFloat().coerceAtLeast(0f).pow(0.78f) * (1f - 0.26f * t)
            val halfWidth = maxHalfWidth * envelope

            val cosT = cos(theta)
            val sinT = sin(theta)
            outerEdgeX[i] = center.x + cosT * (r + halfWidth)
            outerEdgeY[i] = center.y + sinT * (r + halfWidth)
            innerEdgeX[i] = center.x + cosT * (r - halfWidth).coerceAtLeast(0f)
            innerEdgeY[i] = center.y + sinT * (r - halfWidth).coerceAtLeast(0f)
        }

        ribbonPath.reset()
        ribbonPath.moveTo(outerEdgeX[0], outerEdgeY[0])
        for (i in 1..SPIRAL_SEGMENTS) {
            ribbonPath.lineTo(outerEdgeX[i], outerEdgeY[i])
        }
        for (i in SPIRAL_SEGMENTS downTo 0) {
            ribbonPath.lineTo(innerEdgeX[i], innerEdgeY[i])
        }
        ribbonPath.close()
    }

    private fun drawWindFilament(
        scope: DrawScope,
        center: Offset,
        startAngle: Float,
        sweepRadians: Float,
        innerRadius: Float,
        outerRadius: Float,
        strokeWidth: Float,
        color: Color,
    ) {
        filamentPath.reset()
        for (i in 0..FILAMENT_SEGMENTS) {
            val t = i.toFloat() / FILAMENT_SEGMENTS
            val r = innerRadius + (outerRadius - innerRadius) * t
            val theta = startAngle + sweepRadians * t
            val x = center.x + cos(theta) * r
            val y = center.y + sin(theta) * r
            if (i == 0) filamentPath.moveTo(x, y) else filamentPath.lineTo(x, y)
        }
        scope.drawPath(
            path = filamentPath,
            color = color,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
        )
    }
}
