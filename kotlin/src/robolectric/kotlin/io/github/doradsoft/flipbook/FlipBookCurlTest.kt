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

    /** Give each sheet a unique color so the image identifies the exposed page. */
    @Before
    fun usePaper() {
        assertEquals(FlipBook.TransitionStyle.SCROLL, book.transitionStyle)
        book.transitionStyle = FlipBook.TransitionStyle.PAGE_CURL
        book.pageAt(0)!!.setBackgroundColor(Color.GREEN)
        book.pageAt(1)!!.setBackgroundColor(Color.RED)
        book.pageAt(2)!!.setBackgroundColor(Color.BLUE)
    }

    /** Verify the visible crease while held and restoration after cancellation. */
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

    /** The shadow follows both edges of the folded corner, even over another white sheet. */
    @Test
    fun lightPaperHasASoftOutlineWithoutAShadowProjectingPastTheCorner() {
        val leaf = book.currentPage()!!.apply { setBackgroundColor(Color.WHITE) }
        val underneath = book.pageAt(2)!!.apply { setBackgroundColor(Color.WHITE) }
        for (direction in intArrayOf(1, -1)) {
            val curl = PageCurl(direction) { canvas, view -> view.draw(canvas) }
            for (grip in floatArrayOf(0.875f, 0.125f)) {
                curl.grip = grip
                val frame = Bitmap.createBitmap(book.width, book.height, Bitmap.Config.ARGB_8888)
                curl.draw(Canvas(frame), leaf, underneath, 0.4f)
                // The free corner is near (438, 278) at 40% travel. Mirror the probes for each grip and binding.
                fun pixel(x: Int, y: Int) = frame.getPixel(
                    if (direction > 0) x else frame.width - 1 - x,
                    if (grip > 0.5f) y else frame.height - 1 - y,
                )

                assertEquals(Color.WHITE, pixel(460, 315))
                assertEquals(Color.WHITE, pixel(478, 355))
                assertTrue("Free edge", Color.green(pixel(423, 235)) in 185..245)
                assertTrue("Side edge", Color.green(pixel(432, 287)) in 200..249)
                val near = Color.green(pixel(440, 280))
                val far = Color.green(pixel(445, 284))
                assertTrue("Corner shadow should fade smoothly", near < far && far < 255)
            }
        }
    }

    /** The first page remains intact when the reader tries to go back again. */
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

    /** Keyboard navigation animates the same fold and saves one position. */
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
