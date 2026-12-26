
package com.thangkieu.purrpet.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.thangkieu.purrpet.R
import uk.purrspective.covers.hueAndChroma
import uk.purrspective.covers.oklch

/** The Purr suite's soft pastels, shared with Purrdo and Purr Journal. */
object Pastel {
    val Sage = Color(0xFFD8E6D6)
    val Butter = Color(0xFFF7E1A0)
    val Peach = Color(0xFFF8D3C0)
    val Lavender = Color(0xFFDDD7F0)
    val Sky = Color(0xFFCDDEEE)
    val Neutral = Color(0xFFEBE4E0)
}

/**
 * The Purr suite's base (Purr Journal and Purrdo): a warm off-white ground, white cards, ink #33292B,
 * with the violet of the pet's room as the one accent. Dark keeps the suite's blue-grey night.
 */
fun purrColorScheme(dark: Boolean): ColorScheme =
    if (!dark) {
        lightColorScheme(
            primary = Color(0xFF6547A8),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE6DEF7),
            onPrimaryContainer = Color(0xFF352064),
            secondary = Color(0xFF5F5255),
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE6DEF7),
            onSecondaryContainer = Color(0xFF352064),
            tertiary = Color(0xFFA9432A),
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFF8D3C0),
            onTertiaryContainer = Color(0xFF6E2512),
            // Lavender haze (Jay's pick, Dec 22): sets the white cards apart from the page.
            background = Color(0xFFEFECF5),
            onBackground = Color(0xFF33292B),
            surface = Color(0xFFEFECF5),
            onSurface = Color(0xFF33292B),
            surfaceVariant = Color(0xFFEBE6E8),
            onSurfaceVariant = Color(0xFF5F5255),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFF1EEF0),
            surfaceContainer = Color(0xFFEBE6E8),
            surfaceContainerHigh = Color.White,
            surfaceContainerHighest = Color(0xFFE2DCDE),
            outline = Color(0xFFC7BFC1),
            outlineVariant = Color(0xFFE7E2E4),
            error = Color(0xFFA9432A),
            onError = Color.White,
            inverseSurface = Color(0xFF33292B),
            inverseOnSurface = Color(0xFFEFECF5),
            inversePrimary = Color(0xFFC3AEF2),
        )
    } else {
        darkColorScheme(
            primary = Color(0xFFC3AEF2),
            onPrimary = Color(0xFF24124D),
            primaryContainer = Color(0xFF43356A),
            onPrimaryContainer = Color(0xFFE6DCFB),
            secondary = Color(0xFFA8A196),
            onSecondary = Color(0xFF111619),
            secondaryContainer = Color(0xFF43356A),
            onSecondaryContainer = Color(0xFFE6DCFB),
            tertiary = Color(0xFFF2A88F),
            onTertiary = Color(0xFF3A1206),
            tertiaryContainer = Color(0xFF5A2A1C),
            onTertiaryContainer = Color(0xFFFFDBCF),
            background = Color(0xFF111619),
            onBackground = Color(0xFFEDE8DF),
            surface = Color(0xFF111619),
            onSurface = Color(0xFFEDE8DF),
            surfaceVariant = Color(0xFF232E34),
            onSurfaceVariant = Color(0xFFA8A196),
            surfaceContainerLowest = Color(0xFF181F23),
            surfaceContainerLow = Color(0xFF1D262B),
            surfaceContainer = Color(0xFF232E34),
            surfaceContainerHigh = Color(0xFF2B3840),
            surfaceContainerHighest = Color(0xFF2B3840),
            outline = Color(0xFF475158),
            outlineVariant = Color(0xFF2E383E),
            error = Color(0xFFF2A88F),
            onError = Color(0xFF3A1206),
            inverseSurface = Color(0xFFEDE8DF),
            inverseOnSurface = Color(0xFF111619),
            inversePrimary = Color(0xFF6547A8),
        )
    }

/** The same colours with the cover's in place of the violet. [seed] is the one the photo or video asks for. */
fun ColorScheme.tintedBy(seed: Int, dark: Boolean): ColorScheme {
    val (hue, strength) = Color(seed).hueAndChroma()
    val c = strength.coerceAtMost(.12f)
    val container = if (dark) oklch(.36f, c * .6f, hue) else oklch(.91f, c * .35f, hue)
    val onContainer = if (dark) oklch(.91f, c * .35f, hue) else oklch(.32f, c * .8f, hue)
    val tinted = copy(
        primary = if (dark) oklch(.8f, c * .9f, hue) else oklch(.48f, c, hue),
        onPrimary = if (dark) oklch(.24f, c * .7f, hue) else Color.White,
        primaryContainer = container,
        onPrimaryContainer = onContainer,
        secondaryContainer = container,
        onSecondaryContainer = onContainer,
        inversePrimary = if (dark) oklch(.48f, c, hue) else oklch(.8f, c * .9f, hue),
    )
    // The page has a hint of violet by day, and a blue-grey at night that goes with any colour.
    return if (dark) tinted else oklch(.945f, minOf(c, .012f), hue).let { tinted.copy(background = it, surface = it, inverseOnSurface = it) }
}

/**
 * Fixed-weight copies of the suite's fonts, one file per weight. Android doesn't reliably pick a weight
 * out of a single variable font file, which left bold text looking regular on a real phone.
 */
val Nunito = FontFamily(
    Font(R.font.nunito_w600, FontWeight.SemiBold),
    Font(R.font.nunito_w700, FontWeight.Bold),
    Font(R.font.nunito_w800, FontWeight.ExtraBold),
)
val BeVietnamPro = FontFamily(
    Font(R.font.be_vietnam_pro_w400, FontWeight.Normal),
    Font(R.font.be_vietnam_pro_w500, FontWeight.Medium),
    Font(R.font.be_vietnam_pro_w600, FontWeight.SemiBold),
    Font(R.font.be_vietnam_pro_w700, FontWeight.Bold),
)

/** Nunito for titles and numbers, Be Vietnam Pro for everything you read, like Purrdo and Purr Journal. */
private val PurrTypography = Typography().let { t ->
    t.copy(
        displayLarge = t.displayLarge.copy(fontFamily = Nunito, fontWeight = FontWeight.ExtraBold),
        displayMedium = t.displayMedium.copy(fontFamily = Nunito, fontWeight = FontWeight.ExtraBold),
        displaySmall = t.displaySmall.copy(fontFamily = Nunito, fontWeight = FontWeight.ExtraBold),
        headlineLarge = t.headlineLarge.copy(fontFamily = Nunito, fontWeight = FontWeight.ExtraBold),
        headlineMedium = TextStyle(fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, lineHeight = 36.sp),
        headlineSmall = TextStyle(fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, lineHeight = 30.sp),
        titleLarge = TextStyle(fontFamily = Nunito, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 27.sp),
        titleMedium = TextStyle(fontFamily = Nunito, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 21.sp),
        titleSmall = TextStyle(fontFamily = BeVietnamPro, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp),
        bodyLarge = TextStyle(fontFamily = BeVietnamPro, fontSize = 15.sp, lineHeight = 22.sp),
        bodyMedium = TextStyle(fontFamily = BeVietnamPro, fontSize = 14.sp, lineHeight = 20.sp),
        bodySmall = TextStyle(fontFamily = BeVietnamPro, fontSize = 12.sp, lineHeight = 17.sp),
        labelLarge = TextStyle(fontFamily = BeVietnamPro, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
        labelMedium = TextStyle(fontFamily = BeVietnamPro, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp),
        labelSmall = TextStyle(fontFamily = BeVietnamPro, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp),
    )
}

/** The suite's corners: 8, 12, 16, 22 and 28 dp. Cards use large (22). */
private val PurrShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Switching theme eases the colours over about 400 ms instead of snapping. */
@Composable
private fun ColorScheme.animated(): ColorScheme = copy(
    primary = a(primary),
    onPrimary = a(onPrimary),
    primaryContainer = a(primaryContainer),
    onPrimaryContainer = a(onPrimaryContainer),
    secondary = a(secondary),
    tertiary = a(tertiary),
    secondaryContainer = a(secondaryContainer),
    onSecondaryContainer = a(onSecondaryContainer),
    background = a(background),
    onBackground = a(onBackground),
    surface = a(surface),
    onSurface = a(onSurface),
    surfaceVariant = a(surfaceVariant),
    onSurfaceVariant = a(onSurfaceVariant),
    surfaceContainerLowest = a(surfaceContainerLowest),
    surfaceContainerLow = a(surfaceContainerLow),
    surfaceContainer = a(surfaceContainer),
    surfaceContainerHigh = a(surfaceContainerHigh),
    surfaceContainerHighest = a(surfaceContainerHighest),
    outline = a(outline),
    outlineVariant = a(outlineVariant),
    tertiaryContainer = a(tertiaryContainer),
    onTertiaryContainer = a(onTertiaryContainer),
    error = a(error),
)

@Composable
private fun a(c: Color): Color = animateColorAsState(c, tween(420), label = "scheme").value

/** Whether the app is showing dark colours right now, for the cover. */
val LocalDark = compositionLocalOf { false }

/** [seed] is the colour from your cover, if you have one and let it colour the app. */
@Composable
fun PurrPetTheme(dark: Boolean, seed: Int? = null, content: @Composable () -> Unit) {
    val colours = remember(dark, seed) { purrColorScheme(dark).let { if (seed == null) it else it.tintedBy(seed, dark) } }
    CompositionLocalProvider(LocalDark provides dark) {
        MaterialTheme(colorScheme = colours.animated(), typography = PurrTypography, shapes = PurrShapes, content = content)
    }
}
