// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.LocaleUtils.localizedDisplayName
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsSubtype
import helium314.keyboard.latin.utils.SubtypeLocaleUtils.displayName
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.getStringResourceOrName
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.dialogs.ReorderDialog
import helium314.keyboard.settings.dialogs.ThreeButtonAlertDialog
import helium314.keyboard.settings.preferences.Preference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class LongPressPopupScope { GLOBAL, LAYOUT }

private enum class Choice { USE_GLOBAL, DEFAULT, NUMBERS_FIRST, LANGUAGE_FIRST, CUSTOM }

private fun initialStateChoice(isLayout: Boolean, state: PopupOrderState): Choice = when {
    isLayout && !state.hasOverride -> Choice.USE_GLOBAL
    state.choice == PopupOrderChoice.NUMBERS_AND_SYMBOLS_FIRST -> Choice.NUMBERS_FIRST
    state.choice == PopupOrderChoice.LANGUAGE_CHARACTERS_FIRST -> Choice.LANGUAGE_FIRST
    state.choice == PopupOrderChoice.DEFAULT -> if (isLayout) Choice.CUSTOM else Choice.DEFAULT
    else -> Choice.CUSTOM
}

@Composable
fun LongPressPopupPreference(
    scope: LongPressPopupScope,
    subtype: SettingsSubtype? = null,
    onSubtypeChange: ((SettingsSubtype) -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val prefRevision = (ctx.getActivity() as? SettingsActivity)?.prefChanged?.collectAsState()?.value ?: 0
    val globalState = remember(prefRevision) { resolveGlobalPopupOrderState(prefs) }
    val isLayout = scope == LongPressPopupScope.LAYOUT && subtype != null
    val state = remember(prefRevision, subtype, globalState) {
        if (isLayout) resolveLayoutPopupOrderState(subtype, globalState) else globalState
    }
    val globalOverridden = remember(prefRevision) {
        scope == LongPressPopupScope.GLOBAL && currentKeyboardHasPopupOverride(prefs)
    }
    var showChooser by rememberSaveable { mutableStateOf(false) }

    fun applySubtype(updated: SettingsSubtype) {
        if (subtype == null || updated == subtype) return
        onSubtypeChange?.invoke(updated)
        KeyboardSwitcher.getInstance().setThemeNeedsReload()
    }

    val entrySummary = when {
        isLayout && !state.hasOverride ->
            stringResource(R.string.long_press_using_global_description, popupChoiceLabel(globalState.choice))
        isLayout ->
            stringResource(R.string.long_press_custom_layout) + " · " + popupChoiceLabel(state.choice)
        globalOverridden ->
            popupChoiceLabel(state.choice) + "\n" +
                stringResource(R.string.long_press_global_overridden_by_current_keyboard)
        else -> popupChoiceLabel(state.choice)
    }

    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Preference(
            name = stringResource(R.string.long_press_title),
            description = entrySummary,
            onClick = { showChooser = true },
        )
        if (isLayout && state.hasOverride) {
            TextButton(
                onClick = { applySubtype(subtype.withPopupOrders(null, null)) },
                modifier = Modifier.padding(start = 8.dp),
            ) { Text(stringResource(R.string.long_press_use_global)) }
        }
    }

    if (showChooser) {
        val baseSubtype = if (isLayout) subtype else currentPreviewSubtype(prefs)
        LongPressPopupChooser(
            isLayout = isLayout,
            baseSubtype = baseSubtype,
            layoutDisplayName = subtypeDisplayName(ctx, baseSubtype),
            globalState = globalState,
            state = state,
            onApplySubtype = { popup, hint -> applySubtype(baseSubtype.withPopupOrders(popup, hint)) },
            onApplyGlobal = { popup, hint ->
                if (applyGlobalPopupOrders(prefs, popup, hint)) {
                    KeyboardSwitcher.getInstance().setThemeNeedsReload()
                }
            },
            onDismissRequest = { showChooser = false },
        )
    }
}

@Composable
private fun popupChoiceLabel(choice: PopupOrderChoice): String = stringResource(
    when (choice) {
        PopupOrderChoice.DEFAULT -> R.string.long_press_default_choice
        PopupOrderChoice.NUMBERS_AND_SYMBOLS_FIRST -> R.string.long_press_preset_numbers_first
        PopupOrderChoice.LANGUAGE_CHARACTERS_FIRST -> R.string.long_press_preset_language_first
        PopupOrderChoice.CUSTOM -> R.string.long_press_custom_choice
    }
)

private fun subtypeDisplayName(ctx: Context, subtype: SettingsSubtype): String =
    runCatching { subtype.toAdditionalSubtype().displayName() }
        .getOrElse { subtype.locale.localizedDisplayName(ctx.resources) }

@Composable
private fun LongPressPopupChooser(
    isLayout: Boolean,
    baseSubtype: SettingsSubtype,
    layoutDisplayName: String,
    globalState: PopupOrderState,
    state: PopupOrderState,
    onApplySubtype: (popupOrder: String?, hintOrder: String?) -> Unit,
    onApplyGlobal: (popupOrder: String?, hintOrder: String?) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val showHints = prefs.getBoolean(Settings.PREF_SHOW_HINTS, Defaults.PREF_SHOW_HINTS)
    var selectedName by rememberSaveable { mutableStateOf(initialStateChoice(isLayout, state).name) }
    val selected = Choice.valueOf(selectedName)
    var touched by rememberSaveable { mutableStateOf(false) }
    var customPopup by rememberSaveable { mutableStateOf(state.popupOverride) }
    var customHint by rememberSaveable { mutableStateOf(state.hintOverride) }
    var showEditPopup by rememberSaveable { mutableStateOf(false) }
    var showEditHint by rememberSaveable { mutableStateOf(false) }

    val fallbackPopup = if (isLayout) globalState.popupOrder else Defaults.PREF_POPUP_KEYS_ORDER
    val fallbackHint = if (isLayout) globalState.hintOrder else Defaults.PREF_POPUP_KEYS_HINT_ORDER
    val customPopupValue = customPopup ?: fallbackPopup
    val customHintValue = customHint ?: fallbackHint

    val (candidatePopup, candidateHint) = when (selected) {
        Choice.USE_GLOBAL -> globalState.popupOrder to globalState.hintOrder
        Choice.DEFAULT -> Defaults.PREF_POPUP_KEYS_ORDER to Defaults.PREF_POPUP_KEYS_HINT_ORDER
        Choice.NUMBERS_FIRST -> NUMBERS_SYMBOLS_FIRST_ORDERS.let { it.popupOrder to it.hintOrder }
        Choice.LANGUAGE_FIRST -> LANGUAGE_FIRST_ORDERS.let { it.popupOrder to it.hintOrder }
        Choice.CUSTOM -> customPopupValue to customHintValue
    }

    var preview by remember(baseSubtype, candidatePopup, candidateHint) {
        mutableStateOf<LongPressPreviewResult?>(null)
    }
    LaunchedEffect(baseSubtype, candidatePopup, candidateHint) {
        preview = withContext(Dispatchers.Default) {
            buildLongPressPreview(ctx.applicationContext, baseSubtype, candidatePopup, candidateHint)
        }
    }

    val currentKeyboardOverrideWarning = !isLayout && currentKeyboardHasPopupOverride(prefs)
    fun select(choice: Choice) {
        touched = true
        selectedName = choice.name
    }
    fun applyOrders(popup: String?, hint: String?) {
        if (isLayout) onApplySubtype(popup, hint) else onApplyGlobal(popup, hint)
    }

    ThreeButtonAlertDialog(
        onDismissRequest = onDismissRequest,
        onConfirmed = {
            if (touched) {
                val (popup, hint) = when (selected) {
                    Choice.DEFAULT, Choice.USE_GLOBAL -> null to null
                    Choice.NUMBERS_FIRST -> NUMBERS_SYMBOLS_FIRST_ORDERS.let { it.popupOrder to it.hintOrder }
                    Choice.LANGUAGE_FIRST -> LANGUAGE_FIRST_ORDERS.let { it.popupOrder to it.hintOrder }
                    Choice.CUSTOM -> customPopup to customHint
                }
                applyOrders(popup, hint)
            }
        },
        title = { Text(stringResource(R.string.long_press_title)) },
        scrollContent = true,
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.long_press_effect),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (currentKeyboardOverrideWarning) {
                    Text(
                        stringResource(R.string.long_press_global_overridden_by_current_keyboard),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LongPressPreviewSection(preview, showHints, layoutDisplayName)
                Column(Modifier.selectableGroup()) {
                    if (isLayout) {
                        ChoiceRow(
                            selected = selected == Choice.USE_GLOBAL,
                            onClick = { select(Choice.USE_GLOBAL) },
                            title = stringResource(R.string.long_press_using_global),
                            description = popupChoiceLabel(globalState.choice),
                        )
                    } else {
                        ChoiceRow(
                            selected = selected == Choice.DEFAULT,
                            onClick = { select(Choice.DEFAULT) },
                            title = stringResource(R.string.long_press_preset_default),
                            description = stringResource(R.string.long_press_preset_default_description),
                        )
                    }
                    ChoiceRow(
                        selected = selected == Choice.NUMBERS_FIRST,
                        onClick = { select(Choice.NUMBERS_FIRST) },
                        title = stringResource(R.string.long_press_preset_numbers_first),
                        description = if (showHints) stringResource(
                            R.string.long_press_preset_numbers_first_description
                        ) else null,
                    )
                    ChoiceRow(
                        selected = selected == Choice.LANGUAGE_FIRST,
                        onClick = { select(Choice.LANGUAGE_FIRST) },
                        title = stringResource(R.string.long_press_preset_language_first),
                        description = if (showHints) stringResource(
                            R.string.long_press_preset_language_first_description
                        ) else null,
                    )
                    ChoiceRow(
                        selected = selected == Choice.CUSTOM,
                        onClick = { select(Choice.CUSTOM) },
                        title = stringResource(R.string.long_press_custom),
                        description = stringResource(R.string.long_press_custom_description),
                    )
                }
                if (selected == Choice.CUSTOM) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Preference(
                            name = stringResource(R.string.popup_order),
                            description = stringResource(R.string.popup_order_summary) + "\n" +
                                popupOrderSummary(ctx, customPopupValue),
                            onClick = { showEditPopup = true },
                        )
                        Preference(
                            name = stringResource(R.string.hint_source),
                            description = stringResource(R.string.hint_source_summary) + "\n" +
                                popupOrderSummary(ctx, customHintValue),
                            onClick = { showEditHint = true },
                        )
                    }
                }
            }
        },
    )

    if (showEditPopup) {
        PopupOrderEditDialog(
            initialValue = customPopupValue,
            title = stringResource(R.string.popup_order),
            showDefault = customPopup != null,
            onDismissRequest = { showEditPopup = false },
            onConfirmed = { value ->
                val newValue = if (customPopup == null && value == customPopupValue) null else value
                customPopup = newValue
                select(Choice.CUSTOM)
            },
        )
    }
    if (showEditHint) {
        PopupOrderEditDialog(
            initialValue = customHintValue,
            title = stringResource(R.string.hint_source),
            showDefault = customHint != null,
            onDismissRequest = { showEditHint = false },
            onConfirmed = { value ->
                val newValue = if (customHint == null && value == customHintValue) null else value
                customHint = newValue
                select(Choice.CUSTOM)
            },
        )
    }
}

@Composable
private fun ChoiceRow(selected: Boolean, onClick: () -> Unit, title: String, description: String?) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (description != null) {
                Text(description, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun popupOrderSummary(ctx: Context, order: String): String {
    val names = helium314.keyboard.latin.utils.getEnabledPopupKeys(order).map {
        it.lowercase().getStringResourceOrName("popup_keys_", ctx)
    }
    return if (names.isEmpty()) ctx.getString(R.string.long_press_order_none) else names.joinToString(", ")
}

@Composable
private fun LongPressPreviewSection(preview: LongPressPreviewResult?, showHints: Boolean, layoutDisplayName: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.long_press_preview_title), style = MaterialTheme.typography.titleSmall)
            Text(layoutDisplayName, modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.fillMaxWidth().heightIn(min = 64.dp), contentAlignment = Alignment.CenterStart) {
            when (preview) {
                null -> Text(stringResource(R.string.long_press_preview_loading),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LongPressPreviewResult.Unavailable -> Text(
                    stringResource(R.string.long_press_preview_unavailable),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                is LongPressPreviewResult.Success -> if (preview.keys.isEmpty()) {
                    Text(stringResource(R.string.long_press_preview_no_keys),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            preview.keys.forEach { PreviewKeyCap(it, showHints) }
                        }
                        Text(
                            stringResource(
                                if (showHints) R.string.long_press_preview_legend_hints
                                else R.string.long_press_preview_legend_no_hints
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewKeyCap(key: LongPressPreviewKey, showHints: Boolean) {
    val hint = key.cornerHint?.takeIf { showHints }
    val hold = key.holdDisplay ?: key.holdResult
    val description = previewKeyDescription(key.label, hint, key.holdResult ?: key.holdDisplay)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
    ) {
        Surface(
            shape = MaterialTheme.shapes.small,
            tonalElevation = 2.dp,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
        ) {
            Column(
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .width(IntrinsicSize.Max)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (showHints) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopEnd) {
                            Text(
                                hint ?: " ",
                                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Content),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        key.label,
                        style = MaterialTheme.typography.titleLarge.copy(textDirection = TextDirection.Content),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                    )
                }
            }
        }
        if (hold != null) {
            Text(
                hold,
                style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Content),
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
    }
}

@Composable
private fun previewKeyDescription(label: String, hint: String?, hold: String?): String = when {
    hint != null && hold != null ->
        stringResource(R.string.long_press_preview_key_description_hint_hold, label, hint, hold)
    hint != null -> stringResource(R.string.long_press_preview_key_description_hint, label, hint)
    hold != null -> stringResource(R.string.long_press_preview_key_description_hold, label, hold)
    else -> stringResource(R.string.long_press_preview_key_description, label)
}

@Composable
private fun PopupOrderEditDialog(
    initialValue: String,
    title: String,
    showDefault: Boolean,
    onDismissRequest: () -> Unit,
    onConfirmed: (String?) -> Unit,
) {
    class KeyAndState(var name: String, var state: Boolean)
    val items = remember(initialValue) {
        parsePopupOrder(initialValue).map { KeyAndState(it.key, it.enabled) }
    }
    val ctx = LocalContext.current
    ReorderDialog(
        onConfirmed = { reorderedItems ->
            onConfirmed(serializePopupOrder(reorderedItems.map { PopupOrderEntry(it.name, it.state) }))
        },
        onDismissRequest = onDismissRequest,
        onNeutral = { onConfirmed(null) },
        neutralButtonText = if (showDefault) stringResource(R.string.button_default) else null,
        items = items,
        title = { Text(title) },
        displayItem = { item ->
            var checked by rememberSaveable { mutableStateOf(item.state) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                KeyboardIconsSet.instance.GetIconOrEmpty(item.name)
                val text = item.name.lowercase().getStringResourceOrName("popup_keys_", ctx)
                Text(text, Modifier.weight(1f))
                Switch(checked = checked, onCheckedChange = { item.state = it; checked = it })
            }
        },
        getKey = { it.name }
    )
}
