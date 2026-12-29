package app.farvater.vpn.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import app.farvater.vpn.R
import app.farvater.vpn.vpn.VpnBus
import app.farvater.vpn.vpn.VpnWidget

enum class AppIcon(
    val alias: String,
    val titleRes: Int,
    @param:DrawableRes val background: Int,
    @param:DrawableRes val foreground: Int,
    @param:DrawableRes val monochrome: Int,
    @param:DrawableRes val widget: Int,
) {
    CLASSIC(
        "MainActivity", R.string.icon_classic,
        R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground,
        R.drawable.ic_launcher_monochrome, R.drawable.widget_on,
    ),
    NIGHT(
        "IconNight", R.string.icon_night,
        R.drawable.ic_launcher_night_background, R.drawable.ic_launcher_night_foreground,
        R.drawable.ic_launcher_night_monochrome, R.drawable.widget_on_night,
    ),
    DAY(
        "IconDay", R.string.icon_day,
        R.drawable.ic_launcher_day_background, R.drawable.ic_launcher_day_foreground,
        R.drawable.ic_launcher_day_monochrome, R.drawable.widget_on_day,
    ),
    ORANGE(
        "IconOrange", R.string.icon_orange,
        R.drawable.ic_launcher_orange_background, R.drawable.ic_launcher_orange_foreground,
        R.drawable.ic_launcher_orange_monochrome, R.drawable.widget_on_orange,
    ),
    BLUE(
        "IconBlue", R.string.icon_blue,
        R.drawable.ic_launcher_blue_background, R.drawable.ic_launcher_blue_foreground,
        R.drawable.ic_launcher_blue_monochrome, R.drawable.widget_on_blue,
    ),
    NOTHING(
        "IconNothing", R.string.brand_nothing,
        R.drawable.ic_launcher_nothing_background, R.drawable.ic_launcher_nothing_foreground,
        R.drawable.ic_launcher_nothing_monochrome, R.drawable.widget_on_nothing,
    ),
    SUMIE(
        "IconSumie", R.string.style_sumie,
        R.drawable.ic_launcher_sumie_background, R.drawable.ic_launcher_sumie_foreground,
        R.drawable.ic_launcher_sumie_monochrome, R.drawable.widget_on_sumie,
    ),
    LETTER(
        "IconLetter", R.string.icon_letter,
        R.drawable.ic_launcher_letter_background, R.drawable.ic_launcher_letter_foreground,
        R.drawable.ic_launcher_letter_monochrome, R.drawable.widget_on_letter,
    ),
    ORIGIN(
        "IconOrigin", R.string.brand_origin,
        R.drawable.ic_launcher_origin_background, R.drawable.ic_launcher_origin_foreground,
        R.drawable.ic_launcher_origin_monochrome, R.drawable.widget_on_origin,
    ),
    HYPER(
        "IconHyper", R.string.brand_hyper,
        R.drawable.ic_launcher_hyper_background, R.drawable.ic_launcher_hyper_foreground,
        R.drawable.ic_launcher_hyper_monochrome, R.drawable.widget_on_hyper,
    ),
    HARMONY(
        "IconHarmony", R.string.brand_harmony,
        R.drawable.ic_launcher_harmony_background, R.drawable.ic_launcher_harmony_foreground,
        R.drawable.ic_launcher_harmony_monochrome, R.drawable.widget_on_harmony,
    ),
    ONEUI(
        "IconOneUi", R.string.brand_one_ui,
        R.drawable.ic_launcher_oneui_background, R.drawable.ic_launcher_oneui_foreground,
        R.drawable.ic_launcher_oneui_monochrome, R.drawable.widget_on_oneui,
    ),
    OXYGEN(
        "IconOxygen", R.string.brand_oxygen,
        R.drawable.ic_launcher_oxygen_background, R.drawable.ic_launcher_oxygen_foreground,
        R.drawable.ic_launcher_oxygen_monochrome, R.drawable.widget_on_oxygen,
    ),
    PUMPKIN(
        "IconPumpkin", R.string.icon_pumpkin,
        R.drawable.ic_launcher_pumpkin_background, R.drawable.ic_launcher_pumpkin_foreground,
        R.drawable.ic_launcher_pumpkin_monochrome, R.drawable.widget_on_pumpkin,
    ),
    GHOST(
        "IconGhost", R.string.icon_ghost,
        R.drawable.ic_launcher_ghost_background, R.drawable.ic_launcher_ghost_foreground,
        R.drawable.ic_launcher_ghost_monochrome, R.drawable.widget_on_ghost,
    ),
    WITCH(
        "IconWitch", R.string.style_witch,
        R.drawable.ic_launcher_witch_background, R.drawable.ic_launcher_witch_foreground,
        R.drawable.ic_launcher_witch_monochrome, R.drawable.widget_on_witch,
    ),
    SOLSTICE(
        "IconSolstice", R.string.style_winter,
        R.drawable.ic_launcher_solstice_background, R.drawable.ic_launcher_solstice_foreground,
        R.drawable.ic_launcher_solstice_monochrome, R.drawable.widget_on,
    ),
    TREE(
        "IconTree", R.string.icon_tree,
        R.drawable.ic_launcher_tree_background, R.drawable.ic_launcher_tree_foreground,
        R.drawable.ic_launcher_tree_monochrome, R.drawable.widget_on_tree,
    ),
}

object AppIcons {
    private const val PENDING = "pending_icon"

    fun current(context: Context): AppIcon =
        AppIcon.entries.firstOrNull { it != AppIcon.CLASSIC && enabled(context, it) } ?: AppIcon.CLASSIC

    fun selected(context: Context): AppIcon = pending(context) ?: current(context)

    fun choose(context: Context, icon: AppIcon) {
        prefs(context).edit().putString(PENDING, icon.name.takeIf { icon != current(context) }).apply()
    }

    fun applyPending(context: Context) {
        val icon = pending(context) ?: return
        prefs(context).edit().remove(PENDING).apply()
        if (icon == current(context)) return
        runCatching {
            val pm = context.packageManager
            pm.setComponentEnabledSetting(component(context, icon), stateFor(icon, icon), PackageManager.DONT_KILL_APP)
            AppIcon.entries.filter { it != icon }.forEach {
                pm.setComponentEnabledSetting(component(context, it), stateFor(it, icon), PackageManager.DONT_KILL_APP)
            }
        }
        VpnWidget.refresh(context, VpnBus.state.value)
        android.service.quicksettings.TileService.requestListeningState(context, ComponentName(context, app.farvater.vpn.vpn.QsTileService::class.java))
    }

    private fun stateFor(alias: AppIcon, chosen: AppIcon): Int = when {
        alias == chosen && alias == AppIcon.CLASSIC -> PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        alias == chosen -> PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        alias == AppIcon.CLASSIC -> PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        chosen == AppIcon.CLASSIC -> PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        else -> PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    }

    private fun enabled(context: Context, icon: AppIcon): Boolean =
        when (context.packageManager.getComponentEnabledSetting(component(context, icon))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == AppIcon.CLASSIC
            else -> false
        }

    private fun pending(context: Context): AppIcon? =
        prefs(context).getString(PENDING, null)?.let { name -> AppIcon.entries.firstOrNull { it.name == name } }

    private fun component(context: Context, icon: AppIcon) = ComponentName(context, "app.farvater.vpn.${icon.alias}")

    private fun prefs(context: Context) = context.getSharedPreferences("farvater", Context.MODE_PRIVATE)
}
