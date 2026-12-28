package com.deniscerri.ytdl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class ArabicStringsParityTest {

    private data class ParsedResources(
        val strings: Map<String, String>,
        val plurals: Map<String, Map<String, String>>
    )

    private fun resolveResFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val fromRoot = File("app/$relativePath")
        if (fromRoot.exists()) return fromRoot
        error("Could not locate resource file: $relativePath (cwd=${File(".").absolutePath})")
    }

    private fun parseStringsXml(file: File): ParsedResources {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val strings = mutableMapOf<String, String>()
        val plurals = mutableMapOf<String, Map<String, String>>()

        val root = doc.documentElement
        val children = root.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i) as? Element ?: continue
            val name = node.getAttribute("name")
            if (name.isBlank()) continue
            when (node.tagName) {
                "string" -> strings[name] = node.textContent.orEmpty()
                "plurals" -> {
                    val items = mutableMapOf<String, String>()
                    val itemNodes = node.getElementsByTagName("item")
                    for (j in 0 until itemNodes.length) {
                        val item = itemNodes.item(j) as? Element ?: continue
                        items[item.getAttribute("quantity")] = item.textContent.orEmpty()
                    }
                    plurals[name] = items
                }
            }
        }
        return ParsedResources(strings, plurals)
    }

    private val consumerKeys = listOf(
        // Bottom Nav & Core Shell
        "nav_discover", "downloads", "nav_my_files", "nav_me",
        // Simple Download Sheet
        "simple_mode_category", "simple_mode_title", "simple_mode_summary",
        "remember_last_quality_title", "remember_last_quality_summary",
        "simple_copied_link_header", "simple_section_music", "simple_section_video",
        "simple_last_used_badge", "simple_data_saver_badge", "simple_checking_qualities",
        "simple_advanced_options", "simple_open_advanced_options", "simple_retry",
        "simple_storage_free", "simple_storage_low", "simple_download_cta",
        "simple_download_cta_with_label", "simple_download_cta_with_size",
        "simple_downloading_toast_video", "simple_downloading_toast_audio",
        "simple_loading_media_title",
        // Accounts & Auth
        "account_signin_title", "account_signin_check_done", "account_signin_privacy_notice",
        "account_signin_not_complete_hint", "account_signin_connected_toast",
        "account_signin_save_error", "connected_accounts_title", "connected_accounts_subtitle",
        "connected_accounts_summary_disconnected", "connected_accounts_summary_connected",
        "connected_accounts_other_platforms", "connected_accounts_youtube_desc",
        "account_status_connected", "account_status_not_connected", "account_status_needs_refresh",
        "account_connected_since", "account_action_sign_in", "account_action_refresh",
        "account_action_sign_out", "account_signout_confirm_title",
        "account_signout_confirm_message", "account_signed_out_toast",
        "simple_error_sign_in_cta", "simple_error_refresh_signin_cta",
        // Discover
        "discover_omnibox_hint", "discover_reload", "discover_shortcut_paste",
        "discover_clipboard_title", "discover_clipboard_empty", "discover_quick_sites_title",
        "discover_tip_text", "discover_tip_dismiss", "discover_home_desc",
        "discover_paste_desc", "discover_download_fab_label",
        // Active Downloads
        "download_stage_preparing", "download_stage_downloading", "download_stage_saving",
        "download_stage_paused", "downloads_empty_title", "downloads_empty_subtitle",
        "downloads_empty_cta", "download_action_pause", "download_action_resume",
        "download_action_cancel",
        // My Files & Player
        "my_files_search_hint", "my_files_filter_all", "my_files_filter_videos",
        "my_files_filter_music", "my_files_empty_title", "my_files_empty_subtitle",
        "my_files_no_matches_title", "my_files_no_matches_subtitle", "my_files_explore_cta",
        "my_files_action_play", "my_files_open_external", "my_files_action_rename",
        "my_files_rename_unsupported", "my_files_rename_failed", "my_files_missing_title",
        "my_files_missing_message", "my_files_remove_from_list", "my_files_redownload",
        "my_files_action_delete", "my_files_delete_title", "my_files_delete_from_device",
        "my_files_sort_newest", "my_files_sort_name", "my_files_sort_size",
        "my_files_sort_desc", "my_files_share_desc", "my_files_more_desc",
        "media_player_playback_error",
        // Me Tab, Theme & Language
        "me_manage", "me_download_folder", "me_pro_tools_section", "me_classic_home",
        "me_all_settings", "me_cookies_manager", "me_logs_and_terminal",
        "me_appearance_title", "me_appearance_summary", "me_appearance_light",
        "me_appearance_dark", "me_appearance_system", "me_language_title",
        "me_language_system", "me_language_dialog_title", "me_account_hero_title",
        "me_account_pill_connected", "me_account_pill_disconnected",
        "me_account_benefit_disconnected", "me_account_benefit_connected",
        "me_preferences_title", "me_storage_title", "me_storage_line_format",
        "me_storage_saved_files", "me_more_pro_title", "me_about_title", "me_about_summary"
    )

    @Test
    fun `all Milestone 1 to 8 consumer strings exist and are non-blank in values-ar`() {
        val ar = parseStringsXml(resolveResFile("src/main/res/values-ar/strings.xml"))
        val missing = consumerKeys.filter { key -> ar.strings[key].isNullOrBlank() }
        assertTrue("Missing or blank Arabic consumer strings: $missing", missing.isEmpty())
    }

    @Test
    fun `Arabic UI glossary matches required Modern Standard Arabic terminology`() {
        val ar = parseStringsXml(resolveResFile("src/main/res/values-ar/strings.xml")).strings
        assertEquals("استكشاف", ar["nav_discover"])
        assertEquals("التنزيلات", ar["downloads"])
        assertEquals("ملفاتي", ar["nav_my_files"])
        assertEquals("حسابي", ar["nav_me"])
        assertEquals("تنزيل", ar["simple_download_cta"])
        assertEquals("لصق رابط", ar["discover_shortcut_paste"])
        assertEquals("آخر اختيار", ar["simple_last_used_badge"])
        assertEquals("توفير البيانات", ar["simple_data_saver_badge"])
        assertEquals("المظهر", ar["me_appearance_title"])
        assertEquals("فاتح", ar["me_appearance_light"])
        assertEquals("داكن", ar["me_appearance_dark"])
        assertEquals("النظام", ar["me_appearance_system"])
        assertEquals("اللغة", ar["me_language_title"])
    }

    @Test
    fun `all shared strings in values-ar match format specifier count with values`() {
        val en = parseStringsXml(resolveResFile("src/main/res/values/strings.xml")).strings
        val ar = parseStringsXml(resolveResFile("src/main/res/values-ar/strings.xml")).strings
        val fmtRegex = Regex("""%(?:\d+\$)?[sdfx]""")

        val mismatches = mutableListOf<String>()
        for ((key, arVal) in ar) {
            val enVal = en[key] ?: continue
            val enCount = fmtRegex.findAll(enVal).count()
            val arCount = fmtRegex.findAll(arVal).count()
            if (enCount != arCount) {
                mismatches.add("$key (EN=$enCount, AR=$arCount)")
            }
        }
        assertTrue("Format specifier mismatches: $mismatches", mismatches.isEmpty())
    }

    @Test
    fun `consumer Arabic plurals provide all six CLDR quantities`() {
        val ar = parseStringsXml(resolveResFile("src/main/res/values-ar/strings.xml")).plurals
        val requiredQuantities = setOf("zero", "one", "two", "few", "many", "other")
        for (pluralName in listOf("my_files_count_summary", "me_storage_saved_files_plural")) {
            val quantities = ar[pluralName]
            assertNotNull("Missing Arabic plural: $pluralName", quantities)
            assertEquals(
                "Incomplete CLDR quantities for $pluralName",
                requiredQuantities,
                quantities!!.keys
            )
            assertTrue(
                "Blank plural item in $pluralName",
                quantities.values.all { it.isNotBlank() }
            )
        }
    }

    @Test
    fun `values-ar contains zero legacy YTDLnis brand references`() {
        val arFile = resolveResFile("src/main/res/values-ar/strings.xml")
        val content = arFile.readText(Charsets.UTF_8)
        assertFalse(
            "Found leftover YTDLnis brand name in values-ar/strings.xml",
            content.contains("ytdlnis", ignoreCase = true)
        )
    }
}
