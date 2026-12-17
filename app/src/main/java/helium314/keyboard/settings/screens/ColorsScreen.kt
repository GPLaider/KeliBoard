// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import helium314.keyboard.keyboard.ColorSetting
import helium314.keyboard.keyboard.ColorThemeSelection
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.mainOverride
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.default
import helium314.keyboard.latin.common.encodeBase36
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.getStringResourceOrName
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.CloseIcon
import helium314.keyboard.latin.utils.IntentUtils
import helium314.keyboard.settings.SearchScreen
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.settings.contentTextDirectionStyle
import helium314.keyboard.settings.dialogs.ColorPickerDialog
import helium314.keyboard.latin.utils.previewDark
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Composable
fun ColorsScreen(
    isNight: Boolean,
    theme: String?,
    onClickBack: () -> Unit
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val revision = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()?.value

    val systemDark = isSystemInDarkTheme()
    val selection = remember(revision, systemDark) { ColorThemeSelection(prefs, systemDark) }
    val themeName = theme ?: selection.nameFor(isNight)
    var newThemeName by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(themeName)) }

    // is there really no better way of only setting forceOpposite while the screen is shown (and not paused)?
    // lifecycle stuff is weird, there is no pause and similar when activity is paused
    DisposableEffect(isNight) {
        onDispose { // works on pressing back
            (ctx.getActivity() as? SettingsActivity)?.setForceTheme(null, null)
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateFlow.collectAsState()
    LaunchedEffect(lifecycleState) {
        if (lifecycleState == Lifecycle.State.RESUMED) {
            (ctx.getActivity() as? SettingsActivity)?.setForceTheme(newThemeName.text, isNight)
        }
    }

    val moreColors = remember(newThemeName.text, revision) {
        KeyboardTheme.readUserMoreColors(prefs, newThemeName.text)
    }
    val userColors = remember(newThemeName.text, revision) { KeyboardTheme.readUserColors(prefs, newThemeName.text) }
    val baseColors = remember(ctx, newThemeName.text, revision, isNight) {
        KeyboardTheme.readUserColorTheme(
            prefs.getString(Settings.PREF_THEME_STYLE, Defaults.PREF_THEME_STYLE)!!,
            prefs.getBoolean(Settings.PREF_THEME_KEY_BORDERS, Defaults.PREF_THEME_KEY_BORDERS),
            userColors, ctx, isNight, null, dynamicColorsChanged = null
        )
    }
    val shownColors = if (moreColors == 2) {
        val allColors = KeyboardTheme.readUserAllColors(prefs, newThemeName.text, baseColors)
        ColorType.entries.map { type ->
            ColorSetting(type.name, null, allColors[type] ?: type.default()).apply {
                displayName = ctx.getString(type.labelRes())
            }
        }
    } else {
        val toDisplay = mainColorLabels.map { (colorName, resId) ->
            val current = userColors.firstOrNull { it.name == colorName }
            ColorSetting(colorName, current?.auto ?: true, current?.color).apply {
                displayName = ctx.getString(resId)
            }
        }
        val colorsToHide = getColorPrefsToHideInitially(prefs)
        if (moreColors == 1) toDisplay
        else toDisplay.filter { it.color != null || it.name !in colorsToHide }
    }
    fun ColorSetting.displayColor(): Int {
        if (auto != true && color != null) return color
        val type = toolbarAndActionColors.firstOrNull { it.name == name }
        return if (type != null) baseColors.get(type)
            else KeyboardTheme.determineUserColor(userColors, ctx, name, isNight)
    }

    var chosenName by rememberSaveable { mutableStateOf<String?>(null) }
    val chosenColor = shownColors.firstOrNull { it.name == chosenName }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        ctx.getActivity()?.contentResolver?.openOutputStream(uri)?.writer()?.use { it.write(getColorString(prefs, newThemeName.text)) }
    }
    SearchScreen(
        title = {
            var nameValid by rememberSaveable { mutableStateOf(true) }
            var nameField by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(newThemeName) }
            TextField(
                value = nameField,
                onValueChange = {
                    nameValid = KeyboardTheme.renameUserColors(newThemeName.text, it.text, prefs)
                    if (nameValid) {
                        newThemeName = it
                        if (SettingsActivity.forceTheme != newThemeName.text || SettingsActivity.forceNight != isNight) {
                            (ctx.getActivity() as? SettingsActivity)?.setForceTheme(newThemeName.text, isNight)
                        }
                    }
                    nameField = it
                },
                isError = !nameValid,
//                supportingText = { if (!nameValid) Text(stringResource(R.string.name_invalid)) } // todo: this is cutting off bottom half of the actual text...
                trailingIcon = { if (!nameValid) CloseIcon(R.string.name_invalid) },
                singleLine = true,
                textStyle = contentTextDirectionStyle,
            )
        },
        belowSearch = {
            ColorTabs(moreColors) { KeyboardTheme.writeUserMoreColors(prefs, newThemeName.text, it) }
        },
        menu = listOf(
            stringResource(R.string.button_save_file) to {
                val intent = IntentUtils.getResolvableTypeIntent(ctx, Intent.ACTION_CREATE_DOCUMENT, "application/json")
                    .putExtra(Intent.EXTRA_TITLE, "${newThemeName.text}.json")
                saveLauncher.launch(intent)
            },
            stringResource(R.string.copy_to_clipboard) to {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("KeliBoard theme", getColorString(prefs, newThemeName.text)))
            },
        ),
        onClickBack = onClickBack,
        filteredItems = { search ->
            val result = shownColors.filter { it.matchesColorSearch(search) }
            if (search.isBlank()) result.toMutableList<ColorSetting?>().apply { add(0, null) }
            else result
        },
        itemContent = { colorSetting ->
            if (colorSetting == null) {
                ThemeUsage(selection, newThemeName.text, moreColors == 2)
            } else {
                val value = colorSetting.displayColor()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clickable { chosenName = colorSetting.name }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Spacer(
                        modifier = Modifier
                            .background(Color(value), shape = CircleShape)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            .size(50.dp)
                    )
                    Column(Modifier
                        .weight(1f)
                        .padding(horizontal = 16.dp)) {
                        Text(colorSetting.displayName)
                        Text(
                            when (colorSetting.auto) {
                                true -> stringResource(R.string.auto_user_color)
                                false -> value.hexColorLabel()
                                null -> colorSetting.name
                            },
                            style = if (colorSetting.auto == null) MaterialTheme.typography.labelSmall
                                else MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (colorSetting.auto != null)
                        Switch(colorSetting.auto, onCheckedChange = { checked ->
                            val oldUserColors = KeyboardTheme.readUserColors(prefs, newThemeName.text)
                            val manual = colorSetting.color ?: if (!checked) value else null
                            val newUserColors = (oldUserColors + ColorSetting(colorSetting.name, checked, manual))
                                .reversed().distinctBy { it.name }
                            KeyboardTheme.writeUserColors(prefs, newThemeName.text, newUserColors)
                        })
                }
            }
        }
    )
    if (chosenColor != null) {
        val oldAllColors = KeyboardTheme.readUserAllColors(prefs, newThemeName.text, null)
        ColorPickerDialog(
            onDismissRequest = { chosenName = null },
            initialColor = chosenColor.displayColor(),
            title = chosenColor.displayName,
            showDefault = moreColors == 2 && oldAllColors.contains(ColorType.valueOf(chosenColor.name)),
            onDefault = {
                // clear the color
                oldAllColors.remove(ColorType.valueOf(chosenColor.name))
                KeyboardTheme.writeUserAllColors(prefs, newThemeName.text, oldAllColors)
            }
        ) { color ->
            if (moreColors == 2) {
                oldAllColors[ColorType.valueOf(chosenColor.name)] = color
                KeyboardTheme.writeUserAllColors(prefs, newThemeName.text, oldAllColors)
            } else {
                val oldUserColors = KeyboardTheme.readUserColors(prefs, newThemeName.text)
                val newUserColors = (oldUserColors + ColorSetting(chosenColor.name, false, color))
                    .reversed().distinctBy { it.name }
                KeyboardTheme.writeUserColors(prefs, newThemeName.text, newUserColors)
            }
        }
    }
}

@Composable
private fun ThemeUsage(selection: ColorThemeSelection, name: String, allColors: Boolean) {
    val context = LocalContext.current
    val preview = selection.active != name
    val both = selection.automatic && selection.usesBoth(name)
    Column(Modifier.padding(horizontal = 16.dp)) {
        if (preview) {
            val message = when {
                !selection.automatic -> R.string.theme_preview_only
                selection.nightActive -> R.string.theme_preview_dark_active
                else -> R.string.theme_preview_light_active
            }
            Text(
                stringResource(message, selection.active.getStringResourceOrName("theme_name_", context)),
                modifier = Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (both) {
            Text(
                stringResource(R.string.theme_used_both_modes),
                modifier = Modifier.padding(vertical = 12.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        } else if (selection.automatic || preview) {
            TextButton(onClick = { KeyboardTheme.applyUserTheme(context.prefs(), name, selection.automatic) }) {
                Text(stringResource(if (selection.automatic) R.string.theme_apply_both_modes else R.string.theme_use_now))
            }
        }
        if (allColors) {
            Text(
                stringResource(R.string.all_colors_warning),
                modifier = Modifier.padding(vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColorTabs(selected: Int, onSelect: (Int) -> Unit) {
    PrimaryTabRow(selectedTabIndex = selected) {
        listOf(R.string.main_colors, R.string.more_colors, R.string.all_colors).forEachIndexed { index, label ->
            Tab(
                selected = index == selected,
                onClick = { if (index != selected) onSelect(index) },
                text = { Text(stringResource(label), textAlign = TextAlign.Center) },
            )
        }
    }
}

internal fun Int.hexColorLabel(): String {
    val argb = toUInt().toString(16).padStart(8, '0').uppercase()
    return "#" + argb.removePrefix("FF")
}

internal fun ColorSetting.matchesColorSearch(search: String): Boolean {
    val query = search.trim().replace('_', ' ')
    return displayName.contains(query, ignoreCase = true) || name.replace('_', ' ').contains(query, ignoreCase = true)
}

internal fun getColorString(prefs: SharedPreferences, themeName: String): String {
    val moreColors = KeyboardTheme.readUserMoreColors(prefs, themeName)
    val main = KeyboardTheme.readUserColors(prefs, themeName)
    if (moreColors == 2) {
        val overrides = KeyboardTheme.readUserAllColors(prefs, themeName, null)
        // The advanced file format has no separate section for inherited Main colors.
        for (type in toolbarAndActionColors) {
            if (type !in overrides) main.mainOverride(type)?.let { overrides[type] = it }
        }
        val colors = overrides.mapKeys { it.key.name }
        return Json.encodeToString(colors + (encodeBase36(themeName) to 0))
    }
    val colors = main.associate { it.name to (it.color to (it.auto == true)) }
    return Json.encodeToString(SaveThoseColors(themeName, moreColors, colors))
}

@Serializable
data class SaveThoseColors(val name: String? = null, val moreColors: Int, val colors: Map<String, Pair<Int?, Boolean>>)

val colorPrefsAndResIds = listOf(
    KeyboardTheme.COLOR_BACKGROUND to R.string.select_color_background,
    KeyboardTheme.COLOR_KEYS to R.string.select_color_key_background,
    KeyboardTheme.COLOR_FUNCTIONAL_KEYS to R.string.select_color_functional_key_background,
    KeyboardTheme.COLOR_SPACEBAR to R.string.select_color_spacebar_background,
    KeyboardTheme.COLOR_TEXT to R.string.select_color_key,
    KeyboardTheme.COLOR_HINT_TEXT to R.string.select_color_key_hint,
    KeyboardTheme.COLOR_SUGGESTION_TEXT to R.string.select_color_suggestion,
    KeyboardTheme.COLOR_SPACEBAR_TEXT to R.string.select_color_spacebar_text,
    KeyboardTheme.COLOR_ACCENT to R.string.select_color_accent,
    KeyboardTheme.COLOR_GESTURE to R.string.select_color_gesture,
)

// Keep colorPrefsAndResIds stable for the legacy preference migration in AppUpgrade.
private val toolbarAndActionColors = listOf(
    ColorType.STRIP_BACKGROUND, ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND, ColorType.ACTION_KEY_ICON,
)
internal val mainColorLabels = colorPrefsAndResIds + toolbarAndActionColors.map { it.name to it.labelRes() }

private fun getColorPrefsToHideInitially(prefs: SharedPreferences): List<String> {
    return listOf(KeyboardTheme.COLOR_SUGGESTION_TEXT, KeyboardTheme.COLOR_SPACEBAR_TEXT, KeyboardTheme.COLOR_GESTURE) +
            if (prefs.getBoolean(Settings.PREF_THEME_KEY_BORDERS, false)) listOf(KeyboardTheme.COLOR_SPACEBAR_TEXT)
            else listOf(KeyboardTheme.COLOR_FUNCTIONAL_KEYS)
}

@Preview
@Composable
private fun Preview() {
    Theme(previewDark) {
        Surface {
            ColorsScreen(false, null) { }
        }
    }
}
