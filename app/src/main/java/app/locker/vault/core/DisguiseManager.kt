package app.locker.vault.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.Looper
import app.locker.vault.R

/**
 * Keeps the launcher entry in sync with two independent choices: the real Locker icon style
 * (blue default or dark) and an optional disguise (Calculator, Calendar, Notes). Android shows
 * exactly one launcher entry at a time, so the matching activity or activity-alias is enabled
 * and the others are disabled. Only the icon and name the launcher shows change; the app itself
 * is untouched and always opens straight into Locker's own lock screen.
 *
 * Shortcuts and the home-screen widget are retargeted to the active component so quick actions
 * keep working while a disguise or the alternate icon is active.
 */
object DisguiseManager {
    const val ID_NONE = Disguise.ID_NONE
    const val ID_CALCULATOR = Disguise.ID_CALCULATOR
    const val ID_CALENDAR = Disguise.ID_CALENDAR
    const val ID_NOTES = Disguise.ID_NOTES

    private const val MAIN_ACTIVITY = "app.locker.vault.MainActivity"
    private const val ALIAS_ICON_DARK = "app.locker.vault.AliasIconDark"

    private val aliases = mapOf(
        Disguise.ID_CALCULATOR to "app.locker.vault.AliasCalculator",
        Disguise.ID_CALENDAR to "app.locker.vault.AliasCalendar",
        Disguise.ID_NOTES to "app.locker.vault.AliasNotes"
    )

    private val staticShortcutIds = listOf("new_note", "new_secret", "lock_vault")

    fun labelFor(id: String): String = when (id) {
        Disguise.ID_CALCULATOR -> "Calculator"
        Disguise.ID_CALENDAR -> "Calendar"
        Disguise.ID_NOTES -> "Notes"
        else -> "Locker"
    }

    /** The activity component that is currently enabled for launcher and shortcut intent use. */
    fun componentFor(
        context: Context,
        id: String,
        iconStyle: String = AppIconStyle.ID_BLUE
    ): ComponentName {
        val disguiseClass = aliases[id]
        val className = when {
            disguiseClass != null -> disguiseClass
            iconStyle == AppIconStyle.ID_DARK -> ALIAS_ICON_DARK
            else -> MAIN_ACTIVITY
        }
        return ComponentName(context.packageName, className)
    }

    /**
     * Applies the disguise and icon style. Runs synchronously with DONT_KILL_APP so the process,
     * vault key and any open session survive the switch; launchers usually refresh the icon
     * within a second or two.
     */
    fun apply(
        context: Context,
        id: String,
        iconStyle: String = AppIconStyle.ID_BLUE
    ) {
        val pm = context.packageManager
        val main = ComponentName(context, MAIN_ACTIVITY)
        val dark = ComponentName(context.packageName, ALIAS_ICON_DARK)
        val state = PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        val disabled = PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        val flags = PackageManager.DONT_KILL_APP
        val useDisguise = aliases[id] != null
        val useDark = !useDisguise && iconStyle == AppIconStyle.ID_DARK
        runCatching {
            pm.setComponentEnabledSetting(
                main,
                if (!useDisguise && !useDark) state else disabled,
                flags
            )
            pm.setComponentEnabledSetting(dark, if (useDark) state else disabled, flags)
            aliases.forEach { (aliasId, aliasClass) ->
                val component = ComponentName(context.packageName, aliasClass)
                pm.setComponentEnabledSetting(
                    component,
                    if (useDisguise && aliasId == id) state else disabled,
                    flags
                )
            }
        }
        syncShortcuts(context, id, iconStyle)
    }

    /**
     * Ensures the stored disguise and icon style still match the component state after an app
     * update or a restore. No-op when everything already matches, so it cannot cause launcher
     * flicker on every cold start.
     */
    fun ensureApplied(
        context: Context,
        id: String,
        iconStyle: String = AppIconStyle.ID_BLUE
    ) {
        val pm = context.packageManager
        val main = ComponentName(context, MAIN_ACTIVITY)
        val dark = ComponentName(context.packageName, ALIAS_ICON_DARK)
        val useDisguise = aliases[id] != null
        val useDark = !useDisguise && iconStyle == AppIconStyle.ID_DARK
        val mainSetting = pm.getComponentEnabledSetting(main)
        val mainEnabled = mainSetting == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
            mainSetting == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        val expectedMain = !useDisguise && !useDark
        val darkEnabled = pm.getComponentEnabledSetting(dark) ==
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        val aliasesMatch = aliases.all { (aliasId, aliasClass) ->
            val enabled = pm.getComponentEnabledSetting(
                ComponentName(context.packageName, aliasClass)
            ) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            enabled == (useDisguise && aliasId == id)
        }
        if (mainEnabled == expectedMain && darkEnabled == useDark && aliasesMatch) {
            syncShortcuts(context, id, iconStyle)
            return
        }
        apply(context, id, iconStyle)
    }

    /**
     * Some launchers (notably Samsung One UI) keep a cached icon after the alias switches.
     * Briefly toggling the active alias forces the launcher to reload the package entry.
     * MainActivity is left alone because it is the running app's own component.
     */
    fun refresh(
        context: Context,
        id: String,
        iconStyle: String = AppIconStyle.ID_BLUE
    ) {
        val component = componentFor(context, id, iconStyle)
        if (component.className == MAIN_ACTIVITY) return
        val pm = context.packageManager
        val flags = PackageManager.DONT_KILL_APP
        runCatching {
            pm.setComponentEnabledSetting(
                component,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                flags
            )
            Handler(Looper.getMainLooper()).postDelayed({
                runCatching {
                    pm.setComponentEnabledSetting(
                        component,
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                        flags
                    )
                    syncShortcuts(context, id, iconStyle)
                }
            }, 900L)
        }
    }

    /**
     * Static shortcuts point at MainActivity, which is disabled while a disguise or the dark
     * icon alias is active. They are disabled and replaced with dynamic shortcuts that target
     * the active component.
     */
    private fun syncShortcuts(context: Context, id: String, iconStyle: String) {
        val manager = runCatching {
            context.getSystemService(ShortcutManager::class.java)
        }.getOrNull() ?: return
        runCatching {
            val component = componentFor(context, id, iconStyle)
            if (component.className == MAIN_ACTIVITY) {
                manager.enableShortcuts(staticShortcutIds)
                manager.removeAllDynamicShortcuts()
                return@runCatching
            }

            manager.disableShortcuts(staticShortcutIds)
            val desired = listOf(
                dynamicShortcut(
                    context, component, "alias_new_note",
                    R.string.shortcut_new_note, R.drawable.ic_shortcut_note, "new_note"
                ),
                dynamicShortcut(
                    context, component, "alias_new_secret",
                    R.string.shortcut_new_secret, R.drawable.ic_shortcut_secret, "new_secret"
                ),
                dynamicShortcut(
                    context, component, "alias_lock",
                    R.string.shortcut_lock, R.drawable.ic_tile_lock, "lock"
                )
            )
            val existing = manager.dynamicShortcuts.map { it.id }.sorted()
            if (existing != desired.map { it.id }.sorted()) {
                manager.removeAllDynamicShortcuts()
                manager.addDynamicShortcuts(desired)
            }
        }
    }

    private fun dynamicShortcut(
        context: Context,
        component: ComponentName,
        shortcutId: String,
        labelRes: Int,
        iconRes: Int,
        action: String
    ): ShortcutInfo =
        ShortcutInfo.Builder(context, shortcutId)
            .setShortLabel(context.getString(labelRes))
            .setLongLabel(context.getString(labelRes))
            .setIcon(Icon.createWithResource(context, iconRes))
            .setIntent(
                Intent(Intent.ACTION_MAIN)
                    .setComponent(component)
                    .putExtra("shortcut", action)
            )
            .build()
}
