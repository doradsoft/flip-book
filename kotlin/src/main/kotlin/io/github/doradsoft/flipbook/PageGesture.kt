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
    val stationary: Boolean get() = owner == Owner.UNDECIDED

    fun begin(x: Float, y: Float, interrupting: Boolean) {
        downX = x
        downY = y
        lastX = x
        owner = if (interrupting) Owner.BOOK else Owner.UNDECIDED
    }

    fun move(x: Float, y: Float, contentOwnsDrag: (Float, Float) -> Boolean): Float {
        if (stationary) {
            val dx = abs(x - downX)
            val dy = abs(y - downY)
            if (maxOf(dx, dy) <= touchSlop) return 0f
            owner = if (dx > touchSlop && dx > dy * HORIZONTAL_DOMINANCE && !contentOwnsDrag(downX, downY)) {
                Owner.BOOK
            } else {
                Owner.CONTENT
            }
        }
        if (!dragging) return 0f
        val movement = x - lastX
        lastX = x
        return movement
    }

    fun end() {
        owner = Owner.CONTENT
    }

    private companion object {
        const val HORIZONTAL_DOMINANCE = 1.5f
    }
}
