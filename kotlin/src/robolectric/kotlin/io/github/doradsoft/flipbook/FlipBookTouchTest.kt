package io.github.doradsoft.flipbook

import android.os.SystemClock
import android.view.MotionEvent
import android.view.MotionEvent.ACTION_CANCEL
import android.view.MotionEvent.ACTION_DOWN
import android.view.MotionEvent.ACTION_MOVE
import android.view.MotionEvent.ACTION_UP
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Dispatch touch sequences through the view hierarchy so child interception participates. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FlipBookTouchTest : FlipBookFixture() {
    /** The moving pages are hidden from accessibility until the reader settles. */
    @Test
    fun `a rightward swipe over clickable content moves both pages but commits only on release`() {
        val current = requireNotNull(book.currentPage())
        val next = requireNotNull(book.pageAt(2))
        current.isClickable = true
        touch(ACTION_DOWN, 100f)
        touch(ACTION_MOVE, 340f)
        assertEquals(0, current.left)
        assertEquals(-book.width, next.left)
        assertEquals(240f, visualLeft(current), 0f)
        assertEquals(240f - book.width, visualLeft(next), 0f)
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, current.importantForAccessibility)
        assertSame(current, book.currentPage())
        assertTrue(commits.isEmpty())

        touch(ACTION_UP, 340f)
        layoutBook()
        assertSame(next, book.currentPage())
        assertEquals(0, next.left)
        assertEquals(0f, next.translationX, 0f)
        assertEquals(listOf(2), commits)
    }

    /** Cancellation takes precedence even after a drag passes the normal commit distance. */
    @Test
    fun `cancelling a long drag restores the page and permits a fresh turn`() {
        val current = requireNotNull(book.currentPage())
        val importance = current.importantForAccessibility
        touch(ACTION_DOWN, 520f)
        touch(ACTION_MOVE, 100f)
        assertEquals(0, current.left)
        assertEquals(-420f, visualLeft(current), 0f)
        touch(ACTION_CANCEL, 100f)
        assertSame(current, book.currentPage())
        assertEquals(0, current.left)
        assertEquals(0f, current.translationX, 0f)
        assertEquals(importance, current.importantForAccessibility)
        assertTrue(commits.isEmpty())

        touch(ACTION_DOWN, 520f)
        touch(ACTION_MOVE, 100f)
        touch(ACTION_UP, 100f)
        assertEquals(listOf(0), commits)
    }

    /** Cross the scroller boundary in both directions to check ownership at the initial contact. */
    @Test
    fun `a nested horizontal scroller owns only drags that start inside it`() {
        val scroller = HorizontalScrollView(activity).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            addView(View(activity).apply { minimumWidth = 1200 }, 1200, 200)
        }
        val page = book.currentPage() as FrameLayout
        page.addView(scroller, FrameLayout.LayoutParams(300, 200).apply { leftMargin = 150 })
        layoutBook()
        assertTrue(scroller.canScrollHorizontally(1))

        touch(ACTION_DOWN, 410f)
        touch(ACTION_MOVE, 340f)
        touch(ACTION_MOVE, 40f)
        touch(ACTION_UP, 40f)
        assertTrue(scroller.scrollX > 0)
        assertEquals(0, page.left)
        assertTrue(commits.isEmpty())

        touch(ACTION_DOWN, 50f)
        touch(ACTION_MOVE, 350f)
        touch(ACTION_UP, 350f)
        assertEquals(listOf(2), commits)
    }

    /** A late horizontal movement must preserve the vertical gesture's original intent. */
    @Test
    fun `a tap clicks the book but a vertical gesture neither clicks nor turns`() {
        var clicks = 0
        book.setOnClickListener { clicks++ }
        touch(ACTION_DOWN, 120f)
        touch(ACTION_UP, 120f)
        assertEquals(1, clicks)

        touch(ACTION_DOWN, 120f)
        touch(ACTION_MOVE, 120f, 300f)
        touch(ACTION_MOVE, 450f, 300f)
        touch(ACTION_UP, 450f, 300f)
        assertEquals(1, clicks)
        assertEquals(1, book.position)
        assertTrue(commits.isEmpty())
    }

    private var eventTime = SystemClock.uptimeMillis()
    private var downTime = eventTime

    private fun visualLeft(view: View): Float = view.left + view.translationX

    private fun touch(action: Int, x: Float, y: Float = 100f) {
        eventTime += 16
        if (action == ACTION_DOWN) downTime = eventTime
        val event = MotionEvent.obtain(downTime, eventTime, action, x, y, 0)
        try {
            assertTrue(book.dispatchTouchEvent(event))
        } finally {
            event.recycle()
        }
    }
}
