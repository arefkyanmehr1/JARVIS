package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import com.example.R

val IranYekanXFontFamily = FontFamily(
    Font(R.font.iranyekanx_regular, FontWeight.Normal),
    Font(R.font.iranyekanx_medium, FontWeight.Medium),
    Font(R.font.iranyekanx_semibold, FontWeight.SemiBold),
    Font(R.font.iranyekanx_bold, FontWeight.Bold),
    Font(R.font.iranyekanx_extrabold, FontWeight.ExtraBold),
    Font(R.font.iranyekanx_black, FontWeight.Black)
)

private val PersianPlatformStyle = PlatformTextStyle(includeFontPadding = false)
private val PersianLineHeightStyle = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None
)

/**
 * Compact, readable Persian typography tuned for IRANYekanX.
 * Line heights are generous enough for Persian diacritics without wasting space.
 */
val Typography = Typography(
    displayMedium = TextStyle(fontFamily = IranYekanXFontFamily, fontWeight = FontWeight.Black, fontSize = 28.sp, lineHeight = 38.sp),
    displaySmall = TextStyle(fontFamily = IranYekanXFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, lineHeight = 36.sp),
    headlineSmall = TextStyle(fontFamily = IranYekanXFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, lineHeight = 30.sp),
    displayLarge = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.Black,
        fontSize = 30.sp,
        lineHeight = 40.sp,
        platformStyle = PersianPlatformStyle,
        lineHeightStyle = PersianLineHeightStyle,
        letterSpacing = 0.sp
    ),
    headlineLarge = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 24.sp,
        lineHeight = 34.sp,
        platformStyle = PersianPlatformStyle,
        lineHeightStyle = PersianLineHeightStyle,
        letterSpacing = 0.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 20.sp,
        lineHeight = 28.sp,
        platformStyle = PersianPlatformStyle,
        lineHeightStyle = PersianLineHeightStyle,
        letterSpacing = 0.sp
    ),
    titleLarge = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 18.sp,
        lineHeight = 26.sp,
        platformStyle = PersianPlatformStyle,
        lineHeightStyle = PersianLineHeightStyle,
        letterSpacing = 0.sp
    ),
    titleMedium = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        platformStyle = PersianPlatformStyle,
        lineHeightStyle = PersianLineHeightStyle,
        letterSpacing = 0.sp
    ),
    titleSmall = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 23.sp,
        platformStyle = PersianPlatformStyle,
        lineHeightStyle = PersianLineHeightStyle,
        letterSpacing = 0.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 22.sp,
        platformStyle = PersianPlatformStyle,
        lineHeightStyle = PersianLineHeightStyle,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 23.sp,
        platformStyle = PersianPlatformStyle,
        lineHeightStyle = PersianLineHeightStyle,
        letterSpacing = 0.sp
    ),
    bodySmall = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 21.sp,
        platformStyle = PersianPlatformStyle,
        lineHeightStyle = PersianLineHeightStyle,
        letterSpacing = 0.sp
    ),
    labelLarge = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        platformStyle = PersianPlatformStyle,
        lineHeightStyle = PersianLineHeightStyle,
        letterSpacing = 0.sp
    ),
    labelMedium = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        platformStyle = PersianPlatformStyle,
        lineHeightStyle = PersianLineHeightStyle,
        letterSpacing = 0.sp
    ),
    labelSmall = TextStyle(
        fontFamily = IranYekanXFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        platformStyle = PersianPlatformStyle,
        lineHeightStyle = PersianLineHeightStyle,
        letterSpacing = 0.sp
    )
)
