// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import helium314.keyboard.latin.R
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.dialogs.SliderDialog
import kotlin.math.roundToInt

// Preserve the original minute values and the legacy 121 = unlimited sentinel in backups.
internal val clipboardRetentionValues = (1..120).toList() + listOf(720, 1440, 10080, 43200, 121)

@Composable
fun ClipboardRetentionPreference(setting: Setting) {
    val context = LocalContext.current
    val prefs = context.prefs()
    val current = prefs.getInt(setting.key, Defaults.PREF_CLIPBOARD_HISTORY_RETENTION_TIME)
    var showDialog by rememberSaveable { mutableStateOf(false) }
    Preference(setting.title, description = retentionDescription(current), onClick = { showDialog = true })
    fun save(minutes: Int?) {
        prefs.edit { if (minutes == null) remove(setting.key) else putInt(setting.key, minutes) }
        ClipboardDao.getInstance(context)?.clearOldClips(true)
    }
    if (showDialog) SliderDialog(
        onDismissRequest = { showDialog = false },
        initialValue = clipboardRetentionValues.indexOf(current).let { if (it < 0) clipboardRetentionValues.lastIndex else it }.toFloat(),
        range = 0f..clipboardRetentionValues.lastIndex.toFloat(),
        intermediateSteps = clipboardRetentionValues.size - 2,
        positionString = { retentionDescription(clipboardRetentionValues[it.roundToInt()]) },
        onDone = { save(clipboardRetentionValues[it.roundToInt()]) },
        showDefault = true,
        onDefault = { save(null) },
    )
}

@Composable
private fun retentionDescription(minutes: Int): String = when {
    minutes == 121 || minutes <= 0 -> stringResource(R.string.settings_no_limit)
    minutes >= 1440 && minutes % 1440 == 0 -> stringResource(R.string.abbreviation_unit_days, (minutes / 1440).toString())
    minutes >= 60 && minutes % 60 == 0 -> stringResource(R.string.abbreviation_unit_hours, (minutes / 60).toString())
    else -> stringResource(R.string.abbreviation_unit_minutes, minutes.toString())
}
