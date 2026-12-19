package tw.taipei.veges.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private val PillContainerPadding = 3.dp
private val PillItemSpacing = 4.dp
private val PillItemHeight = 34.dp
private val PillThumbSpringSpec = spring<Float>(
    dampingRatio = 0.85f,
    stiffness = 700f,
)

internal fun pillChoiceIndexForX(
    pointerX: Float,
    containerWidthPx: Float,
    itemCount: Int,
): Int {
    if (itemCount <= 1 || containerWidthPx <= 0f) return 0
    val fraction = (pointerX / containerWidthPx).coerceIn(0f, 1f)
    return (fraction * itemCount).toInt().coerceIn(0, itemCount - 1)
}

@Composable
fun <T> PillChoiceRow(
    items: List<T>,
    selectedItem: T,
    onItemSelected: (T) -> Unit,
    itemLabel: (T) -> String,
    modifier: Modifier = Modifier,
    containerColor: Color? = null,
    selectedContainerColor: Color? = null,
    selectedContentColor: Color? = null,
) {
    if (items.isEmpty()) return
    val background = containerColor ?: MaterialTheme.colorScheme.surfaceContainerLow
    val selectedBackground = selectedContainerColor
        ?: MaterialTheme.colorScheme.surfaceContainerHighest
    val selectedForeground = selectedContentColor
        ?: MaterialTheme.colorScheme.onSurface
    val unselectedForeground = MaterialTheme.colorScheme.onSurfaceVariant

    val density = LocalDensity.current
    val hapticFeedback = LocalHapticFeedback.current
    val spacingPx = with(density) { PillItemSpacing.toPx() }
    val selectedIndex = items.indexOf(selectedItem)

    var containerWidthPx by remember { mutableIntStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }
    var dragThumbOffsetPx by remember { mutableFloatStateOf(0f) }

    val segmentWidthPx = if (containerWidthPx > 0) {
        ((containerWidthPx - spacingPx * (items.size - 1)) / items.size.toFloat())
            .coerceAtLeast(0f)
    } else {
        0f
    }
    val slotStepPx = segmentWidthPx + spacingPx
    val targetThumbOffsetPx = if (selectedIndex >= 0) selectedIndex * slotStepPx else 0f
    val animatedThumbOffsetPx by animateFloatAsState(
        targetValue = if (isDragging) dragThumbOffsetPx else targetThumbOffsetPx,
        animationSpec = PillThumbSpringSpec,
        label = "pill-thumb-offset",
    )
    val thumbOffsetPx = if (isDragging) dragThumbOffsetPx else animatedThumbOffsetPx

    val currentItems by rememberUpdatedState(items)
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentOnItemSelected by rememberUpdatedState(onItemSelected)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(50),
        color = background,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(PillContainerPadding)
                .onSizeChanged { size -> containerWidthPx = size.width }
                .pointerInput(items.size) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (currentItems.size <= 1 || containerWidthPx <= 0) return@awaitEachGesture

                        var dragStarted = false
                        val dragChange = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                            change.consume()
                            dragStarted = true
                        }
                        if (!dragStarted || dragChange == null) return@awaitEachGesture

                        val itemCount = currentItems.size
                        val currentWidth = containerWidthPx.toFloat()
                        val itemWidth = ((currentWidth - spacingPx * (itemCount - 1)) / itemCount)
                            .coerceAtLeast(0f)
                        val maxOffset = ((itemCount - 1) * (itemWidth + spacingPx)).coerceAtLeast(0f)
                        var lastSelectedIndex = currentSelectedIndex

                        fun updateSelection(pointerX: Float) {
                            val clampedX = pointerX.coerceIn(0f, currentWidth)
                            dragThumbOffsetPx = (clampedX - itemWidth / 2f).coerceIn(0f, maxOffset)
                            val hoveredIndex = pillChoiceIndexForX(
                                pointerX = clampedX,
                                containerWidthPx = currentWidth,
                                itemCount = itemCount,
                            )
                            if (hoveredIndex != lastSelectedIndex) {
                                lastSelectedIndex = hoveredIndex
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnItemSelected(currentItems[hoveredIndex])
                            }
                        }

                        isDragging = true
                        try {
                            updateSelection(dragChange.position.x)
                            horizontalDrag(dragChange.id) { change ->
                                change.consume()
                                updateSelection(change.position.x)
                            }
                        } finally {
                            isDragging = false
                        }
                    }
                },
        ) {
            if (selectedIndex >= 0 && segmentWidthPx > 0f) {
                Box(
                    modifier = Modifier
                        .graphicsLayer { translationX = thumbOffsetPx }
                        .width(with(density) { segmentWidthPx.toDp() })
                        .height(PillItemHeight)
                        .clip(RoundedCornerShape(50))
                        .background(selectedBackground),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(PillItemSpacing),
            ) {
                items.forEach { item ->
                    val selected = item == selectedItem
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) selectedForeground else unselectedForeground,
                        label = "pill-item-content-color",
                    )
                    val interactionSource = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(PillItemHeight)
                            .clip(RoundedCornerShape(50))
                            .selectable(
                                selected = selected,
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = { onItemSelected(item) },
                                role = Role.Tab,
                            )
                            .semantics(mergeDescendants = true) { },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = itemLabel(item),
                            style = MaterialTheme.typography.labelLarge,
                            color = contentColor,
                        )
                    }
                }
            }
        }
    }
}
