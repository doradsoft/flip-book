package io.github.doradsoft.flipbook

import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** Exercise the public pager API and Android focus dispatch in an attached activity. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FlipBookViewTest : FlipBookFixture() {
    private val advance = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)

    /** Changing the system preference should take effect without recreating the reader. */
    @Test
    fun `default book honors changes to system animation scale on each turn`() {
        val reader = FlipBook(activity, 10..12)
        activity.setContentView(reader)
        reader.adapter = book.adapter
        book = reader
        book.snapTo(10)
        layoutBook()
        assertEquals(ReadingDirection.LEFT_TO_RIGHT, book.direction)
        val right = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)

        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        assertTrue(book.handlePageTurnKey(right))
        assertEquals(listOf(11), commits)
        layoutBook()
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        assertTrue(book.handlePageTurnKey(right))
        assertEquals(11, book.position)
        finishAnimation()
        assertEquals(listOf(11, 12), commits)
    }

    /** Preserve the incoming page's scroll position and expose only that page to accessibility. */
    @Test
    fun `keyboard turn keeps the overlapping pages and recycles only the distant view`() {
        val previous = requireNotNull(book.pageAt(0))
        val current = requireNotNull(book.currentPage())
        val next = requireNotNull(book.pageAt(2))
        next.scrollTo(0, 75)
        assertEquals(-book.width, next.left)
        assertEquals(book.height, next.height)
        assertTrue(book.requestFocus())

        assertTrue(book.dispatchKeyEvent(advance))
        assertTrue(book.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT)))
        layoutBook()
        assertEquals(listOf(2), commits)
        assertSame(next, book.currentPage())
        assertEquals(75, next.scrollY)
        assertEquals(0, next.left)
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_YES, next.importantForAccessibility)
        assertSame(current, book.pageAt(1))
        assertEquals(book.width, current.left)
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, current.importantForAccessibility)
        assertNull(book.pageAt(0))
        assertSame(previous, book.pageAt(3))
        assertEquals(3, previous.tag)
        assertEquals(3, book.childCount)
    }

    /** Content growth in one page must not remeasure unchanged parked pages. */
    @Test
    fun `a dirty page is measured without disturbing clean neighbors`() {
        val current = requireNotNull(book.currentPage()) as PageView
        val next = requireNotNull(book.pageAt(2)) as PageView
        val currentMeasures = current.measureCount
        val nextMeasures = next.measureCount

        current.requestLayout()
        layoutBook()

        assertEquals(currentMeasures + 1, current.measureCount)
        assertEquals(nextMeasures, next.measureCount)
    }

    /** Changing how turns move requires a fresh physical layout pass. */
    @Test
    fun `changing transition style schedules relayout`() {
        assertFalse(book.isLayoutRequested)
        book.transitionStyle = FlipBook.TransitionStyle.PAGE_CURL
        assertTrue(book.isLayoutRequested)
    }

    /** Replacing an adapter must release its views with their original focus settings. */
    @Test
    fun `focus follows the visible page and detached pages regain their own policies`() {
        val adapter = requireNotNull(book.adapter)
        book.adapter = object : FlipBook.PageAdapter by adapter {
            override fun bindPage(position: Int, recycled: View?): View =
                FrameLayout(activity).apply {
                    descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
                    isFocusableInTouchMode = true
                }
        }
        layoutBook()
        val current = requireNotNull(book.currentPage())
        val next = book.pageAt(2) as ViewGroup
        assertTrue(current.requestFocus())
        assertFalse(next.isFocusable)
        assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS, next.descendantFocusability)
        assertTrue(book.handlePageTurnKey(advance))
        assertTrue(next.isFocused)
        assertTrue(next.isFocusableInTouchMode)
        assertEquals(ViewGroup.FOCUS_AFTER_DESCENDANTS, next.descendantFocusability)
        assertFalse(current.isFocusable)

        book.adapter = null
        assertEquals(0, book.childCount)
        assertNull(book.currentPage())
        assertNull(current.parent)
        assertTrue(current.isFocusableInTouchMode)
        assertEquals(2, book.position)
        assertFalse(book.handlePageTurnKey(advance))
        book.adapter = adapter
        assertEquals(2, book.currentPage()?.tag)
        assertEquals(listOf(2), commits)
    }

    /** Hosts rely on the return value to decide whether to dispatch a key elsewhere. */
    @Test
    fun `unavailable books decline forwarded keys and the last page consumes without turning`() {
        book.keyboardTurnsAllowed = { false }
        assertFalse(book.handlePageTurnKey(advance))
        book.keyboardTurnsAllowed = { true }
        book.isEnabled = false
        assertFalse(book.handlePageTurnKey(advance))
        book.isEnabled = true
        book.visibility = View.INVISIBLE
        assertFalse(book.handlePageTurnKey(advance))
        book.visibility = View.VISIBLE
        assertFalse(book.handlePageTurnKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)))
        assertEquals(1, book.position)
        book.snapTo(4)
        assertTrue(book.handlePageTurnKey(advance))
        assertEquals(4, book.position)
        assertEquals(2, book.childCount)
        assertTrue(commits.isEmpty())
    }

    /** Drive individual frames to observe the committed page while an animation is in progress. */
    @Test
    fun `animated turns publish once after settling and a snap cancels pending motion`() {
        book.reducedMotionProvider = { false }
        val current = requireNotNull(book.currentPage())
        assertTrue(book.handlePageTurnKey(advance))
        ShadowSystemClock.advanceBy(Duration.ofMillis(50))
        book.computeScroll()
        assertEquals(0, current.left)
        assertTrue(current.translationX > 0f && current.translationX < book.width)
        assertSame(current, book.currentPage())
        assertTrue(commits.isEmpty())
        assertTrue(book.handlePageTurnKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PAGE_UP)))
        finishAnimation()
        assertEquals(2, book.position)
        assertEquals(listOf(2), commits)

        assertTrue(book.handlePageTurnKey(advance))
        book.snapTo(0)
        finishAnimation()
        assertEquals(0, book.currentPage()?.tag)
        assertEquals(listOf(2), commits)
    }

    private fun finishAnimation() {
        ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
        // OverScroller returns its final offset on one frame and reports completion on the next.
        book.computeScroll()
        book.computeScroll()
        layoutBook()
    }

    /** Invalid navigation must leave the already bound preview intact. */
    @Test
    fun `a preview can select its only page before the adapter is available`() {
        val preview = FlipBook(activity)
        assertNull(preview.position)
        assertNull(preview.currentPage())
        assertFalse(preview.handlePageTurnKey(advance))
        preview.snapTo(0)
        assertNull(preview.currentPage())
        preview.adapter = book.adapter
        val page = requireNotNull(preview.currentPage())
        assertEquals(1, preview.childCount)
        assertThrows(IllegalArgumentException::class.java) { preview.snapTo(1) }
        assertSame(page, preview.currentPage())
        assertTrue(commits.isEmpty())
    }
}
