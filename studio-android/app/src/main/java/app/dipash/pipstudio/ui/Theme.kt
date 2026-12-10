package app.dipash.pipstudio.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Midnight navy, charcoal, electric violet, soft cyan, warm coral. Sora headings, Inter body.
val Navy = Color(0xFF0B1020)
val Charcoal = Color(0xFF151A2E)
val Raised = Color(0xFF1D2340)
val Line = Color(0xFF2A3157)
val Violet = Color(0xFF7C5CFF)
val Cyan = Color(0xFF5CE1E6)
val Coral = Color(0xFFFF7A59)
val TextHi = Color(0xFFF2F4FF)
val TextLo = Color(0xFFA6ADCE)
val Good = Color(0xFF5BD69A)
val Bad = Color(0xFFFF6B6B)

@Composable
fun PipTheme(content: @Composable () -> Unit) {
    val assets = LocalContext.current.assets
    val sora = FontFamily(Font("fonts/Sora-Bold.ttf", assets, FontWeight.Bold), Font("fonts/Sora-ExtraBold.ttf", assets, FontWeight.ExtraBold))
    val inter = FontFamily(Font("fonts/Inter-Regular.ttf", assets, FontWeight.Normal), Font("fonts/Inter-Bold.ttf", assets, FontWeight.Bold))
    val type = Typography(
        headlineLarge = TextStyle(fontFamily = sora, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, lineHeight = 36.sp),
        headlineMedium = TextStyle(fontFamily = sora, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp),
        titleLarge = TextStyle(fontFamily = sora, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
        titleMedium = TextStyle(fontFamily = sora, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 22.sp),
        bodyLarge = TextStyle(fontFamily = inter, fontSize = 16.sp, lineHeight = 23.sp),
        bodyMedium = TextStyle(fontFamily = inter, fontSize = 14.sp, lineHeight = 20.sp),
        bodySmall = TextStyle(fontFamily = inter, fontSize = 12.sp, lineHeight = 17.sp),
        labelLarge = TextStyle(fontFamily = inter, fontWeight = FontWeight.Bold, fontSize = 14.sp),
        labelMedium = TextStyle(fontFamily = inter, fontWeight = FontWeight.Bold, fontSize = 12.sp),
    )
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Violet, onPrimary = Color.White, secondary = Cyan, onSecondary = Navy, tertiary = Coral,
            background = Navy, onBackground = TextHi, surface = Charcoal, onSurface = TextHi, surfaceVariant = Raised,
            onSurfaceVariant = TextLo, outline = Line, error = Bad, surfaceContainer = Charcoal, surfaceContainerHigh = Raised,
            surfaceContainerHighest = Raised, surfaceContainerLow = Charcoal,
        ),
        typography = type,
        shapes = Shapes(small = RoundedCornerShape(14.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp)),
    ) {
        // text without its own colour is light on the dark background (otherwise Compose falls back to black)
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides TextHi, content = content)
    }
}
