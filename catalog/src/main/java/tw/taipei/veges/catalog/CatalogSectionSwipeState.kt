package tw.taipei.veges.catalog

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.carousel.CarouselState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
internal class CatalogSectionSwipeState(
    val pagerState: PagerState,
    val carouselState: CarouselState,
    private val coroutineScope: CoroutineScope,
    private val sectionCount: Int,
) {
    private enum class Driver { PAGER, CAROUSEL }

    private var activeDriver: Driver? = null
    private var pagerSyncJob: Job? = null
    private var carouselSettleJob: Job? = null

    var carouselStepPx: Float = 1f
    var pagerWidthPx: Float = 1f

    val selectedSectionIndex: Int
        get() = pagerState.currentPage.validIndex()

    val carouselNestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset {
            if (activeDriver == Driver.PAGER || consumed.x == 0f) return Offset.Zero
            carouselSettleJob?.cancel()
            activeDriver = Driver.CAROUSEL
            val stepPx = carouselStepPx.coerceAtLeast(1f)
            val widthPx = pagerWidthPx.coerceAtLeast(1f)
            val pagerDelta = -consumed.x * (widthPx / stepPx)
            pagerState.dispatchRawDelta(pagerDelta)
            return Offset.Zero
        }
    }

    fun onPagerScrollStateChanged(isScrolling: Boolean) {
        if (isScrolling) {
            if (activeDriver == Driver.CAROUSEL) return
            carouselSettleJob?.cancel()
            activeDriver = Driver.PAGER
            if (pagerSyncJob?.isActive == true) return
            pagerSyncJob = coroutineScope.launch {
                try {
                    var lastPosition = pagerState.currentPage + pagerState.currentPageOffsetFraction
                    carouselState.scroll(MutatePriority.PreventUserInput) {
                        snapshotFlow {
                            pagerState.currentPage + pagerState.currentPageOffsetFraction
                        }
                            .takeWhile { pagerState.isScrollInProgress }
                            .collect { position ->
                                val deltaPages = position - lastPosition
                                lastPosition = position
                                if (deltaPages != 0f) {
                                    scrollBy(deltaPages * carouselStepPx.coerceAtLeast(1f))
                                }
                            }
                    }
                    val target = pagerState.settledPage.validIndex()
                    carouselState.animateScrollToItem(target)
                } finally {
                    if (activeDriver == Driver.PAGER) {
                        activeDriver = null
                    }
                }
            }
        }
    }

    fun onCarouselScrollStateChanged(isScrolling: Boolean) {
        if (isScrolling) {
            if (activeDriver != Driver.PAGER) {
                carouselSettleJob?.cancel()
                activeDriver = Driver.CAROUSEL
            }
            return
        }
        if (activeDriver == Driver.PAGER) return
        val target = carouselState.currentItem.validIndex()
        carouselSettleJob?.cancel()
        carouselSettleJob = coroutineScope.launch {
            try {
                if (pagerState.settledPage != target || pagerState.currentPageOffsetFraction != 0f) {
                    pagerState.animateScrollToPage(
                        page = target,
                        animationSpec = SectionSnapAnimationSpec,
                    )
                }
            } finally {
                if (activeDriver == Driver.CAROUSEL) {
                    activeDriver = null
                }
            }
        }
    }

    fun animateTo(targetIndex: Int) {
        val clamped = targetIndex.validIndex()
        carouselSettleJob?.cancel()
        if (activeDriver == Driver.CAROUSEL) {
            activeDriver = null
        }
        coroutineScope.launch {
            pagerState.animateScrollToPage(
                page = clamped,
                animationSpec = SectionSnapAnimationSpec,
            )
        }
    }

    fun animateBy(direction: Int) {
        animateTo(selectedSectionIndex + direction)
    }

    private fun Int.validIndex(): Int = coerceIn(0, (sectionCount - 1).coerceAtLeast(0))

    companion object {
        val SectionSnapAnimationSpec: AnimationSpec<Float> = spring(
            dampingRatio = 0.9f,
            stiffness = 700f,
        )
    }
}
