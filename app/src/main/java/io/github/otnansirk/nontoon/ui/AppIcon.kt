package io.github.otnansirk.nontoon.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.annotation.DrawableRes
import io.github.otnansirk.nontoon.R

/**
 * Launcher icon choice. Each icon is an `<activity-alias>` in the manifest; switching enables one and disables the
 * others. "Auto" (default) = Black when the system is in dark mode, Red in light mode. The switch is applied when
 * the app goes to the background (some launchers close the app or flicker when its own entry changes).
 */
enum class AppIcon(
    val key: String, val label: String, private val alias: String, @DrawableRes val logo: Int, private val splashTheme: Int
) {
    BLACK("black", "Black", "IconBlack", R.drawable.logo_black, R.style.Theme_Nontoon_Splash_Black),
    RED("red", "Red", "IconRed", R.drawable.logo_red, R.style.Theme_Nontoon_Splash_Red),
    BLACK_OBSIDIAN("black_obsidian", "Black Obsidian", "IconBlackObsidian", R.drawable.logo_black_obsidian, R.style.Theme_Nontoon_Splash_BlackObsidian),
    RED_OBSIDIAN("red_obsidian", "Red Obsidian", "IconRedObsidian", R.drawable.logo_red_obsidian, R.style.Theme_Nontoon_Splash_RedObsidian);

    companion object {
        const val AUTO = "auto"
        private const val KEY = "app_icon"

        /** Saved choice: [AUTO] or one of the icon keys. */
        fun choice(context: Context): String =
            context.getSharedPreferences("app", Context.MODE_PRIVATE).getString(KEY, AUTO) ?: AUTO

        fun setChoice(context: Context, choice: String) =
            context.getSharedPreferences("app", Context.MODE_PRIVATE).edit().putString(KEY, choice).apply()

        /** The icon that should be showing now. */
        fun current(context: Context): AppIcon {
            val c = choice(context)
            entries.firstOrNull { it.key == c }?.let { return it }
            val night = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            return if (night) BLACK else RED
        }

        /** Enables the launcher entry of [current] and disables the others; does nothing when already right. */
        fun apply(context: Context) {
            val pm = context.packageManager
            val want = current(context)
            // System splash (Android 13+) shows the same logo on the next cold start
            if (android.os.Build.VERSION.SDK_INT >= 33 && context is android.app.Activity) {
                runCatching { context.splashScreen.setSplashScreenTheme(want.splashTheme) }
            }
            for (icon in entries) {
                val cn = ComponentName(context.packageName, "io.github.otnansirk.nontoon.${icon.alias}")
                val state = if (icon == want) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                val now = pm.getComponentEnabledSetting(cn).let {
                    if (it == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
                        if (icon == BLACK) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                    } else it
                }
                if (now != state) runCatching { pm.setComponentEnabledSetting(cn, state, PackageManager.DONT_KILL_APP) }
            }
        }
    }
}
