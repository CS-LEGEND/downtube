package com.deniscerri.ytdl.ui.more

import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.preference.PreferenceManager
import com.deniscerri.ytdl.BuildConfig
import com.deniscerri.ytdl.MainActivity
import com.deniscerri.ytdl.R
import com.deniscerri.ytdl.database.DBManager
import com.deniscerri.ytdl.ui.downloadcard.DownloadSheetRouter
import com.deniscerri.ytdl.ui.more.cookies.ConnectedAccountsBottomSheetDialog
import com.deniscerri.ytdl.ui.more.settings.SettingsActivity
import com.deniscerri.ytdl.ui.more.terminal.TerminalActivity
import com.deniscerri.ytdl.util.FileUtil
import com.deniscerri.ytdl.util.LocaleUtil
import com.deniscerri.ytdl.util.ThemeUtil
import com.deniscerri.ytdl.util.simple.AccountConnectionManager
import com.deniscerri.ytdl.util.simple.AppLanguageOption
import com.deniscerri.ytdl.util.simple.BidiTextHelper
import com.deniscerri.ytdl.util.simple.StickyQualityStore
import com.deniscerri.ytdl.util.simple.ThemeModeMapper
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.LinearProgressIndicator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Clean Material 3 consumer "Me" hub with 4 grouped cards:
 * 1. Account Hero Card (YouTube Account + live Connected/Not Connected pill + benefit)
 * 2. Quick Preferences Card (1-Tap Appearance Switcher + Simple Mode + Remember Last Quality)
 * 3. Device Storage Card (free vs. total progress bar + folder + saved files count)
 * 4. More & Pro Tools Card (Classic Home, All Settings, Cookies Manager, Terminal, About)
 */
class ConsumerMeFragment : Fragment() {

    private lateinit var preferences: SharedPreferences
    private var accountsStatusPill: TextView? = null
    private var accountsStatusView: TextView? = null
    private var accountsActionBtn: MaterialButton? = null
    private var storageFreeView: TextView? = null
    private var storageProgress: LinearProgressIndicator? = null
    private var storageSavedFilesView: TextView? = null
    private var themeToggleGroup: MaterialButtonToggleGroup? = null
    private var languageValueView: TextView? = null
    private var isSyncingThemeToggle: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferences = PreferenceManager.getDefaultSharedPreferences(requireContext())
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_consumer_me, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val root = view.findViewById<View>(R.id.me_root_container)
        val baseTop = root.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            root.setPaddingRelative(root.paddingStart, baseTop + top, root.paddingEnd, root.paddingBottom)
            insets
        }

        accountsStatusPill = view.findViewById(R.id.me_accounts_status_pill)
        accountsStatusView = view.findViewById(R.id.me_accounts_status)
        accountsActionBtn = view.findViewById(R.id.me_accounts_action_btn)
        storageFreeView = view.findViewById(R.id.me_storage_free)
        storageProgress = view.findViewById(R.id.me_storage_progress)
        storageSavedFilesView = view.findViewById(R.id.me_storage_saved_files)
        themeToggleGroup = view.findViewById(R.id.me_theme_toggle_group)
        languageValueView = view.findViewById(R.id.me_language_value)

        view.findViewById<TextView>(R.id.me_about_summary).text =
            getString(R.string.me_about_summary, BidiTextHelper.isolateLtr(BuildConfig.VERSION_NAME))

        val openAccounts = View.OnClickListener {
            val existing = childFragmentManager.findFragmentByTag("ConnectedAccountsBottomSheetDialog")
            if (existing == null) {
                ConnectedAccountsBottomSheetDialog(
                    onStatusChanged = { refreshAccountsSummary() }
                ).show(childFragmentManager, "ConnectedAccountsBottomSheetDialog")
            }
        }
        view.findViewById<View>(R.id.me_connected_accounts_card).setOnClickListener(openAccounts)
        accountsActionBtn?.setOnClickListener(openAccounts)

        syncThemeSwitcherSelection()
        themeToggleGroup?.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || isSyncingThemeToggle) return@addOnButtonCheckedListener
            val targetMode = when (checkedId) {
                R.id.me_theme_btn_light -> ThemeModeMapper.AppThemeMode.LIGHT
                R.id.me_theme_btn_dark -> ThemeModeMapper.AppThemeMode.DARK
                R.id.me_theme_btn_system -> ThemeModeMapper.AppThemeMode.SYSTEM
                else -> return@addOnButtonCheckedListener
            }
            ThemeUtil.applyThemeMode(requireContext(), targetMode)
        }

        syncLanguageSummary()
        view.findViewById<View>(R.id.me_row_language).setOnClickListener {
            showLanguagePickerDialog()
        }

        val simpleSwitch = view.findViewById<MaterialSwitch>(R.id.me_switch_simple_mode)
        simpleSwitch.isChecked = DownloadSheetRouter.isSimpleModeEnabled(preferences)
        simpleSwitch.setOnCheckedChangeListener { _, isChecked ->
            val current = DownloadSheetRouter.isSimpleModeEnabled(preferences)
            if (isChecked != current) {
                preferences.edit().putBoolean(DownloadSheetRouter.PREF_SIMPLE_MODE, isChecked).apply()
                (activity as? MainActivity)?.restartForShellSwitch()
            }
        }

        val stickyStore = StickyQualityStore(preferences)
        val rememberSwitch = view.findViewById<MaterialSwitch>(R.id.me_switch_remember_quality)
        rememberSwitch.isChecked = stickyStore.isEnabled()
        rememberSwitch.setOnCheckedChangeListener { _, isChecked ->
            stickyStore.setEnabled(isChecked)
        }

        view.findViewById<View>(R.id.me_row_classic_home).setOnClickListener {
            runCatching { findNavController().navigate(R.id.homeFragment) }
        }
        view.findViewById<View>(R.id.me_row_settings).setOnClickListener {
            startActivity(Intent(requireContext(), SettingsActivity::class.java))
        }
        view.findViewById<View>(R.id.me_row_cookies).setOnClickListener {
            runCatching { findNavController().navigate(R.id.cookiesFragment) }
        }
        view.findViewById<View>(R.id.me_row_terminal).setOnClickListener {
            startActivity(Intent(requireContext(), TerminalActivity::class.java))
        }

        observeSavedFilesCount()
    }

    override fun onResume() {
        super.onResume()
        syncThemeSwitcherSelection()
        syncLanguageSummary()
        refreshAccountsSummary()
        refreshStorageSummary()
    }

    override fun onDestroyView() {
        accountsStatusPill = null
        accountsStatusView = null
        accountsActionBtn = null
        storageFreeView = null
        storageProgress = null
        storageSavedFilesView = null
        themeToggleGroup = null
        languageValueView = null
        super.onDestroyView()
    }

    private fun observeSavedFilesCount() {
        val dao = DBManager.getInstance(requireContext()).historyDao
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                dao.getAllHistory().collectLatest { list ->
                    storageSavedFilesView?.text = resources.getQuantityString(
                        R.plurals.me_storage_saved_files_plural,
                        list.size,
                        list.size
                    )
                }
            }
        }
    }

    private fun syncLanguageSummary() {
        val labelView = languageValueView ?: return
        if (!LocaleUtil.isOverridden()) {
            labelView.setText(R.string.me_language_system)
            return
        }
        val activeTag = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        val option = AppLanguageOption.fromLanguageTag(activeTag)
        val label = option.nativeLabel
            ?: LocaleUtil.displayName(LocaleUtil.currentLocale(), LocaleUtil.supportedLocales(requireContext()))
        labelView.text = label
    }

    private fun showLanguagePickerDialog() {
        val options = listOf(
            AppLanguageOption.SYSTEM,
            AppLanguageOption.ENGLISH,
            AppLanguageOption.ARABIC
        )
        val labels = arrayOf(
            getString(R.string.me_language_system),
            getString(R.string.me_language_english),
            getString(R.string.me_language_arabic)
        )
        val currentOption = if (!LocaleUtil.isOverridden()) {
            AppLanguageOption.SYSTEM
        } else {
            AppLanguageOption.fromLanguageTag(AppCompatDelegate.getApplicationLocales().toLanguageTags())
        }
        val checkedIndex = options.indexOf(currentOption).coerceAtLeast(0)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.me_language_dialog_title)
            .setSingleChoiceItems(labels, checkedIndex) { dialog, which ->
                val picked = options[which]
                val tag = AppLanguageOption.resolveLocaleTag(picked)
                val locales = if (tag.isEmpty()) {
                    LocaleListCompat.getEmptyLocaleList()
                } else {
                    LocaleListCompat.forLanguageTags(tag)
                }
                AppCompatDelegate.setApplicationLocales(locales)
                syncLanguageSummary()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun syncThemeSwitcherSelection() {
        val group = themeToggleGroup ?: return
        val currentRaw = preferences.getString(
            ThemeModeMapper.PREF_KEY_THEME,
            ThemeModeMapper.toPreferenceValue(ThemeModeMapper.resolveDefaultThemeMode())
        )
        val mode = ThemeModeMapper.fromPreferenceValue(currentRaw)
        val targetId = when (mode) {
            ThemeModeMapper.AppThemeMode.LIGHT -> R.id.me_theme_btn_light
            ThemeModeMapper.AppThemeMode.DARK -> R.id.me_theme_btn_dark
            ThemeModeMapper.AppThemeMode.SYSTEM -> R.id.me_theme_btn_system
        }
        if (group.checkedButtonId != targetId) {
            isSyncingThemeToggle = true
            group.check(targetId)
            isSyncingThemeToggle = false
        }
    }

    private fun refreshAccountsSummary() {
        val pillView = accountsStatusPill ?: return
        val statusView = accountsStatusView ?: return
        val actionBtn = accountsActionBtn ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val statuses = withContext(Dispatchers.IO) {
                AccountConnectionManager(requireContext()).getAllStatuses()
            }
            if (!isAdded) return@launch
            val connectedNames = statuses
                .filter { it.state == AccountConnectionManager.ConnectionState.CONNECTED }
                .map { it.provider.displayName }
            if (connectedNames.isEmpty()) {
                pillView.setText(R.string.me_account_pill_disconnected)
                pillView.backgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(requireContext(), R.color.downtube_status_disconnected_bg)
                )
                pillView.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.downtube_status_disconnected_fg)
                )
                statusView.setText(R.string.me_account_benefit_disconnected)
                actionBtn.setText(R.string.account_action_sign_in)
            } else {
                pillView.setText(R.string.me_account_pill_connected)
                pillView.backgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(requireContext(), R.color.downtube_status_connected_bg)
                )
                pillView.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.downtube_status_connected_fg)
                )
                statusView.text = getString(
                    R.string.me_account_benefit_connected,
                    connectedNames.joinToString(", ")
                )
                actionBtn.setText(R.string.me_manage)
            }
        }
    }

    private fun refreshStorageSummary() {
        val freeView = storageFreeView ?: return
        val progressBar = storageProgress ?: return
        val rawPath = preferences.getString("video_path", FileUtil.getDefaultVideoPath()).orEmpty()
        val formattedPath = FileUtil.formatPath(rawPath).ifBlank { "Downloads/DownTube" }
        val (freeBytes, totalBytes) = runCatching {
            val dir = File(formattedPath).takeIf { it.exists() }
                ?: Environment.getExternalStorageDirectory()
            val stat = StatFs(dir.absolutePath)
            stat.availableBytes to stat.totalBytes
        }.getOrDefault(0L to 0L)

        freeView.text = getString(
            R.string.me_storage_line_format,
            BidiTextHelper.isolateLtr(FileUtil.convertFileSize(freeBytes)),
            BidiTextHelper.isolateLtr(formattedPath)
        )
        val usedPercent = if (totalBytes > 0L) {
            (((totalBytes - freeBytes).coerceAtLeast(0L) * 100L) / totalBytes).toInt().coerceIn(0, 100)
        } else {
            0
        }
        progressBar.setProgressCompat(usedPercent, false)
    }
}
