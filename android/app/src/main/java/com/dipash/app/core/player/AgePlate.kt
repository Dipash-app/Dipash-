package com.dipash.app.core.player

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The age rating plate the player shows in the top-left corner as a video starts: a thin white bar, the rating with
 * its board ("UA 16+ · CBFC"), then one line per kind of content, the category in bold and the board's own level in
 * grey when it gave one ("Violence · Strong", "Language"). See [ContentAdvice].
 */
object AgePlate {
    private const val GREY = 0xB3F1EEE7.toInt()
    private const val MAX_LINES = ContentAdvice.MAX + 1

    fun build(context: Context, font: Typeface?): LinearLayout {
        fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).toInt()
        fun line(size: Float, bold: Boolean) = TextView(context).apply {
            setTextColor(Color.WHITE); textSize = size
            typeface = if (bold) font?.let { Typeface.create(it, Typeface.BOLD) } ?: Typeface.DEFAULT_BOLD else font ?: Typeface.DEFAULT
            maxWidth = dp(340)
            setShadowLayer(dp(6).toFloat(), 0f, 0f, 0x99000000.toInt())
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            addView(View(context).apply { setBackgroundColor(Color.WHITE) }, LinearLayout.LayoutParams(dp(3), ViewGroup.LayoutParams.MATCH_PARENT).apply { marginEnd = dp(12) })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                // The rating line, then up to five advice lines, then where the advice came from.
                addView(line(20f, true))
                repeat(ContentAdvice.MAX) { addView(line(14f, false).apply { setPadding(0, dp(2), 0, 0) }) }
                addView(line(11f, false).apply { setTextColor(GREY); setPadding(0, dp(4), 0, 0) })
            })
        }
    }

    /** "UA 16+ · CBFC": the code bold, the board smaller and grey. */
    fun codeLine(r: AgeRating, small: Int): CharSequence {
        val b = SpannableStringBuilder(r.code)
        r.board?.let { board ->
            val start = b.length
            b.append("  ·  ").append(board)
            b.setSpan(ForegroundColorSpan(GREY), start, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            b.setSpan(AbsoluteSizeSpan(small, true), start, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            b.setSpan(StyleSpan(Typeface.NORMAL), start, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return b
    }

    /** "Violence · Strong": the category bold white, the level grey. */
    fun adviceLine(item: ContentAdvice.Item): CharSequence {
        val b = SpannableStringBuilder(item.category)
        b.setSpan(StyleSpan(Typeface.BOLD), 0, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        item.level?.let { level ->
            val start = b.length
            b.append(" · ").append(level)
            b.setSpan(ForegroundColorSpan(GREY), start, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return b
    }

    fun bind(plate: LinearLayout, r: AgeRating) {
        val advice = r.advice
        (plate.getChildAt(1) as LinearLayout).apply {
            (getChildAt(0) as TextView).text = codeLine(r, 13)
            for (i in 0 until ContentAdvice.MAX) {
                (getChildAt(1 + i) as TextView).apply {
                    val item = advice.getOrNull(i)
                    text = item?.let { adviceLine(it) } ?: ""
                    visibility = if (item == null) View.GONE else View.VISIBLE
                }
            }
            (getChildAt(MAX_LINES) as TextView).apply {
                text = r.adviceSource.orEmpty()
                visibility = if (r.adviceSource == null) View.GONE else View.VISIBLE
            }
        }
        plate.contentDescription = description(r)
    }

    /**
     * Brings the plate in line by line: the rating with its board first, then each advice line, then where the advice
     * came from, each fading in and rising 6 dp, [Stagger.STEP_MS] apart. One-shot view animations started when the
     * plate appears, no timers; with system animations off everything shows at once.
     */
    fun reveal(plate: LinearLayout, reduceMotion: Boolean) {
        val rise = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 6f, plate.resources.displayMetrics)
        val bar = plate.getChildAt(0)
        val column = plate.getChildAt(1) as LinearLayout
        plate.alpha = 1f
        var index = 0
        fun show(v: View, i: Int) {
            v.animate().cancel()
            if (reduceMotion) { v.alpha = 1f; v.translationY = 0f; return }
            v.alpha = 0f
            v.translationY = rise
            v.animate().alpha(1f).translationY(0f).setStartDelay(Stagger.delayMs(i, false).toLong())
                .setDuration(Stagger.FADE_MS.toLong()).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }
        // The bar comes with the rating line.
        bar.animate().cancel()
        if (reduceMotion) bar.alpha = 1f else { bar.alpha = 0f; bar.animate().alpha(1f).setStartDelay(0).setDuration(Stagger.FADE_MS.toLong()).start() }
        for (c in 0 until column.childCount) {
            val v = column.getChildAt(c)
            if (v.visibility != View.VISIBLE) continue
            show(v, index++)
        }
    }

    /** True when the system's animations are off (Developer options or accessibility "Remove animations"). */
    fun reduceMotion(context: Context): Boolean =
        runCatching { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)

    /** What a screen reader says: "Rated UA 16+, CBFC. Violence, strong. Language." */
    fun description(r: AgeRating): String {
        val head = "Rated ${r.code}" + (r.board?.let { ", $it" } ?: "") + "."
        val items = r.advice.joinToString("") { " " + it.category + (it.level?.let { l -> ", " + l.lowercase() } ?: "") + "." }
        return head + items + (r.adviceSource?.let { " $it." } ?: "")
    }
}
