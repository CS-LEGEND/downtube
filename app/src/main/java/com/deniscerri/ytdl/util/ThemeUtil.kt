package com.deniscerri.ytdl.util

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.text.Spanned
import android.util.TypedValue
import android.webkit.WebView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.text.HtmlCompat
import androidx.core.text.parseAsHtml
import androidx.core.view.WindowInsetsControllerCompat
import androidx.preference.PreferenceManager
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.deniscerri.ytdl.MainActivity
import com.deniscerri.ytdl.R
import com.deniscerri.ytdl.util.simple.ThemeModeMapper
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.MaterialColors


object ThemeUtil {

    private val activities = mutableListOf<Activity>()

    fun init(app: Application) {
        app.registerActivityLifecycleCallbacks(object: Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(p0: Activity, p1: Bundle?) {
                activities.add(p0)
            }

            override fun onActivityStarted(p0: Activity) {

            }

            override fun onActivityResumed(p0: Activity) {

            }

            override fun onActivityPaused(p0: Activity) {

            }

            override fun onActivityStopped(p0: Activity) {

            }

            override fun onActivitySaveInstanceState(p0: Activity, p1: Bundle) {

            }

            override fun onActivityDestroyed(p0: Activity) {
                activities.remove(p0)
            }
        })

    }

    sealed class AppIcon(
        @StringRes val nameResource: Int,
        @DrawableRes val iconResource: Int,
        val activityAlias: String
    ) {
        object Default : AppIcon(R.string.auto, R.mipmap.ic_launcher, "Default")
        object Light : AppIcon(R.string.light, R.mipmap.ic_launcher_light, "LightIcon")
        object Dark : AppIcon(R.string.dark, R.mipmap.ic_launcher_dark, "DarkIcon")
        object Blue : AppIcon(R.string.blue, R.mipmap.ic_launcher_blue, "BlueIcon")
        object Green : AppIcon(R.string.green, R.mipmap.ic_launcher_green, "GreenIcon")
    }

    val availableIcons = listOf(
        AppIcon.Default,
        AppIcon.Light,
        AppIcon.Dark,
        AppIcon.Blue,
        AppIcon.Green,
    )

    fun recreateMain() {
        activities.firstOrNull { it.javaClass == MainActivity::class.java }?.recreate()
    }

    fun recreateAllActivities() {
        activities.forEach {
            it.recreate()
        }
    }

    fun updateThemes() {
        activities.toList().forEach {
            updateTheme(it)
            it.recreate()
        }
    }

    /**
     * Persists the selected [ThemeModeMapper.AppThemeMode] to `ytdlnis_theme` and refreshes
     * all active activities immediately without requiring a confirmation dialog.
     */
    fun applyThemeMode(context: Context, mode: ThemeModeMapper.AppThemeMode) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val newValue = ThemeModeMapper.toPreferenceValue(mode)
        if (prefs.getString(ThemeModeMapper.PREF_KEY_THEME, null) == newValue) {
            return
        }
        prefs.edit().putString(ThemeModeMapper.PREF_KEY_THEME, newValue).apply()
        updateThemes()
    }

    fun isNightModeActive(context: Context): Boolean {
        val nightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return nightMask == Configuration.UI_MODE_NIGHT_YES
    }

    /**
     * Synchronizes status bar and navigation bar icon contrast using [WindowInsetsControllerCompat].
     * Immersive dark screens (e.g. MediaPlayerActivity) pass `forceDarkScreen = true` to keep
     * system bar icons white even when the app is in Light Mode.
     */
    fun applySystemBars(activity: Activity, forceDarkScreen: Boolean = false) {
        val window = activity.window ?: return
        val useLightBars = ThemeModeMapper.shouldUseLightSystemBars(
            isNightModeActive = isNightModeActive(activity),
            forceDarkScreen = forceDarkScreen
        )
        if (forceDarkScreen) {
            window.statusBarColor = Color.BLACK
            window.navigationBarColor = Color.BLACK
        } else {
            window.statusBarColor = Color.TRANSPARENT
        }
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = useLightBars
        controller.isAppearanceLightNavigationBars = useLightBars
    }

    /**
     * Synchronizes an embedded WebView with the active Light/Dark theme via AndroidX WebKit so
     * Light Mode renders bright web pages cleanly and Dark Mode allows algorithmic darkening.
     */
    fun applyWebViewTheme(webView: WebView) {
        val isNight = isNightModeActive(webView.context)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(webView.settings, isNight)
        }
        val bgColor = MaterialColors.getColor(
            webView.context,
            android.R.attr.colorBackground,
            if (isNight) Color.parseColor("#0F1115") else Color.parseColor("#F6F7F9")
        )
        webView.setBackgroundColor(bgColor)
    }

    fun updateTheme(activity: Activity) {
        val sharedPreferences = PreferenceManager.getDefaultSharedPreferences(activity)

        // Update brand/accent theme
        val accent = sharedPreferences.getString(
            ThemeModeMapper.PREF_KEY_ACCENT,
            ThemeModeMapper.DEFAULT_ACCENT_VALUE
        ) ?: ThemeModeMapper.DEFAULT_ACCENT_VALUE

        when (accent) {
            "Default" -> {
                DynamicColors.applyToActivityIfAvailable(activity)
                activity.setTheme(R.style.BaseTheme)
            }
            "downtube" -> activity.setTheme(R.style.Theme_DownTube)
            "blue" -> activity.setTheme(R.style.Theme_Blue)
            "red" -> activity.setTheme(R.style.Theme_Red)
            "green" -> activity.setTheme(R.style.Theme_Green)
            "purple" -> activity.setTheme(R.style.Theme_Purple)
            "yellow" -> activity.setTheme(R.style.Theme_Yellow)
            "orange" -> activity.setTheme(R.style.Theme_Orange)
            "monochrome" -> activity.setTheme(R.style.Theme_Monochrome)
            else -> activity.setTheme(R.style.Theme_DownTube)
        }

        // High contrast / AMOLED overlay
        if (sharedPreferences.getBoolean("high_contrast", false)) {
            val pureStyle = when (accent) {
                "downtube" -> R.style.Pure_DownTube
                "blue" -> R.style.Pure_Blue
                "red" -> R.style.Pure_Red
                "green" -> R.style.Pure_Green
                "purple" -> R.style.Pure_Purple
                "yellow" -> R.style.Pure_Yellow
                "orange" -> R.style.Pure_Orange
                "monochrome" -> R.style.Pure_Monochrome
                else -> R.style.Pure
            }
            activity.theme.applyStyle(pureStyle, true)
        }

        val defaultThemePref = ThemeModeMapper.toPreferenceValue(ThemeModeMapper.resolveDefaultThemeMode())
        val theme = sharedPreferences.getString(ThemeModeMapper.PREF_KEY_THEME, defaultThemePref) ?: defaultThemePref
        when (ThemeModeMapper.fromPreferenceValue(theme)) {
            ThemeModeMapper.AppThemeMode.LIGHT -> {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            }
            ThemeModeMapper.AppThemeMode.DARK -> {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            }
            ThemeModeMapper.AppThemeMode.SYSTEM -> {
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
            }
        }

        val iconMode = sharedPreferences.getString("ytdlnis_icon", "Default") ?: "Default"
        updateAppIcon(activity, theme, iconMode)
    }

    fun getThemeColor(context: Context, colorCode: Int): Int {
        val value = TypedValue()
        context.theme.resolveAttribute(colorCode, value, true)
        return value.data
    }

    /**
     * Get the styled app name
     */
    fun getStyledAppName(context: Context): Spanned {
        val colorPrimary = getThemeColor(context, androidx.appcompat.R.attr.colorPrimary)
        val hexColor = "#%06X".format(0xFFFFFF and colorPrimary)
        return "<span style='color:$hexColor';>Down</span>Tube"
            .parseAsHtml(HtmlCompat.FROM_HTML_MODE_COMPACT)
    }


    fun updateAppIcon(activity: Activity, theme: String, appIconMode: String) {
        //disable old icons
        for (appIcon in availableIcons) {
            val activityClass = "com.deniscerri.ytdl." + appIcon.activityAlias

            // remove old icons
            activity.packageManager.setComponentEnabledSetting(
                ComponentName(activity.packageName, activityClass),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        }

        var iconMode = appIconMode
        if (appIconMode == "Default") {
            iconMode = theme
        }

        when (iconMode) {
            "LightIcon" -> {
                activity.packageManager.setComponentEnabledSetting(
                    ComponentName(activity.packageName, "com.deniscerri.ytdl.LightIcon"),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
            "DarkIcon" -> {
                activity.packageManager.setComponentEnabledSetting(
                    ComponentName(activity.packageName, "com.deniscerri.ytdl.DarkIcon"),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
            "BlueIcon" -> {
                activity.packageManager.setComponentEnabledSetting(
                    ComponentName(activity.packageName, "com.deniscerri.ytdl.BlueIcon"),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
            "GreenIcon" -> {
                activity.packageManager.setComponentEnabledSetting(
                    ComponentName(activity.packageName, "com.deniscerri.ytdl.GreenIcon"),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
            // or "System"
            else -> {
                //set dynamic icon
                activity.packageManager.setComponentEnabledSetting(
                    ComponentName(activity.packageName, "com.deniscerri.ytdl.Default"),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP
                )
            }
        }
    }
}