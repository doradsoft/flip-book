package io.github.doradsoft.flipbook

import android.view.KeyEvent
import kotlin.math.abs

/** Layout and arrow-key direction. Page Down always advances. */
enum class ReadingDirection(internal val forward: Int) {
    /** Right arrow advances. The standard constructors advance on a rightward drag. */
    LEFT_TO_RIGHT(-1),

    /** Left arrow advances. The standard constructors advance on a leftward drag. */
    RIGHT_TO_LEFT(1),
}

/** The next page's physical side (-1 left, +1 right) determines placement, drag and fling direction. */
internal class PageOrder private constructor(val direction: ReadingDirection, val nextPageSide: Int) {
    constructor(direction: ReadingDirection) : this(direction, direction.forward)

    companion object {
        val RIGHT_BOUND = PageOrder(ReadingDirection.RIGHT_TO_LEFT, nextPageSide = -1)
    }
}

/** Logical offsets increase toward the next page regardless of physical screen coordinates. */
internal class PageTurns(
    private val pages: IntRange,
    private val order: PageOrder,
    private val minimumFling: Int,
) {
    constructor(pages: IntRange, direction: ReadingDirection, minimumFling: Int) :
        this(pages, PageOrder(direction), minimumFling)

    init {
        require(!pages.isEmpty()) { "A book needs at least one page" }
    }

    fun pageLeft(position: Int, page: Int, width: Int, offset: Float): Int =
        (((page - position) * width - offset) * order.nextPageSide).toInt()

    /** Physical translation equivalent to the logical drag portion of [pageLeft]. */
    fun pageTranslationX(offset: Float): Float = -offset * order.nextPageSide

    fun keyboardDelta(keyCode: Int): Int = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_LEFT -> order.direction.forward
        KeyEvent.KEYCODE_DPAD_RIGHT -> -order.direction.forward
        KeyEvent.KEYCODE_PAGE_DOWN -> 1
        KeyEvent.KEYCODE_PAGE_UP -> -1
        else -> 0
    }

    fun startsKeyboardTurn(action: Int, repeatCount: Int, busy: Boolean): Boolean =
        action == KeyEvent.ACTION_DOWN && repeatCount == 0 && !busy

    fun shouldFocusOnTouch(keysAllowed: Boolean, hasFocusWithin: Boolean, editing: Boolean): Boolean =
        keysAllowed && !hasFocusWithin && !editing

    fun turnTarget(position: Int, delta: Int): Int = when {
        position !in pages -> position
        delta > 0 && position < pages.last -> position + 1
        delta < 0 && position > pages.first -> position - 1
        else -> position
    }

    fun window(position: Int): IntRange = turnTarget(position, -1)..turnTarget(position, 1)

    fun drag(position: Int, offset: Float, movementX: Float, width: Int): Float {
        val next = (offset - movementX * order.nextPageSide).coerceIn(-width.toFloat(), width.toFloat())
        return when {
            position == pages.first && next < 0 -> next / EDGE_RESISTANCE
            position == pages.last && next > 0 -> next / EDGE_RESISTANCE
            else -> next
        }
    }

    fun releaseTarget(
        position: Int,
        offset: Float,
        width: Int,
        velocityX: Float,
        cancelled: Boolean,
    ): Int {
        if (cancelled || width <= 0 || offset == 0f) return position
        val delta = if (offset > 0f) 1 else -1
        val fling = -velocityX * order.nextPageSide * delta > minimumFling
        return if (fling || abs(offset) > width / DISTANCE_DIVISOR) turnTarget(position, delta) else position
    }

    fun settleDurationMillis(reducedMotion: Boolean): Int = if (reducedMotion) 0 else SETTLE_DURATION_MS

    private companion object {
        const val SETTLE_DURATION_MS = 220
        const val EDGE_RESISTANCE = 3f
        const val DISTANCE_DIVISOR = 4f
    }
}
