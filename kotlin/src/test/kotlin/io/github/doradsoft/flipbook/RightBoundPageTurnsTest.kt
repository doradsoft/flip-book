package io.github.doradsoft.flipbook

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Test

private const val CENTER = 1
private const val WIDTH = 1_000
private const val DRAG = 400f
private const val FLING = 500f
private const val MINIMUM_FLING = 100

/** A book bound on the right has its next page on the left, with RTL keyboard navigation. */
class RightBoundPageTurnsTest {
    private val book = PageTurns(0..2, PageOrder.RIGHT_BOUND, MINIMUM_FLING)

    @Test
    fun `a rightward drag and the left arrow both advance`() {
        assertEquals(ReadingDirection.RIGHT_TO_LEFT, PageOrder.RIGHT_BOUND.direction)
        assertEquals(2, swipe(DRAG))
        assertEquals(0, swipe(-DRAG))
        assertEquals(2, press(KeyEvent.KEYCODE_DPAD_LEFT))
        assertEquals(0, press(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertEquals(2, press(KeyEvent.KEYCODE_PAGE_DOWN))
        assertEquals(0, press(KeyEvent.KEYCODE_PAGE_UP))
    }

    @Test
    fun `next page enters from the left and all pages follow the finger`() {
        for (movement in listOf(-DRAG, 0f, DRAG)) {
            val offset = book.drag(CENTER, 0f, movement, WIDTH)
            val displacement = movement.toInt()
            assertEquals(displacement - WIDTH, book.pageLeft(CENTER, 2, WIDTH, offset))
            assertEquals(displacement, book.pageLeft(CENTER, CENTER, WIDTH, offset))
            assertEquals(displacement + WIDTH, book.pageLeft(CENTER, 0, WIDTH, offset))
            assertEquals(movement, book.pageTranslationX(offset), 0f)
        }
    }

    @Test
    fun `short drags need a matching fling and cancellation always wins`() {
        val short = DRAG / 2
        assertEquals(2, swipe(short, FLING))
        assertEquals(0, swipe(-short, -FLING))
        assertEquals(CENTER, swipe(short, -FLING))
        assertEquals(CENTER, swipe(-short, FLING))
        assertEquals(CENTER, swipe(DRAG, FLING, cancelled = true))
        assertEquals(CENTER, swipe(-DRAG, -FLING, cancelled = true))
    }

    @Test
    fun `neither swipes nor keys can cross either end of the range`() {
        assertEquals(0, swipe(-DRAG, -FLING, position = 0))
        assertEquals(2, swipe(DRAG, FLING, position = 2))
        assertEquals(0, press(KeyEvent.KEYCODE_DPAD_RIGHT, position = 0))
        assertEquals(2, press(KeyEvent.KEYCODE_DPAD_LEFT, position = 2))
    }

    private fun press(key: Int, position: Int = CENTER) = book.turnTarget(position, book.keyboardDelta(key))

    private fun swipe(movement: Float, velocity: Float = 0f, cancelled: Boolean = false, position: Int = CENTER): Int {
        val offset = book.drag(position, 0f, movement, WIDTH)
        return book.releaseTarget(position, offset, WIDTH, velocity, cancelled)
    }
}
