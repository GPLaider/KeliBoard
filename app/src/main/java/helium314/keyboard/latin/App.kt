// SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
package helium314.keyboard.latin

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Process
import helium314.keyboard.compat.isUserLocked
import helium314.keyboard.keyboard.emoji.SupportedEmojis
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.dictionary.ExpandableDictionaryUtils
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.FoldableUtils
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.utils.LayoutUtilsCustom
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.upgradeToolbarPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        DebugFlags.init(this)
        runCatching { ExpandableDictionaryUtils.initUpToDateDicts(this) }
            .onFailure { Log.w("startup", "failed to init up-to-date dicts", it) }
        FoldableUtils.init(this)
        Settings.init(this)
        SubtypeSettings.init(this)

        val scope = CoroutineScope(Dispatchers.Default)
        scope.launch { // do some uncritical work in background for faster startup
            runCatching { SupportedEmojis.load(this@App) }
                .onFailure { Log.w("startup", "failed to load supported emojis", it) }
            runCatching { LayoutUtilsCustom.removeMissingLayouts(this@App) }
                .onFailure { Log.w("startup", "failed to prune missing layouts", it) }
            runCatching {
                val packageInfo = packageManager.getPackageInfo(packageName, 0)
                @Suppress("DEPRECATION")
                Log.i(
                    "startup", "Starting ${applicationInfo.processName} version ${packageInfo.versionName} (${
                        packageInfo.versionCode
                    }) on Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
                )
            }.onFailure { Log.w("startup", "failed to log startup info", it) }
        }

        RichInputMethodManager.init(this)
        checkVersionUpgrade(this)
        if (BuildConfig.DEBUG) // do this on every debug apk start because we may work on adding a new toolbar key
            upgradeToolbarPrefs(prefs())
        transferOldPinnedClips(this) // todo: remove in a few months, maybe end 2026
        app = this
        Defaults.initDynamicDefaults(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isUserLocked(this)) {
            // If the process starts during Direct Boot before LatinIME.onCreate() runs, ensure we
            // still restart on unlock so a user-supplied gesture library can be loaded (#2828).
            registerReceiver(object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (Intent.ACTION_USER_UNLOCKED == intent.action
                            && JniUtils.shouldRestartForUserGestureLib(context)) {
                        Process.killProcess(Process.myPid())
                    }
                }
            }, IntentFilter(Intent.ACTION_USER_UNLOCKED))
        }
    }

    companion object {
        // used so JniUtils can access application once
        private var app: App? = null
        fun getApp(): App? {
            val application = app
            app = null
            return application
        }
    }
}
