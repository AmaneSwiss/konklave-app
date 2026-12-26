package io.github.amaneswiss.konklave

import io.github.amaneswiss.konklave.ui.cleanName
import io.github.amaneswiss.konklave.ui.freeName
import io.github.amaneswiss.konklave.ui.related
import io.github.amaneswiss.konklave.ui.summary
import org.junit.Assert.assertEquals
import org.junit.Test

class ScreensTest {
    private fun three(relations: String, everyone: String = "") = Room().receive(
        """{"type":"snapshot","records":[],"earlier":{},"catalogs":{},"templates":[],"state":{"relations":{"co":[$everyone],"sub_of":[]},
            "agents":[{"name":"a","relations":$relations},{"name":"b"},{"name":"c"}]}}""",
    )

    private fun after(room: Room, kind: String, other: String, on: Boolean) = related(room, room.agents.first(), kind, other, on)

    @Test
    fun `taking somebody out of everyone leaves the others`() {
        val room = three("""{"b":"co","c":"co"}""", """["a","*"]""")
        assertEquals(listOf("c") to emptyList<String>(), after(room, "co", "b", false))
        assertEquals(emptyList<String>() to emptyList<String>(), after(room, "co", "*", false))
        assertEquals(listOf("*") to listOf("b"), after(room, "lead", "b", true))
    }

    @Test
    fun `nobody is an equal and a lead at once`() {
        val room = three("""{"b":"co","c":"lead"}""")
        assertEquals(emptyList<String>() to listOf("c", "b"), after(room, "lead", "b", true))
        assertEquals(listOf("*") to listOf("c"), after(room, "co", "*", true))
    }

    @Test
    fun `a name only takes what Konklave accepts`() {
        assertEquals("meinmodell2-x", cleanName("Mein Modell_2.ä-X"))
        assertEquals("claude-3", freeName("claude", listOf("claude", "claude-2")))
    }

    @Test
    fun `a call of Konklave says to whom it goes`() {
        assertEquals("→ codex: Fix it", summary("""{"agent":"codex","goal":"Fix it\nsoon"}"""))
        assertEquals("ls -la", summary("ls -la\necho"))
        assertEquals("", summary("{}"))
    }

    @Test
    fun `a preview has no signs of Markdown`() {
        assertEquals("State The list is done. cargo test", plain("## State\nThe **list** is done.\n\n```bash\ncargo test\n```"))
    }
}
