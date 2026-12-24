// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.latin

import android.app.AlertDialog
import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.InputType
import android.text.TextUtils
import android.util.Size
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import androidx.core.content.ContextCompat
import androidx.core.os.UserHandleCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.utils.getPlatformDialogThemeContext
import helium314.keyboard.keyboard.KeyboardTypeface
import helium314.keyboard.compat.ClipboardManagerCompat
import helium314.keyboard.event.Event
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.isValidNumber
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.databinding.ClipboardSuggestionBinding
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.InputTypeUtils
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.prefs
import java.security.MessageDigest
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class ClipboardHistoryManager(
        private val latinIME: LatinIME
) : ClipboardManager.OnPrimaryClipChangedListener {

    private lateinit var clipboardManager: ClipboardManager
    private var clipboardSuggestionView: View? = null
    private var clipboardDao: ClipboardDao? = null
    private var clearHistoryDialog: AlertDialog? = null
    private var tempPrimaryClip = false
    private var lastSyncedRawTimestamp = -1L
    private var suppressedClipText: String? = null
    private var suppressedSensitiveClipHash: String? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val refreshScreenshotSuggestion = Runnable {
        if (latinIME.isInputViewShown) latinIME.setNeutralSuggestionStrip()
    }
    private val screenshotObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            screenshotQueryValid = false
            mainHandler.removeCallbacks(refreshScreenshotSuggestion)
            mainHandler.postDelayed(refreshScreenshotSuggestion, SCREENSHOT_SETTLE_MILLIS)
        }
    }
    private var screenshotObserverRegistered = false
    private var screenshotQueryValid = false
    private var recentScreenshot: RecentScreenshot? = null
    private var dismissedScreenshotUri: Uri? = null

    fun onCreate() {
        clipboardManager = latinIME.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboardManager.addPrimaryClipChangedListener(this)
        clipboardDao = ClipboardDao.getInstance(latinIME)
        if (latinIME.mSettings.current.mClipboardHistoryEnabled)
            fetchPrimaryClip()
    }

    fun onDestroy() {
        clearHistoryDialog?.dismiss()
        clearHistoryDialog = null
        clipboardManager.removePrimaryClipChangedListener(this)
        if (screenshotObserverRegistered)
            latinIME.contentResolver.unregisterContentObserver(screenshotObserver)
        mainHandler.removeCallbacks(refreshScreenshotSuggestion)
    }

    private fun isCrossProfileClient(): Boolean {
        val clientUid = latinIME.currentInputBinding?.uid ?: return false
        return isCrossProfileClient(clientUid, Process.myUid())
    }

    private fun ensureClipboardDao(): ClipboardDao? =
        clipboardDao ?: ClipboardDao.getInstance(latinIME).also { clipboardDao = it }

    private fun getRawClipTimestamp(description: ClipDescription?): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && description != null) description.timestamp else 0L

    fun getPrimaryClipIfText(): String? {
        if (tempPrimaryClip || isCrossProfileClient()) return null
        val clipData = clipboardManager.primaryClip ?: return null
        if (clipData.itemCount == 0) return null
        val item = clipData.getItemAt(0) ?: return null
        // Some terminal-oriented clipboard providers expose text with a non-text MIME type.
        // Prefer that text over a KEYCODE_PASTE fallback, which those apps can render as ^ or ^M.
        val text = item.text ?: if (clipData.description?.hasMimeType("text/*") == true)
            item.coerceToText(latinIME) else null
        return text?.toString()?.takeIf { it.isNotEmpty() }
    }

    fun onInputViewHidden() {
        clearHistoryDialog?.dismiss()
        clearHistoryDialog = null
        clipboardSuggestionView = null
        setScreenshotObserverEnabled(false)
    }

    override fun onPrimaryClipChanged() {
        if (tempPrimaryClip || isCrossProfileClient()) return
        suppressedClipText = null
        suppressedSensitiveClipHash = null
        // Storing clipboard history and showing the current clipboard suggestion are separate settings.
        if (latinIME.mSettings.current.mClipboardHistoryEnabled)
            fetchPrimaryClip(skipOnActivePasswordField = true)
        dontShowCurrentSuggestion = false
        if (latinIME.isInputViewShown) {
            latinIME.setNeutralSuggestionStrip()
        } else {
            clipboardSuggestionView = null
        }
    }

    /**
     * Reconcile primary clip on IME foreground/clipboard open in case Android skipped
     * OnPrimaryClipChangedListener while the IME was unfocused (#2944), while avoiding
     * redundant Binder payload fetches when ClipDescription timestamp is unchanged (#2697).
     */
    fun syncPrimaryClipIfNeeded() {
        if (!::clipboardManager.isInitialized || tempPrimaryClip || isCrossProfileClient()) return
        val settings = latinIME.mSettings.current ?: return
        if (!settings.mClipboardHistoryEnabled || settings.mIsLocked) return
        val description = clipboardManager.primaryClipDescription ?: return
        val rawTimestamp = getRawClipTimestamp(description)
        if (isClipMarkedSensitive(description)) {
            if (rawTimestamp > 0L) lastSyncedRawTimestamp = rawTimestamp
            return
        }
        if (rawTimestamp > 0L) {
            if (rawTimestamp == lastSyncedRawTimestamp) return
            if (fetchPrimaryClip()) {
                dontShowCurrentSuggestion = false
            }
            return
        }
        // Fallback for clips without a platform timestamp (API < 26 or synthetic test clips).
        if (!description.hasMimeType("text/*")) return
        val clipData = clipboardManager.primaryClip ?: return
        if (isClipMarkedSensitive(clipData.description)) return
        if (clipData.itemCount == 0) return
        val clipItem = clipData.getItemAt(0) ?: return
        val content = (clipItem.text ?: clipItem.coerceToText(latinIME))?.toString()
        if (content.isNullOrEmpty() || content == suppressedClipText) return
        if (suppressedSensitiveClipHash != null && hashClipText(content) == suppressedSensitiveClipHash) return
        val dao = ensureClipboardDao() ?: return
        val latest = dao.getAll().firstOrNull { !it.isPinned }
        if (latest?.text == content && latest.filename == null) return
        dao.addClip(ClipboardManagerCompat.getClipTimestamp(clipData), false, content)
        dontShowCurrentSuggestion = false
    }

    // Sensitive clips (EXTRA_IS_SENSITIVE) and clips copied while a password field is active
    // are excluded from clipboard history persistence by default.
    private fun fetchPrimaryClip(skipOnActivePasswordField: Boolean = false): Boolean {
        if (tempPrimaryClip || isCrossProfileClient()) return false // avoid updating history
        val metadata = clipboardManager.primaryClipDescription
        if (isClipMarkedSensitive(metadata)) {
            val rawTs = getRawClipTimestamp(metadata)
            if (rawTs > 0L) lastSyncedRawTimestamp = rawTs
            return false
        }
        val clipData = clipboardManager.primaryClip ?: return false
        if (clipData.itemCount == 0) return false
        val clipItem = clipData.getItemAt(0) ?: return false
        val description = clipData.description ?: return false
        val rawTimestamp = getRawClipTimestamp(description)
        if (rawTimestamp > 0L) lastSyncedRawTimestamp = rawTimestamp
        if (isClipMarkedSensitive(description)) return false
        val textContent = clipItem.text ?: if (description.hasMimeType("text/*"))
            clipItem.coerceToText(latinIME) else null
        if (skipOnActivePasswordField && isActivePasswordField()) {
            if (rawTimestamp == 0L && !TextUtils.isEmpty(textContent)) {
                suppressedSensitiveClipHash = hashClipText(textContent.toString())
            }
            return false
        }
        val timeStamp = ClipboardManagerCompat.getClipTimestamp(clipData)
        val dao = ensureClipboardDao()

        if (!TextUtils.isEmpty(textContent)) {
            val text = textContent.toString()
            if (text == suppressedClipText && rawTimestamp == 0L) return false
            suppressedClipText = null
            suppressedSensitiveClipHash = null
            dao?.addClip(timeStamp, false, text)
            return true
        } else if (maySaveFromUri(clipItem.uri, latinIME)) {
            suppressedClipText = null
            suppressedSensitiveClipHash = null
            dao?.addClipUri(timeStamp, false, clipItem.uri, description, latinIME)
            return true
        }
        return false
    }

    // fallback method because in some apps there is no supported mime type and commitContend does nothing,
    // but KeyEvent.KEYCODE_PASTE for pasting from primary clip works fine
    // (actually we do change the primary clip, but (try to) revert immediately)
    fun pasteWithoutChangingClips(content: InputContentInfoCompat) {
        Log.d(TAG, "trying fallback pasting with system clipboard")
        val primaryClip = clipboardManager.primaryClip
        val tempClip = ClipData(content.description, ClipData.Item(content.contentUri))
        tempPrimaryClip = true
        clipboardManager.setPrimaryClip(tempClip)
        latinIME.onEvent(Event.createSoftwareKeypressEvent(KeyCode.CLIPBOARD_PASTE, 0,
            Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false))
        tempPrimaryClip = false
        if (primaryClip == null)
            return
        // we need to wait a little before switching back to the original primary clip
        // a. it can happen that we switch back before the pasting has started, in that case we only past the primary clip
        // b. if we switch while the clip is pasted, it might crash the app (tested with joplin and logseq)
        // todo: replacing the current primary clip is far from ideal, try finding a different way
        GlobalScope.launch {
            delay(500)
            try {
                clipboardManager.setPrimaryClip(primaryClip)
            } catch (e: Exception) {
                Log.i(TAG, "could not go back to old primary clip", e)
                // happens wen the clip was a file
                // try to find it in out clipboard entries
                val clip = clipboardDao?.getAll()?.firstOrNull { it.timeStamp == ClipboardManagerCompat.getClipTimestamp(primaryClip) }
                if (clip?.filename != null)
                    clipboardManager.setPrimaryClip(ClipData(
                        ClipDescription(clip.text, clip.mimeTypes?.toTypedArray()),
                        ClipData.Item(clip.getContentUri(latinIME))
                    ))
                else if (clip != null)
                    clipboardManager.setPrimaryClip(ClipData(
                        ClipDescription("", arrayOf("text/*")),
                        ClipData.Item(clip.text)
                    ))
            }
        }
    }

    fun toggleClipPinned(id: Long): Boolean? = clipboardDao?.togglePinned(id)

    fun requestClearHistory() {
        if (clearHistoryDialog?.isShowing == true) return
        val token = KeyboardSwitcher.getInstance().mainKeyboardView?.windowToken ?: return
        clearHistoryDialog = createClipboardClearDialog(latinIME, token) { clearHistory() }.also {
            it.setOnDismissListener { clearHistoryDialog = null }
            it.show()
        }
    }

    fun clearHistory() {
        val rawTs = if (::clipboardManager.isInitialized) getRawClipTimestamp(clipboardManager.primaryClipDescription) else 0L
        if (rawTs > 0L) lastSyncedRawTimestamp = rawTs
        suppressedClipText = null
        suppressedSensitiveClipHash = null
        ensureClipboardDao()?.clearNonPinned()
        ClipboardManagerCompat.clearPrimaryClip(clipboardManager)
        removeClipboardSuggestion()
    }

    fun canRemove(index: Int) = ensureClipboardDao()?.isPinned(index) == false

    fun canRemoveById(id: Long) = ensureClipboardDao()?.isPinnedById(id) == false

    fun removeEntry(index: Int) {
        if (canRemove(index)) {
            val entry = ensureClipboardDao()?.getAt(index)
            rememberDeletedPrimaryClip(entry)
            ensureClipboardDao()?.deleteClipAt(index)
        }
    }

    fun removeEntryById(id: Long): Boolean {
        val entry = ensureClipboardDao()?.get(id)
        val removed = ensureClipboardDao()?.deleteClipById(id) == true
        if (removed) rememberDeletedPrimaryClip(entry)
        return removed
    }

    private fun rememberDeletedPrimaryClip(entry: ClipboardHistoryEntry?) {
        if (entry == null) return
        if (entry.text != null) suppressedClipText = entry.text
        if (::clipboardManager.isInitialized) {
            val rawTs = getRawClipTimestamp(clipboardManager.primaryClipDescription)
            if (rawTs > 0L && rawTs == entry.timeStamp) {
                lastSyncedRawTimestamp = rawTs
            }
        }
    }

    fun sortHistoryEntries() {
        ensureClipboardDao()?.sort()
    }

    // We do not want to update history while user is visualizing it, so we check retention only
    // when history is about to be shown
    fun prepareClipboardHistory() {
        syncPrimaryClipIfNeeded()
        ensureClipboardDao()?.clearOldClips(true)
    }

    fun getHistorySize(): Int = if (isCrossProfileClient()) 0 else ensureClipboardDao()?.count() ?: 0

    fun getHistoryEntry(position: Int): ClipboardHistoryEntry? =
        if (isCrossProfileClient()) null else ensureClipboardDao()?.getAt(position)

    fun getAllHistoryEntries(): List<ClipboardHistoryEntry> =
        if (isCrossProfileClient()) emptyList() else ensureClipboardDao()?.getAll()?.toList().orEmpty()

    fun getHistoryEntryContent(id: Long): ClipboardHistoryEntry? =
        if (isCrossProfileClient()) null else ensureClipboardDao()?.get(id)

    fun setHistoryChangeListener(listener: ClipboardDao.Listener?) {
        ensureClipboardDao()?.listener = listener
    }

    private fun isClipMarkedSensitive(description: ClipDescription?): Boolean =
        ClipboardManagerCompat.getClipSensitivity(description) == true

    private fun isActivePasswordField(): Boolean {
        if (!latinIME.isInputViewShown) return false
        val inputType = latinIME.currentInputEditorInfo?.inputType ?: InputType.TYPE_NULL
        return InputTypeUtils.isAnyPasswordInputType(inputType)
    }

    private fun hashClipText(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun isClipSensitive(description: ClipDescription?, inputType: Int): Boolean =
        isClipMarkedSensitive(description) || InputTypeUtils.isAnyPasswordInputType(inputType)

    fun getClipboardSuggestionView(editorInfo: EditorInfo?, parent: ViewGroup?): View? {
        // maybe no need to create a new view
        // but a cache has to consider a few possible changes, so better don't implement without need
        clipboardSuggestionView = null

        val inputType = editorInfo?.inputType ?: InputType.TYPE_NULL
        val now = System.currentTimeMillis()
        val recentClipboard = getRecentClipboardSuggestion(now)
        val screenshotsEnabled = latinIME.prefs().getBoolean(
            Settings.PREF_SUGGEST_RECENT_SCREENSHOTS, Defaults.PREF_SUGGEST_RECENT_SCREENSHOTS
        ) && parent != null && canSuggestRecentScreenshot(latinIME.mSettings.current.mIsLocked, inputType)
        val screenshotObserverEnabled = setScreenshotObserverEnabled(screenshotsEnabled)
        if (parent == null) return null
        val screenshot = if (screenshotObserverEnabled && recentClipboard == null)
            getRecentScreenshot(now)
        else null
        val clipData = recentClipboard?.clipData ?: screenshot?.let {
            ClipData(ClipDescription(it.name, arrayOf(it.mimeType)), ClipData.Item(it.uri))
        } ?: return null
        val clipItem = clipData.getItemAt(0) ?: return null
        val hasText = clipData.description?.hasMimeType("text/*") == true
        val hasImage = clipData.description?.hasMimeType("image/*") == true && clipItem.uri != null
        if (!hasText && !hasImage) return null
        val content = if (hasText) recentClipboard?.text ?: clipItem.coerceToText(latinIME) else null
        val contentSensitive = hasText && content != null && isContentSensitive(content)

        // create the view
        val binding = ClipboardSuggestionBinding.inflate(LayoutInflater.from(latinIME), parent, false)
        val textView = binding.clipboardSuggestionText
        val clipIcon = KeyboardIconsSet.instance.getIconDrawable(ToolbarKey.PASTE.name.lowercase())
        clipIcon?.setBounds(0, 0, textView.lineHeight, textView.lineHeight) // scale the icon to the text
        textView.setCompoundDrawablesRelative(clipIcon, null, null, null)
        if (hasText) {
            if (TextUtils.isEmpty(content)) return null
            if (InputTypeUtils.isNumberInputType(inputType) && !content!!.isValidNumber()) return null
            KeyboardTypeface.applyToTextView(textView)
            val isSensitive = isClipSensitive(clipData.description, inputType) || contentSensitive
            textView.text = (if (isSensitive) "*".repeat(content!!.length.coerceAtMost(200)) else content!!)
                .take(200) // truncate displayed text for performance reasons
        }
        val onClickListener = View.OnClickListener {
            dontShowCurrentSuggestion = true
            if (hasText) latinIME.onTextInput(content!!.toString())
            else if (screenshot != null) latinIME.mKeyboardActionListener.onContent(
                InputContentInfoCompat(screenshot.uri, clipData.description, null)
            ) else latinIME.onEvent(Event.createSoftwareKeypressEvent(KeyCode.CLIPBOARD_PASTE, 0,
                    Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false))
            if (screenshot != null) dismissedScreenshotUri = screenshot.uri
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, it, HapticEvent.KEY_PRESS)
            binding.root.isGone = true
        }
        textView.setOnClickListener(onClickListener)

        if (hasImage) {
            if (InputTypeUtils.isNumberInputType(inputType)) return null
            val imageView = binding.clipboardSuggestionImage
            imageView.isVisible = true
            try {
                if (screenshot != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    try {
                        imageView.setImageBitmap(latinIME.contentResolver.loadThumbnail(clipItem.uri, Size(256, 256), null))
                    } catch (_: Exception) {
                        imageView.setImageURI(clipItem.uri)
                    }
                } else imageView.setImageURI(clipItem.uri)
                imageView.contentDescription = clipData.description?.label
            } catch (e: Exception) {
                Log.w(TAG, "error setting clipboard image", e) // happens with SecurityException: Permission Denial
                if (screenshot == null) return null
                imageView.setImageResource(R.drawable.ic_dictionary)
            }
            imageView.setOnClickListener(onClickListener)
        }

        val colors = latinIME.mSettings.current.mColors
        val pinButton = binding.clipboardSuggestionPin
        val pinnableEntry = if (
            latinIME.mSettings.current.mClipboardHistoryEnabled
            && screenshot == null
            && !isClipSensitive(clipData.description, inputType)
            && !contentSensitive
            && !InputTypeUtils.isAnyPasswordInputType(inputType)
        ) {
            if (hasText) clipboardDao?.findByText(content!!.toString())
            else clipboardDao?.findByTimestamp(ClipboardManagerCompat.getClipTimestamp(clipData))
        } else null
        if (pinnableEntry != null) {
            pinButton.isVisible = true
            KeyboardIconsSet.instance.getNewDrawable(ToolbarKey.PIN_CLIPBOARD.name, latinIME)?.let {
                pinButton.setImageDrawable(it)
            }
            fun updatePinButton(isPinned: Boolean) {
                pinButton.isSelected = isPinned
                pinButton.contentDescription = latinIME.getString(
                    if (isPinned) R.string.clipboard_unpin_item else R.string.clipboard_pin_item
                )
                pinButton.clearColorFilter()
                colors.setColor(pinButton, if (isPinned) ColorType.CLIPBOARD_PIN else ColorType.REMOVE_SUGGESTION_ICON)
            }
            updatePinButton(pinnableEntry.isPinned)
            pinButton.setOnClickListener {
                val pinned = toggleClipPinned(pinnableEntry.id) ?: return@setOnClickListener
                updatePinButton(pinned)
                AudioAndHapticFeedbackManager.getInstance()
                    .performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, it, HapticEvent.KEY_PRESS)
            }
        } else {
            pinButton.isGone = true
        }

        val closeButton = binding.clipboardSuggestionClose
        closeButton.setImageDrawable(KeyboardIconsSet.instance.getIconDrawable(ToolbarKey.CLOSE_HISTORY.name.lowercase()))
        closeButton.setOnClickListener {
            if (screenshot != null) dismissedScreenshotUri = screenshot.uri
            else dontShowCurrentSuggestion = true
            removeSuggestionView()
        }

        textView.setTextColor(colors.get(ColorType.KEY_TEXT))
        clipIcon?.let { colors.setColor(it, ColorType.CLIPBOARD_SUGGESTION_ICON) }
        colors.setColor(closeButton, ColorType.REMOVE_SUGGESTION_ICON)
        colors.setBackground(binding.root, ColorType.CLIPBOARD_SUGGESTION_BACKGROUND)

        clipboardSuggestionView = binding.root
        return clipboardSuggestionView
    }

    private fun removeClipboardSuggestion() {
        dontShowCurrentSuggestion = true
        removeSuggestionView()
    }

    private fun removeSuggestionView() {
        val csv = clipboardSuggestionView ?: return
        if (csv.parent != null && !csv.isGone) {
            // clipboard view is shown ->
            latinIME.setNeutralSuggestionStrip()
            latinIME.mHandler.postResumeSuggestions(false)
        }
        csv.isGone = true
    }

    private data class RecentClipboard(val clipData: ClipData, val text: CharSequence?)

    private fun getRecentClipboardSuggestion(now: Long): RecentClipboard? {
        if (!latinIME.mSettings.current.mSuggestClipboardContent || dontShowCurrentSuggestion || isCrossProfileClient()) return null
        // Check metadata first so expired/unsupported large clips never transfer payloads over Binder IPC (#2697).
        val description = clipboardManager.primaryClipDescription ?: return null
        val hasText = description.hasMimeType("text/*")
        val hasImage = description.hasMimeType("image/*")
        if (!hasText && !hasImage) return null
        if (now - ClipboardManagerCompat.getClipTimestamp(description) > RECENT_TIME_MILLIS) return null
        val clipData = clipboardManager.primaryClip ?: return null
        if (clipData.itemCount == 0) return null
        val item = clipData.getItemAt(0) ?: return null
        val text = if (hasText) item.coerceToText(latinIME) else null
        if (hasText && TextUtils.isEmpty(text)) return null
        if (hasImage && !hasText && item.uri == null) return null
        return RecentClipboard(clipData, text)
    }

    private fun setScreenshotObserverEnabled(enabled: Boolean): Boolean {
        val shouldEnable = enabled && hasFullImageAccess(latinIME)
        if (shouldEnable == screenshotObserverRegistered) return shouldEnable
        if (shouldEnable) {
            latinIME.contentResolver.registerContentObserver(imageCollectionUri(), true, screenshotObserver)
            screenshotQueryValid = false
        } else {
            latinIME.contentResolver.unregisterContentObserver(screenshotObserver)
            recentScreenshot = null
            dismissedScreenshotUri = null
            screenshotQueryValid = false
        }
        screenshotObserverRegistered = shouldEnable
        return shouldEnable
    }

    private fun getRecentScreenshot(now: Long): RecentScreenshot? {
        if (!screenshotQueryValid) {
            recentScreenshot = queryRecentScreenshot(now)
            screenshotQueryValid = true
        }
        return recentScreenshot?.takeIf {
            now - it.timestamp <= RECENT_TIME_MILLIS && it.uri != dismissedScreenshotUri
        }
    }

    private fun queryRecentScreenshot(now: Long): RecentScreenshot? {
        val columns = mutableListOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            columns += MediaStore.Images.Media.RELATIVE_PATH
        try {
            latinIME.contentResolver.query(
                imageCollectionUri(),
                columns.toTypedArray(),
                "${MediaStore.Images.Media.DATE_ADDED} >= ?",
                arrayOf(((now - RECENT_TIME_MILLIS) / 1000).toString()),
                "${MediaStore.Images.Media.DATE_ADDED} DESC",
            )?.use { cursor ->
                val id = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val name = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val mime = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
                val added = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val taken = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
                val bucket = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                val path = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                    cursor.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH)
                else -1
                while (cursor.moveToNext()) {
                    val displayName = cursor.getString(name)
                    if (!isScreenshot(displayName, if (path >= 0) cursor.getString(path) else null, cursor.getString(bucket)))
                        continue
                    val uri = ContentUris.withAppendedId(imageCollectionUri(), cursor.getLong(id))
                    val timestamp = maxOf(cursor.getLong(added) * 1000, cursor.getLong(taken))
                    return RecentScreenshot(uri, timestamp, displayName ?: "Screenshot", cursor.getString(mime) ?: "image/*")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "could not query recent screenshots", e)
        }
        return null
    }

    private fun imageCollectionUri(): Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    else MediaStore.Images.Media.EXTERNAL_CONTENT_URI

    private data class RecentScreenshot(
        val uri: Uri,
        val timestamp: Long,
        val name: String,
        val mimeType: String,
    )

    companion object {
        private val TAG = "ClipboardHistoryManager"

        // avoid showing the current suggestion because it has been dismissed or pasted
        private var dontShowCurrentSuggestion: Boolean = false

        const val RECENT_TIME_MILLIS = 3 * 60 * 1000L // 3 minutes (for clipboard suggestions)
        private const val SCREENSHOT_SETTLE_MILLIS = 500L

        fun imageReadPermissions(): Array<String> = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

        fun hasFullImageAccess(context: Context): Boolean {
            val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                Manifest.permission.READ_MEDIA_IMAGES
            else Manifest.permission.READ_EXTERNAL_STORAGE
            return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        }

        internal fun canSuggestRecentScreenshot(deviceLocked: Boolean, inputType: Int): Boolean =
            !deviceLocked && !InputTypeUtils.isAnyPasswordInputType(inputType) && !InputTypeUtils.isNumberInputType(inputType)

        @JvmStatic
        fun isCrossProfileClient(clientUid: Int, imeUid: Int): Boolean =
            UserHandleCompat.getUserHandleForUid(clientUid) != UserHandleCompat.getUserHandleForUid(imeUid)

        internal fun isScreenshot(displayName: String?, relativePath: String?, bucketName: String?): Boolean =
            sequenceOf(displayName, relativePath, bucketName).filterNotNull().any {
                val normalized = it.lowercase().replace(" ", "").replace("_", "").replace("-", "")
                "screenshot" in normalized || "screencapture" in normalized || "스크린샷" in it
            }

        private val OTP_REGEX = Regex("^\\s*\\d{4,8}\\s*$")
        private val JWT_REGEX = Regex("\\beyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\b")
        private val HEX_SECRET_REGEX = Regex("\\b[a-fA-F0-9]{32,}\\b")
        private val PEM_PRIVATE_KEY_REGEX = Regex("-----BEGIN [A-Z ]*PRIVATE KEY-----")
        private val SSH_KEY_REGEX = Regex("\\bssh-(?:rsa|ed25519)\\b")
        private val SECRET_KEYWORD_REGEX = Regex("(?i)\\b(?:password|passwd|secret|api[_-]?key|access[_-]?token|bearer|private[_-]?key)\\b")
        private val WHITESPACE_REGEX = Regex("\\s+")

        internal fun isContentSensitive(content: CharSequence): Boolean {
            if (content.isEmpty() || content.length > 5000) return false
            val text = content.toString()
            if (OTP_REGEX.matches(text)) return true
            if (isCreditCardNumber(text)) return true
            if (JWT_REGEX.containsMatchIn(text)) return true
            if (HEX_SECRET_REGEX.containsMatchIn(text)) return true
            if (PEM_PRIVATE_KEY_REGEX.containsMatchIn(text) || SSH_KEY_REGEX.containsMatchIn(text)) return true
            if (isSeedPhrase(text)) return true
            return SECRET_KEYWORD_REGEX.containsMatchIn(text)
        }

        private fun isCreditCardNumber(text: String): Boolean {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return false
            val digits = StringBuilder()
            for (c in trimmed) {
                when {
                    c in '0'..'9' -> digits.append(c)
                    c == ' ' || c == '-' || c == '\t' -> {}
                    else -> return false
                }
            }
            if (digits.length !in 13..19) return false
            var sum = 0
            var alternate = false
            for (i in digits.length - 1 downTo 0) {
                var n = digits[i] - '0'
                if (alternate) {
                    n *= 2
                    if (n > 9) n -= 9
                }
                sum += n
                alternate = !alternate
            }
            return sum % 10 == 0
        }

        private fun isSeedPhrase(text: String): Boolean {
            val words = text.trim().split(WHITESPACE_REGEX)
            if (words.size !in SEED_PHRASE_WORD_COUNTS) return false
            return words.all { word ->
                word.length in 3..8 && word.all { it in 'a'..'z' }
            }
        }

        private val SEED_PHRASE_WORD_COUNTS = setOf(12, 15, 18, 21, 24)

        private fun maySaveFromUri(uri: Uri?, context: Context): Boolean {
            val maxSize = context.prefs().getInt(Settings.PREF_CLIPBOARD_FILES_SIZE_LIMIT, Defaults.PREF_CLIPBOARD_FILES_SIZE_LIMIT)
            val saveUriData = context.prefs().getBoolean(Settings.PREF_CLIPBOARD_USE_FILES, Defaults.PREF_CLIPBOARD_USE_FILES)
            if (uri == null || !saveUriData) return false
            try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null).use {
                    if (it?.moveToFirst() != true) return false
                    val size = it.getLong(0)
                    return size <= maxSize * 1000000 // maxSize is megabytes
                }
            } catch (e: Exception) {
                Log.w(TAG, "error checking clip size", e) // happens with SecurityException: Permission Denial
                return false
            }
        }
    }
}

/** Attached to the IME window, so no overlay permission or activity launch is needed. */
internal fun createClipboardClearDialog(context: Context, token: android.os.IBinder?, onConfirmed: () -> Unit): AlertDialog {
    val dialog = AlertDialog.Builder(getPlatformDialogThemeContext(context))
        .setTitle(R.string.clear_clipboard)
        .setMessage(R.string.clear_clipboard_confirmation)
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(android.R.string.ok) { _, _ -> onConfirmed() }
        .create()
    dialog.window?.apply {
        attributes = attributes.apply {
            this.token = token
            type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG
        }
        addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
    }
    return dialog
}
