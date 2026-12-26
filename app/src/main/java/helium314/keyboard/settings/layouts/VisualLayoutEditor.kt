// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.layouts

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.LayoutType
import helium314.keyboard.settings.contentTextDirectionStyle
import kotlin.math.abs

private const val MAX_UNDO_STATES = 50
private const val MAX_ROWS = 8
private const val MAX_KEYS_PER_ROW = 20

private val WIDTH_PRESETS: List<Pair<Float, String>> = listOf(
    0.10f to "0.10",
    0.12f to "0.12",
    0.15f to "0.15",
    0.20f to "0.20",
    0.25f to "0.25",
)

private enum class EditorMode { VISUAL, JSON }

@Composable
fun VisualLayoutEditorDialog(
    onDismissRequest: () -> Unit,
    layoutType: LayoutType,
    initialDisplayName: String,
    initialContent: String,
    canEditName: Boolean,
    checkNameValid: (String) -> Boolean,
    onSave: (displayName: String, content: String) -> Unit,
) {
    val ctx = LocalContext.current
    val initialParse = remember(layoutType, initialContent) {
        VisualLayoutCodec.parse(initialContent, layoutType)
    }
    val initialSuccess = initialParse as? VisualLayoutParseResult.Success
    val initialFailure = initialParse as? VisualLayoutParseResult.Failure

    var mode by remember {
        mutableStateOf(if (initialSuccess != null) EditorMode.VISUAL else EditorMode.JSON)
    }
    var visualLayout by remember { mutableStateOf(initialSuccess?.layout) }
    var rawText by remember { mutableStateOf(initialContent) }
    var visualDirty by remember { mutableStateOf(false) }
    var parseError by remember { mutableStateOf(initialFailure?.errorMessage) }
    var displayName by remember(initialDisplayName) { mutableStateOf(TextFieldValue(initialDisplayName)) }
    val nameValid = displayName.text.isNotBlank() && checkNameValid(displayName.text)

    var undoStack by remember { mutableStateOf<List<VisualLayout>>(emptyList()) }
    var redoStack by remember { mutableStateOf<List<VisualLayout>>(emptyList()) }
    var selectedRowIdx by remember { mutableStateOf(0) }
    var selectedKeyIdx by remember { mutableStateOf(0) }
    var previewShift by remember { mutableStateOf(false) }
    var boardState by remember { mutableStateOf(VisualBoardState.ALPHABET) }
    var selectedCategory by remember { mutableStateOf(SpecialKeyCategory.MODIFIERS) }
    var popupInput by remember { mutableStateOf("") }

    val rows = visualLayout?.rows.orEmpty()
    val rowIdx = if (rows.isEmpty()) 0 else selectedRowIdx.coerceIn(0, rows.lastIndex)
    val selectedRow = rows.getOrNull(rowIdx)
    val keyIdx = if (selectedRow.isNullOrEmpty()) 0 else selectedKeyIdx.coerceIn(0, selectedRow.lastIndex)
    val selectedKey = selectedRow?.getOrNull(keyIdx)

    LaunchedEffect(rowIdx, keyIdx) {
        if (selectedRowIdx != rowIdx) selectedRowIdx = rowIdx
        if (selectedKeyIdx != keyIdx) selectedKeyIdx = keyIdx
    }

    fun applyLayoutChange(newLayout: VisualLayout) {
        visualLayout?.let { previous ->
            undoStack = (undoStack + previous).takeLast(MAX_UNDO_STATES)
        }
        redoStack = emptyList()
        visualLayout = newLayout
        rawText = VisualLayoutCodec.serialize(newLayout)
        visualDirty = true
        parseError = null
    }

    fun updateSelectedKey(newKey: VisualKey) {
        val layout = visualLayout ?: return
        val row = layout.rows.getOrNull(rowIdx) ?: return
        if (keyIdx !in row.indices) return
        val newRows = layout.rows.toMutableList()
        val newRow = row.toMutableList()
        newRow[keyIdx] = newKey
        newRows[rowIdx] = newRow
        applyLayoutChange(layout.copy(rows = newRows))
    }

    fun moveSelectedKey(delta: Int) {
        val layout = visualLayout ?: return
        val row = layout.rows.getOrNull(rowIdx) ?: return
        val target = keyIdx + delta
        if (keyIdx !in row.indices || target !in row.indices) return
        val newRow = row.toMutableList()
        val moved = newRow.removeAt(keyIdx)
        newRow.add(target, moved)
        val newRows = layout.rows.toMutableList().apply { set(rowIdx, newRow) }
        applyLayoutChange(layout.copy(rows = newRows))
        selectedKeyIdx = target
    }

    fun insertKeyAfterSelected(newKey: VisualKey) {
        val layout = visualLayout ?: return
        val row = layout.rows.getOrNull(rowIdx) ?: return
        if (keyIdx !in row.indices || row.size >= MAX_KEYS_PER_ROW) return
        val insertAt = keyIdx + 1
        val newRow = row.toMutableList().apply { add(insertAt, newKey) }
        val newRows = layout.rows.toMutableList().apply { set(rowIdx, newRow) }
        applyLayoutChange(layout.copy(rows = newRows))
        selectedKeyIdx = insertAt
    }

    fun deleteSelectedKey() {
        val layout = visualLayout ?: return
        val row = layout.rows.getOrNull(rowIdx) ?: return
        if (keyIdx !in row.indices || row.size <= 1) return
        val newRow = row.toMutableList().apply { removeAt(keyIdx) }
        val newRows = layout.rows.toMutableList().apply { set(rowIdx, newRow) }
        applyLayoutChange(layout.copy(rows = newRows))
        selectedKeyIdx = keyIdx.coerceAtMost(newRow.lastIndex)
    }

    fun appendRow() {
        val layout = visualLayout ?: return
        if (layout.rows.size >= MAX_ROWS) return
        val newRow = listOf(VisualKey(id = newVisualKeyId(), label = "a"))
        val newRows = layout.rows + listOf(newRow)
        applyLayoutChange(layout.copy(rows = newRows))
        selectedRowIdx = newRows.lastIndex
        selectedKeyIdx = 0
    }

    fun deleteSelectedRow() {
        val layout = visualLayout ?: return
        if (layout.rows.size <= 1 || rowIdx !in layout.rows.indices) return
        val newRows = layout.rows.toMutableList().apply { removeAt(rowIdx) }
        applyLayoutChange(layout.copy(rows = newRows))
        selectedRowIdx = rowIdx.coerceAtMost(newRows.lastIndex)
        selectedKeyIdx = 0
    }

    fun undo() {
        val previous = undoStack.lastOrNull() ?: return
        val current = visualLayout ?: return
        undoStack = undoStack.dropLast(1)
        redoStack = (redoStack + current).takeLast(MAX_UNDO_STATES)
        visualLayout = previous
        rawText = VisualLayoutCodec.serialize(previous)
        visualDirty = true
        parseError = null
    }

    fun redo() {
        val next = redoStack.lastOrNull() ?: return
        val current = visualLayout ?: return
        redoStack = redoStack.dropLast(1)
        undoStack = (undoStack + current).takeLast(MAX_UNDO_STATES)
        visualLayout = next
        rawText = VisualLayoutCodec.serialize(next)
        visualDirty = true
        parseError = null
    }

    val currentLayout = visualLayout
    val currentSerializedText = if (
        mode == EditorMode.VISUAL && currentLayout != null && (visualDirty || rawText.isBlank())
    ) {
        VisualLayoutCodec.serialize(currentLayout)
    } else {
        rawText
    }
    val (contentValid, validationError) = remember(currentSerializedText, ctx) {
        VisualLayoutCodec.validate(currentSerializedText, ctx)
    }

    val bannerText = when {
        mode == EditorMode.JSON && parseError != null ->
            stringResource(R.string.layout_builder_fix_json_first) + "\n" + parseError.orEmpty()
        !contentValid -> validationError ?: stringResource(R.string.layout_error, "")
        canEditName && !nameValid -> stringResource(R.string.name_invalid)
        else -> null
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
            dismissOnBackPress = true,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .imePadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(onClick = onDismissRequest) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.spoken_description_action_previous),
                        )
                    }
                    if (canEditName) {
                        OutlinedTextField(
                            value = displayName,
                            onValueChange = { displayName = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            label = { Text(stringResource(R.string.layout_builder_name)) },
                            isError = !nameValid,
                            textStyle = contentTextDirectionStyle,
                        )
                    } else {
                        Text(
                            text = initialDisplayName,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = {
                        val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("KeliBoard layout", currentSerializedText))
                        Toast.makeText(ctx, R.string.layout_builder_copied, Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_share),
                            contentDescription = stringResource(R.string.layout_builder_copy_json),
                        )
                    }
                    Button(
                        onClick = {
                            onSave(displayName.text, currentSerializedText)
                            onDismissRequest()
                        },
                        enabled = contentValid && nameValid,
                    ) {
                        Text(stringResource(R.string.save))
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = mode == EditorMode.VISUAL,
                        onClick = {
                            if (mode != EditorMode.VISUAL) {
                                when (val result = VisualLayoutCodec.parse(rawText, layoutType)) {
                                    is VisualLayoutParseResult.Success -> {
                                        visualLayout = result.layout
                                        visualDirty = false
                                        parseError = null
                                        undoStack = emptyList()
                                        redoStack = emptyList()
                                        selectedRowIdx = 0
                                        selectedKeyIdx = 0
                                        mode = EditorMode.VISUAL
                                    }
                                    is VisualLayoutParseResult.Failure -> {
                                        parseError = result.errorMessage
                                    }
                                }
                            }
                        },
                        label = { Text(stringResource(R.string.layout_builder_visual)) },
                    )
                    FilterChip(
                        selected = mode == EditorMode.JSON,
                        onClick = {
                            if (mode != EditorMode.JSON) {
                                val layout = visualLayout
                                if (visualDirty && layout != null) {
                                    rawText = VisualLayoutCodec.serialize(layout)
                                }
                                parseError = null
                                mode = EditorMode.JSON
                            }
                        },
                        label = { Text(stringResource(R.string.layout_builder_json)) },
                    )
                    if (mode == EditorMode.VISUAL) {
                        IconButton(
                            onClick = { undo() },
                            enabled = undoStack.isNotEmpty(),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_undo),
                                contentDescription = stringResource(R.string.layout_builder_undo),
                            )
                        }
                        IconButton(
                            onClick = { redo() },
                            enabled = redoStack.isNotEmpty(),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_redo),
                                contentDescription = stringResource(R.string.layout_builder_redo),
                            )
                        }
                        FilterChip(
                            selected = previewShift,
                            onClick = { previewShift = !previewShift },
                            label = { Text(stringResource(R.string.layout_builder_preview_shift)) },
                        )
                        if (layoutType == LayoutType.FUNCTIONAL) {
                            FilterChip(
                                selected = boardState == VisualBoardState.ALPHABET,
                                onClick = { boardState = VisualBoardState.ALPHABET },
                                label = { Text(stringResource(R.string.layout_builder_board_alphabet)) },
                            )
                            FilterChip(
                                selected = boardState == VisualBoardState.SYMBOLS,
                                onClick = { boardState = VisualBoardState.SYMBOLS },
                                label = { Text(stringResource(R.string.layout_builder_board_symbols)) },
                            )
                            FilterChip(
                                selected = boardState == VisualBoardState.DPAD,
                                onClick = { boardState = VisualBoardState.DPAD },
                                label = { Text(stringResource(R.string.layout_builder_board_dpad)) },
                            )
                        }
                    } else {
                        TextButton(onClick = {
                            when (val result = VisualLayoutCodec.parse(rawText, layoutType)) {
                                is VisualLayoutParseResult.Success -> {
                                    rawText = VisualLayoutCodec.serialize(result.layout)
                                    parseError = null
                                }
                                is VisualLayoutParseResult.Failure -> {
                                    parseError = result.errorMessage
                                }
                            }
                        }) {
                            Text(stringResource(R.string.layout_builder_format_json))
                        }
                    }
                }

                if (bannerText != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                    ) {
                        Text(
                            text = bannerText,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                if (mode == EditorMode.VISUAL) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        KeyboardCanvas(
                            rows = rows,
                            selectedRowIdx = rowIdx,
                            selectedKeyIdx = keyIdx,
                            previewShift = previewShift,
                            boardState = boardState,
                            dimHiddenKeys = layoutType == LayoutType.FUNCTIONAL,
                            onSelect = { rowIndex, keyIndex ->
                                selectedRowIdx = rowIndex
                                selectedKeyIdx = keyIndex
                            },
                        )

                        val canAddKeyToSelectedRow = selectedRow != null && selectedRow.size < MAX_KEYS_PER_ROW
                        ManipulationStrip(
                            canMoveLeft = selectedKey != null && keyIdx > 0,
                            canMoveRight = selectedRow != null && keyIdx < selectedRow.lastIndex,
                            canAddKey = canAddKeyToSelectedRow,
                            canDuplicateKey = selectedKey != null && canAddKeyToSelectedRow,
                            canDeleteKey = selectedRow != null && selectedRow.size > 1,
                            canAddRow = rows.size < MAX_ROWS,
                            canDeleteRow = rows.size > 1,
                            onMoveLeft = { moveSelectedKey(-1) },
                            onMoveRight = { moveSelectedKey(1) },
                            onAddKey = { insertKeyAfterSelected(VisualKey(id = newVisualKeyId(), label = "a")) },
                            onDuplicateKey = {
                                selectedKey?.let { key ->
                                    insertKeyAfterSelected(key.copy(id = newVisualKeyId()))
                                }
                            },
                            onDeleteKey = { deleteSelectedKey() },
                            onAddRow = { appendRow() },
                            onDeleteRow = { deleteSelectedRow() },
                        )

                        val selectedKeyValue = selectedKey
                        if (selectedKeyValue != null) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (selectedKeyValue.hasComplexRawNode) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.layout_builder_complex_key_hint),
                                            modifier = Modifier.padding(10.dp),
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }

                                Text(
                                    text = stringResource(R.string.layout_builder_special_keys),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    SpecialKeyCategory.entries.forEach { category ->
                                        FilterChip(
                                            selected = selectedCategory == category,
                                            onClick = { selectedCategory = category },
                                            label = { Text(stringResource(categoryLabelRes(category))) },
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    VISUAL_SPECIAL_KEYS
                                        .filter { it.category == selectedCategory }
                                        .forEach { preset ->
                                            AssistChip(
                                                onClick = {
                                                    updateSelectedKey(
                                                        selectedKeyValue.edited(
                                                            label = preset.label,
                                                            code = preset.code,
                                                            style = preset.style,
                                                            width = if (preset.width != 0f) preset.width else selectedKeyValue.width,
                                                        )
                                                    )
                                                },
                                                label = { Text(preset.displayLabel) },
                                            )
                                        }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedTextField(
                                        value = selectedKeyValue.label,
                                        onValueChange = { newValue ->
                                            val truncated = newValue.take(20)
                                            updateSelectedKey(
                                                selectedKeyValue.edited(
                                                    label = truncated,
                                                    code = 0,
                                                    style = if (
                                                        selectedKeyValue.style == VisualKeyStyle.PLACEHOLDER &&
                                                        newValue.isNotEmpty()
                                                    ) {
                                                        VisualKeyStyle.AUTO
                                                    } else {
                                                        selectedKeyValue.style
                                                    },
                                                )
                                            )
                                        },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                        label = { Text(stringResource(R.string.layout_builder_label)) },
                                        textStyle = contentTextDirectionStyle,
                                    )
                                    OutlinedTextField(
                                        value = selectedKeyValue.shiftedLabel,
                                        onValueChange = { newValue ->
                                            updateSelectedKey(
                                                selectedKeyValue.edited(
                                                    shiftedLabel = newValue.take(20),
                                                )
                                            )
                                        },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                        label = { Text(stringResource(R.string.layout_builder_shifted_label)) },
                                        textStyle = contentTextDirectionStyle,
                                    )
                                }

                                Text(
                                    text = stringResource(R.string.layout_builder_popups),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                if (selectedKeyValue.popups.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        selectedKeyValue.popups.forEachIndexed { index, popup ->
                                            InputChip(
                                                selected = false,
                                                onClick = {
                                                    val newPopups = selectedKeyValue.popups.toMutableList()
                                                        .apply { removeAt(index) }
                                                    updateSelectedKey(
                                                        selectedKeyValue.edited(popups = newPopups)
                                                    )
                                                },
                                                label = { Text(popup) },
                                                trailingIcon = {
                                                    Icon(
                                                        painter = painterResource(R.drawable.ic_close),
                                                        contentDescription = stringResource(R.string.remove),
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                },
                                            )
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    OutlinedTextField(
                                        value = popupInput,
                                        onValueChange = { popupInput = it },
                                        modifier = Modifier.weight(1f),
                                        singleLine = true,
                                        label = { Text(stringResource(R.string.layout_builder_popup_hint)) },
                                        textStyle = contentTextDirectionStyle,
                                    )
                                    IconButton(onClick = {
                                        val tokens = popupInput
                                            .split(Regex("\\s+"))
                                            .filter { it.isNotEmpty() }
                                            .map { it.take(10) }
                                        if (tokens.isNotEmpty()) {
                                            val newPopups = (selectedKeyValue.popups + tokens).take(20)
                                            updateSelectedKey(
                                                selectedKeyValue.edited(popups = newPopups)
                                            )
                                            popupInput = ""
                                        }
                                    }) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_plus),
                                            contentDescription = stringResource(R.string.layout_builder_popups),
                                        )
                                    }
                                }

                                Text(
                                    text = stringResource(R.string.layout_builder_style),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    VisualKeyStyle.entries.forEach { style ->
                                        FilterChip(
                                            selected = selectedKeyValue.style == style,
                                            onClick = {
                                                updateSelectedKey(selectedKeyValue.edited(style = style))
                                            },
                                            label = { Text(stringResource(styleLabelRes(style))) },
                                        )
                                    }
                                }

                                Text(
                                    text = stringResource(R.string.layout_builder_width),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    FilterChip(
                                        selected = abs(selectedKeyValue.width) < 0.001f,
                                        onClick = {
                                            updateSelectedKey(selectedKeyValue.edited(width = 0f))
                                        },
                                        label = { Text(stringResource(R.string.layout_builder_width_auto)) },
                                    )
                                    WIDTH_PRESETS.forEach { (width, widthLabel) ->
                                        FilterChip(
                                            selected = abs(selectedKeyValue.width - width) < 0.001f,
                                            onClick = {
                                                updateSelectedKey(selectedKeyValue.edited(width = width))
                                            },
                                            label = { Text(widthLabel) },
                                        )
                                    }
                                    FilterChip(
                                        selected = selectedKeyValue.width < 0f,
                                        onClick = {
                                            updateSelectedKey(selectedKeyValue.edited(width = -1f))
                                        },
                                        label = { Text(stringResource(R.string.layout_builder_width_fill)) },
                                    )
                                }

                                Text(
                                    text = stringResource(R.string.layout_builder_visibility),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    VisualVisibilityRule.entries.forEach { rule ->
                                        FilterChip(
                                            selected = selectedKeyValue.visibility == rule,
                                            onClick = {
                                                updateSelectedKey(
                                                    selectedKeyValue.edited(visibility = rule)
                                                )
                                            },
                                            label = { Text(stringResource(visibilityLabelRes(rule))) },
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        OutlinedTextField(
                            value = rawText,
                            onValueChange = {
                                rawText = it
                                parseError = null
                            },
                            modifier = Modifier.fillMaxSize(),
                            textStyle = contentTextDirectionStyle.copy(fontFamily = FontFamily.Monospace),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyboardCanvas(
    rows: List<List<VisualKey>>,
    selectedRowIdx: Int,
    selectedKeyIdx: Int,
    previewShift: Boolean,
    boardState: VisualBoardState,
    dimHiddenKeys: Boolean,
    onSelect: (rowIndex: Int, keyIndex: Int) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            rows.forEachIndexed { rowIndex, row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    row.forEachIndexed { keyIndex, key ->
                        KeyCap(
                            key = key,
                            selected = rowIndex == selectedRowIdx && keyIndex == selectedKeyIdx,
                            visible = !dimHiddenKeys || key.isVisibleIn(boardState),
                            previewShift = previewShift,
                            modifier = Modifier
                                .weight(key.previewWeight())
                                .height(44.dp),
                            onClick = { onSelect(rowIndex, keyIndex) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyCap(
    key: VisualKey,
    selected: Boolean,
    visible: Boolean,
    previewShift: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val effectiveStyle = when {
        key.style != VisualKeyStyle.AUTO -> key.style
        else -> when (key.label) {
            "action" -> VisualKeyStyle.ACTION
            "space" -> VisualKeyStyle.SPACE
            "shift", "delete", "symbol_alpha", "symbol", "alpha", "ctrl", "alt", "fn", "meta",
            "esc", "tab", "dpad", "numpad", "language_switch", "emoji", "voice", "clipboard",
            "settings", "comma", "period", "com" -> VisualKeyStyle.FUNCTION
            else -> VisualKeyStyle.NORMAL
        }
    }
    val (backgroundColor, contentColor) = when (effectiveStyle) {
        VisualKeyStyle.AUTO, VisualKeyStyle.NORMAL -> colors.surfaceContainerHigh to colors.onSurface
        VisualKeyStyle.FUNCTION -> colors.secondaryContainer to colors.onSecondaryContainer
        VisualKeyStyle.ACTION -> colors.primary to colors.onPrimary
        VisualKeyStyle.SPACE -> colors.surfaceContainerHighest to colors.onSurface
        VisualKeyStyle.PLACEHOLDER -> colors.surfaceVariant.copy(alpha = 0.6f) to colors.onSurfaceVariant
    }
    val badge = key.displayBadge(previewShift)
    val hint = if (previewShift && key.shiftedLabel.isNotBlank()) {
        key.displayBadge(false)
    } else {
        key.shiftedLabel.ifBlank { key.popups.firstOrNull().orEmpty() }
    }
    Surface(
        onClick = onClick,
        modifier = modifier.alpha(if (visible) 1f else 0.35f),
        shape = RoundedCornerShape(8.dp),
        color = backgroundColor,
        contentColor = contentColor,
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Text(
                text = badge,
                modifier = Modifier.align(Alignment.Center),
                color = contentColor,
                fontSize = when {
                    badge.length >= 4 -> 10.sp
                    badge.length == 3 -> 11.sp
                    else -> 14.sp
                },
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (hint.isNotEmpty() && hint != badge) {
                Text(
                    text = hint,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 2.dp, end = 4.dp),
                    color = contentColor.copy(alpha = 0.7f),
                    fontSize = 8.sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun ManipulationStrip(
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    canAddKey: Boolean,
    canDuplicateKey: Boolean,
    canDeleteKey: Boolean,
    canAddRow: Boolean,
    canDeleteRow: Boolean,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onAddKey: () -> Unit,
    onDuplicateKey: () -> Unit,
    onDeleteKey: () -> Unit,
    onAddRow: () -> Unit,
    onDeleteRow: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onMoveLeft, enabled = canMoveLeft) {
            Icon(
                painter = painterResource(R.drawable.ic_arrow_left),
                contentDescription = stringResource(R.string.layout_builder_move_left),
            )
        }
        IconButton(onClick = onMoveRight, enabled = canMoveRight) {
            Icon(
                painter = painterResource(R.drawable.ic_arrow_left),
                contentDescription = stringResource(R.string.layout_builder_move_right),
                modifier = Modifier.rotate(180f),
            )
        }
        TextButton(onClick = onAddKey, enabled = canAddKey) {
            Text(stringResource(R.string.layout_builder_add_key))
        }
        TextButton(onClick = onDuplicateKey, enabled = canDuplicateKey) {
            Text(stringResource(R.string.layout_builder_duplicate_key))
        }
        IconButton(onClick = onDeleteKey, enabled = canDeleteKey) {
            Icon(
                painter = painterResource(R.drawable.ic_bin),
                contentDescription = stringResource(R.string.remove),
            )
        }
        TextButton(onClick = onAddRow, enabled = canAddRow) {
            Text(stringResource(R.string.layout_builder_add_row))
        }
        TextButton(onClick = onDeleteRow, enabled = canDeleteRow) {
            Text(stringResource(R.string.layout_builder_delete_row))
        }
    }
}

private fun categoryLabelRes(category: SpecialKeyCategory): Int = when (category) {
    SpecialKeyCategory.MODIFIERS -> R.string.layout_builder_cat_modifiers
    SpecialKeyCategory.NAVIGATION -> R.string.layout_builder_cat_navigation
    SpecialKeyCategory.ACTIONS -> R.string.layout_builder_cat_actions
    SpecialKeyCategory.SYMBOLS_AND_TOOLS -> R.string.layout_builder_cat_tools
}

private fun styleLabelRes(style: VisualKeyStyle): Int = when (style) {
    VisualKeyStyle.AUTO -> R.string.layout_builder_style_auto
    VisualKeyStyle.NORMAL -> R.string.layout_builder_style_normal
    VisualKeyStyle.FUNCTION -> R.string.layout_builder_style_function
    VisualKeyStyle.SPACE -> R.string.layout_builder_style_space
    VisualKeyStyle.ACTION -> R.string.layout_builder_style_action
    VisualKeyStyle.PLACEHOLDER -> R.string.layout_builder_style_placeholder
}

private fun visibilityLabelRes(rule: VisualVisibilityRule): Int = when (rule) {
    VisualVisibilityRule.ALWAYS -> R.string.layout_builder_vis_always
    VisualVisibilityRule.ALPHABET -> R.string.layout_builder_vis_alphabet
    VisualVisibilityRule.SYMBOLS -> R.string.layout_builder_vis_symbols
    VisualVisibilityRule.ALPHABET_AND_SYMBOLS -> R.string.layout_builder_vis_alpha_sym
    VisualVisibilityRule.DPAD -> R.string.layout_builder_vis_dpad
    VisualVisibilityRule.LANGUAGE_KEY_ENABLED -> R.string.layout_builder_vis_lang
    VisualVisibilityRule.EMOJI_KEY_ENABLED -> R.string.layout_builder_vis_emoji
    VisualVisibilityRule.NUMPAD_KEY_ENABLED -> R.string.layout_builder_vis_numpad
    VisualVisibilityRule.DPAD_KEY_ENABLED -> R.string.layout_builder_vis_dpad_key
}
