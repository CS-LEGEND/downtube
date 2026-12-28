package com.deniscerri.ytdl

import com.deniscerri.ytdl.util.simple.BidiTextHelper
import org.junit.Assert.assertEquals
import org.junit.Test

class BidiTextHelperTest {

    @Test
    fun `isolateLtr wraps non-blank technical tokens with LRI and PDI without double-wrapping`() {
        val isolated = BidiTextHelper.isolateLtr("1080p")
        assertEquals("${BidiTextHelper.LRI}1080p${BidiTextHelper.PDI}", isolated)
        assertEquals(isolated, BidiTextHelper.isolateLtr(isolated))
        assertEquals("", BidiTextHelper.isolateLtr(""))
        assertEquals("   ", BidiTextHelper.isolateLtr("   "))
    }

    @Test
    fun `isolateAuto wraps user-generated titles with FSI and PDI without double-wrapping`() {
        val title = "شرح البرمجة - Kotlin 2.3"
        val isolated = BidiTextHelper.isolateAuto(title)
        assertEquals("${BidiTextHelper.FSI}$title${BidiTextHelper.PDI}", isolated)
        assertEquals(isolated, BidiTextHelper.isolateAuto(isolated))
    }

    @Test
    fun `formatInlineMetrics isolates each metric token and omits blanks`() {
        val formatted = BidiTextHelper.formatInlineMetrics("64%", null, "  ", "4.2 MB/s", "18s")
        val expected = listOf("64%", "4.2 MB/s", "18s")
            .joinToString(" • ") { "${BidiTextHelper.LRI}$it${BidiTextHelper.PDI}" }
        assertEquals(expected, formatted)
    }

    @Test
    fun `normalizeAsciiDigits converts Arabic-Indic and Eastern Arabic-Indic digits to ASCII`() {
        assertEquals("1080p • 42.5 MB", BidiTextHelper.normalizeAsciiDigits("١٠٨٠p • ٤٢.٥ MB"))
        assertEquals("64% • 08:42", BidiTextHelper.normalizeAsciiDigits("۶۴% • ۰۸:۴۲"))
        assertEquals("720p", BidiTextHelper.normalizeAsciiDigits("720p"))
    }
}
