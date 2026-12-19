package tw.taipei.veges.designsystem

import org.junit.Assert.assertEquals
import org.junit.Test

class PillChoiceRowTest {
    @Test
    fun mapsPointerPositionAcrossSegments() {
        assertEquals(0, pillChoiceIndexForX(pointerX = -20f, containerWidthPx = 300f, itemCount = 3))
        assertEquals(0, pillChoiceIndexForX(pointerX = 0f, containerWidthPx = 300f, itemCount = 3))
        assertEquals(0, pillChoiceIndexForX(pointerX = 99f, containerWidthPx = 300f, itemCount = 3))
        assertEquals(1, pillChoiceIndexForX(pointerX = 100f, containerWidthPx = 300f, itemCount = 3))
        assertEquals(1, pillChoiceIndexForX(pointerX = 199f, containerWidthPx = 300f, itemCount = 3))
        assertEquals(2, pillChoiceIndexForX(pointerX = 200f, containerWidthPx = 300f, itemCount = 3))
        assertEquals(2, pillChoiceIndexForX(pointerX = 350f, containerWidthPx = 300f, itemCount = 3))
    }

    @Test
    fun handlesFiveDayOptions() {
        assertEquals(0, pillChoiceIndexForX(pointerX = 10f, containerWidthPx = 500f, itemCount = 5))
        assertEquals(2, pillChoiceIndexForX(pointerX = 250f, containerWidthPx = 500f, itemCount = 5))
        assertEquals(4, pillChoiceIndexForX(pointerX = 499f, containerWidthPx = 500f, itemCount = 5))
    }

    @Test
    fun handlesDegenerateBounds() {
        assertEquals(0, pillChoiceIndexForX(pointerX = 50f, containerWidthPx = 0f, itemCount = 3))
        assertEquals(0, pillChoiceIndexForX(pointerX = 50f, containerWidthPx = 300f, itemCount = 1))
    }
}
