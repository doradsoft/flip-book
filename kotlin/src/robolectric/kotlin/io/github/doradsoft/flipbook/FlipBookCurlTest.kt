package io.github.doradsoft.flipbook

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** Inspect real pixels while a finger is still down, before either page has been committed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FlipBookCurlTest : FlipBookFixture() {
    private var time = SystemClock.uptimeMillis()
    private val down = time

    @Before
    fun usePaper() {
        assertEquals(FlipBook.TransitionStyle.SCROLL, book.transitionStyle)
        book.transitionStyle = FlipBook.TransitionStyle.PAGE_CURL
        book.pageAt(0)!!.setBackgroundColor(Color.GREEN)
        book.pageAt(1)!!.setBackgroundColor(Color.RED)
        book.pageAt(2)!!.setBackgroundColor(Color.BLUE)
    }

    @Test
    fun forwardTurnRevealsThePageBeneathAnAngledReverseAndCancelsCleanly() {
        touch(MotionEvent.ACTION_DOWN, 40f)
        touch(MotionEvent.ACTION_MOVE, 280f)
        val frame = snapshot()
        assertEquals(Color.BLUE, frame.getPixel(50, 200))
        assertEquals(Color.RED, frame.getPixel(550, 200))
        // A pale strip of paper between the two solid pages distinguishes a curl from a slide.
        val paper = frame.getPixel(330, 200)
        assertTrue(Color.red(paper) > 200 && Color.green(paper) > 150 && Color.blue(paper) > 150)
        assertTrue(frame.getPixel(240, 30) != frame.getPixel(240, 370))
        assertTrue(commits.isEmpty())
        touch(MotionEvent.ACTION_CANCEL, 280f)
        assertEquals(Color.RED, snapshot().getPixel(50, 200))
        assertTrue(commits.isEmpty())
    }

    @Test
    fun reverseTurnRestoresThePreviousLeafAndStopsAtFirstPage() {
        touch(MotionEvent.ACTION_DOWN, 500f)
        touch(MotionEvent.ACTION_MOVE, 140f)
        val frame = snapshot()
        assertEquals(Color.RED, frame.getPixel(50, 200))
        assertEquals(Color.GREEN, frame.getPixel(550, 200))
        touch(MotionEvent.ACTION_UP, 140f)
        layoutBook()
        touch(MotionEvent.ACTION_DOWN, 500f)
        touch(MotionEvent.ACTION_MOVE, 140f)
        assertEquals(Color.GREEN, snapshot().getPixel(590, 200))
        touch(MotionEvent.ACTION_UP, 140f)
        assertEquals(listOf(0), commits)
    }

    @Test
    fun pageKeyAnimatesTheFoldBeforeCommittingOnce() {
        book.reducedMotionProvider = { false }
        assertTrue(book.handlePageTurnKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PAGE_DOWN)))
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(170))
        book.computeScroll()
        val frame = snapshot()
        assertEquals(Color.BLUE, frame.getPixel(20, 200))
        assertEquals(Color.RED, frame.getPixel(580, 200))
        assertTrue(commits.isEmpty())
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(500))
        repeat(2) { book.computeScroll() }
        assertEquals(listOf(2), commits)
    }

    private fun snapshot() = Bitmap.createBitmap(600, 400, Bitmap.Config.ARGB_8888).also {
        book.draw(Canvas(it))
    }

    private fun touch(action: Int, x: Float) {
        time += 16
        val event = MotionEvent.obtain(down, time, action, x, 350f, 0)
        try {
            assertTrue(book.dispatchTouchEvent(event))
        } finally {
            event.recycle()
        }
    }
}
