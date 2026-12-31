package io.github.doradsoft.flipbook

import android.content.Context
import android.graphics.Canvas
import android.provider.Settings
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.OverScroller

private interface PageNavigation {
    fun snapTo(position: Int)
    fun pageAt(position: Int): View?
    fun currentPage(): View?
    fun forEachPage(action: (Int, View) -> Unit)
    fun handlePageTurnKey(event: KeyEvent): Boolean
}

/**
 * A horizontally paged Android view. Assign [adapter] and call `snapTo(position)` to display a page.
 * Only the current page and its immediate neighbors are attached. An overlapping page retains
 * its view, including its scroll position, across interactive and keyboard turns.
 *
 * - `snapTo(position)` cancels pending motion and displays a page without a navigation callback.
 * - `currentPage()` returns the last committed view even while a turn is in progress.
 * - `pageAt(position)` returns an attached view or null when that page is outside the window.
 * - `forEachPage(action)` visits each attached view with its logical position.
 * - `handlePageTurnKey(event)` accepts forwarded key events when the host owns focus dispatch.
 *
 * Adapted from bible-on-site/bible-on-site at ab2aa79a2 under the MIT license.
 */
class FlipBook private constructor(
    context: Context,
    val pageRange: IntRange,
    order: PageOrder,
    private val pages: AttachedPages,
) : ViewGroup(context), PageNavigation by pages {

    /** Layout and arrow-key direction, including for [rightBound] books. */
    val direction: ReadingDirection = order.direction

    /** How a turn moves the two pages. Both styles use the same gestures and adapter. */
    enum class TransitionStyle { SCROLL, PAGE_CURL }

    /** Opt into a folded sheet with a shaded reverse. Existing readers scroll by default. */
    var transitionStyle = TransitionStyle.SCROLL
        set(value) {
            field = value
            // Scroll turns translate fixed pages while curls still move their physical layout.
            requestLayout()
            invalidate()
        }

    private val curl by lazy { PageCurl(-order.nextPageSide, ::drawPage) }

    /** Create a book over the given inclusive logical range. */
    constructor(
        context: Context,
        pageRange: IntRange,
        direction: ReadingDirection = ReadingDirection.LEFT_TO_RIGHT,
    ) : this(context, pageRange, PageOrder(direction), AttachedPages())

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

    private val configuration = ViewConfiguration.get(context)
    private val turns = PageTurns(pageRange, order, configuration.scaledMinimumFlingVelocity)
    private val touch = TouchSession()
    private val motion = PageMotion()

    /** The last committed page, or null until the first [snapTo]. */
    var position: Int? = null
        private set

    /** Replacing the adapter retires the old page views and keeps the selected position. */
    var adapter: PageAdapter? = null
        set(value) {
            if (field === value) return
            motion.reset()
            pages.clear()
            field = value
            position?.let(pages::realize)
        }

    /** Hosts may reserve keyboard input for their own overlays or editing modes. */
    var keyboardTurnsAllowed: () -> Boolean = { true }

    /** Defaults to the device's animation setting. Reduced motion skips the settle animation. */
    var reducedMotionProvider: () -> Boolean = {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }

    init {
        pages.book = this
        layoutDirection =
            if (direction == ReadingDirection.RIGHT_TO_LEFT) LAYOUT_DIRECTION_RTL else LAYOUT_DIRECTION_LTR
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        forEachPage { _, view ->
            if (view.isLayoutRequested || view.measuredWidth != width || view.measuredHeight != height) {
                view.measure(
                    MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
                )
            }
        }
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        pages.layout()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw) motion.reset()
    }

    override fun onDetachedFromWindow() {
        motion.reset()
        super.onDetachedFromWindow()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        (isFocused && handlePageTurnKey(event)) || super.dispatchKeyEvent(event)

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        touch.observe(event)
        val handled = super.dispatchTouchEvent(event)
        touch.afterDispatch(action, handled)
        return handled
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_MOVE) touch.move(event)
        return touch.dragging
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!touch.active) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> touch.move(event)
            MotionEvent.ACTION_CANCEL -> touch.end(cancelled = true)
            MotionEvent.ACTION_UP -> {
                if (touch.stationary && isClickable) performClick()
                touch.end(cancelled = false)
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    override fun computeScroll() = motion.advance()

    override fun dispatchDraw(canvas: Canvas) {
        val offset = motion.offset
        val center = position
        if (transitionStyle == TransitionStyle.SCROLL || offset == 0f || center == null) {
            super.dispatchDraw(canvas)
            return
        }
        drawFold(canvas, center, offset)
    }

    private fun drawFold(canvas: Canvas, center: Int, offset: Float) {
        if (width == 0) return
        val current = currentPage() ?: return
        val other = pageAt(turns.turnTarget(center, if (offset > 0) 1 else -1))
        when {
            other == null || other === current -> drawPage(canvas, current)
            offset > 0 -> curl.draw(canvas, current, other, offset / width)
            else -> curl.draw(canvas, other, current, 1f + offset / width)
        }
    }

    // Keep the physical layout for hit testing. Both sheets stay fixed beneath the moving fold.
    private fun drawPage(canvas: Canvas, page: View) {
        val saved = canvas.save()
        canvas.translate(-page.left.toFloat(), 0f)
        drawChild(canvas, page, drawingTime)
        canvas.restoreToCount(saved)
    }

    private class AttachedPages : PageNavigation {
        private class Page(val view: View, val importance: Int = view.importantForAccessibility) {
            val focus = PageFocus(view)
        }

        lateinit var book: FlipBook
        private val window = PageWindow<Page>()
        private val acceptsPageKeys: Boolean
            get() = book.isEnabled && book.isShown && book.keyboardTurnsAllowed()

        override fun snapTo(position: Int) {
            require(position in book.pageRange) { "Position is outside the book" }
            book.motion.reset()
            clear()
            book.position = position
            realize(position)
        }

        override fun pageAt(position: Int): View? = window[position]?.view

        override fun currentPage(): View? = book.position?.let(::pageAt)

        override fun forEachPage(action: (Int, View) -> Unit) {
            window.forEach { index, page -> action(index, page.view) }
        }

        override fun handlePageTurnKey(event: KeyEvent): Boolean {
            val center = book.position ?: return false
            val delta = book.turns.keyboardDelta(event.keyCode)
            val accepted = delta != 0 && book.adapter != null && acceptsPageKeys
            if (accepted) book.motion.turnFromKey(center, delta, event)
            return accepted
        }

        fun realize(center: Int, followFocus: Boolean = false) {
            val content = book.adapter ?: return
            window.update(book.turns.window(center), ::detach) { index, recycled ->
                val page = Page(content.bindPage(index, recycled?.view))
                if (index != center) page.focus.block()
                book.addView(page.view)
                page
            }
            val current = window[center]
            current?.focus?.restore()
            if (followFocus && current?.view?.requestFocus(FOCUS_FORWARD) != true) book.requestFocus()
            window.forEach { index, page ->
                page.view.translationX = 0f
                if (index != center) page.focus.block()
            }
            book.requestLayout()
        }

        fun clear() = window.clear(::detach)

        private fun detach(page: Page) {
            page.view.importantForAccessibility = page.importance
            book.removeView(page.view)
            page.focus.restore()
        }

        fun layout() {
            val center = book.position ?: return
            val offset = book.motion.offset
            val scrolling = book.transitionStyle == TransitionStyle.SCROLL
            val physicalOffset = if (scrolling) 0f else offset
            val translationX = if (scrolling) book.turns.pageTranslationX(offset) else 0f
            window.forEach { index, page ->
                val left = book.turns.pageLeft(center, index, book.width, physicalOffset)
                page.view.layout(left, 0, left + book.width, book.height)
                if (page.view.translationX != translationX) {
                    page.view.translationX = translationX
                }
                page.view.importantForAccessibility = if (index == center && offset == 0f) {
                    page.importance
                } else {
                    IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                }
            }
        }
    }

    private inner class TouchSession {
        private val gesture = PageGesture(configuration.scaledTouchSlop)
        private var tracker: VelocityTracker? = null
        val active: Boolean get() = tracker != null
        val dragging: Boolean get() = gesture.dragging
        val stationary: Boolean get() = gesture.stationary

        fun observe(event: MotionEvent) {
            val action = event.actionMasked
            if (action == MotionEvent.ACTION_DOWN && isEnabled && currentPage() != null) {
                // Android may otherwise consume the first navigation key to leave touch mode.
                // Do this before dispatch so a tapped child can still claim focus for itself.
                val editing = rootView.findFocus()?.onCheckIsTextEditor() == true
                if (turns.shouldFocusOnTouch(keyboardTurnsAllowed(), hasFocus(), editing)) requestFocus()
                reset()
                tracker = VelocityTracker.obtain()
                if (transitionStyle == TransitionStyle.PAGE_CURL && !motion.settling) {
                    curl.grip = event.y / height.coerceAtLeast(1)
                }
                gesture.begin(event.x, event.y, interrupting = motion.settling)
                motion.interrupt()
            }
            tracker?.addMovement(event)
            if (action == MotionEvent.ACTION_POINTER_DOWN) end(cancelled = true)
        }

        fun afterDispatch(action: Int, handled: Boolean) {
            when (action) {
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> reset()
                MotionEvent.ACTION_DOWN -> if (!handled) reset()
            }
        }

        fun move(event: MotionEvent) {
            val center = position ?: return
            val movement = gesture.move(event.x, event.y) { x, y ->
                currentPage()?.canScrollHorizontallyAt(x, y) == true
            }
            if (movement == 0f) return
            parent?.requestDisallowInterceptTouchEvent(true)
            motion.drag(center, movement)
        }

        fun end(cancelled: Boolean) {
            val center = position ?: return
            val wasDragging = gesture.dragging
            gesture.end()
            if (!wasDragging) return
            tracker?.computeCurrentVelocity(VELOCITY_UNITS_PER_SECOND)
            val target = turns.releaseTarget(center, motion.offset, width, tracker?.xVelocity ?: 0f, cancelled)
            motion.animateTo(center, target)
        }

        fun reset() {
            tracker?.recycle()
            tracker = null
            gesture.end()
        }
    }

    private inner class PageMotion {
        private val slide = OverScroller(context)
        private val turn by lazy { OverScroller(context, AccelerateDecelerateInterpolator()) }
        private var scroller = slide
        private var pending: Int? = null
        val settling: Boolean get() = pending != null
        var offset = 0f
            private set

        fun interrupt() {
            scroller.forceFinished(true)
            pending = null
        }

        fun reset() {
            touch.reset()
            interrupt()
            offset = 0f
        }

        fun turnFromKey(center: Int, delta: Int, event: KeyEvent) {
            if (!turns.startsKeyboardTurn(event.action, event.repeatCount, touch.dragging || settling)) return
            val target = turns.turnTarget(center, delta)
            if (target != center) {
                if (transitionStyle == TransitionStyle.PAGE_CURL) curl.grip = 0.85f
                animateTo(center, target)
            }
        }

        fun drag(center: Int, movement: Float) {
            offset = turns.drag(center, offset, movement, width)
            pages.layout()
            if (transitionStyle == TransitionStyle.PAGE_CURL) invalidate()
        }

        fun animateTo(center: Int, target: Int) {
            pending = target
            val duration = turns.settleDurationMillis(reducedMotionProvider())
            val start = offset.toInt()
            val end = (target - center) * width
            if (duration == 0 || start == end) {
                finishSettle()
            } else {
                val curling = transitionStyle == TransitionStyle.PAGE_CURL
                scroller = if (curling) turn else slide
                scroller.startScroll(start, 0, end - start, 0, if (curling) duration * 2 else duration)
                postInvalidateOnAnimation()
            }
        }

        fun advance() {
            if (scroller.computeScrollOffset()) {
                offset = scroller.currX.toFloat()
                pages.layout()
                postInvalidateOnAnimation()
            } else {
                finishSettle()
            }
        }

        private fun finishSettle() {
            val target = pending ?: return
            pending = null
            offset = 0f
            if (transitionStyle == TransitionStyle.PAGE_CURL) invalidate()
            if (target == position) {
                pages.layout()
            } else {
                val followFocus = currentPage()?.hasFocus() == true
                position = target
                pages.realize(target, followFocus)
                adapter?.onPositionCommitted(target)
            }
        }
    }

    companion object {
        // Keep the static field emitted for Java clients in 0.1.2.
        internal const val VELOCITY_UNITS_PER_SECOND = 1_000

        /** An RTL book bound on the right. Drag right or press Left to bring the next page in from the left. */
        @JvmStatic
        fun rightBound(context: Context, pageRange: IntRange): FlipBook =
            FlipBook(context, pageRange, PageOrder.RIGHT_BOUND, AttachedPages())
    }
}

private fun View.containsLocalPoint(x: Float, y: Float): Boolean {
    val insideWidth = x >= 0 && x < width
    val insideHeight = y >= 0 && y < height
    return insideWidth && insideHeight
}

private fun View.canScrollHorizontallyAt(x: Float, y: Float): Boolean {
    if (canScrollHorizontally(1) || canScrollHorizontally(-1)) return true
    return this is ViewGroup && (childCount - 1 downTo 0).any { index ->
        val child = getChildAt(index)
        val localX = x + scrollX - child.left
        val localY = y + scrollY - child.top
        child.visibility == View.VISIBLE &&
            child.containsLocalPoint(localX, localY) &&
            child.canScrollHorizontallyAt(localX, localY)
    }
}
