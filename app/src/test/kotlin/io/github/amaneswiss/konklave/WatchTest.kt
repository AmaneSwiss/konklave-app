package io.github.amaneswiss.konklave

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchTest {
    private val rest = Watch.settle

    @Test
    fun `everyone at rest is news once, and only after somebody has worked`() {
        val watch = Watch()
        val idle = room("a" to "idle", "b" to "paused")
        assertTrue(watch.look(idle, 0).isEmpty())
        assertTrue("nobody has worked", watch.look(idle, rest * 9).isEmpty())
        watch.look(room("a" to "working", "b" to "paused"), 100_000)
        assertTrue(watch.look(idle, 101_000).isEmpty())
        assertTrue(watch.waits)
        assertEquals(listOf(News.AllRest(listOf("a", "b"), 0)), watch.look(idle, 101_000 + rest))
        assertTrue(watch.look(idle, 200_000).isEmpty())
    }

    @Test
    fun `one model that wakes the next is no rest`() {
        val watch = Watch()
        watch.look(room("a" to "working", "b" to "idle"), 0)
        assertTrue(watch.look(room("a" to "idle", "b" to "idle"), 1_000).isEmpty())
        watch.look(room("a" to "idle", "b" to "working"), 2_000)
        assertTrue(watch.look(room("a" to "idle", "b" to "idle"), 1_000 + rest).isEmpty())
        assertTrue(watch.look(room("a" to "waiting_approval", "b" to "idle"), 90_000).isEmpty())
        assertTrue("waiting for the human is no rest", watch.look(room("a" to "waiting_approval", "b" to "idle"), 190_000).isEmpty())
    }

    @Test
    fun `failures, used up quotas and a spent budget are news once`() {
        val watch = Watch()
        watch.look(room("a" to "idle"), 0)
        val down = room("a" to "down", more = ""","error":"gone","quota":{"limits":[],"resets_at":77}""").receive("""{"type":"state","state":{"exhausted":1}}""")
        assertEquals(listOf(News.Failed("a", "gone"), News.QuotaUsedUp("a", 77), News.BudgetSpent), watch.look(down, 1))
        assertTrue(watch.look(down, 2).isEmpty())
        assertTrue("what was so before the app came is no news", Watch().look(down, 3).isEmpty())
    }
}
