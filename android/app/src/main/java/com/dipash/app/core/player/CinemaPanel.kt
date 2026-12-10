package com.dipash.app.core.player

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.dipash.app.R
import kotlin.math.roundToInt

/**
 * The player's own menus: a dark glass panel that slides in from the side over the video, which stays visible
 * and keeps playing. Pages stack (Tools → Sound), with a back arrow; tapping outside closes it.
 * Replaces Android's grey dialogs and pop-up menus in the player.
 */
class CinemaPanel(private val context: Context, private val host: FrameLayout) {
    /** [onLeave]: called when the page is taken off the panel (back, close, or another page opened in its place). */
    class Page(val title: String, val onLeave: (() -> Unit)? = null, val build: Builder.() -> Unit)

    private val stack = ArrayDeque<Page>()
    private val density = context.resources.displayMetrics.density
    private fun dp(v: Number) = (v.toFloat() * density).roundToInt()
    private val font: Typeface? = runCatching { ResourcesCompat.getFont(context, R.font.manrope) }.getOrNull()
    private val titleFont: Typeface? = runCatching { ResourcesCompat.getFont(context, R.font.dm_serif_display) }.getOrNull()

    /** Called when the panel closes (the player resumes hiding its controls). */
    var onClosed: () -> Unit = {}

    private val isTv = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) ==
        android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
    /** Batch G: a bottom sheet when the player is taller than wide (split screen), else a strip on the right. */
    private var asSheet = false
    /** Widest a row's value may get, so titles keep room in the narrower strip. */
    private var valueMax = dp(170)
    private val touchSlop = android.view.ViewConfiguration.get(context).scaledTouchSlop

    // Batch G: the film stays visible and undimmed beside the strip; tapping it still closes the panel.
    private val scrim = View(context).apply {
        setBackgroundColor(Color.TRANSPARENT)
        visibility = View.GONE
        isClickable = true
        setOnClickListener { close() }
    }
    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(4), 0, dp(16)) }
    private val titleView = TextView(context).apply {
        setTextColor(TEXT); textSize = 21f; titleFont?.let { typeface = it }
        maxLines = 1; ellipsize = TextUtils.TruncateAt.END
    }
    private val backButton = ImageView(context).apply {
        setImageResource(androidx.media3.ui.R.drawable.exo_ic_chevron_left)
        setColorFilter(TEXT)
        setPadding(dp(10), dp(10), dp(10), dp(10))
        background = ripple()
        isFocusable = true
        setOnClickListener { back() }
    }
    private val scroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false; addView(content) }
    private val sheet = object : LinearLayout(context) {
        private var downX = 0f
        private var downY = 0f
        private var dragging = false
        /** Sliders keep their sideways drags. */
        private var onSlider = false

        private fun hitsSlider(v: View, x: Float, y: Float): Boolean {
            if (v.visibility != View.VISIBLE) return false
            val at = IntArray(2); v.getLocationOnScreen(at)
            if (x < at[0] || x > at[0] + v.width || y < at[1] || y > at[1] + v.height) return false
            if (v is SeekBar) return true
            return v is ViewGroup && (0 until v.childCount).any { hitsSlider(v.getChildAt(it), x, y) }
        }

        /** Swiping the strip to the right (or the sheet down, from its top) closes it; taps and scrolling pass through. */
        override fun onInterceptTouchEvent(ev: android.view.MotionEvent): Boolean {
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { downX = ev.rawX; downY = ev.rawY; dragging = false; onSlider = hitsSlider(this, ev.rawX, ev.rawY) }
                android.view.MotionEvent.ACTION_MOVE -> if (!onSlider) {
                    val dx = ev.rawX - downX; val dy = ev.rawY - downY
                    dragging = if (asSheet) dy > touchSlop && dy > kotlin.math.abs(dx) * 1.5f && scroll.scrollY == 0
                    else dx > touchSlop && dx > kotlin.math.abs(dy) * 1.5f
                }
            }
            return dragging
        }

        override fun onTouchEvent(ev: android.view.MotionEvent): Boolean {
            if (!dragging) return super.onTouchEvent(ev)
            val dx = (ev.rawX - downX).coerceAtLeast(0f); val dy = (ev.rawY - downY).coerceAtLeast(0f)
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_MOVE -> if (asSheet) translationY = dy else translationX = dx
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    val far = if (asSheet) dy > height * 0.25f else dx > width * 0.25f
                    if (far && ev.actionMasked == android.view.MotionEvent.ACTION_UP) close()
                    else animate().translationX(0f).translationY(0f).setDuration(150).start()
                }
            }
            return true
        }
    }.apply {
        orientation = LinearLayout.VERTICAL
        isClickable = true // touches inside never reach the video
        elevation = dp(12).toFloat()
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(12), dp(16), dp(6))
            addView(backButton, LinearLayout.LayoutParams(dp(44), dp(44)))
            addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(4) })
        }
        addView(header)
        addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        visibility = View.GONE
    }

    init {
        host.addView(scrim, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        host.addView(sheet, FrameLayout.LayoutParams(dp(380), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END))
        // Clear of a camera cutout on the strip's side (the player hides the system bars).
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(sheet) { v, insets ->
            val i = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.displayCutout())
            v.setPadding(0, if (asSheet) 0 else i.top, i.right, i.bottom)
            insets
        }
        layoutSheet()
    }

    /**
     * Batch G, smaller panels: a full-height strip on the right, min(380 dp, 34 %) of the width on phones,
     * min(420 dp, 34 %) on tablets and 30 % (at least 520 px) on a TV; a bottom sheet of at most 45 % of the height
     * when the player is portrait. Translucent, with rounded inner corners. Worked out on every open (window resizes).
     */
    private fun layoutSheet() {
        val dm = context.resources.displayMetrics
        val w = host.width.takeIf { it > 0 } ?: dm.widthPixels
        val h = host.height.takeIf { it > 0 } ?: dm.heightPixels
        asSheet = !isTv && h > w
        val r = dp(24).toFloat()
        val lp = (sheet.layoutParams as? FrameLayout.LayoutParams) ?: FrameLayout.LayoutParams(0, 0)
        lp.setMargins(0, 0, 0, 0)
        if (asSheet) {
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.height = (h * 0.45f).roundToInt()
            lp.gravity = Gravity.BOTTOM
            valueMax = (w * 0.4f).roundToInt()
        } else {
            val tablet = context.resources.configuration.smallestScreenWidthDp >= 600
            val width = when {
                isTv -> maxOf(520, (w * 0.30f).roundToInt())
                tablet -> minOf(dp(420), (w * 0.34f).roundToInt())
                else -> minOf(dp(380), (w * 0.34f).roundToInt())
            }.coerceAtMost(w)
            lp.width = width
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT
            lp.gravity = Gravity.END
            valueMax = (width * 0.4f).roundToInt()
        }
        sheet.layoutParams = lp
        sheet.background = GradientDrawable().apply {
            // Rounded only on the inner side: the left corners of the strip, the top corners of the sheet.
            cornerRadii = if (asSheet) floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) else floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
            setColor(0xCC121318.toInt())
            setStroke(dp(1), 0x1FFFFFFF)
        }
        sheet.translationX = 0f; sheet.translationY = 0f
    }

    val isOpen get() = sheet.visibility == View.VISIBLE
    /** The page on top, or null when closed. */
    val current: Page? get() = if (isOpen) stack.lastOrNull() else null

    fun open(page: Page) {
        leaveAll()
        stack.addLast(page)
        render()
        if (!isOpen) {
            layoutSheet()
            scrim.visibility = View.VISIBLE
            sheet.visibility = View.VISIBLE
            if (asSheet) sheet.translationY = dp(60).toFloat() else sheet.translationX = dp(60).toFloat()
            sheet.alpha = 0f
            sheet.animate().translationX(0f).translationY(0f).alpha(1f).setDuration(180).start()
        }
    }

    fun push(page: Page) { stack.addLast(page); render(); scroll.scrollTo(0, 0) }

    /** Rebuilds the current page, keeping the scroll position (values changed). */
    fun refresh() { if (isOpen) { val y = scroll.scrollY; render(); scroll.post { scroll.scrollTo(0, y) } } }

    fun back() { if (stack.size > 1) { stack.removeLast().onLeave?.invoke(); render() } else close() }

    private fun leaveAll() { while (stack.isNotEmpty()) stack.removeLast().onLeave?.invoke() }

    fun close() {
        if (!isOpen) return
        val out = sheet.animate().alpha(0f).setDuration(150)
        if (asSheet) out.translationY(maxOf(sheet.translationY, dp(60).toFloat())) else out.translationX(maxOf(sheet.translationX, dp(60).toFloat()))
        out.withEndAction {
            sheet.visibility = View.GONE
            scrim.visibility = View.GONE
        }.start()
        leaveAll()
        onClosed()
    }

    private fun render() {
        val page = stack.lastOrNull() ?: return
        titleView.text = page.title
        backButton.setImageResource(if (stack.size > 1) androidx.media3.ui.R.drawable.exo_ic_chevron_left else R.drawable.ic_close)
        backButton.contentDescription = if (stack.size > 1) "Back" else "Close"
        content.removeAllViews()
        Builder().apply(page.build)
        focusFirst()
    }

    private fun ripple(): android.graphics.drawable.Drawable =
        focusRing(android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x22FFFFFF), null, GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Color.WHITE) }))

    /** A gold outline while the remote is on it (touch never focuses these, so phones look the same). */
    private fun focusRing(base: android.graphics.drawable.Drawable) = android.graphics.drawable.StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), android.graphics.drawable.LayerDrawable(arrayOf(base, GradientDrawable().apply {
            cornerRadius = dp(14).toFloat(); setColor(0x1FE6C27A); setStroke(dp(2), ACCENT)
        })))
        addState(intArrayOf(), base)
    }

    /** With a remote or keyboard, the first option of a new page takes the focus; touch is left alone. */
    private fun focusFirst() {
        if (host.isInTouchMode) return
        content.post {
            val target = (0 until content.childCount).asSequence().map { content.getChildAt(it) }.firstNotNullOfOrNull { firstFocusable(it) } ?: backButton
            target.requestFocus()
        }
    }

    private fun firstFocusable(v: View): View? {
        if (v.visibility != View.VISIBLE) return null
        if (v.isFocusable && v !is ViewGroup) return v
        if (v is ViewGroup) {
            if (v.isFocusable) return v
            for (i in 0 until v.childCount) firstFocusable(v.getChildAt(i))?.let { return it }
        }
        return null
    }

    /** A tappable line for a [Builder.group]: [title] (may carry highlights) and an optional small [badge] on the right. */
    fun lineView(title: CharSequence, badge: String? = null, onClick: () -> Unit): View {
        val r = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(46); setPadding(dp(14), dp(8), dp(12), dp(8))
            background = ripple(); isClickable = true; isFocusable = true
            setOnClickListener { onClick() }
            contentDescription = listOfNotNull(title.toString(), badge).joinToString(", ")
        }
        r.addView(TextView(context).apply {
            text = title; textSize = 14.5f; setTextColor(TEXT); font?.let { typeface = it }; maxLines = 3; ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (badge != null) r.addView(TextView(context).apply {
            text = badge; textSize = 11f; setTextColor(SECONDARY); font?.let { typeface = it }
            setPadding(dp(7), dp(2), dp(7), dp(2))
            background = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setStroke(dp(1), 0x40FFFFFF) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
        return r
    }

    /** Secondary text for a [Builder.group] (a hint, an answer). */
    fun noteView(s: CharSequence, color: Int = SECONDARY, size: Float = 12.5f): TextView = TextView(context).apply {
        text = s; textSize = size; setTextColor(color); font?.let { typeface = it }; setPadding(dp(14), dp(6), dp(14), dp(6))
        setTextIsSelectable(false)
    }

    /** Adds rows to the current page. */
    inner class Builder {
        private fun text(s: CharSequence, size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
            text = s; textSize = size; setTextColor(color)
            typeface = font?.let { if (bold) Typeface.create(it, Typeface.BOLD) else it } ?: if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }

        private fun add(v: View, top: Int = 0) = content.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(8), top, dp(8), 0)
        })

        fun section(title: String) = add(text(title.uppercase(), 11.5f, SECONDARY, bold = true).apply {
            letterSpacing = 0.08f; setPadding(dp(14), dp(14), dp(14), dp(6))
        })

        fun note(s: CharSequence) = add(text(s, 12.5f, SECONDARY).apply { setPadding(dp(14), dp(6), dp(14), dp(6)) })

        /** A row that opens something: icon, name, current value in champagne, and a chevron. */
        fun row(title: String, value: String? = null, icon: Int? = null, chevron: Boolean = true, subtitle: String? = null, enabled: Boolean = true, onClick: () -> Unit) {
            val r = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(52); setPadding(dp(14), dp(6), dp(10), dp(6))
                background = ripple(); isClickable = enabled; isFocusable = enabled
                if (enabled) setOnClickListener { onClick() } else alpha = 0.5f
                contentDescription = listOfNotNull(title, value, subtitle).joinToString(", ")
            }
            if (icon != null) r.addView(ImageView(context).apply { setImageResource(icon); setColorFilter(TEXT); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO },
                LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(14) })
            if (subtitle == null) r.addView(text(title, 15f, TEXT).apply { maxLines = 2 }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            else r.addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(title, 15f, TEXT).apply { maxLines = 2 })
                addView(text(subtitle, 12.5f, SECONDARY))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (value != null) r.addView(text(value, 14f, ACCENT).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; maxWidth = valueMax }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
            if (chevron) r.addView(ImageView(context).apply {
                setImageResource(androidx.media3.ui.R.drawable.exo_ic_chevron_right); setColorFilter(SECONDARY); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginStart = dp(6) })
            add(r)
        }

        /** A read-only fact: label on the left, value on the right (playback info). */
        fun stat(label: String, value: String) {
            val r = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(34); setPadding(dp(14), dp(3), dp(14), dp(3))
                contentDescription = "$label, $value"
            }
            r.addView(text(label, 13.5f, SECONDARY), LinearLayout.LayoutParams(dp(118), ViewGroup.LayoutParams.WRAP_CONTENT))
            r.addView(text(value, 13.5f, TEXT).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.END },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            add(r)
        }

        /** One of several options; the chosen one shows a champagne check. */
        fun choice(title: String, subtitle: String? = null, selected: Boolean, onClick: () -> Unit) {
            val r = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(50); setPadding(dp(14), dp(6), dp(12), dp(6))
                background = ripple(); isClickable = true; isFocusable = true
                setOnClickListener { onClick() }
                contentDescription = title + if (selected) ", selected" else ""
            }
            val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            col.addView(text(title, 15f, if (selected) ACCENT else TEXT, bold = selected))
            if (subtitle != null) col.addView(text(subtitle, 12.5f, SECONDARY))
            r.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_check); setColorFilter(ACCENT); visibility = if (selected) View.VISIBLE else View.INVISIBLE
            }, LinearLayout.LayoutParams(dp(20), dp(20)))
            add(r)
        }

        fun toggle(title: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
            val sw = android.widget.Switch(context).apply {
                isChecked = checked
                isClickable = false; isFocusable = false
                thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(ACCENT, 0xFFB8BAC2.toInt()))
                trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(0x80E6C27A.toInt(), 0x40FFFFFF))
            }
            val r = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(52); setPadding(dp(14), dp(6), dp(10), dp(6))
                background = ripple(); isClickable = true; isFocusable = true
                setOnClickListener { sw.isChecked = !sw.isChecked; onChange(sw.isChecked) }
                contentDescription = "$title, ${if (checked) "on" else "off"}"
            }
            val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            col.addView(text(title, 15f, TEXT))
            if (subtitle != null) col.addView(text(subtitle, 12.5f, SECONDARY))
            r.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(10) })
            r.addView(sw)
            add(r)
        }

        /** A row of pills; the chosen one is champagne. */
        fun chips(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
            val r = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(10), dp(4), dp(10), dp(6)) }
            options.forEachIndexed { i, label ->
                val on = i == selected
                r.addView(text(label, 13.5f, if (on) 0xFF16130E.toInt() else TEXT, bold = on).apply {
                    gravity = Gravity.CENTER; maxLines = 1
                    setPadding(dp(4), dp(10), dp(4), dp(10))
                    background = focusRing(GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(if (on) ACCENT else 0x14FFFFFF) })
                    isClickable = true; isFocusable = true
                    contentDescription = label + if (on) ", selected" else ""
                    setOnClickListener { onSelect(i) }
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(3); marginEnd = dp(3) })
            }
            add(r)
        }

        /** A labelled slider; [onChange] gets the snapped value while dragging. */
        fun slider(title: String, value: Float, min: Float, max: Float, step: Float, format: (Float) -> String, onChange: (Float) -> Unit) {
            val label = text(title, 15f, TEXT)
            val valueText = text(format(value), 14f, ACCENT)
            val top = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(10), dp(14), 0)
                addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)); addView(valueText)
            }
            val steps = ((max - min) / step).roundToInt()
            val bar = SeekBar(context).apply {
                this.max = steps
                progress = ((value - min) / step).roundToInt().coerceIn(0, steps)
                progressTintList = ColorStateList.valueOf(ACCENT)
                thumbTintList = ColorStateList.valueOf(TEXT)
                progressBackgroundTintList = ColorStateList.valueOf(0x40FFFFFF)
                contentDescription = title
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        val v = min + p * step
                        valueText.text = format(v)
                        onChange(v)
                    }
                    override fun onStartTrackingTouch(sb: SeekBar) {}
                    override fun onStopTrackingTouch(sb: SeekBar) {}
                })
            }
            val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(top); addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40))) }
            add(col)
        }

        /** A large centred value, e.g. the speed. */
        /** Any view (for example a strip of pictures), laid out full width. */
        fun view(v: View, top: Int = 6) = add(v, dp(top))

        /**
         * A text field. [onChange] on every edit; [onSubmit] for the keyboard's action key ([action]: an EditorInfo
         * IME_ACTION_*), which works with TV on-screen keyboards too. With a remote, Down leaves the field.
         */
        fun field(hint: String, initial: String = "", action: Int = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH, onChange: (String) -> Unit = {}, onSubmit: (String) -> Unit): android.widget.EditText {
            val e = android.widget.EditText(context).apply {
                setText(initial); setSelection(initial.length)
                this.hint = hint; setHintTextColor(SECONDARY); setTextColor(TEXT); textSize = 15f
                font?.let { typeface = it }
                isSingleLine = true; maxLines = 1
                imeOptions = action or android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
                inputType = android.text.InputType.TYPE_CLASS_TEXT
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = focusRing(GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(0x14FFFFFF) })
                contentDescription = hint
                addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun afterTextChanged(s: android.text.Editable?) { onChange(s?.toString().orEmpty()) }
                })
                setOnEditorActionListener { v, id, ev ->
                    val enter = ev != null && ev.keyCode == android.view.KeyEvent.KEYCODE_ENTER && ev.action == android.view.KeyEvent.ACTION_DOWN
                    if (id == action || enter) {
                        context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.hideSoftInputFromWindow(v.windowToken, 0)
                        onSubmit(v.text.toString()); true
                    } else false
                }
            }
            add(e, dp(4))
            return e
        }

        /** An empty column whose contents the page changes itself (results that update while typing). */
        fun group(): LinearLayout = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }.also { add(it) }

        fun big(value: String) = add(text(value, 30f, TEXT, bold = true).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, dp(4)) })

        fun spinner(message: String) {
            val r = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(14), dp(14), dp(14))
                addView(android.widget.ProgressBar(context).apply { indeterminateTintList = ColorStateList.valueOf(ACCENT) }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(14) })
                addView(text(message, 14.5f, SECONDARY))
            }
            add(r)
        }
    }

    companion object {
        const val TEXT = 0xFFF1EEE7.toInt()
        const val SECONDARY = 0xFFA5A7B0.toInt()
        const val ACCENT = 0xFFE6C27A.toInt()

        @Suppress("unused") private fun sp(context: Context, v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, context.resources.displayMetrics)
    }
}
