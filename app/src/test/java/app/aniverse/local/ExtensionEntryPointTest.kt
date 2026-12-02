package app.aniverse.local

import app.aniverse.source.runtime.ExtensionEntryPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The Yuzono and Keiyoushi repositories declare `tachiyomi.animeextension.class` as
 * `.ExtensionGenerated`, relative to the APK's own package. Passing that to `Class.forName`
 * unchanged is why installed Aniyomi extensions never offered a source.
 */
class ExtensionEntryPointTest {

    private val anikoto = "eu.kanade.tachiyomi.animeextension.en.anikoto"

    @Test
    fun `expands the package relative entry point repositories ship`() {
        assertEquals("$anikoto.ExtensionGenerated", ExtensionEntryPoint.absolute(anikoto, ".ExtensionGenerated"))
    }

    @Test
    fun `keeps an absolute class name untouched`() {
        val absolute = "eu.kanade.tachiyomi.animeextension.en.anikoto.AnikotoFactory"
        assertEquals(absolute, ExtensionEntryPoint.absolute(anikoto, absolute))
    }

    @Test
    fun `trims what the manifest reader returned`() {
        assertEquals("$anikoto.ExtensionGenerated", ExtensionEntryPoint.absolute(anikoto, "  .ExtensionGenerated\n"))
    }

    @Test
    fun `reports a missing entry point as null`() {
        assertNull(ExtensionEntryPoint.absolute(anikoto, null))
        assertNull(ExtensionEntryPoint.absolute(anikoto, "   "))
        assertNull(ExtensionEntryPoint.absolute("", ".ExtensionGenerated"))
    }
}
