package io.github.doradsoft.flipbook

/** Preserve overlapping pages and only recycle views that have left the requested window. */
internal class PageWindow<T : Any> {
    private val active = linkedMapOf<Int, T>()

    operator fun get(position: Int): T? = active[position]

    fun forEach(action: (Int, T) -> Unit) {
        active.forEach { (position, page) -> action(position, page) }
    }

    fun update(wanted: IntRange, detach: (T) -> Unit, bind: (Int, T?) -> T) {
        val recycled = ArrayDeque<T>()
        for (position in active.keys.filterNot { it in wanted }) {
            val page = active.remove(position) ?: continue
            detach(page)
            recycled.addLast(page)
        }
        for (position in wanted) {
            if (position !in active) active[position] = bind(position, recycled.removeFirstOrNull())
        }
    }

    fun clear(detach: (T) -> Unit) {
        active.values.forEach(detach)
        active.clear()
    }
}
