package com.deniscerri.ytdl

import com.deniscerri.ytdl.util.simple.ThemeModeMapper
import com.deniscerri.ytdl.util.simple.ThemeModeMapper.AppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeModeMapperTest {

    @Test
    fun `resolveDefaultThemeMode returns LIGHT for fresh installs`() {
        assertEquals(AppThemeMode.LIGHT, ThemeModeMapper.resolveDefaultThemeMode())
    }

    @Test
    fun `fromPreferenceValue maps canonical preference strings`() {
        assertEquals(AppThemeMode.LIGHT, ThemeModeMapper.fromPreferenceValue("Light"))
        assertEquals(AppThemeMode.DARK, ThemeModeMapper.fromPreferenceValue("Dark"))
        assertEquals(AppThemeMode.SYSTEM, ThemeModeMapper.fromPreferenceValue("System"))
    }

    @Test
    fun `fromPreferenceValue is case-insensitive and trims whitespace`() {
        assertEquals(AppThemeMode.LIGHT, ThemeModeMapper.fromPreferenceValue("  light "))
        assertEquals(AppThemeMode.DARK, ThemeModeMapper.fromPreferenceValue("DARK"))
        assertEquals(AppThemeMode.SYSTEM, ThemeModeMapper.fromPreferenceValue(" system\n"))
    }

    @Test
    fun `fromPreferenceValue falls back to default on null blank or unknown values`() {
        assertEquals(AppThemeMode.LIGHT, ThemeModeMapper.fromPreferenceValue(null))
        assertEquals(AppThemeMode.LIGHT, ThemeModeMapper.fromPreferenceValue(""))
        assertEquals(AppThemeMode.LIGHT, ThemeModeMapper.fromPreferenceValue("   "))
        assertEquals(AppThemeMode.LIGHT, ThemeModeMapper.fromPreferenceValue("amoled_legacy"))
    }

    @Test
    fun `toPreferenceValue round-trips cleanly for all modes`() {
        for (mode in AppThemeMode.values()) {
            val serialized = ThemeModeMapper.toPreferenceValue(mode)
            assertEquals(mode, ThemeModeMapper.fromPreferenceValue(serialized))
        }
        assertEquals("Light", ThemeModeMapper.toPreferenceValue(AppThemeMode.LIGHT))
        assertEquals("Dark", ThemeModeMapper.toPreferenceValue(AppThemeMode.DARK))
        assertEquals("System", ThemeModeMapper.toPreferenceValue(AppThemeMode.SYSTEM))
    }

    @Test
    fun `shouldUseLightSystemBars returns true in light mode and false in dark mode`() {
        assertTrue(ThemeModeMapper.shouldUseLightSystemBars(isNightModeActive = false))
        assertFalse(ThemeModeMapper.shouldUseLightSystemBars(isNightModeActive = true))
    }

    @Test
    fun `shouldUseLightSystemBars forces dark system bars on immersive dark screens`() {
        assertFalse(
            ThemeModeMapper.shouldUseLightSystemBars(
                isNightModeActive = false,
                forceDarkScreen = true
            )
        )
        assertFalse(
            ThemeModeMapper.shouldUseLightSystemBars(
                isNightModeActive = true,
                forceDarkScreen = true
            )
        )
    }
}
