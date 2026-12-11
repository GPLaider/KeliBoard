// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.dictionary

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.net.Uri
import android.provider.ContactsContract
import android.provider.UserDictionary.Words
import helium314.keyboard.compat.isUserLocked
import helium314.keyboard.latin.permissions.PermissionsUtil
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.AppsUtils
import helium314.keyboard.latin.utils.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Registers dictionary change observers/receivers based on current settings instead of per
 * dictionary instance, avoiding duplicate observers across multilingual locales and ensuring
 * updates are noticed even when a subtype's dictionary is currently closed.
 */
class DictionaryObserverManager {
    private var appsReceiver: BroadcastReceiver? = null
    private var personalDictObserver: ContentObserver? = null
    private var contactsObserver: ContentObserver? = null

    fun updateObservers(context: Context) {
        val sv = Settings.getValues()
        if (sv.mUseAppsDictionary) registerAppsReceiver(context)
        else unregisterAppsReceiver(context)

        // Personal dictionary (TYPE_USER) is always active when unlocked regardless of mUsePersonalizedDicts.
        if (!isUserLocked(context)) registerPersonalDictObserver(context)
        else unregisterPersonalDictObserver(context)

        if (sv.mUseContactsDictionary && !isUserLocked(context)) registerContactsObserver(context)
        else unregisterContactsObserver(context)
    }

    fun unregister(context: Context) {
        unregisterAppsReceiver(context)
        unregisterPersonalDictObserver(context)
        unregisterContactsObserver(context)
    }

    private fun registerAppsReceiver(context: Context) {
        if (appsReceiver != null) return
        val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme(SCHEME_PACKAGE)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                scope.launch { AppsUtils.onAppsChanged(ctx.packageManager) }
            }
        }
        runCatching {
            context.registerReceiver(receiver, filter)
            appsReceiver = receiver
        }.onFailure { Log.w(TAG, "Could not register apps receiver", it) }
    }

    private fun unregisterAppsReceiver(context: Context) {
        val receiver = appsReceiver ?: return
        appsReceiver = null
        runCatching { context.unregisterReceiver(receiver) }
    }

    private fun registerPersonalDictObserver(context: Context) {
        if (personalDictObserver != null) return
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                ExpandableDictionaryUtils.setNeedsUpdate(Dictionary.TYPE_USER, UserBinaryDictionary.NAME)
            }
        }
        runCatching {
            context.contentResolver.registerContentObserver(Words.CONTENT_URI, true, observer)
            personalDictObserver = observer
        }.onFailure { Log.w(TAG, "Could not register personal dictionary observer", it) }
    }

    private fun unregisterPersonalDictObserver(context: Context) {
        val observer = personalDictObserver ?: return
        personalDictObserver = null
        runCatching { context.contentResolver.unregisterContentObserver(observer) }
    }

    private fun registerContactsObserver(context: Context) {
        if (contactsObserver != null || !PermissionsUtil.checkAllPermissionsGranted(context, Manifest.permission.READ_CONTACTS))
            return
        val appContext = context.applicationContext ?: context
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                scope.launch {
                    if (PermissionsUtil.checkAllPermissionsGranted(appContext, Manifest.permission.READ_CONTACTS))
                        ContactsUtils.onContactsChanged(appContext)
                    else
                        unregisterContactsObserver(context)
                }
            }
        }
        runCatching {
            context.contentResolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, observer)
            contactsObserver = observer
        }.onFailure { Log.w(TAG, "Could not register contacts observer", it) }
    }

    private fun unregisterContactsObserver(context: Context) {
        val observer = contactsObserver ?: return
        contactsObserver = null
        runCatching { context.contentResolver.unregisterContentObserver(observer) }
    }

    companion object {
        private val TAG = DictionaryObserverManager::class.java.simpleName
        private const val SCHEME_PACKAGE = "package"
        private val scope = CoroutineScope(Dispatchers.IO)
    }
}
