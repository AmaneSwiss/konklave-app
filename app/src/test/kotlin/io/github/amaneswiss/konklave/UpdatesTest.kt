package io.github.amaneswiss.konklave

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    @Test
    fun `versions are compared by their numbers`() {
        assertTrue(newer("0.1.10", "0.1.9"))
        assertTrue(newer("1.0", "0.9.9"))
        assertFalse(newer("0.1.0", "0.1.0"))
        assertFalse(newer("0.1", "0.1.0"))
        assertFalse(newer("0.0.9", "0.1.0"))
        assertFalse(newer("0.2.0-beta", "0.1.0"))
    }

    @Test
    fun `a release counts with the APK of its version`() {
        val release = { name: String ->
            json.decodeFromString<Release>("""{"tag_name":"0.2.0","draft":false,"assets":[{"name":"$name","size":5,"digest":"sha256:ab","browser_download_url":"https://x/y"}]}""")
        }
        assertEquals("sha256:ab", release("konklave-0.2.0.apk").apk?.digest)
        assertNull(release("konklave-0.1.0.apk").apk)
    }
}
