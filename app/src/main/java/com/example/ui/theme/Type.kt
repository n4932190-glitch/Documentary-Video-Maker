package com.example.ui.theme

import android.content.Context
import android.graphics.Typeface
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.example.R

val SpaceGroteskFontFamily = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal),
    Font(R.font.space_grotesk, FontWeight.Medium),
    Font(R.font.space_grotesk, FontWeight.SemiBold),
    Font(R.font.space_grotesk, FontWeight.Bold)
)

val InterFontFamily = FontFamily(
    Font(R.font.inter, FontWeight.Normal),
    Font(R.font.inter, FontWeight.Medium),
    Font(R.font.inter, FontWeight.SemiBold),
    Font(R.font.inter, FontWeight.Bold)
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
    Font(R.font.jetbrains_mono, FontWeight.Bold)
)

val NotoDevanagariFontFamily = FontFamily(
    Font(R.font.noto_sans_devanagari, FontWeight.Normal),
    Font(R.font.noto_sans_devanagari, FontWeight.Medium),
    Font(R.font.noto_sans_devanagari, FontWeight.Bold)
)

val PlayfairDisplayFontFamily = FontFamily(
    Font(R.font.playfair_display, FontWeight.Normal),
    Font(R.font.playfair_display, FontWeight.Bold)
)

val PoppinsFontFamily = FontFamily(
    Font(R.font.poppins, FontWeight.Normal),
    Font(R.font.poppins, FontWeight.Medium),
    Font(R.font.poppins, FontWeight.Bold)
)

enum class OverlayFontOption(
    val key: String,
    val displayName: String,
    val supportsHindi: Boolean,
    val composeFamily: FontFamily,
    val fontResId: Int
) {
    NOTO_DEVANAGARI(
        key = "noto_devanagari",
        displayName = "Noto Sans (Hindi + English)",
        supportsHindi = true,
        composeFamily = NotoDevanagariFontFamily,
        fontResId = R.font.noto_sans_devanagari
    ),
    POPPINS(
        key = "poppins",
        displayName = "Poppins (Modern Bilingual)",
        supportsHindi = true,
        composeFamily = PoppinsFontFamily,
        fontResId = R.font.poppins
    ),
    SPACE_GROTESK(
        key = "space_grotesk",
        displayName = "Space Grotesk (Editorial)",
        supportsHindi = false,
        composeFamily = SpaceGroteskFontFamily,
        fontResId = R.font.space_grotesk
    ),
    PLAYFAIR_DISPLAY(
        key = "playfair_display",
        displayName = "Playfair Display (Cinema Serif)",
        supportsHindi = false,
        composeFamily = PlayfairDisplayFontFamily,
        fontResId = R.font.playfair_display
    ),
    INTER(
        key = "inter",
        displayName = "Inter (Clean Sans)",
        supportsHindi = false,
        composeFamily = InterFontFamily,
        fontResId = R.font.inter
    ),
    JETBRAINS_MONO(
        key = "jetbrains_mono",
        displayName = "JetBrains Mono (Timecode)",
        supportsHindi = false,
        composeFamily = JetBrainsMonoFontFamily,
        fontResId = R.font.jetbrains_mono
    );

    fun loadAndroidTypeface(context: Context): Typeface {
        return try {
            ResourcesCompat.getFont(context, fontResId) ?: Typeface.SANS_SERIF
        } catch (_: Exception) {
            Typeface.SANS_SERIF
        }
    }

    companion object {
        fun fromKey(key: String): OverlayFontOption {
            return entries.firstOrNull { it.key == key } ?: NOTO_DEVANAGARI
        }
    }
}

val StudioTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 14.sp
    )
)
