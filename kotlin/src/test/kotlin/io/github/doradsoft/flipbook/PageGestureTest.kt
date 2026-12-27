package io.github.doradsoft.flipbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Touch ownership transitions shared by child interception and direct handling. */
class PageGestureTest {
    private val gesture = PageGesture(touchSlop = 10)

    /** Child taps are preserved and the intercepted movement is counted once. */
    @Test
    fun `horizontal movement must clear slop and is applied only once`() {
        gesture.begin(100f, 50f, interrupting = false)
        assertEquals(0f, gesture.move(90f, 50f) { _, _ -> false }, 0f)
        assertTrue(gesture.stationary)
        assertEquals(-20f, gesture.move(80f, 50f) { _, _ -> false }, 0f)
        assertTrue(gesture.dragging)
        assertEquals(0f, gesture.move(80f, 50f) { _, _ -> false }, 0f)
        assertEquals(-15f, gesture.move(65f, 50f) { _, _ -> false }, 0f)
    }

    /** The first move is outside tap slop but does not yet start a vertical scroll. */
    @Test
    fun `an ambiguous diagonal start can become a horizontal turn`() {
        gesture.begin(200f, 50f, interrupting = false)
        assertEquals(0f, gesture.move(189f, 58f) { _, _ -> false }, 0f)
        assertFalse(gesture.stationary)
        assertFalse(gesture.dragging)
        assertEquals(-180f, gesture.move(20f, 58f) { _, _ -> false }, 0f)
        assertTrue(gesture.dragging)
    }

    /** Never take a gesture back from the child after the direction is resolved. */
    @Test
    fun `an ambiguous start respects nested content and subsequent vertical scrolling`() {
        gesture.begin(0f, 0f, interrupting = false)
        gesture.move(11f, 8f) { _, _ -> true }
        assertEquals(0f, gesture.move(180f, 8f) { _, _ -> false }, 0f)
        gesture.begin(0f, 0f, interrupting = false)
        gesture.move(11f, 8f) { _, _ -> false }
        gesture.move(11f, 12f) { _, _ -> false }
        assertEquals(0f, gesture.move(180f, 12f) { _, _ -> false }, 0f)
    }

    /** Vertical scrolling cannot change ownership midway. */
    @Test
    fun `a vertical start stays with the content`() {
        gesture.begin(0f, 0f, interrupting = false)
        assertEquals(0f, gesture.move(8f, 20f) { _, _ -> false }, 0f)
        assertEquals(0f, gesture.move(100f, 20f) { _, _ -> false }, 0f)
        assertFalse(gesture.dragging)
    }

    /** A nested pager keeps the full horizontal drag, including movement outside its hit box. */
    @Test
    fun `the initial hit decides ownership for the complete nested drag`() {
        gesture.begin(10f, 15f, interrupting = false)
        val delta = gesture.move(50f, 15f) { x, y -> x == 10f && y == 15f }
        assertEquals(0f, delta, 0f)
        assertEquals(0f, gesture.move(90f, 15f) { _, _ -> false }, 0f)
        assertFalse(gesture.dragging)
    }

    /** A new touch can reclaim a settle, but a cancelled sequence cannot resume. */
    @Test
    fun `interruption immediately takes ownership until cancellation`() {
        gesture.begin(50f, 10f, interrupting = true)
        assertTrue(gesture.dragging)
        assertEquals(1f, gesture.move(51f, 10f) { _, _ -> false }, 0f)
        gesture.end()
        assertEquals(0f, gesture.move(90f, 10f) { _, _ -> false }, 0f)
        assertFalse(gesture.dragging)
        gesture.begin(50f, 10f, interrupting = false)
        assertTrue(gesture.stationary)
    }
}
