// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.utils.LayoutType
import helium314.keyboard.latin.utils.LayoutUtilsCustom
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.Theme
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.getStringResourceOrName
import helium314.keyboard.latin.utils.previewDark
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.initPreview
import helium314.keyboard.settings.layouts.VisualLayoutEditorDialog
import java.util.Locale

@Composable
fun LayoutEditDialog(
    onDismissRequest: () -> Unit,
    layoutType: LayoutType,
    initialLayoutName: String,
    startContent: String? = null,
    locale: Locale? = null,
    onEdited: (newLayoutName: String) -> Unit = { },
    isNameValid: ((String) -> Boolean)?
) {
    val ctx = LocalContext.current
    val startIsCustom = LayoutUtilsCustom.isCustomLayout(initialLayoutName)
    val initialDisplayName = if (startIsCustom) {
        LayoutUtilsCustom.getDisplayName(initialLayoutName)
    } else {
        initialLayoutName.getStringResourceOrName("layout_", ctx)
    }
    val initialContent = startContent ?: LayoutUtilsCustom.getLayoutFile(initialLayoutName, layoutType, ctx).readText()
    val checkNameValid: (String) -> Boolean = { displayName ->
        (startIsCustom && LayoutUtilsCustom.getLayoutName(displayName, layoutType, locale) == initialLayoutName)
            || isNameValid?.let { it(LayoutUtilsCustom.getLayoutName(displayName, layoutType, locale)) } == true
    }

    VisualLayoutEditorDialog(
        onDismissRequest = onDismissRequest,
        layoutType = layoutType,
        initialDisplayName = initialDisplayName,
        initialContent = initialContent,
        canEditName = isNameValid != null,
        checkNameValid = checkNameValid,
        onSave = { displayName, content ->
            val newLayoutName = LayoutUtilsCustom.getLayoutName(displayName, layoutType, locale)
            if (startIsCustom && initialLayoutName != newLayoutName) {
                LayoutUtilsCustom.getLayoutFile(initialLayoutName, layoutType, ctx).delete()
                SubtypeSettings.onRenameLayout(layoutType, initialLayoutName, newLayoutName, ctx)
            }
            LayoutUtilsCustom.getLayoutFile(newLayoutName, layoutType, ctx).writeText(content)
            LayoutUtilsCustom.onLayoutFileChanged()
            onEdited(newLayoutName)
            (ctx.getActivity() as? SettingsActivity)?.prefChanged()
            KeyboardSwitcher.getInstance().setThemeNeedsReload()
        },
    )
}

@Preview
@Composable
private fun Preview() {
    val content = LocalContext.current.assets.open("layouts/main/dvorak.json").reader().readText()
    initPreview(LocalContext.current)
    Theme(previewDark) {
        LayoutEditDialog({}, LayoutType.MAIN, "qwerty", locale = Locale.ENGLISH, startContent = content) { true }
    }
}
