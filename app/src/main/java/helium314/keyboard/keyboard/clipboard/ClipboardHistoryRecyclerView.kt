// SPDX-License-Identifier: GPL-3.0-only

package helium314.keyboard.keyboard.clipboard

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import helium314.keyboard.latin.ClipboardHistoryManager

class ClipboardHistoryRecyclerView @JvmOverloads constructor(
        context: Context,
        attrs: AttributeSet? = null,
        defStyleAttr: Int = 0
) : RecyclerView(context, attrs, defStyleAttr) {

    var placeholderView: View? = null
    private val clipboardAdapter: ClipboardAdapter? get() = adapter as? ClipboardAdapter
    val historyManager: ClipboardHistoryManager? get() = clipboardAdapter?.clipboardHistoryManager

    internal val swipeCallback = object : ItemTouchHelper.SimpleCallback(
        0,
        ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
    ) {
        override fun onMove(recyclerView: RecyclerView, viewHolder: ViewHolder, target: ViewHolder) = false
        override fun getSwipeDirs(recyclerView: RecyclerView, viewHolder: ViewHolder): Int {
            val currentAdapter = clipboardAdapter ?: return 0
            if (currentAdapter.isPinMode || viewHolder !is ClipboardAdapter.EntryViewHolder)
                return 0 // block swipe for section headers and while managing pins
            val entry = currentAdapter.getEntryAt(viewHolder.absoluteAdapterPosition) ?: return 0
            if (historyManager?.canRemoveById(entry.id) == false)
                return 0 // block swipe for pinned items
            return super.getSwipeDirs(recyclerView, viewHolder)
        }
        override fun getSwipeThreshold(viewHolder: ViewHolder): Float {
            // ItemTouchHelper multiplies threshold by the RecyclerView width, not the item width.
            // Scale by column count so multi-column cards dismiss with a normal swipe (#2903).
            val spanCount = (layoutManager as? StaggeredGridLayoutManager)?.spanCount?.coerceAtLeast(1) ?: 1
            return (0.35f / spanCount).coerceIn(0.15f, 0.35f)
        }
        override fun getSwipeEscapeVelocity(defaultValue: Float) = defaultValue * 0.6f
        override fun onSwiped(viewHolder: ViewHolder, dir: Int) {
            val currentAdapter = clipboardAdapter ?: return
            val entry = currentAdapter.getEntryAt(viewHolder.absoluteAdapterPosition) ?: return
            if (historyManager?.removeEntryById(entry.id) == true) {
                currentAdapter.refreshItems()
            }
        }
    }

    @Suppress("unused")
    private val touchHelper = ItemTouchHelper(swipeCallback).attachToRecyclerView(this)

    private val adapterDataObserver: AdapterDataObserver = object : AdapterDataObserver() {
        override fun onChanged() {
            checkAdapterContentChange()
        }

        override fun onItemRangeChanged(positionStart: Int, itemCount: Int) {
            checkAdapterContentChange()
        }

        override fun onItemRangeInserted(positionStart: Int, itemCount: Int) {
            checkAdapterContentChange()
        }

        override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) {
            checkAdapterContentChange()
        }

        override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) {
            checkAdapterContentChange()
        }
    }

    private fun checkAdapterContentChange() {
        if (placeholderView == null) return
        val adapterIsEmpty = adapter == null || adapter?.itemCount == 0
        if (isVisible && adapterIsEmpty) {
            placeholderView!!.visibility = VISIBLE
            visibility = INVISIBLE
        } else if (isInvisible && !adapterIsEmpty) {
            placeholderView!!.visibility = INVISIBLE
            visibility = VISIBLE
        }
    }

    override fun setAdapter(adapter: Adapter<*>?) {
        this.adapter?.unregisterAdapterDataObserver(adapterDataObserver)
        super.setAdapter(adapter)
        checkAdapterContentChange()
        adapter?.registerAdapterDataObserver(adapterDataObserver)
    }

}
