package helium314.keyboard.latin.utils

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import android.graphics.Rect
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.setFloatingSize

// todo: add a frame around the keyboard (because other people care more about optics than I do)
object FloatingKeyboardUtils {
    private val TAG = this::class.java.simpleName
    private val windowFrame = Rect()
    private var extraHeight = 0f

    // mFloatingHeight does not consider whether the full keyboard body or only the toolbar is shown.
    private val actualFloatingHeight get() =
        if (Settings.getInstance().readShowToolbarOnly() && KeyboardSwitcher.getInstance().wrapperView?.isShown != true) 0
        else Settings.getValues().mFloatingHeight

    private fun updateWindowFrame(view: View) {
        val frame = Rect()
        view.getWindowVisibleDisplayFrame(frame)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            val navBarBottom = ViewCompat.getRootWindowInsets(view)
                ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
            frame.bottom -= navBarBottom
        }
        if (frame.width() > 0 && frame.height() > 0) {
            windowFrame.set(frame)
        }
        extraHeight = getSuggestionStripHeight(view.resources) + getFloatingHandleHeight(view.resources)
    }

    @JvmStatic
    fun setFloating(view: View?) {
        val lp = view?.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        updateWindowFrame(view)
        val sv = Settings.getValues()
        val (x, y) = readPosition(
            view.context,
            windowFrame.right - windowFrame.left - sv.mFloatingWidth,
            windowFrame.bottom - windowFrame.top - extraHeight.toInt() - actualFloatingHeight
        )
        if (DebugFlags.DEBUG_ENABLED)
            Log.d(TAG, "place floating view at $x, $y, width ${sv.mFloatingWidth}, height $actualFloatingHeight")
        ViewLayoutUtils.placeViewAt(view, x, y, sv.mFloatingWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
        view.requestLayout()
        val handleContainer = view.findViewById<View>(R.id.float_handle_container)
        val colors = sv.mColors
        handleContainer?.let { colors.setBackground(it, ColorType.MAIN_BACKGROUND) }
        val resizeHandle = view.findViewById<ImageView>(R.id.resize_handle)?.apply {
            colors.setColor(this, ColorType.KEY_TEXT)
        }
        val dragHandle = view.findViewById<ImageView>(R.id.drag_handle)?.apply {
            colors.setColor(this, ColorType.KEY_TEXT)
        }
        val dockHandle = view.findViewById<ImageView>(R.id.dock_handle)?.apply {
            colors.setColor(this, ColorType.KEY_TEXT)
        }
        if (handleContainer?.isVisible == true)
            return
        handleContainer?.isVisible = true
        dragHandle?.setDragListener(view)
        resizeHandle?.setResizeListener(view, lp)
        dockHandle?.setOnClickListener {
            KeyboardSwitcher.getInstance().setFloatingKeyboardEnabled(false)
            KeyboardSwitcher.getInstance().reloadKeyboard()
        }
    }

    @JvmStatic
    fun disableFloating(view: View?) {
        val lp = view?.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (lp.width == ViewGroup.LayoutParams.MATCH_PARENT) return // not floating
        if (DebugFlags.DEBUG_ENABLED)
            Log.d(TAG, "disable floating view")
        lp.width = ViewGroup.LayoutParams.MATCH_PARENT
        lp.height = ViewGroup.LayoutParams.MATCH_PARENT
        lp.leftMargin = 0
        lp.topMargin = 0
        view.layoutParams = lp
        view.findViewById<View>(R.id.float_handle_container)?.isGone = true
    }

    @JvmStatic
    fun getFloatingHandleHeight(resources: Resources) = resources.getDimension(R.dimen.config_floating_handle_height)

    @JvmStatic
    fun readPosition(context: Context, maxX: Int, maxY: Int): Pair<Int, Int> {
        // got a crash report where max was < 0 -> probably some crap like visibleDisplayFrame size 0
        val maxX = maxX.coerceAtLeast(0)
        val maxY = maxY.coerceAtLeast(0)
        val width = context.resources.displayMetrics.widthPixels
        val x = context.prefs().getInt(Settings.PREF_FLOATING_POS_X_PREFIX + width, width / 2)
        val y = context.prefs().getInt(Settings.PREF_FLOATING_POS_Y_PREFIX + width, context.resources.displayMetrics.heightPixels / 2)
        if (x > maxX || y > maxY)
            savePosition(context, x.coerceIn(0, maxX), y.coerceIn(0, maxY))
        return x.coerceIn(0, maxX) to y.coerceIn(0, maxY)
    }

    private fun savePosition(context: Context, x: Int, y: Int) {
        val width = context.resources.displayMetrics.widthPixels
        context.prefs().edit {
            putInt(Settings.PREF_FLOATING_POS_X_PREFIX + width, x)
            putInt(Settings.PREF_FLOATING_POS_Y_PREFIX + width, y)
        }
    }

    private fun getSuggestionStripHeight(resources: Resources) =
        if (Settings.getValues().mToolbarMode == ToolbarMode.HIDDEN) 0
        else ResourceUtils.getSuggestionStripHeight(resources)

    @SuppressLint("ClickableViewAccessibility")
    private fun View.setDragListener(view: View) {
        var startX = 0f
        var startY = 0f
        var positionX = 0f
        var positionY = 0f
        setOnTouchListener { _, event ->
            val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    updateWindowFrame(view)
                    positionX = lp.leftMargin.toFloat()
                    positionY = lp.topMargin.toFloat()
                    startX = event.rawX
                    startY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startX
                    val dy = event.rawY - startY
                    startX = event.rawX
                    startY = event.rawY
                    val sv = Settings.getValues()
                    val availableWidth = windowFrame.right - windowFrame.left
                    val availableHeight = windowFrame.bottom - windowFrame.top
                    val maxX = (availableWidth - sv.mFloatingWidth).coerceAtLeast(0).toFloat()
                    val maxY = (availableHeight - extraHeight - actualFloatingHeight).coerceAtLeast(0f)
                    positionX = (positionX + dx).coerceIn(0f, maxX)
                    positionY = (positionY + dy).coerceIn(0f, maxY)
                    lp.leftMargin = positionX.toInt()
                    lp.topMargin = positionY.toInt()
                    savePosition(context, lp.leftMargin, lp.topMargin)
                    view.layoutParams = lp // to update immediately
                    true
                }
                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun View.setResizeListener(view: View, lp: ViewGroup.MarginLayoutParams) {
        var startX = 0f
        var startY = 0f
        val scale = 3 / context.resources.displayMetrics.density
        setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    updateWindowFrame(view)
                    startX = event.rawX
                    startY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startX
                    val dy = event.rawY - startY
                    startX = event.rawX
                    startY = event.rawY
                    val availableWidth = windowFrame.right - windowFrame.left
                    val availableHeight = windowFrame.bottom - windowFrame.top
                    val maxWidth = (availableWidth * 0.9f).toInt().coerceAtLeast(1)
                    val maxHeight = ((availableHeight - extraHeight.toInt()).coerceAtLeast(1) * 0.9f).toInt().coerceAtLeast(1)
                    val minWidth = resources.getDimensionPixelSize(R.dimen.config_floating_min_width).coerceAtMost(maxWidth)
                    val minHeight = resources.getDimensionPixelSize(R.dimen.config_floating_min_height).coerceAtMost(maxHeight)
                    val newWidth = (Settings.getValues().mFloatingWidth + dx / scale).toInt().coerceIn(minWidth, maxWidth)
                    val toolbarOnly = actualFloatingHeight == 0
                    val newHeight = if (toolbarOnly) Settings.getValues().mFloatingHeight
                        else (Settings.getValues().mFloatingHeight + dy / scale).toInt().coerceIn(minHeight, maxHeight)
                    // Pull margins inward to stay inside windowFrame instead of squishing below min size (#2725).
                    val maxLeft = (availableWidth - newWidth).coerceAtLeast(0)
                    val effectiveHeight = if (toolbarOnly) 0 else newHeight
                    val maxTop = (availableHeight - extraHeight.toInt() - effectiveHeight).coerceAtLeast(0)
                    val newLeft = lp.leftMargin.coerceIn(0, maxLeft)
                    val newTop = lp.topMargin.coerceIn(0, maxTop)
                    if (newLeft != lp.leftMargin || newTop != lp.topMargin) {
                        lp.leftMargin = newLeft
                        lp.topMargin = newTop
                        savePosition(context, newLeft, newTop)
                        view.layoutParams = lp
                    }
                    setFloatingSize(context, newWidth, newHeight)
                    KeyboardSwitcher.getInstance().reloadKeyboard()
                    // updating window is done in updateFloating, called by reloadKeyboard
                    true
                }
                else -> false
            }
        }
    }
}
