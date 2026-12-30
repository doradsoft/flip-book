package io.github.doradsoft.flipbook

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val POSITION = 4
private const val WIDTH = 1_000
private const val DRAG = 250f
private const val MINIMUM_FLING = 100
private const val FLING = 500f

/** Page geometry, keyboard navigation and drag decisions without an emulator. */
class PageTurnsTest {
    private val rtl = PageTurns(3..5, ReadingDirection.RIGHT_TO_LEFT, MINIMUM_FLING)
    private val ltr = PageTurns(3..5, ReadingDirection.LEFT_TO_RIGHT, MINIMUM_FLING)

    /** Lost capture always returns to the current page. */
    @Test
    fun `cancellation defeats distance and velocity in either direction`() {
        for (offset in listOf(-2 * DRAG, 0f, 2 * DRAG)) {
            assertEquals(POSITION, rtl.releaseTarget(POSITION, offset, WIDTH, -offset, true))
            assertEquals(POSITION, ltr.releaseTarget(POSITION, offset, WIDTH, offset, true))
        }
    }

    /** The user's system preference can bypass the scroller. */
    @Test
    fun `reduced motion skips settling`() {
        assertEquals(0, rtl.settleDurationMillis(reducedMotion = true))
        assertEquals(220, rtl.settleDurationMillis(reducedMotion = false))
    }

    /** Only horizontal keys mirror, while Page Down still means advance. */
    @Test
    fun `arrow keys follow reading direction and page keys stay logical`() {
        assertEquals(1, rtl.keyboardDelta(KeyEvent.KEYCODE_DPAD_LEFT))
        assertEquals(-1, rtl.keyboardDelta(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertEquals(-1, ltr.keyboardDelta(KeyEvent.KEYCODE_DPAD_LEFT))
        assertEquals(1, ltr.keyboardDelta(KeyEvent.KEYCODE_DPAD_RIGHT))
        for (book in listOf(ltr, rtl)) {
            assertEquals(1, book.keyboardDelta(KeyEvent.KEYCODE_PAGE_DOWN))
            assertEquals(-1, book.keyboardDelta(KeyEvent.KEYCODE_PAGE_UP))
            assertEquals(0, book.keyboardDelta(KeyEvent.KEYCODE_ENTER))
            assertEquals(3, book.turnTarget(3, -1))
            assertEquals(5, book.turnTarget(5, 1))
            assertEquals(5, book.turnTarget(4, 1))
            assertEquals(3, book.turnTarget(4, -1))
            assertEquals(2, book.turnTarget(2, 1))
        }
    }

    /** A touch prepares the first hardware key without taking focus from controls or editors. */
    @Test
    fun `reading taps prepare keyboard navigation only when the pager may own focus`() {
        assertTrue(rtl.shouldFocusOnTouch(keysAllowed = true, hasFocusWithin = false, editing = false))
        assertFalse(rtl.shouldFocusOnTouch(keysAllowed = false, hasFocusWithin = false, editing = false))
        assertFalse(rtl.shouldFocusOnTouch(keysAllowed = true, hasFocusWithin = true, editing = false))
        assertFalse(rtl.shouldFocusOnTouch(keysAllowed = true, hasFocusWithin = false, editing = true))
    }

    /** Held or overlapping keypresses must not double-commit. */
    @Test
    fun `one key press can start only one page turn`() {
        assertTrue(rtl.startsKeyboardTurn(KeyEvent.ACTION_DOWN, 0, busy = false))
        assertFalse(rtl.startsKeyboardTurn(KeyEvent.ACTION_UP, 0, busy = false))
        assertFalse(rtl.startsKeyboardTurn(KeyEvent.ACTION_DOWN, 1, busy = false))
        assertFalse(rtl.startsKeyboardTurn(KeyEvent.ACTION_DOWN, 0, busy = true))
    }

    /** A leftward finger motion previews the next right-to-left page. */
    @Test
    fun `RTL drag keeps both adjacent pages flush against the current page`() {
        assertEquals(WIDTH, rtl.pageLeft(POSITION, POSITION + 1, WIDTH, 0f))
        val offset = rtl.drag(POSITION, 0f, -DRAG, WIDTH)
        assertEquals(-DRAG.toInt(), rtl.pageLeft(POSITION, POSITION, WIDTH, offset))
        assertEquals(WIDTH - DRAG.toInt(), rtl.pageLeft(POSITION, POSITION + 1, WIDTH, offset))
        assertEquals(-WIDTH - DRAG.toInt(), rtl.pageLeft(POSITION, POSITION - 1, WIDTH, offset))
        val reverse = rtl.drag(POSITION, 0f, DRAG, WIDTH)
        assertEquals(-WIDTH + DRAG.toInt(), rtl.pageLeft(POSITION, POSITION - 1, WIDTH, reverse))
        assertEquals(WIDTH + DRAG.toInt(), rtl.pageLeft(POSITION, POSITION + 1, WIDTH, reverse))
    }

    /** Transforming a scrolling page preserves the physical direction of the existing layout geometry. */
    @Test
    fun `scroll translation follows the finger in physical pixels`() {
        val rtlOffset = rtl.drag(POSITION, 0f, -DRAG, WIDTH)
        val ltrOffset = ltr.drag(POSITION, 0f, DRAG, WIDTH)
        assertEquals(-DRAG, rtl.pageTranslationX(rtlOffset), 0f)
        assertEquals(DRAG, ltr.pageTranslationX(ltrOffset), 0f)
        assertEquals(0f, rtl.pageTranslationX(0f), 0f)
    }

    /** LTR advancement reverses physical movement and preserves logical page order. */
    @Test
    fun `LTR drag and RTL drag mirror the same logical turn`() {
        for (movement in listOf(-DRAG, DRAG)) {
            val offset = rtl.drag(POSITION, 0f, movement, WIDTH)
            assertEquals(offset, ltr.drag(POSITION, 0f, -movement, WIDTH), 0f)
            for (index in rtl.window(POSITION)) {
                assertEquals(
                    rtl.pageLeft(POSITION, index, WIDTH, offset),
                    -ltr.pageLeft(POSITION, index, WIDTH, offset),
                )
            }
        }
    }

    /** Both distance and fling intent must have the correct sign. */
    @Test
    fun `short flings require matching velocity and long drags need no fling`() {
        fun release(book: PageTurns, offset: Float, velocity: Float) =
            book.releaseTarget(POSITION, offset, WIDTH, velocity, cancelled = false)
        assertEquals(POSITION, release(rtl, DRAG, 0f))
        assertEquals(POSITION, release(rtl, DRAG, -MINIMUM_FLING.toFloat()))
        assertEquals(POSITION + 1, release(rtl, DRAG, -MINIMUM_FLING - 1f))
        assertEquals(POSITION, release(rtl, DRAG, FLING))
        assertEquals(POSITION + 1, release(rtl, DRAG, -FLING))
        assertEquals(POSITION - 1, release(rtl, -DRAG, FLING))
        assertEquals(POSITION + 1, release(ltr, DRAG, FLING))
        assertEquals(POSITION - 1, release(ltr, -DRAG, -FLING))
        assertEquals(POSITION + 1, release(rtl, DRAG + 1, 0f))
        assertEquals(POSITION - 1, release(ltr, -DRAG - 1, 0f))
    }

    /** A drag cannot move past an adjacent page even after retaking an animation. */
    @Test
    fun `resistance and clamping protect the first and last pages`() {
        assertEquals(DRAG / 3, rtl.drag(5, 0f, -DRAG, WIDTH), 0f)
        assertEquals(-DRAG / 3, rtl.drag(3, 0f, DRAG, WIDTH), 0f)
        assertEquals(WIDTH.toFloat(), rtl.drag(POSITION, DRAG, -WIDTH.toFloat(), WIDTH), 0f)
        assertEquals(5, rtl.releaseTarget(5, DRAG, WIDTH, -FLING, false))
        assertEquals(3, rtl.releaseTarget(3, -DRAG, WIDTH, FLING, false))
        assertEquals(POSITION, rtl.releaseTarget(POSITION, DRAG, 0, -FLING, false))
    }

    /** Endpoints may include zero, negative numbers and the Int limits. */
    @Test
    fun `arbitrary page ranges reserve no sentinel value and never wrap`() {
        val singleton = PageTurns(0..0, ReadingDirection.RIGHT_TO_LEFT, MINIMUM_FLING)
        assertEquals(0..0, singleton.window(0))
        assertEquals(0, singleton.turnTarget(0, 1))
        val wide = PageTurns(Int.MIN_VALUE..Int.MAX_VALUE, ReadingDirection.LEFT_TO_RIGHT, MINIMUM_FLING)
        assertEquals(-1..1, wide.window(0))
        assertEquals(Int.MIN_VALUE..Int.MIN_VALUE + 1, wide.window(Int.MIN_VALUE))
        assertEquals(Int.MAX_VALUE - 1..Int.MAX_VALUE, wide.window(Int.MAX_VALUE))
    }

    /** An empty range has no valid initial position. */
    @Test(expected = IllegalArgumentException::class)
    fun `empty page ranges are rejected`() {
        PageTurns(IntRange.EMPTY, ReadingDirection.LEFT_TO_RIGHT, MINIMUM_FLING)
    }
}
