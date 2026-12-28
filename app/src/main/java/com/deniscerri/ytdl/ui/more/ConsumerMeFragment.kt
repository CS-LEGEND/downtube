package com.deniscerri.ytdl.ui.more

import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.preference.PreferenceManager
import com.deniscerri.ytdl.MainActivity
import com.deniscerri.ytdl.R
import com.deniscerri.ytdl.ui.downloadcard.DownloadSheetRouter
import com.deniscerri.ytdl.ui.more.cookies.ConnectedAccountsBottomSheetDialog
import com.deniscerri.ytdl.ui.more.settings.SettingsActivity
import com.deniscerri.ytdl.ui.more.terminal.TerminalActivity
import com.deniscerri.ytdl.util.FileUtil
import com.deniscerri.ytdl.util.ThemeUtil
import com.deniscerri.ytdl.util.simple.AccountConnectionManager
import com.deniscerri.ytdl.util.simple.StickyQualityStore
import com.deniscerri.ytdl.util.simple.ThemeModeMapper
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.materialswitch.MaterialSwitch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Clean Material 3 consumer "Me" hub for Simple Mode: Connected Accounts status, 1-Tap
 * Appearance Switcher (Light / Dark / System), Simple Mode & Sticky Quality quick toggles,
 * device storage summary, and 1-tap escape hatches to Classic Home, All Settings, Cookies
 * Manager, and Terminal/Logs.
 */
class ConsumerMeFragment : Fragment() {

    private lateinit var preferences: SharedPreferences
    private var accountsStatusView: TextView? = null
    private var accountsActionBtn: MaterialButton? = null
    private var storageFreeView: TextView? = null
    private var storageFolderView: TextView? = null
    private var themeToggleGroup: MaterialButtonToggleGroup? = null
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
            root.setPadding(root.paddingLeft, baseTop + top, root.paddingRight, root.paddingBottom)
            insets
        }

        accountsStatusView = view.findViewById(R.id.me_accounts_status)
        accountsActionBtn = view.findViewById(R.id.me_accounts_action_btn)
        storageFreeView = view.findViewById(R.id.me_storage_free)
        storageFolderView = view.findViewById(R.id.me_storage_folder)
        themeToggleGroup = view.findViewById(R.id.me_theme_toggle_group)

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
    }

    override fun onResume() {
        super.onResume()
        syncThemeSwitcherSelection()
        refreshAccountsSummary()
        refreshStorageSummary()
    }

    override fun onDestroyView() {
        accountsStatusView = null
        accountsActionBtn = null
        storageFreeView = null
        storageFolderView = null
        themeToggleGroup = null
        super.onDestroyView()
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
                statusView.text = getString(R.string.connected_accounts_summary_disconnected)
                actionBtn.text = getString(R.string.account_action_sign_in)
            } else {
                statusView.text = getString(
                    R.string.connected_accounts_summary_connected,
                    connectedNames.joinToString(", ")
                )
                actionBtn.text = getString(R.string.me_manage)
            }
        }
    }

    private fun refreshStorageSummary() {
        val freeView = storageFreeView ?: return
        val folderView = storageFolderView ?: return
        val rawPath = preferences.getString("video_path", FileUtil.getDefaultVideoPath()).orEmpty()
        val formattedPath = FileUtil.formatPath(rawPath).ifBlank { "Downloads/DownTube" }
        val freeBytes = runCatching {
            val dir = File(formattedPath).takeIf { it.exists() }
                ?: Environment.getExternalStorageDirectory()
            StatFs(dir.absolutePath).availableBytes
        }.getOrDefault(0L)

        freeView.text = getString(R.string.simple_storage_free, FileUtil.convertFileSize(freeBytes))
        folderView.text = getString(R.string.me_download_folder, formattedPath)
    }
}
