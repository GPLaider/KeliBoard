// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.Manifest
import android.os.Build
import android.speech.SpeechRecognizer
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.ModelDownloadListener
import androidx.annotation.RequiresApi
import helium314.keyboard.latin.speechTag
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import helium314.keyboard.latin.R
import helium314.keyboard.latin.VoiceModels
import helium314.keyboard.latin.VoicePack
import helium314.keyboard.latin.packs
import androidx.compose.runtime.saveable.rememberSaveable
import java.util.Locale
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.VoiceMode
import helium314.keyboard.latin.VoiceSession
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.filePicker
import helium314.keyboard.settings.dictionaryPickerIntent
import kotlinx.coroutines.launch

@Composable
fun VoiceScreen(back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = context.prefs()
    var mode by remember { mutableStateOf(VoiceMode.read(prefs)) }
    var active by remember { mutableStateOf(VoiceModels.current(context)?.takeIf { it.installed(context) }) }
    var selected by rememberSaveable { mutableStateOf(active?.id ?: packs.first().id) }
    var progress by remember { mutableIntStateOf(0) }
    var removal by remember { mutableStateOf<VoicePack?>(null) }
    var busy by remember { mutableStateOf(false) }
    var importingCustom by remember { mutableStateOf(false) }
    var customList by remember { mutableStateOf(VoiceModels.customPacks(context)) }
    var autoLang by remember { mutableStateOf(prefs.getBoolean(VoiceModels.KEY_AUTO_LANG, false)) }
    var allowed by remember { mutableStateOf(VoiceSession.permitted(context)) }
    DisposableEffect(context) {
        val lifecycle = (context as? androidx.lifecycle.LifecycleOwner)?.lifecycle
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME)
                allowed = VoiceSession.permitted(context)
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = it
        if (!it) Toast.makeText(context, R.string.voice_permission_hint, Toast.LENGTH_LONG).show()
    }
    val picker = filePicker { uri ->
        scope.launch {
            busy = true
            try {
                val pack = packs.first { it.id == selected }
                progress = 0
                VoiceModels.install(context, uri, pack) { progress = it }
                prefs.edit().putString(VoiceModels.KEY, pack.id).apply()
                active = pack
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(context, R.string.voice_bad_file, Toast.LENGTH_LONG).show()
            } finally {
                busy = false
            }
        }
    }
    val customPicker = filePicker { uri ->
        scope.launch {
            busy = true
            importingCustom = true
            try {
                var displayName: String? = null
                var expectedBytes: Long? = null
                runCatching {
                    context.contentResolver.query(
                        uri,
                        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                        null, null, null
                    )?.use { cursor ->
                        if (!cursor.moveToFirst()) return@use
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex >= 0 && !cursor.isNull(nameIndex))
                            displayName = cursor.getString(nameIndex)
                        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIndex >= 0 && !cursor.isNull(sizeIndex))
                            expectedBytes = cursor.getLong(sizeIndex)
                    }
                }
                progress = 0
                val pack = VoiceModels.installCustom(context, uri, displayName, expectedBytes) { progress = it }
                prefs.edit().putString(VoiceModels.KEY, pack.id).apply()
                active = pack
                customList = VoiceModels.customPacks(context)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(context, R.string.voice_custom_bad_file, Toast.LENGTH_LONG).show()
            } finally {
                importingCustom = false
                busy = false
            }
        }
    }
    SearchSettingsScreen(back, stringResource(R.string.voice), emptyList()) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp).navigationBarsPadding()) {
            Text(stringResource(R.string.voice_choose), style = MaterialTheme.typography.titleMedium)
            for (option in VoiceMode.entries) {
                val enabled = !busy && VoiceSession.available(context, option)
                Row(
                    Modifier.fillMaxWidth().selectable(mode == option, enabled, Role.RadioButton) {
                        mode = option
                        prefs.edit().putString(VoiceMode.KEY, option.name).apply()
                    }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(mode == option, null, enabled = enabled)
                    Column(Modifier.padding(start = 14.dp)) {
                        Text(stringResource(option.title))
                        Text(stringResource(if (enabled || busy) option.detail else R.string.voice_unavailable),
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            HorizontalDivider()
            if (mode == VoiceMode.LOCAL && VoiceSession.available(context, VoiceMode.LOCAL)) {
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.voice_model), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.voice_help), style = MaterialTheme.typography.bodySmall)
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.voice_auto_lang))
                        Text(stringResource(R.string.voice_auto_lang_detail),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = autoLang, enabled = !busy, onCheckedChange = {
                        autoLang = it
                        prefs.edit().putBoolean(VoiceModels.KEY_AUTO_LANG, it).apply()
                    })
                }
                if (active != null) Text(stringResource(R.string.voice_selected, active!!.title),
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
                for (pack in packs) {
                    val expanded = selected == pack.id
                    val installed = pack.installed(context)
                    OutlinedCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Column(Modifier.fillMaxWidth().selectable(expanded, !busy, Role.RadioButton) {
                            selected = pack.id
                        }.padding(14.dp)) {
                            Text(pack.title, style = MaterialTheme.typography.titleMedium,
                                color = if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            val size = String.format(Locale.ROOT, "%.1f MB", pack.bytes / 1000000.0)
                            Text(stringResource(pack.language) + " · " + size +
                                if (installed) " · " + stringResource(R.string.voice_installed) else "",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        if (expanded) Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
                            Text("whisper.cpp (ggml)  ·  " + pack.license, style = MaterialTheme.typography.labelSmall)
                            if (pack.bytes > 500000000L)
                                Text(stringResource(R.string.voice_large), style = MaterialTheme.typography.bodySmall)
                            when {
                                busy && !importingCustom -> {
                                    LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                                    Text(stringResource(R.string.voice_installing, progress))
                                }
                                installed -> Row {
                                    if (active != pack) Button(onClick = {
                                        prefs.edit().putString(VoiceModels.KEY, pack.id).apply()
                                        active = pack
                                    }) { Text(stringResource(R.string.voice_activate)) }
                                    TextButton(onClick = { removal = pack }) { Text(stringResource(R.string.remove)) }
                                }
                                else -> {
                                    Text(stringResource(R.string.voice_import_hint), style = MaterialTheme.typography.bodySmall)
                                    TextButton(onClick = {
                                        try {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(pack.url)))
                                        } catch (_: android.content.ActivityNotFoundException) {
                                            Toast.makeText(context, R.string.voice_no_browser, Toast.LENGTH_SHORT).show()
                                        }
                                    }) { Text(stringResource(R.string.voice_download)) }
                                    Button(onClick = { picker.launch(dictionaryPickerIntent()) }) {
                                        Text(stringResource(R.string.dictionary_import_download))
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text(stringResource(R.string.voice_custom_section), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.voice_custom_hint), style = MaterialTheme.typography.bodySmall)
                for (pack in customList) {
                    val installed = pack.installed(context)
                    OutlinedCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp)) {
                            Text(pack.title, style = MaterialTheme.typography.titleMedium,
                                color = if (active == pack) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface)
                            val size = String.format(Locale.ROOT, "%.1f MB", pack.bytes / 1000000.0)
                            Text(stringResource(pack.language) + " · " + size +
                                if (installed) " · " + stringResource(R.string.voice_installed) else "",
                                style = MaterialTheme.typography.bodySmall)
                            Row {
                                if (installed && active != pack) Button(onClick = {
                                    prefs.edit().putString(VoiceModels.KEY, pack.id).apply()
                                    active = pack
                                }) { Text(stringResource(R.string.voice_activate)) }
                                TextButton(onClick = { removal = pack }) { Text(stringResource(R.string.remove)) }
                            }
                        }
                    }
                }
                Button(
                    onClick = {
                        customPicker.launch(
                            Intent(Intent.ACTION_OPEN_DOCUMENT)
                                .addCategory(Intent.CATEGORY_OPENABLE)
                                .setType("*/*")
                        )
                    },
                    enabled = !busy,
                    modifier = Modifier.padding(top = 8.dp)
                ) { Text(stringResource(R.string.voice_custom_import)) }
                if (busy && importingCustom) {
                    LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    Text(stringResource(R.string.voice_installing, progress))
                }
                removal?.let { pack ->
                    AlertDialog(onDismissRequest = { removal = null },
                        title = { Text(stringResource(R.string.remove)) },
                        text = { Text(pack.title) },
                        confirmButton = { TextButton(onClick = {
                            removal = null
                            scope.launch {
                                busy = true
                                try {
                                    VoiceModels.remove(context, pack)
                                    active = VoiceModels.current(context)
                                    customList = VoiceModels.customPacks(context)
                                } finally { busy = false }
                            }
                        }) { Text(stringResource(R.string.remove)) } },
                        dismissButton = { TextButton(onClick = { removal = null }) {
                            Text(stringResource(android.R.string.cancel))
                        } })
                }
            }
            if (mode == VoiceMode.SYSTEM && allowed && android.os.Build.VERSION.SDK_INT >= 33 &&
                VoiceSession.systemAvailable(context)) {
                val tag = remember {
                    if (RichInputMethodManager.isInitialized())
                        RichInputMethodManager.getInstance().currentSubtypeLocale.toLanguageTag()
                    else java.util.Locale.getDefault().toLanguageTag()
                }
                SystemPack(speechTag(tag))
            }
            if (!busy && mode != null && mode != VoiceMode.EXTERNAL && !allowed) {
                Button(onClick = { permission.launch(Manifest.permission.RECORD_AUDIO) }) {
                    Text(stringResource(R.string.voice_permission))
                }
            }
            if (!busy && mode != null && (mode != VoiceMode.LOCAL || active != null) &&
                (mode == VoiceMode.EXTERNAL || allowed)) {
                Button(onClick = back) { Text(stringResource(android.R.string.ok)) }
            }
        }
    }
}

@RequiresApi(33)
@Composable
private fun SystemPack(keyboardTag: String) {
    var tag by remember(keyboardTag) { mutableStateOf(keyboardTag) }
    var languages by remember { mutableStateOf(emptyList<String>()) }
    var expanded by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val engine = remember(ctx) {
        runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx) }.getOrNull()
    }
    if (engine == null) {
        Text(stringResource(R.string.voice_unavailable))
        return
    }
    val request = remember(tag) { VoiceSession.request(tag) }
    val scope = rememberCoroutineScope()
    var generation by remember(engine) { mutableIntStateOf(0) }
    var status by remember(engine) { mutableIntStateOf(R.string.pack_check) }
    var detail by remember(engine) { mutableStateOf("") }
    var timer by remember(engine) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun show(message: Int, extra: String = "") {
        status = message
        detail = extra
    }
    fun later(ms: Long, run: () -> Unit) {
        timer?.cancel()
        timer = scope.launch { kotlinx.coroutines.delay(ms); run() }
    }
    fun refresh(retries: Int = 0) {
        val id = ++generation
        later(10000) {
            if (generation == id) show(R.string.pack_unknown)
        }
        try {
            engine.checkRecognitionSupport(request, ctx.mainExecutor, object : RecognitionSupportCallback {
                override fun onSupportResult(result: RecognitionSupport) {
                    if (id != generation) return
                    timer?.cancel()
                    languages = (listOf(keyboardTag) + result.installedOnDeviceLanguages +
                        result.pendingOnDeviceLanguages + result.supportedOnDeviceLanguages)
                        .filter { it.isNotBlank() }.distinct()
                    fun List<String>.matches() = any { speechTag(it).equals(tag, true) }
                    when {
                        result.installedOnDeviceLanguages.matches() -> show(R.string.pack_ready)
                        result.pendingOnDeviceLanguages.matches() || retries > 0 -> {
                            if (result.pendingOnDeviceLanguages.matches()) show(R.string.pack_pending)
                            if (retries > 0) later(3000) { refresh(retries - 1) }
                        }
                        result.supportedOnDeviceLanguages.matches() -> show(R.string.pack_available)
                        else -> show(R.string.pack_unsupported)
                    }
                }
                override fun onError(error: Int) {
                    if (id != generation) return
                    timer?.cancel()
                    show(R.string.pack_unknown, " ($error)")
                }
            })
        } catch (_: RuntimeException) { timer?.cancel(); show(R.string.pack_unknown) }
    }
    fun download() {
        val id = ++generation
        show(R.string.pack_loading)
        later(15000) { refresh(3) }
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                engine.triggerModelDownload(request, ctx.mainExecutor, object : ModelDownloadListener {
                    override fun onProgress(completedPercent: Int) {
                        if (id != generation) return
                        show(R.string.pack_loading, " $completedPercent%")
                        later(15000) { refresh(3) }
                    }
                    override fun onError(error: Int) {
                        if (id != generation) return
                        timer?.cancel()
                        show(R.string.pack_failed, " ($error)")
                    }
                    override fun onSuccess() {
                        if (id != generation) return
                        show(R.string.pack_verify)
                        refresh(3)
                    }
                    override fun onScheduled() {
                        if (id != generation) return
                        show(R.string.pack_pending)
                        later(3000) { refresh(19) }
                    }
                })
            } else {
                engine.triggerModelDownload(request)
                later(2000) { refresh(19) }
            }
        } catch (_: RuntimeException) { timer?.cancel(); show(R.string.pack_failed) }
    }
    DisposableEffect(engine) { onDispose { engine.destroy() } }
    DisposableEffect(engine, tag) {
        show(R.string.pack_check)
        refresh()
        onDispose { generation++; timer?.cancel() }
    }
    Text("$tag  ·  " + stringResource(status) + detail, modifier = Modifier.padding(vertical = 8.dp))
    if (status == R.string.pack_available || status == R.string.pack_failed || status == R.string.pack_unknown) {
        Button(onClick = { download() }) { Text(stringResource(R.string.voice_request, tag)) }
    }
    if (status != R.string.pack_check && status != R.string.pack_loading && status != R.string.pack_verify) {
        Row {
            TextButton(onClick = { show(R.string.pack_check); refresh() }) { Text(stringResource(R.string.pack_refresh)) }
            if (languages.size > 1) Box {
                TextButton(onClick = { expanded = true }) { Text(stringResource(R.string.pack_others)) }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    for (language in languages) {
                        DropdownMenuItem(text = {
                            Text(Locale.forLanguageTag(language).displayName + " · " + language)
                        }, onClick = { expanded = false; tag = language })
                    }
                }
            }
        }
        if (tag != keyboardTag) Text(stringResource(R.string.pack_current, keyboardTag))
    }
}
