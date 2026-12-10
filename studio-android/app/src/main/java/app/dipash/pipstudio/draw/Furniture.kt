package app.dipash.pipstudio.draw

/** Furniture drawn with a character, in the puppet's 400 × 660 box, in light pencil like the backgrounds. */
object Furniture {
    private const val PENCIL = 0xFF8F8780.toInt()
    private const val W = 3f

    fun bedBack(ink: Ink, top: Float) {
        // headboard with round posts, and a pillow behind the head
        ink.rect(52f, top - 70, 296f, 720f - top, 10f, PAPER, W, PENCIL)
        ink.circle(52f, top - 78, 13f, PAPER, W, PENCIL)
        ink.circle(348f, top - 78, 13f, PAPER, W, PENCIL)
        ink.rect(96f, top - 40, 208f, 90f, 34f, PAPER, W, PENCIL)
    }

    fun blanket(ink: Ink, hip: Float) {
        val y = hip - 56
        ink.path("M -20 ${y + 20} C 60 ${y - 6} 120 ${y + 8} 200 $y C 280 ${y - 8} 340 ${y + 6} 420 ${y + 16} L 440 680 L -40 680 Z", PAPER, W, PENCIL)
        ink.path("M 40 ${y + 60} Q 120 ${y + 40} 170 ${y + 90} M 250 ${y + 70} Q 300 ${y + 50} 370 ${y + 80} M 120 ${y + 130} Q 200 ${y + 112} 280 ${y + 140}",
            null, 2f, PENCIL)
    }

    fun tableFront(ink: Ink, hip: Float) {
        val y = hip - 34
        ink.path("M -60 ${y + 26} L 0 $y L 400 $y L 460 ${y + 26} Z", PAPER, W, PENCIL)
        ink.rect(-60f, y + 26, 520f, 20f, 0f, PAPER, W, PENCIL)
        ink.line(-40f, y + 46, -40f, 680f, W, PENCIL)
        ink.line(440f, y + 46, 440f, 680f, W, PENCIL)
        ink.path("M 30 ${y + 12} L 140 ${y + 10} M 270 ${y + 14} L 360 ${y + 12}", null, 1.6f, PENCIL)
    }

    fun chairBack(ink: Ink, torsoTop: Float, hip: Float) {
        ink.rect(116f, torsoTop - 6, 168f, hip - torsoTop + 20, 12f, PAPER, W, PENCIL)
    }

    fun chairSeat(ink: Ink, hip: Float) {
        ink.rect(104f, hip - 4, 192f, 18f, 6f, PAPER, W, PENCIL)
        ink.line(116f, hip + 14, 112f, 640f, W, PENCIL)
        ink.line(284f, hip + 14, 288f, 640f, W, PENCIL)
    }

    /** A standing mirror; the caller draws the reflection inside [inner] first. */
    fun mirrorFrame(ink: Ink, x: Float, y: Float, w: Float, h: Float, accent: Int) {
        ink.rect(x, y, w, h, 6f, null, 4f, PENCIL)
        ink.rect(x + 12, y + 12, w - 24, h - 24, 4f, null, 2.4f, PENCIL)
        ink.line(x + w - 4, y + 6, x + w - 4, y + h * 0.35f, 6f, accent)
        ink.path("M ${x + 30} ${y + 70} L ${x + 70} ${y + 30} M ${x + 30} ${y + 110} L ${x + 100} ${y + 40}", null, 1.6f, PENCIL)
        ink.line(x + w * 0.7f, y + h, x + w * 0.85f, y + h + 30, 3f, PENCIL)
    }
}
