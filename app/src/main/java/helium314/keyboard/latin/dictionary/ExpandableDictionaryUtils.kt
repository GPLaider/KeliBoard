// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.dictionary

import android.content.Context
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.personalization.UserHistoryDictionary
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.Log
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Tracks up-to-date status and monotonic invalidation generations across expandable dictionaries
 * (apps, contacts, personal) so updates made while a subtype is inactive still trigger a rebuild
 * on next open, while active instances reload immediately without losing concurrent edits (#427).
 */
object ExpandableDictionaryUtils {
    private val upToDateDicts: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val generations = ConcurrentHashMap<String, AtomicLong>()
    private val activeDicts: MutableSet<ExpandableBinaryDictionary> =
        Collections.newSetFromMap(WeakHashMap())

    private fun generationCounter(dictType: String): AtomicLong {
        val existing = generations[dictType]
        if (existing != null) return existing
        val created = AtomicLong(0L)
        return generations.putIfAbsent(dictType, created) ?: created
    }

    /** Populate with existing disk dicts on startup so cached dicts aren't needlessly recreated. */
    @JvmStatic
    fun initUpToDateDicts(context: Context) {
        val dirs = listOfNotNull(
            runCatching { DeviceProtectedUtils.getFilesDir(context) }.getOrNull(),
            runCatching { context.filesDir }.getOrNull()
        ).distinctBy { it.absolutePath }
        for (dir in dirs) {
            dir.listFiles { file ->
                file.isDirectory
                    && file.name.endsWith(".dict")
                    && !file.name.startsWith(UserHistoryDictionary::class.java.simpleName)
            }.orEmpty().forEach { upToDateDicts.add(it.nameWithoutExtension) }
        }
    }

    @JvmStatic
    fun register(dict: ExpandableBinaryDictionary) {
        if (dict.mDictType == Dictionary.TYPE_USER_HISTORY) return
        synchronized(activeDicts) {
            activeDicts.add(dict)
        }
        if (!upToDateDicts.contains(dict.dictName)) {
            dict.setNeedsToRecreate()
        }
    }

    @JvmStatic
    fun unregister(dict: ExpandableBinaryDictionary) {
        synchronized(activeDicts) {
            activeDicts.remove(dict)
        }
    }

    @JvmStatic
    fun currentGeneration(dict: ExpandableBinaryDictionary): Long =
        generationCounter(dict.mDictType).get()

    @JvmStatic
    fun setHasUpdated(dict: ExpandableBinaryDictionary, startedGeneration: Long) {
        if (dict.mDictType == Dictionary.TYPE_USER_HISTORY) return
        if (currentGeneration(dict) == startedGeneration) {
            upToDateDicts.add(dict.dictName)
        }
    }

    @JvmStatic
    fun needsUpdate(dict: ExpandableBinaryDictionary): Boolean =
        dict.mDictType != Dictionary.TYPE_USER_HISTORY && !upToDateDicts.contains(dict.dictName)

    @JvmStatic
    fun setNeedsUpdate(dictType: String, namePrefix: String) {
        if (DebugFlags.DEBUG_ENABLED)
            Log.d("ExpandableDictionaryUtils", "Dictionary \"$dictType\" ($namePrefix) needs update")
        generationCounter(dictType).incrementAndGet()
        upToDateDicts.removeAll { it.startsWith(namePrefix) || it.contains(namePrefix) }
        val targets = synchronized(activeDicts) {
            activeDicts.filter { it.mDictType == dictType }
        }
        targets.forEach { dict ->
            dict.setNeedsToRecreate()
            dict.reloadDictionaryIfRequired()
        }
    }
}
