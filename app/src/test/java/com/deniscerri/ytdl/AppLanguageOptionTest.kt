package com.deniscerri.ytdl

import com.deniscerri.ytdl.util.simple.AppLanguageOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLanguageOptionTest {

    @Test
    fun `fromLanguageTag maps empty and null to SYSTEM`() {
        assertEquals(AppLanguageOption.SYSTEM, AppLanguageOption.fromLanguageTag(null))
        assertEquals(AppLanguageOption.SYSTEM, AppLanguageOption.fromLanguageTag(""))
        assertEquals(AppLanguageOption.SYSTEM, AppLanguageOption.fromLanguageTag("   "))
    }

    @Test
    fun `fromLanguageTag maps Arabic and regional Arabic variants to ARABIC`() {
        assertEquals(AppLanguageOption.ARABIC, AppLanguageOption.fromLanguageTag("ar"))
        assertEquals(AppLanguageOption.ARABIC, AppLanguageOption.fromLanguageTag("ar-YE"))
        assertEquals(AppLanguageOption.ARABIC, AppLanguageOption.fromLanguageTag("ar_EG"))
        assertEquals(AppLanguageOption.ARABIC, AppLanguageOption.fromLanguageTag("AR-SA"))
    }

    @Test
    fun `fromLanguageTag maps English and regional English variants to ENGLISH`() {
        assertEquals(AppLanguageOption.ENGLISH, AppLanguageOption.fromLanguageTag("en"))
        assertEquals(AppLanguageOption.ENGLISH, AppLanguageOption.fromLanguageTag("en-US"))
        assertEquals(AppLanguageOption.ENGLISH, AppLanguageOption.fromLanguageTag("en_GB"))
    }

    @Test
    fun `resolveLocaleTag returns empty tag for SYSTEM and BCP-47 tags for explicit options`() {
        assertEquals("", AppLanguageOption.resolveLocaleTag(AppLanguageOption.SYSTEM))
        assertEquals("en", AppLanguageOption.resolveLocaleTag(AppLanguageOption.ENGLISH))
        assertEquals("ar", AppLanguageOption.resolveLocaleTag(AppLanguageOption.ARABIC))
        assertNull(AppLanguageOption.SYSTEM.nativeLabel)
        assertEquals("English", AppLanguageOption.ENGLISH.nativeLabel)
        assertEquals("العربية", AppLanguageOption.ARABIC.nativeLabel)
    }

    @Test
    fun `isRtlLanguageTag accurately detects RTL vs LTR language tags`() {
        assertTrue(AppLanguageOption.isRtlLanguageTag("ar"))
        assertTrue(AppLanguageOption.isRtlLanguageTag("ar-YE"))
        assertTrue(AppLanguageOption.isRtlLanguageTag("fa-IR"))
        assertTrue(AppLanguageOption.isRtlLanguageTag("he"))
        assertTrue(AppLanguageOption.isRtlLanguageTag("ur_PK"))

        assertFalse(AppLanguageOption.isRtlLanguageTag("en"))
        assertFalse(AppLanguageOption.isRtlLanguageTag("en-US"))
        assertFalse(AppLanguageOption.isRtlLanguageTag("fr"))
        assertFalse(AppLanguageOption.isRtlLanguageTag(null))
        assertFalse(AppLanguageOption.isRtlLanguageTag(""))
    }
}
