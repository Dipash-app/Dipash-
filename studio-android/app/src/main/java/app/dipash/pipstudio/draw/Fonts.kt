package app.dipash.pipstudio.draw

import android.content.Context
import android.graphics.Typeface
import app.dipash.pipstudio.model.CaptionFont

/** The studio's fonts (Latin subsets, from Fontsource, OFL). Devanagari and other scripts fall back to the
 *  phone's own Noto fonts automatically. */
object Fonts {
    lateinit var soraBold: Typeface; private set
    lateinit var soraExtraBold: Typeface; private set
    lateinit var interBold: Typeface; private set
    lateinit var interRegular: Typeface; private set
    lateinit var patrickHand: Typeface; private set
    lateinit var poppinsBold: Typeface; private set
    lateinit var poppinsSemi: Typeface; private set
    lateinit var marker: Typeface; private set
    lateinit var kalam: Typeface; private set
    @Volatile private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val a = context.assets
            fun f(name: String) = runCatching { Typeface.createFromAsset(a, "fonts/$name") }.getOrDefault(Typeface.DEFAULT_BOLD)
            soraBold = f("Sora-Bold.ttf")
            soraExtraBold = f("Sora-ExtraBold.ttf")
            interBold = f("Inter-Bold.ttf")
            interRegular = f("Inter-Regular.ttf")
            patrickHand = f("PatrickHand.ttf")
            poppinsBold = f("Poppins-Bold.ttf")
            poppinsSemi = f("Poppins-SemiBold.ttf")
            marker = f("PermanentMarker.ttf")
            kalam = f("Kalam-Bold.ttf")
            loaded = true
        }
    }

    fun caption(font: CaptionFont): Typeface = when (font) {
        CaptionFont.Sora -> soraBold
        CaptionFont.Inter -> interBold
        CaptionFont.PatrickHand -> patrickHand
        CaptionFont.Poppins -> poppinsBold
        CaptionFont.Kalam -> kalam
    }
}
