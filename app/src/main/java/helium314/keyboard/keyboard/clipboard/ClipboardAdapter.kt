// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.keyboard.clipboard

import android.annotation.SuppressLint
import android.graphics.Typeface
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.util.TypedValueCompat
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.ClipboardHistoryEntry
import helium314.keyboard.latin.ClipboardHistoryManager
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.applyKeyCornerRadius
import helium314.keyboard.latin.settings.Settings

internal sealed class ClipboardListItem {
    data class SectionHeader(val isPinnedSection: Boolean) : ClipboardListItem()
    data class ClipItem(
        val id: Long,
        val isPinned: Boolean,
        val timeStamp: Long,
        val text: String?,
        val filename: String?,
        val entry: ClipboardHistoryEntry,
    ) : ClipboardListItem()
}

internal fun buildClipboardDisplayItems(
    entries: List<ClipboardHistoryEntry>,
    pinnedFirst: Boolean,
): List<ClipboardListItem> {
    if (entries.isEmpty()) return emptyList()
    val pinned = entries.filter { it.isPinned }
    val recent = entries.filter { !it.isPinned }
    val result = ArrayList<ClipboardListItem>(entries.size + 2)
    fun appendSection(isPinnedSection: Boolean, sectionEntries: List<ClipboardHistoryEntry>) {
        if (sectionEntries.isEmpty()) return
        result.add(ClipboardListItem.SectionHeader(isPinnedSection))
        sectionEntries.forEach { entry ->
            result.add(
                ClipboardListItem.ClipItem(
                    id = entry.id,
                    isPinned = entry.isPinned,
                    timeStamp = entry.timeStamp,
                    text = entry.text,
                    filename = entry.filename,
                    entry = entry,
                )
            )
        }
    }
    if (pinnedFirst) {
        appendSection(true, pinned)
        appendSection(false, recent)
    } else {
        appendSection(false, recent)
        appendSection(true, pinned)
    }
    return result
}

class ClipboardAdapter(
       val clipboardLayoutParams: ClipboardLayoutParams,
       val keyEventListener: OnKeyEventListener
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    var clipboardHistoryManager: ClipboardHistoryManager? = null

    var pinnedIconResId = 0
    var unpinnedIconResId = 0
    var itemBackgroundId = 0
    var itemTypeFace: Typeface? = null
    var itemTextColor = 0
    var itemTextSize = 0f

    var isPinMode: Boolean = false
        private set

    private var items: List<ClipboardListItem> = emptyList()

    fun setPinMode(enabled: Boolean) {
        if (isPinMode == enabled) return
        isPinMode = enabled
        if (items.isNotEmpty()) {
            notifyItemRangeChanged(0, items.size)
        }
    }

    fun refreshItems(pinnedFirst: Boolean = Settings.getValues()?.mClipboardHistoryPinnedFirst != false) {
        val entries = clipboardHistoryManager?.getAllHistoryEntries().orEmpty()
        val oldItems = items
        val newItems = buildClipboardDisplayItems(entries, pinnedFirst)
        if (oldItems.isEmpty() && newItems.isEmpty()) return
        val diffResult = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = oldItems.size
            override fun getNewListSize() = newItems.size

            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                val oldItem = oldItems[oldItemPosition]
                val newItem = newItems[newItemPosition]
                return when {
                    oldItem is ClipboardListItem.SectionHeader && newItem is ClipboardListItem.SectionHeader ->
                        oldItem.isPinnedSection == newItem.isPinnedSection
                    oldItem is ClipboardListItem.ClipItem && newItem is ClipboardListItem.ClipItem ->
                        oldItem.id == newItem.id
                    else -> false
                }
            }

            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                val oldItem = oldItems[oldItemPosition]
                val newItem = newItems[newItemPosition]
                return when {
                    oldItem is ClipboardListItem.SectionHeader && newItem is ClipboardListItem.SectionHeader ->
                        oldItem.isPinnedSection == newItem.isPinnedSection &&
                            (oldItemPosition == 0) == (newItemPosition == 0)
                    oldItem is ClipboardListItem.ClipItem && newItem is ClipboardListItem.ClipItem ->
                        oldItem.isPinned == newItem.isPinned &&
                            oldItem.text == newItem.text &&
                            oldItem.filename == newItem.filename
                    else -> false
                }
            }
        })
        items = newItems
        diffResult.dispatchUpdatesTo(this)
    }

    fun clearItems() {
        val count = items.size
        if (count == 0) return
        items = emptyList()
        notifyItemRangeRemoved(0, count)
    }

    fun getEntryAt(adapterPosition: Int): ClipboardHistoryEntry? =
        (items.getOrNull(adapterPosition) as? ClipboardListItem.ClipItem)?.entry

    fun getAdapterPositionForClipId(clipId: Long): Int =
        items.indexOfFirst { it is ClipboardListItem.ClipItem && it.id == clipId }

    fun getAdapterPositionForDaoIndex(daoIndex: Int): Int {
        val entry = clipboardHistoryManager?.getHistoryEntry(daoIndex) ?: return RecyclerView.NO_POSITION
        return getAdapterPositionForClipId(entry.id)
    }

    override fun getItemViewType(position: Int): Int = when (items[position]) {
        is ClipboardListItem.SectionHeader -> VIEW_TYPE_SECTION_HEADER
        is ClipboardListItem.ClipItem -> VIEW_TYPE_CLIP_ENTRY
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            VIEW_TYPE_SECTION_HEADER -> {
                val view = inflater.inflate(R.layout.clipboard_section_header, parent, false)
                SectionHeaderViewHolder(view)
            }
            else -> {
                val view = inflater.inflate(R.layout.clipboard_entry_key, parent, false)
                EntryViewHolder(view)
            }
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is ClipboardListItem.SectionHeader -> (holder as SectionHeaderViewHolder).bind(item.isPinnedSection, position == 0)
            is ClipboardListItem.ClipItem -> (holder as EntryViewHolder).setContent(item.entry)
        }
    }

    override fun getItemCount() = items.size

    inner class SectionHeaderViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val headerTextView: TextView = view.findViewById(R.id.clipboard_section_header_text)

        init {
            ViewCompat.setAccessibilityHeading(headerTextView, true)
        }

        fun bind(isPinnedSection: Boolean, isFirstSection: Boolean) {
            (itemView.layoutParams as? StaggeredGridLayoutManager.LayoutParams)?.isFullSpan = true
            headerTextView.setText(
                if (isPinnedSection) R.string.clipboard_section_pinned else R.string.clipboard_section_recent
            )
            headerTextView.setTypeface(itemTypeFace, Typeface.BOLD)
            headerTextView.setTextColor(Settings.getValues().mColors.get(ColorType.KEY_HINT_TEXT))
            if (itemTextSize > 0f) {
                headerTextView.setTextSize(TypedValue.COMPLEX_UNIT_PX, itemTextSize * 0.88f)
            }
            val density = headerTextView.resources.displayMetrics.density
            val topPad = ((if (isFirstSection) 4f else 10f) * density).toInt()
            val bottomPad = (4f * density).toInt()
            val sidePad = (6f * density).toInt()
            headerTextView.setPaddingRelative(sidePad, topPad, sidePad, bottomPad)
        }
    }

    inner class EntryViewHolder(
            view: View
    ) : RecyclerView.ViewHolder(view), View.OnClickListener, View.OnTouchListener, View.OnLongClickListener {

        private val pinnedIconView: ImageView
        private val contentTextView: TextView
        private val contentImageView: ImageView

        init {
            view.apply {
                setOnClickListener(this@EntryViewHolder)
                setOnTouchListener(this@EntryViewHolder)
                setOnLongClickListener(this@EntryViewHolder)
                setBackgroundResource(itemBackgroundId)
                isHapticFeedbackEnabled = false
            }
            val settingsValues = Settings.getValues()
            settingsValues.mColors.setBackground(view, ColorType.KEY_BACKGROUND)
            if (settingsValues.mColors.hasKeyBorders
                && settingsValues.mColors.themeStyle != KeyboardTheme.STYLE_HOLO
                && settingsValues.mKeyCornerRadiusPx >= 0f
            ) {
                val pillThresholdPx = TypedValueCompat.dpToPx(100f, view.resources.displayMetrics)
                applyKeyCornerRadius(view.background, settingsValues.mKeyCornerRadiusPx, pillThresholdPx)
            }
            pinnedIconView = view.findViewById<ImageView>(R.id.clipboard_entry_pinned_icon).apply {
                visibility = View.GONE
                setImageResource(pinnedIconResId)
            }
            contentTextView = view.findViewById<TextView>(R.id.clipboard_entry_text_content).apply {
                typeface = itemTypeFace
                setTextColor(itemTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, itemTextSize)
            }
            contentImageView = view.findViewById(R.id.clipboard_entry_image_content)
            clipboardLayoutParams.setItemProperties(view)
        }

        fun setContent(historyEntry: ClipboardHistoryEntry?) {
            if (historyEntry == null) return
            (itemView.layoutParams as? StaggeredGridLayoutManager.LayoutParams)?.isFullSpan = false
            itemView.tag = historyEntry.id
            if (historyEntry.filename != null) {
                historyEntry.setImageAndDescription(contentImageView, contentTextView)
            } else {
                contentImageView.setImageDrawable(null)
                contentTextView.text = historyEntry.text?.take(1000) // truncate displayed text for performance reasons
            }
            val colors = Settings.getValues().mColors
            when {
                historyEntry.isPinned -> {
                    pinnedIconView.visibility = View.VISIBLE
                    pinnedIconView.setImageResource(pinnedIconResId)
                    colors.setColor(pinnedIconView, ColorType.CLIPBOARD_PIN)
                    pinnedIconView.alpha = 1f
                    pinnedIconView.contentDescription = itemView.context.getString(
                        if (isPinMode) R.string.clipboard_unpin_item else R.string.clipboard_pinned
                    )
                }
                isPinMode -> {
                    pinnedIconView.visibility = View.VISIBLE
                    pinnedIconView.setImageResource(if (unpinnedIconResId != 0) unpinnedIconResId else pinnedIconResId)
                    colors.setColor(pinnedIconView, ColorType.KEY_HINT_TEXT)
                    pinnedIconView.alpha = 0.7f
                    pinnedIconView.contentDescription = itemView.context.getString(R.string.clipboard_pin_item)
                }
                else -> {
                    pinnedIconView.visibility = View.GONE
                }
            }
            contentImageView.visibility = if (historyEntry.filename != null) View.VISIBLE else View.GONE
            contentTextView.visibility = if (contentTextView.text.isNullOrEmpty()) View.GONE else View.VISIBLE
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(view: View, event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                (view.tag as? Long)?.let { keyEventListener.onKeyDown(it) }
            }
            return false
        }

        override fun onClick(view: View) {
            val clipId = view.tag as? Long ?: return
            keyEventListener.onKeyUp(clipId)
        }

        override fun onLongClick(view: View): Boolean {
            val clipId = view.tag as? Long ?: return false
            AudioAndHapticFeedbackManager.getInstance()
                .performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, view, HapticEvent.KEY_LONG_PRESS)
            clipboardHistoryManager?.toggleClipPinned(clipId)
            return true
        }
    }

    companion object {
        internal const val VIEW_TYPE_SECTION_HEADER = 0
        internal const val VIEW_TYPE_CLIP_ENTRY = 1
    }
}
