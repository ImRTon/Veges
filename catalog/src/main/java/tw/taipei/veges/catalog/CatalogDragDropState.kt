package tw.taipei.veges.catalog

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val CatalogItemKeyPrefix = "catalog-item:"

internal fun catalogItemKey(conceptId: String): String = "$CatalogItemKeyPrefix$conceptId"

private fun Any.conceptIdOrNull(): String? =
    (this as? String)
        ?.takeIf { it.startsWith(CatalogItemKeyPrefix) }
        ?.removePrefix(CatalogItemKeyPrefix)

internal class CatalogDragDropState(
    private val lazyListState: LazyListState,
    private val coroutineScope: CoroutineScope,
    private val firstDraggableIndex: Int,
    private val edgeScrollZonePx: Float,
    private val maxScrollSpeedPxPerSec: Float,
    private val onMove: (draggedConceptId: String, targetConceptId: String) -> Boolean,
) {
    private var draggedItemKey by mutableStateOf<Any?>(null)
    private var currentPointerY by mutableFloatStateOf(0f)
    private var pointerOffsetInItem = 0f
    private var draggedItemSize = 0
    private var lastKnownDraggedItemOffset by mutableFloatStateOf(0f)
    private var pendingSwapFromIndex: Int? = null
    private var autoScrollSpeedPxPerSec = 0f
    private var scrollJob: Job? = null

    val isDragging: Boolean
        get() = draggedItemKey != null

    val draggedConceptId: String?
        get() = draggedItemKey?.conceptIdOrNull()

    val draggedItemOffset: Float
        get() = draggedItemInfo
            ?.let { item -> clampedDesiredTop() - item.offset }
            ?: lastKnownDraggedItemOffset

    private val draggedItemInfo: LazyListItemInfo?
        get() = lazyListState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.key == draggedItemKey }

    fun onDragStart(pointerY: Float): Boolean {
        val pointerInContent = pointerY - lazyListState.layoutInfo.beforeContentPadding
        val item = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull {
            it.key.conceptIdOrNull() != null &&
                pointerInContent.toInt() in it.offset..(it.offset + it.size)
        } ?: return false
        draggedItemKey = item.key
        draggedItemSize = item.size
        pointerOffsetInItem = pointerInContent - item.offset
        currentPointerY = pointerInContent
        lastKnownDraggedItemOffset = 0f
        pendingSwapFromIndex = null
        return true
    }

    fun onDrag(pointerY: Float) {
        if (!isDragging) return
        currentPointerY = pointerY - lazyListState.layoutInfo.beforeContentPadding
        rememberDraggedItemOffset()
        moveIfNeeded()
        updateAutoScroll(computeAutoScrollSpeed())
    }

    private fun hasMoreDraggableAbove(firstDraggable: LazyListItemInfo?): Boolean {
        if (!lazyListState.canScrollBackward) return false
        if (firstDraggable == null) return true
        return firstDraggable.index > firstDraggableIndex || firstDraggable.offset < 0
    }

    private fun clampedDesiredTop(): Float {
        val layoutInfo = lazyListState.layoutInfo
        val viewportStart = layoutInfo.viewportStartOffset.toFloat()
        val viewportEnd = layoutInfo.viewportEndOffset.toFloat()
        val rawDesiredTop = currentPointerY - pointerOffsetInItem
        val visibleDraggable = layoutInfo.visibleItemsInfo.filter { it.key.conceptIdOrNull() != null }
        val firstDraggable = visibleDraggable.firstOrNull()
        val lastDraggable = visibleDraggable.lastOrNull()

        val hasMoreAbove = hasMoreDraggableAbove(firstDraggable)
        val hasMoreBelow = lazyListState.canScrollForward

        val minTop = if (!hasMoreAbove && firstDraggable != null) {
            firstDraggable.offset.toFloat()
        } else {
            viewportStart - draggedItemSize * 0.15f
        }
        val maxTop = if (!hasMoreBelow && lastDraggable != null) {
            (lastDraggable.offset + lastDraggable.size - draggedItemSize).toFloat()
        } else {
            viewportEnd - draggedItemSize * 0.85f
        }
        return if (minTop <= maxTop) {
            rawDesiredTop.coerceIn(minTop, maxTop)
        } else {
            minTop
        }
    }

    private fun moveIfNeeded() {
        val draggedItem = draggedItemInfo ?: return
        val pendingFrom = pendingSwapFromIndex
        if (pendingFrom != null) {
            if (draggedItem.index == pendingFrom) return
            pendingSwapFromIndex = null
        }

        val rawCenter = (currentPointerY - pointerOffsetInItem) + draggedItemSize / 2f
        val visibleDraggable = lazyListState.layoutInfo.visibleItemsInfo
            .filter { it.key.conceptIdOrNull() != null }
        if (visibleDraggable.size <= 1) return

        val draggedMidpoint = draggedItem.offset + draggedItem.size / 2f
        val targetItem = if (rawCenter < draggedMidpoint) {
            visibleDraggable.lastOrNull { candidate ->
                candidate.index < draggedItem.index &&
                    rawCenter < candidate.offset + candidate.size / 2f
            }
        } else {
            visibleDraggable.firstOrNull { candidate ->
                candidate.index > draggedItem.index &&
                    rawCenter > candidate.offset + candidate.size / 2f
            }
        } ?: return

        val draggedId = draggedItem.key.conceptIdOrNull() ?: return
        val targetId = targetItem.key.conceptIdOrNull() ?: return

        val anchorIndex = lazyListState.firstVisibleItemIndex
        val anchorOffset = lazyListState.firstVisibleItemScrollOffset
        val preserveAnchor = draggedItem.index == anchorIndex || targetItem.index == anchorIndex

        pendingSwapFromIndex = draggedItem.index
        val moved = onMove(draggedId, targetId)
        if (!moved) {
            pendingSwapFromIndex = null
            return
        }
        if (preserveAnchor) {
            lazyListState.requestScrollToItem(anchorIndex, anchorOffset)
        }
    }

    private fun computeAutoScrollSpeed(): Float {
        val layoutInfo = lazyListState.layoutInfo
        val viewportStart = layoutInfo.viewportStartOffset.toFloat()
        val viewportEnd = layoutInfo.viewportEndOffset.toFloat()
        val viewportHeight = (viewportEnd - viewportStart).coerceAtLeast(1f)
        val edgeZone = min(edgeScrollZonePx, viewportHeight * 0.22f).coerceAtLeast(1f)
        val visibleDraggable = layoutInfo.visibleItemsInfo.filter { it.key.conceptIdOrNull() != null }
        val firstDraggable = visibleDraggable.firstOrNull()
        val desiredTop = currentPointerY - pointerOffsetInItem
        val desiredBottom = desiredTop + draggedItemSize

        return when {
            desiredTop < viewportStart + edgeZone && hasMoreDraggableAbove(firstDraggable) -> {
                val fraction = ((viewportStart + edgeZone - desiredTop) / edgeZone).coerceIn(0f, 1f)
                -maxScrollSpeedPxPerSec * fraction * fraction
            }

            desiredBottom > viewportEnd - edgeZone && lazyListState.canScrollForward -> {
                val fraction = ((desiredBottom - (viewportEnd - edgeZone)) / edgeZone).coerceIn(0f, 1f)
                maxScrollSpeedPxPerSec * fraction * fraction
            }

            else -> 0f
        }
    }

    private fun rememberDraggedItemOffset() {
        draggedItemInfo?.let { item ->
            lastKnownDraggedItemOffset = clampedDesiredTop() - item.offset
        }
    }

    private fun updateAutoScroll(speedPxPerSec: Float) {
        autoScrollSpeedPxPerSec = speedPxPerSec
        if (speedPxPerSec == 0f) {
            scrollJob?.cancel()
            scrollJob = null
        } else if (scrollJob?.isActive != true) {
            scrollJob = coroutineScope.launch {
                var lastFrameTimeNanos = withFrameNanos { it }
                while (isActive && autoScrollSpeedPxPerSec != 0f) {
                    val frameTimeNanos = withFrameNanos { it }
                    val dtSeconds = ((frameTimeNanos - lastFrameTimeNanos) / 1_000_000_000f)
                        .coerceIn(0f, 0.032f)
                    lastFrameTimeNanos = frameTimeNanos
                    val delta = autoScrollSpeedPxPerSec * dtSeconds
                    if (delta != 0f) {
                        val consumed = lazyListState.scrollBy(delta)
                        rememberDraggedItemOffset()
                        moveIfNeeded()
                        autoScrollSpeedPxPerSec = computeAutoScrollSpeed()
                        if (consumed == 0f) break
                    }
                }
            }
        }
    }

    fun onDragEnd() {
        autoScrollSpeedPxPerSec = 0f
        scrollJob?.cancel()
        scrollJob = null
        draggedItemKey = null
        currentPointerY = 0f
        pointerOffsetInItem = 0f
        draggedItemSize = 0
        lastKnownDraggedItemOffset = 0f
        pendingSwapFromIndex = null
    }
}
