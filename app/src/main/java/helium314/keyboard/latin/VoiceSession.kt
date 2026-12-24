// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.Manifest
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.common.Constants
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.View
import helium314.keyboard.compat.isDeviceLocked
import android.widget.*
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.*

internal enum class VoiceMode(val title: Int, val detail: Int) {
    LOCAL(R.string.voice_local, R.string.voice_local_detail),
    SYSTEM(R.string.voice_system, R.string.voice_system_detail),
    EXTERNAL(R.string.voice_external, R.string.voice_external_detail);

    companion object {
        const val KEY = "voice_input_mode"
        // Never infer consent from an installed IME, an app upgrade or toolbar visibility.
        fun read(prefs: SharedPreferences) = entries.find { it.name == prefs.getString(KEY, null) }
    }
}

class VoiceSession(private val ime: LatinIME) {
    private var panel: VoicePanel? = null
    private var discard: (() -> Unit)? = null
    private var system: SpeechRecognizer? = null
    private var job: Job? = null
    private var generation = 0
    @Volatile private var finishing = false
    @Volatile private var activeEngine: SpeechEngine? = null

    fun cancel() {
        generation++
        activeEngine?.abort()
        activeEngine = null
        job?.cancel()
        job = null
        system?.destroy()
        system = null
        discard?.invoke()
        discard = null
        panel?.let { (it.parent as? FrameLayout)?.removeView(it) }
        panel = null
    }

    private fun stop() {
        if (finishing) return
        finishing = true
        panel?.busy(true)
        try {
            system?.stopListening()
        } catch (_: RuntimeException) {
            cancel()
            Toast.makeText(ime, R.string.voice_failed, Toast.LENGTH_LONG).show()
        }
    }

    fun toggle(anchor: View?, imm: RichInputMethodManager) {
        if (panel != null) return cancel()
        if (isDeviceLocked(ime)) return
        if (Build.VERSION.SDK_INT >= 24 &&
            ime.getSystemService(android.os.UserManager::class.java)?.isUserUnlocked != true) return
        val mode = VoiceMode.read(ime.prefs())
        if (mode == null) return ime.launchSettings(true)
        if (mode == VoiceMode.EXTERNAL) {
            if (imm.isShortcutImeReady) imm.switchToShortcutIme(ime)
            else {
                Toast.makeText(ime, R.string.voice_unavailable, Toast.LENGTH_LONG).show()
                ime.launchSettings(true)
            }
            return
        }
        if (!available(ime, mode) || !permitted(ime) || (mode == VoiceMode.LOCAL && !VoiceModels.ready(ime)))
            return ime.launchSettings(true)
        if (anchor == null || !anchor.isAttachedToWindow) return
        val id = ++generation
        val connection = ime.currentInputConnection ?: return
        finishing = false
        val root = anchor as? FrameLayout ?: return
        val frame = root.findViewById<View>(R.id.main_keyboard_frame) ?: return
        if (frame.height <= 0) return
        val local = mode == VoiceMode.LOCAL
        val models = if (local) VoiceModels.allInstalled(ime) else emptyList()
        val selected = if (local) VoiceModels.current(ime) else null
        val view = VoicePanel(anchor.context, models, selected, { pack ->
            ime.prefs().edit().putString(VoiceModels.KEY, pack.id).apply()
        }, {
            if (id == generation && ime.currentInputConnection === connection)
                begin(id, mode, imm, connection)
            else cancel()
        }, ::stop, ::cancel, {
            cancel()
            ime.launchSettings(true)
        }, {
            if (id == generation && connection === ime.currentInputConnection)
                ime.onCodeInput(KeyCode.DELETE, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        })
        // Edge-to-edge IME windows extend beneath the system navigation buttons.
        if (Build.VERSION.SDK_INT >= 35) {
            val bars = ViewCompat.getRootWindowInsets(root)?.getInsets(
                WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.captionBar())
            if (bars != null) view.setPadding(bars.left, 0, bars.right, bars.bottom)
        }
        panel = view
        root.addView(view, FrameLayout.LayoutParams(frame.width, frame.height, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
    }

    private fun begin(id: Int, mode: VoiceMode, imm: RichInputMethodManager,
                      connection: android.view.inputmethod.InputConnection) {
        val view = panel ?: return
        if (!permitted(ime) || isDeviceLocked(ime) || !ime.isInputViewShown ||
            !InputAttributes(ime.currentInputEditorInfo, ime.isFullscreenMode, ime.packageName).mShouldShowVoiceInputKey)
            return cancel()
        view.busy(false)
        val rich = ime.mInputLogic.mConnection
        val live = false
        var pending = ""
        fun preview(text: String) {
            if (id != generation || connection !== ime.currentInputConnection || isDeviceLocked(ime)) return
            view.partial(text)
            if (!live || text == pending) return
            if (pending.isEmpty()) rich.finishComposingText()
            if (rich.setComposingText(text, 1, true)) {
                pending = text
                discard = {
                    if (connection === ime.currentInputConnection) rich.commitText("", 1)
                }
            }
        }
        fun complete(text: String?) {
            if (id != generation) return
            val active = connection === ime.currentInputConnection && ime.isInputViewShown && !isDeviceLocked(ime)
            val result = text?.trim().orEmpty()
            if (active && result.isNotEmpty() && pending.isNotEmpty()) {
                discard = null
                rich.commitText(result, 1)
            }
            cancel()
            if (!active) return
            if (result.isEmpty()) Toast.makeText(ime, R.string.voice_failed, Toast.LENGTH_LONG).show()
            else if (pending.isEmpty()) ime.onTextInput(result)
        }
        try {
            val scope = CoroutineScope(Dispatchers.Main.immediate)
            if (mode == VoiceMode.LOCAL) {
                job = scope.launch {
                    try {
                        val result = withContext(Dispatchers.IO) {
                            VoiceModels.listen(
                                ime,
                                imm.currentSubtypeLocale.toLanguageTag(),
                                { finishing },
                                onEngineReady = { activeEngine = it },
                                level = { value ->
                                    view.post { if (generation == id) view.level(value) }
                                }
                            ) { partial ->
                                withContext(Dispatchers.Main) {
                                    when {
                                        partial == null -> view.busy(true)
                                        partial.isEmpty() -> view.listening()
                                        else -> preview(partial.trim())
                                    }
                                }
                            }
                        }
                        complete(result)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        complete(null)
                    } catch (_: OutOfMemoryError) {
                        complete(null)
                    } catch (_: LinkageError) {
                        complete(null)
                    }
                }
            } else if (Build.VERSION.SDK_INT >= 31) {
                val engine = SpeechRecognizer.createOnDeviceSpeechRecognizer(ime)
                system = engine
                engine.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) { if (generation == id) view.listening() }
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) { view.level(rmsdB / 10f) }
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() { if (generation == id) { finishing = true; view.busy(true) } }
                    override fun onError(error: Int) = complete(null)
                    override fun onResults(results: Bundle?) =
                        complete(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())
                    override fun onPartialResults(partialResults: Bundle?) {
                        partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()?.let { preview(it) }
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
                engine.startListening(request(imm.currentSubtypeLocale.toLanguageTag()))
                job = scope.launch {
                    delay(60_000)
                    complete(null)
                }
            }
        } catch (_: RuntimeException) {
            complete(null)
        }
    }

    companion object {
        internal fun available(ctx: Context, mode: VoiceMode) = when (mode) {
            VoiceMode.LOCAL -> true
            VoiceMode.SYSTEM -> systemAvailable(ctx)
            VoiceMode.EXTERNAL -> true
        }
        fun permitted(ctx: Context) = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        fun systemAvailable(ctx: Context) = Build.VERSION.SDK_INT >= 31 &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)
        fun request(tag: String) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechTag(tag))
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
    }
}

// The on-device service matches regional packs literally, without a language-only fallback.
internal fun speechTag(raw: String): String {
    val locale = java.util.Locale.forLanguageTag(raw.replace('_', '-'))
    if (locale.language == "ko" && locale.country.isEmpty()) return "ko-KR"
    if (locale.country.isEmpty() && locale.script.isEmpty()) {
        val system = java.util.Locale.getDefault()
        if (system.language == locale.language && system.country.isNotEmpty()) return system.toLanguageTag()
    }
    return locale.toLanguageTag()
}
