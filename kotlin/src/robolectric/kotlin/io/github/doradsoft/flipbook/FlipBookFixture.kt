package io.github.doradsoft.flipbook

import android.app.Activity
import android.view.View
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import org.junit.After
import org.junit.Before
import org.robolectric.Robolectric
import org.robolectric.android.controller.ActivityController

/** Attach the book to a window so focus, key dispatch and visibility behave as in a reader. */
abstract class FlipBookFixture {
    private lateinit var controller: ActivityController<Activity>
    protected val activity: Activity get() = controller.get()
    protected lateinit var book: FlipBook
    protected val commits = mutableListOf<Int>()

    protected inner class PageView : FrameLayout(activity) {
        var measureCount = 0
            private set

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            measureCount++
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }

    /** Start on an interior page so either direction can turn without hitting a boundary. */
    @Before
    fun openBook() {
        controller = Robolectric.buildActivity(Activity::class.java).setup()
        book = FlipBook.rightBound(activity, 0..4)
        activity.setContentView(book)
        book.reducedMotionProvider = { true }
        book.adapter = object : FlipBook.PageAdapter {
            override fun bindPage(position: Int, recycled: View?): View {
                check(recycled?.parent == null)
                return (recycled ?: PageView()).apply {
                    tag = position
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                }
            }

            override fun onPositionCommitted(position: Int) {
                commits += position
            }
        }
        book.snapTo(1)
        layoutBook()
    }

    protected fun layoutBook() {
        book.measure(
            MeasureSpec.makeMeasureSpec(600, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(400, MeasureSpec.EXACTLY),
        )
        book.layout(0, 0, 600, 400)
    }

    /** Exercise normal window detachment and release the activity between tests. */
    @After
    fun closeBook() {
        controller.close()
    }
}
