package io.github.doradsoft.flipbook

import android.content.Context
import android.provider.Settings
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.OverScroller

/**
 * A horizontally paged Android view. Assign [adapter] and call [snapTo] to display a page.
 * Only the current page and its immediate neighbors are attached. An overlapping page retains
 * its view, including its scroll position, across interactive and keyboard turns.
 *
 * Adapted from bible-on-site/bible-on-site at ab2aa79a2 under the MIT license.
 */
class FlipBook(
    context: Context,
    val pageRange: IntRange,
    val direction: ReadingDirection = ReadingDirection.LEFT_TO_RIGHT,
) : ViewGroup(context) {

    /** A single-page book for layout previews. Supply a range or count for a multipage reader. */
    constructor(context: Context) : this(context, pageCount = 1)

    /** Create a zero-based book spanning [pageCount] pages. */
    constructor(
        context: Context,
        pageCount: Int,
        direction: ReadingDirection = ReadingDirection.LEFT_TO_RIGHT,
    ) : this(context, 0 until pageCount, direction)

    /** Host-owned page content and reading state. */
    interface PageAdapter {
        /** Bind [position] to [recycled] or return a fresh view. The returned view must be detached. */
        fun bindPage(position: Int, recycled: View?): View

        /** A completed touch or keyboard turn has made [position] visible. */
        fun onPositionCommitted(position: Int)
    }

    private class Page(val view: View, val importance: Int = view.importantForAccessibility)

    private val turns = PageTurns(pageRange, direction)
    private val pages = PageWindow<Page>()
    private val gesture = PageGesture(ViewConfiguration.get(context).scaledTouchSlop)
    private val minimumFling = ViewConfiguration.get(context).scaledMinimumFlingVelocity
    private val scroller = OverScroller(context)
    private var tracker: VelocityTracker? = null
    private var offset = 0f
    private var pending: Int? = null

    /** The last committed page, or null until the first [snapTo]. */
    var position: Int? = null
        private set

    /** Replacing the adapter retires the old page views and keeps the selected position. */
    var adapter: PageAdapter? = null
        set(value) {
            if (field === value) return
            resetMotion()
            pages.clear(::detachPage)
            field = value
            position?.let(::realizePages)
        }

    /** Hosts may reserve keyboard input for their own overlays or editing modes. */
    var keyboardTurnsAllowed: () -> Boolean = { true }

    /** Defaults to the device's animation setting. Reduced motion skips the settle animation. */
    var reducedMotionProvider: () -> Boolean = {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }

    init {
        layoutDirection = if (direction == ReadingDirection.RIGHT_TO_LEFT) LAYOUT_DIRECTION_RTL else LAYOUT_DIRECTION_LTR
        isFocusable = true
        isFocusableInTouchMode = true
    }

    /** Immediately display [position], cancelling pending motion without a user navigation callback. */
    fun snapTo(position: Int) {
        require(position in pageRange) { "Position is outside the book" }
        resetMotion()
        pages.clear(::detachPage)
        this.position = position
        realizePages(position)
    }

    /** Return an attached page by logical position, or null when it is not realized. */
    fun pageAt(position: Int): View? = pages[position]?.view

    /** Return the committed page, including while a gesture is in progress. */
    fun currentPage(): View? = position?.let(::pageAt)

    /** Visit each attached page without depending on the number or ordering of child views. */
    fun forEachPage(action: (Int, View) -> Unit) {
        pages.forEach { index, page -> action(index, page.view) }
    }

    private fun realizePages(center: Int) {
        val content = adapter ?: return
        pages.update(turns.window(center), ::detachPage) { index, recycled ->
            val page = Page(content.bindPage(index, recycled?.view))
            addView(page.view)
            page
        }
        requestLayout()
    }

    private fun detachPage(page: Page) {
        page.view.importantForAccessibility = page.importance
        removeView(page.view)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        forEachPage { _, view ->
            view.measure(
                MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
            )
        }
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        layoutPages()
    }

    private fun layoutPages() {
        val center = position ?: return
        pages.forEach { index, page ->
            val left = turns.pageLeft(center, index, width, offset)
            page.view.layout(left, 0, left + width, height)
            page.view.importantForAccessibility = if (index == center && offset == 0f) {
                page.importance
            } else {
                IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw) resetMotion()
    }

    override fun onDetachedFromWindow() {
        resetMotion()
        super.onDetachedFromWindow()
    }

    /** Forward keys here when the host owns focus dispatch. A held key turns only once. */
    fun handlePageTurnKey(event: KeyEvent): Boolean {
        val center = position ?: return false
        val delta = turns.keyboardDelta(event.keyCode)
        if (delta == 0 || adapter == null || !isEnabled || !isShown || !keyboardTurnsAllowed()) return false
        if (turns.startsKeyboardTurn(event.action, event.repeatCount, gesture.dragging || pending != null)) {
            val target = turns.turnTarget(center, delta)
            if (target != center) animateTo(center, target)
        }
        return true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        (isFocused && handlePageTurnKey(event)) || super.dispatchKeyEvent(event)

    // Observe the whole stream, including DOWN when a child initially consumes it.
    // Android sends that child CANCEL when we first intercept a horizontal move.
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN && isEnabled && currentPage() != null) {
            beginTouch(event)
        }
        tracker?.addMovement(event)
        if (action == MotionEvent.ACTION_POINTER_DOWN) endTouch(cancelled = true)
        val handled = super.dispatchTouchEvent(event)
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP ||
            (action == MotionEvent.ACTION_DOWN && !handled)
        ) {
            releaseTracker()
        }
        return handled
    }

    private fun beginTouch(event: MotionEvent) {
        releaseTracker()
        tracker = VelocityTracker.obtain()
        gesture.begin(event.x, event.y, interrupting = pending != null)
        scroller.forceFinished(true)
        pending = null
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_MOVE) move(event)
        return gesture.dragging
    }

    private fun move(event: MotionEvent) {
        val center = position ?: return
        val movement = gesture.move(event.x, event.y) { x, y ->
            currentPage()?.ownsHorizontalDrag(x, y) == true
        }
        if (movement == 0f) return
        parent?.requestDisallowInterceptTouchEvent(true)
        offset = turns.drag(center, offset, movement, width)
        layoutPages()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (tracker == null) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> move(event)
            MotionEvent.ACTION_CANCEL -> endTouch(cancelled = true)
            MotionEvent.ACTION_UP -> {
                if (gesture.stationary && isClickable) performClick()
                endTouch(cancelled = false)
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    private fun endTouch(cancelled: Boolean) {
        val center = position ?: return
        val wasDragging = gesture.dragging
        gesture.end()
        if (!wasDragging) return
        tracker?.computeCurrentVelocity(VELOCITY_UNITS_PER_SECOND)
        val target = turns.releaseTarget(center, offset, width, tracker?.xVelocity ?: 0f, minimumFling, cancelled)
        animateTo(center, target)
    }

    private fun releaseTracker() {
        tracker?.recycle()
        tracker = null
        gesture.end()
    }

    private fun resetMotion() {
        releaseTracker()
        scroller.forceFinished(true)
        pending = null
        offset = 0f
    }

    private fun animateTo(center: Int, target: Int) {
        pending = target
        val duration = turns.settleDurationMillis(reducedMotionProvider())
        val start = offset.toInt()
        val end = (target - center) * width
        if (duration == 0 || start == end) {
            finishSettle()
        } else {
            scroller.startScroll(start, 0, end - start, 0, duration)
            postInvalidateOnAnimation()
        }
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            offset = scroller.currX.toFloat()
            layoutPages()
            postInvalidateOnAnimation()
        } else {
            finishSettle()
        }
    }

    private fun finishSettle() {
        val target = pending ?: return
        pending = null
        offset = 0f
        if (target == position) {
            layoutPages()
        } else {
            position = target
            realizePages(target)
            adapter?.onPositionCommitted(target)
        }
    }

    private companion object {
        const val VELOCITY_UNITS_PER_SECOND = 1_000
    }
}

/** A nested horizontal scroller keeps its gesture even when it starts at one of its edges. */
private fun View.ownsHorizontalDrag(x: Float, y: Float): Boolean {
    if (canScrollHorizontally(1) || canScrollHorizontally(-1)) return true
    if (this is ViewGroup) {
        for (index in childCount - 1 downTo 0) {
            val child = getChildAt(index)
            val localX = x + scrollX - child.left
            val localY = y + scrollY - child.top
            if (child.visibility == View.VISIBLE && localX >= 0 && localY >= 0 &&
                localX < child.width && localY < child.height && child.ownsHorizontalDrag(localX, localY)
            ) return true
        }
    }
    return false
}
