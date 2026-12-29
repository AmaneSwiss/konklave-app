package io.github.amaneswiss.konklave

import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

fun Room.receive(message: String) = receive(json.parseToJsonElement(message).jsonObject)

fun room(vararg agents: Pair<String, String>, more: String = "") = Room().receive(
    """{"type":"snapshot","records":[],"earlier":{},"catalogs":{},"templates":[],"state":{"agents":[${
        agents.joinToString { (name, status) -> """{"name":"$name","status":"$status"$more}""" }
    }],"exhausted":0,"writer":null,"halted":false}}""",
)

fun record(seq: Long, agent: String, entry: String) = """{"type":"record","record":{"seq":$seq,"agent":"$agent","turn":1,"at":5,"entry":$entry}}"""

class RoomTest {
    @Test
    fun `only what has changed replaces the state`() {
        val before = room("a" to "idle", "b" to "idle")
        val after = before.receive("""{"type":"state","state":{"writer":"b","decider":"a"}}""")
        assertEquals(listOf("a", "b"), after.agents.map { it.name })
        assertEquals("b" to "a", after.writer to after.decider)
        assertNull(after.receive("""{"type":"state","state":{"writer":null}}""").writer)
    }

    @Test
    fun `an unknown entry or field does no harm`() {
        val after = room("a" to "idle").receive(record(1, "a", """{"kind":"hologram","depth":{"x":1},"text":null}"""))
        assertEquals("hologram", after.records["a"]!!.single().entry.kind)
        assertEquals(after, after.receive("""{"type":"something_new"}"""))
    }

    @Test
    fun `a record replaces its older state and stays in order`() {
        val tool = { ok: String -> """{"kind":"tool","id":"t","name":"Bash","detail":"ls","ok":$ok,"output":""}""" }
        val after = room("a" to "working").receive(record(5, "a", tool("null"))).receive(record(9, "a", """{"kind":"note","text":"x"}"""))
            .receive(record(5, "a", tool("true"))).receive(record(7, "a", """{"kind":"note","text":"between"}"""))
        assertEquals(listOf(5L, 7L, 9L), after.records["a"]!!.map { it.seq })
        assertEquals(true, after.records["a"]!!.first().entry.ok)
    }

    @Test
    fun `running text only counts for the dialog on the screen and ends with the message`() {
        var room = room("a" to "working", "b" to "working").copy(watching = "a")
        room = room.receive("""{"type":"live","agent":"a","text":"Hel"}""").receive("""{"type":"delta","agent":"b","text":"no"}""")
        room = room.receive("""{"type":"delta","agent":"a","text":"lo"}""")
        assertEquals("Hello", room.live)
        assertEquals("", room.receive(record(1, "a", """{"kind":"message","text":"Hello"}""")).live)
    }

    @Test
    fun `earlier entries fit only where they were asked for`() {
        val room = room("a" to "idle").receive(record(50, "a", """{"kind":"note","text":"new"}""")).copy(earlier = mapOf("a" to 50))
        val part = { before: Int -> """{"type":"earlier","agent":"a","before":$before,"earlier":null,"records":[{"seq":3,"agent":"a","entry":{"kind":"note","text":"old"}}]}""" }
        assertEquals(1, room.receive(part(40)).records["a"]!!.size)
        val whole = room.receive(part(50))
        assertEquals(listOf(3L, 50L), whole.records["a"]!!.map { it.seq })
        assertTrue(whole.earlier.isEmpty())
    }

    @Test
    fun `a long dialog that nobody reads gets short, but keeps what is open`() {
        var room = room("a" to "working").receive(record(1, "a", """{"kind":"approval","id":"p","title":"Bash","detail":"ls","allowed":null}"""))
        for (seq in 2L..500) room = room.receive(record(seq, "a", """{"kind":"note","text":"x"}"""))
        val kept = room.records["a"]!!
        assertTrue(kept.size < 105)
        assertEquals(1L, kept.first().seq)
        assertEquals(kept[1].seq, room.earlier["a"])
    }

    @Test
    fun `open is what the human has to answer, not what a model decides`() {
        val decision = { to: String, more: String -> """{"kind":"decision","id":3,"by":"a","question":"?","why":"","options":[{"label":"x"},{"label":"y"}],"recommended":0,"blocking":false,"to":$to$more}""" }
        val room = room("a" to "idle", "b" to "idle")
            .receive(record(1, "a", decision("""{"type":"human"}""", "")))
            .receive(record(2, "a", decision("""{"type":"agent","name":"b"}""", "")))
            .receive(record(3, "a", decision("""{"type":"human"}""", ""","verdict":{"option":0,"comment":"","by":{"type":"human"}}""")))
            .receive(record(4, "b", """{"kind":"approval","id":"p","title":"Bash","detail":"ls","allowed":null}"""))
            .receive(record(5, "b", """{"kind":"approval","id":"q","title":"Bash","detail":"ls","allowed":null,"to":"a"}"""))
            .receive(record(6, "gone", """{"kind":"approval","id":"q","title":"Bash","detail":"ls","allowed":null}"""))
            .receive(record(7, "a", """{"kind":"changes","request":9,"client":"b","files":[{"path":"x","added":1}],"state":"open"}"""))
        assertEquals("its client decides on changes first", listOf(1L, 4L), room.open.map { it.seq })
        val left = room.receive(record(7, "gone", """{"kind":"changes","request":9,"client":"b","files":[],"state":"open","left":true}"""))
        assertEquals(listOf(1L, 4L, 7L), left.open.map { it.seq })
    }
}
