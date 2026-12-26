package io.github.doradsoft.flipbook

import kotlin.math.abs

/** Once a gesture belongs to the content, it cannot turn a page even if the finger changes direction. */
internal class PageGesture(private val touchSlop: Int) {
    private enum class Owner { UNDECIDED, CONTENT, BOOK }

    private var owner = Owner.CONTENT
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    val dragging: Boolean get() = owner == Owner.BOOK
    var stationary: Boolean = false
        private set

    fun begin(x: Float, y: Float, interrupting: Boolean) {
        downX = x
        downY = y
        lastX = x
        stationary = !interrupting
        owner = if (interrupting) Owner.BOOK else Owner.UNDECIDED
    }

    fun move(x: Float, y: Float, contentOwnsDrag: (Float, Float) -> Boolean): Float {
        if (owner == Owner.UNDECIDED) {
            val dx = abs(x - downX)
            val dy = abs(y - downY)
            if (maxOf(dx, dy) <= touchSlop) return 0f
            stationary = false
            owner = when {
                contentOwnsDrag(downX, downY) -> Owner.CONTENT
                dx > dy * HORIZONTAL_DOMINANCE -> Owner.BOOK
                dy > touchSlop -> Owner.CONTENT
                else -> Owner.UNDECIDED
            }
        }
        if (!dragging) return 0f
        val movement = x - lastX
        lastX = x
        return movement
    }

    fun end() {
        stationary = false
        owner = Owner.CONTENT
    }

    private companion object {
        const val HORIZONTAL_DOMINANCE = 1.5f
    }
}
