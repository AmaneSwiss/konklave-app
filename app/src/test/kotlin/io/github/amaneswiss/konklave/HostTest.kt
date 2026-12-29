package io.github.amaneswiss.konklave

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HostTest {
    private val sum = "ab".repeat(32)

    @Test
    fun `addresses get the usual port unless they name one`() {
        assertEquals("10.0.0.5:7483", address("10.0.0.5", 7483))
        assertEquals("home.example:8443", address(" home.example:8443 ", 7483))
        assertEquals("[fd00::1]:7483", address("[fd00::1]", 7483))
        assertEquals("[fd00::1]:9", address("[fd00::1]:9", 7483))
        for (odd in listOf("", "a b", "http://x", "x/y", "x:99999", "user@x", "fd00::1")) assertNull(odd, address(odd, 7483))
    }

    @Test
    fun `an invitation needs address, fingerprint and code`() {
        val invitation = Invitation.of("desk", "7483", listOf("10.0.0.5", "bad host", "home.example:1"), sum, "c")!!
        assertEquals(listOf("10.0.0.5:7483", "home.example:1"), invitation.addresses)
        assertNull(Invitation.of("desk", "7483", emptyList(), sum, "c"))
        assertNull(Invitation.of("desk", "x", listOf("a"), sum, "c"))
        assertNull(Invitation.of("desk", "7483", listOf("a"), "abc", "c"))
        assertNull(Invitation.of("desk", "7483", listOf("a"), sum, ""))
        assertEquals("a:7483", Invitation.of(null, "7483", listOf("a"), sum, "c")!!.name)
    }
}
