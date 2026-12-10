package com.dipash.app.core.player

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import coil3.toBitmap
import kotlin.math.roundToInt

/**
 * Batch G, Who's who on screen: the small card (or ring) at the right edge, in the upper third of the picture.
 * Never takes the remote's focus; touches only land on the card itself. [CharacterCues.Schedule] decides when.
 */
class WhoCardsOverlay(
    private val context: Context,
    private val host: FrameLayout,
    private val scope: CoroutineScope,
    private val font: Typeface?,
    private val touch: Boolean,
    /** Tap on the card: open Who's in this at that person. */
    private val onOpen: (CharacterCues.Member) -> Unit,
) {
    private val density = context.resources.displayMetrics.density
    private fun dp(v: Number) = (v.toFloat() * density).roundToInt()
    private var current: View? = null
    private var photoJob: Job? = null
    private val hideSoon = Runnable { dismiss(animated = true) }

    val showing: Boolean get() = current != null

    /** Android's "Remove animations" (animator scale 0): fade instead of sliding and pulsing. */
    private val reduceMotion: Boolean get() =
        runCatching { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)

    fun show(m: CharacterCues.Member, mode: WhoCardsMode) {
        if (mode == WhoCardsMode.Off) return
        dismiss(animated = false)
        if (mode == WhoCardsMode.Ring) showRing(m) else showCard(m)
    }

    /** Hides at once (controls or a panel opened, picture-in-picture, player closing). */
    fun hide() = dismiss(animated = false)

    private fun topMargin(): Int = maxOf(dp(92), ((host.height.takeIf { it > 0 } ?: context.resources.displayMetrics.heightPixels) * 0.16f).roundToInt())

    private fun showCard(m: CharacterCues.Member) {
        val photo = roundPhoto(m, 56)
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply { cornerRadius = dp(36).toFloat(); setColor(0xE6121318.toInt()); setStroke(dp(1), 0x26FFFFFF) }
            elevation = dp(8).toFloat()
            isFocusable = false
            if (touch) { isClickable = true; setOnClickListener { dismiss(animated = false); onOpen(m) } }
            contentDescription = "${m.character}, played by ${m.actor}"
            addView(photo, LinearLayout.LayoutParams(dp(56), dp(56)))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply {
                    text = m.character?.substringBefore(" / ")?.replace(Regex("\\s*\\([^)]*\\)"), "")?.trim().orEmpty()
                    setTextColor(CinemaPanel.TEXT); textSize = 15f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                    typeface = font?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD
                })
                addView(TextView(context).apply {
                    text = "played by ${m.actor}"
                    setTextColor(CinemaPanel.SECONDARY); textSize = 12.5f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                    font?.let { typeface = it }
                })
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(12) })
        }
        val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
            topMargin = topMargin(); marginEnd = dp(20)
        }
        card.layoutParams = lp
        card.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
                v.removeOnLayoutChangeListener(this)
                if (reduceMotion) { v.alpha = 0f; v.animate().alpha(1f).setDuration(200).start() }
                else { v.translationX = (v.width + dp(20)).toFloat(); v.animate().translationX(0f).setDuration(320).setInterpolator(android.view.animation.DecelerateInterpolator()).start() }
            }
        })
        (card.getChildAt(1) as? LinearLayout)?.let { col -> col.getChildAt(0)?.let { (it as TextView).maxWidth = dp(220) }; col.getChildAt(1)?.let { (it as TextView).maxWidth = dp(220) } }
        put(card, CARD_MS)
    }

    private fun showRing(m: CharacterCues.Member) {
        val size = 44
        val frame = FrameLayout(context).apply {
            isFocusable = false
            contentDescription = "${m.character}, played by ${m.actor}"
            if (touch) { isClickable = true; setOnClickListener { dismiss(animated = false); showCard(m) } }
        }
        val glow = View(context).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0x00000000); setStroke(dp(3), CinemaPanel.ACCENT) }
            alpha = 0f
        }
        val photo = roundPhoto(m, size).apply {
            (background as? GradientDrawable)?.setStroke(dp(2), CinemaPanel.ACCENT)
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }
        frame.addView(glow, FrameLayout.LayoutParams(dp(size + 16), dp(size + 16), Gravity.CENTER))
        frame.addView(photo, FrameLayout.LayoutParams(dp(size), dp(size), Gravity.CENTER))
        frame.layoutParams = FrameLayout.LayoutParams(dp(size + 16), dp(size + 16), Gravity.TOP or Gravity.END).apply { topMargin = topMargin(); marginEnd = dp(12) }
        put(frame, RING_MS)
        if (reduceMotion) { frame.alpha = 0f; frame.animate().alpha(1f).setDuration(200).start(); glow.alpha = 0.6f; return }
        // A soft ring that pulses twice.
        fun pulse(left: Int) {
            if (left == 0 || current !== frame) return
            glow.scaleX = 0.8f; glow.scaleY = 0.8f; glow.alpha = 0.9f
            glow.animate().scaleX(1.15f).scaleY(1.15f).alpha(0f).setDuration(900).withEndAction { pulse(left - 1) }.start()
        }
        pulse(2)
    }

    /** The cast member's photo in a circle, or their initial while it loads (or without one). */
    private fun roundPhoto(m: CharacterCues.Member, size: Int): ImageView = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF2A2C34.toInt()) }
        clipToOutline = true
        outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) { outline.setOval(0, 0, view.width, view.height) }
        }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        val url = m.photo ?: return@apply
        val target = this
        photoJob?.cancel()
        photoJob = scope.launch {
            val bmp = runCatching {
                val req = coil3.request.ImageRequest.Builder(context).data(url).size(dp(size * 2)).build()
                (coil3.SingletonImageLoader.get(context).execute(req) as? coil3.request.SuccessResult)?.image?.toBitmap()
            }.getOrNull()
            if (bmp != null) target.setImageBitmap(bmp)
        }
    }

    private fun put(v: View, ms: Long) {
        host.addView(v)
        current = v
        host.removeCallbacks(hideSoon)
        host.postDelayed(hideSoon, ms)
    }

    private fun dismiss(animated: Boolean) {
        host.removeCallbacks(hideSoon)
        val v = current ?: return
        current = null
        v.animate().cancel()
        if (!animated) { host.removeView(v); return }
        val a = v.animate().setDuration(260).withEndAction { host.removeView(v) }
        if (reduceMotion || v !is LinearLayout) a.alpha(0f) else a.translationX((v.width + dp(20)).toFloat())
        a.start()
    }

    companion object {
        const val CARD_MS = 4_000L
        const val RING_MS = 6_000L
    }
}
