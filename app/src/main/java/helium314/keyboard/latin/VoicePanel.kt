// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import androidx.core.graphics.ColorUtils
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import java.util.Locale

internal class VoicePanel(
    ctx: Context, models: List<VoicePack>, current: VoicePack?,
    choose: (VoicePack) -> Unit, start: () -> Unit, stop: () -> Unit, cancel: () -> Unit,
    settings: () -> Unit, delete: () -> Unit
) : FrameLayout(ctx) {
    private val colors = Settings.getValues().mColors
    private val bg = colors.get(ColorType.MAIN_BACKGROUND) or Color.BLACK
    private val ink = colors.get(ColorType.KEY_TEXT)
    private val accent = colors.get(ColorType.ACTION_KEY_BACKGROUND).takeIf {
        ColorUtils.calculateContrast(it, bg) > 2.5
    } ?: if (ColorUtils.calculateLuminance(bg) < .4) 0xffa3ceff.toInt() else 0xff185abc.toInt()
    private val onAccent = if (ColorUtils.calculateLuminance(accent) > .35) 0xff102b46.toInt() else Color.WHITE
    private val soft = ColorUtils.blendARGB(bg, ink, .085f)
    private val secondary = ColorUtils.blendARGB(bg, ink, .75f)
    private fun dp(v: Int) = (v * resources.displayMetrics.density + .5f).toInt()
    private fun shape(color: Int) = GradientDrawable().apply {
        cornerRadius = dp(80).toFloat()
        setColor(color)
    }
    private fun View.action(color: Int = Color.TRANSPARENT, block: () -> Unit) {
        background = RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink, 40)),
            shape(color), shape(Color.WHITE))
        isFocusable = true
        setOnClickListener { block() }
    }
    private fun icon(res: Int, label: Int, block: () -> Unit) = ImageButton(context).apply {
        setImageResource(res)
        setColorFilter(ink)
        contentDescription = context.getString(label)
        action(block = block)
        setPadding(0, 0, 0, 0)
    }
    private fun text(size: Float, color: Int) = TextView(context).apply {
        gravity = Gravity.CENTER
        textSize = size
        setTextColor(color)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
    }
    private val status = text(16f, ink)
    private val title = text(14f, ink)
    private val subtitle = text(12f, secondary)
    private val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val chooser = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val halo = View(ctx).apply { background = shape(ColorUtils.blendARGB(bg, accent, .22f)) }
    private val mic = ImageButton(ctx)
    private val loading = ProgressBar(ctx).apply {
        indeterminateTintList = ColorStateList.valueOf(accent)
        visibility = GONE
    }
    private val backspace = icon(R.drawable.sym_keyboard_delete_lxx, R.string.label_delete_key, delete)
    private val gear = icon(R.drawable.sym_keyboard_settings_lxx, R.string.dictate_settings, settings)
    private val rows = mutableMapOf<VoicePack,TextView>()
    private var recording = false
    private var since = 0L
    private var limit = 28
    private fun time() {
        if (!recording) return
        val elapsed = ((SystemClock.elapsedRealtime() - since) / 1000).toInt()
        subtitle.text = String.format(Locale.ROOT, "%02d:%02d  /  %02d:%02d",
            elapsed / 60, elapsed % 60, limit / 60, limit % 60)
        postDelayed({ if (isAttachedToWindow) time() }, 250)
    }
    fun level(value: Float) {
        if (!recording) return
        val scale = 1.12f + .26f * kotlin.math.sqrt(value.coerceIn(0f, 1f))
        halo.animate().scaleX(scale).scaleY(scale).setDuration(105).start()
    }
    private fun ready(pack: VoicePack?) {
        limit = if (pack == null || pack.engine == Engine.STREAM) 60 else 28
        title.text = pack?.title ?: context.getString(R.string.voice_system)
        status.setText(R.string.dictate_ready)
        subtitle.setText(when (pack?.engine) {
            null -> R.string.voice_system
            Engine.STREAM -> R.string.dictate_live
            else -> R.string.dictate_offline
        })
        rows.forEach { (model, row) ->
            row.setTextColor(if (model == pack) accent else ink)
            row.isSelected = model == pack
            row.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null,
                if (model == pack) context.getDrawable(R.drawable.sym_keyboard_done_lxx)?.mutate()?.apply { setTint(accent) } else null, null)
        }
    }
    fun busy(processing: Boolean) {
        recording = false
        title.isEnabled = false
        backspace.isEnabled = false
        gear.isEnabled = false
        backspace.alpha = .32f
        gear.alpha = .32f
        mic.visibility = INVISIBLE
        halo.visibility = INVISIBLE
        loading.visibility = VISIBLE
        status.setText(if (processing) R.string.voice_processing else R.string.voice_loading)
    }
    fun listening() {
        recording = true
        since = SystemClock.elapsedRealtime()
        status.setText(R.string.dictate_speak)
        loading.visibility = GONE
        mic.visibility = VISIBLE
        halo.visibility = VISIBLE
        mic.setImageResource(R.drawable.sym_keyboard_done_lxx)
        mic.contentDescription = context.getString(R.string.voice_done)
        time()
    }
    fun partial(value: String) {
        if (recording) status.text = value
    }
    private fun line() = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), 0, dp(4), 0)
    }
    private fun LinearLayout.center(view: View) =
        addView(view, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
    private fun LinearLayout.side(view: View) = addView(view, dp(48), MATCH_PARENT)
    private fun closeMenu() { chooser.visibility = GONE; body.visibility = VISIBLE }
    init {
        isClickable = true
        setBackgroundColor(bg)
        val header = line()
        header.side(icon(R.drawable.ic_close, android.R.string.cancel, cancel))
        header.center(status)
        header.side(gear)
        body.addView(header, MATCH_PARENT, dp(48))
        val stage = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val circle = FrameLayout(ctx)
        mic.action(accent) { if (recording) stop() else start() }
        mic.setImageResource(R.drawable.sym_keyboard_voice_lxx)
        mic.scaleType = ImageView.ScaleType.FIT_CENTER
        mic.setColorFilter(onAccent)
        mic.contentDescription = context.getString(R.string.dictate_start)
        halo.visibility = INVISIBLE
        circle.addView(halo, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        circle.addView(mic, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        circle.addView(loading, LayoutParams(dp(36), dp(36), Gravity.CENTER))
        circle.clipChildren = false
        stage.clipChildren = false
        stage.addView(circle, LinearLayout.LayoutParams(dp(1), dp(1)))
        stage.addView(subtitle, LinearLayout.LayoutParams(MATCH_PARENT, dp(22)).apply { topMargin = dp(10) })
        stage.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val side = (stage.height - dp(52)).coerceIn(dp(44), dp(80))
            subtitle.visibility = if (stage.height < dp(90)) GONE else VISIBLE
            if (circle.layoutParams.width != side) {
                circle.layoutParams = LinearLayout.LayoutParams(side, side)
                val pad = side / 4
                mic.setPadding(pad, pad, pad, pad)
            }
        }
        body.addView(stage, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        val footer = line()
        footer.side(icon(R.drawable.voice_keyboard, R.string.dictate_keyboard, cancel))
        val selector = FrameLayout(ctx)
        if (models.size > 1) {
            title.action(soft) { body.visibility = GONE; chooser.visibility = VISIBLE }
            title.compoundDrawablePadding = dp(4)
            title.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null,
                ctx.getDrawable(R.drawable.voice_chevron)?.mutate()?.apply { setTint(ink) }, null)
        }
        title.setPadding(dp(14), 0, dp(10), 0)
        selector.addView(title, LayoutParams(WRAP_CONTENT, dp(36), Gravity.CENTER))
        footer.center(selector)
        footer.side(backspace)
        body.addView(footer, MATCH_PARENT, dp(52))
        addView(body, MATCH_PARENT, MATCH_PARENT)
        val top = line()
        top.side(icon(R.drawable.ic_arrow_back, android.R.string.cancel, ::closeMenu))
        top.center(text(16f, ink).apply { setText(R.string.voice_model) })
        top.side(View(ctx))
        chooser.addView(top, MATCH_PARENT, dp(48))
        val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        for (pack in models) {
            val row = text(15f, ink).apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                text = pack.title
                action { choose(pack); ready(pack); closeMenu() }
                setPadding(dp(22), 0, dp(22), 0)
            }
            rows[pack] = row
            list.addView(row, MATCH_PARENT, dp(48))
        }
        chooser.addView(ScrollView(ctx).apply { addView(list, MATCH_PARENT, WRAP_CONTENT) }, MATCH_PARENT, MATCH_PARENT)
        chooser.visibility = GONE
        addView(chooser, MATCH_PARENT, MATCH_PARENT)
        ready(current)
    }
}
