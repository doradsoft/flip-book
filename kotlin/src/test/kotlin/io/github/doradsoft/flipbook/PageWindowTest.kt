package io.github.doradsoft.flipbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** Realization and recycling without Android UI dependencies. */
class PageWindowTest {
    private val pages = PageWindow<Any>()
    private val turns = PageTurns(0..5, ReadingDirection.RIGHT_TO_LEFT, minimumFling = 0)
    private val detached = mutableListOf<Any>()
    private val bound = mutableListOf<Int>()

    private fun display(center: Int) {
        pages.update(turns.window(center), { detached.add(it) }) { index, recycled ->
            bound += index
            recycled ?: Any()
        }
    }

    /** Only the departing page is eligible for reuse. */
    @Test
    fun `overlapping pages stay attached and only missing pages are rebound`() {
        display(1)
        val recycled = pages[0]
        val previous = pages[1]
        val current = pages[2]
        display(2)
        assertSame(previous, pages[1])
        assertSame(current, pages[2])
        assertSame(recycled, pages[3])
        assertNull(pages[0])
        assertEquals(listOf(recycled), detached)
        assertEquals(listOf(0, 1, 2, 3), bound)
    }

    /** Boundaries never acquire a phantom child or leave an old page accessible. */
    @Test
    fun `first and last positions use two views and clearing releases them`() {
        display(0)
        assertEquals(listOf(0, 1), bound)
        display(5)
        assertNull(pages[0])
        assertNull(pages[1])
        val attached = mutableListOf<Int>()
        pages.forEach { index, _ -> attached += index }
        assertEquals(listOf(4, 5), attached)
        pages.clear { detached.add(it) }
        assertEquals(4, detached.size)
        assertNull(pages[5])
    }
}
