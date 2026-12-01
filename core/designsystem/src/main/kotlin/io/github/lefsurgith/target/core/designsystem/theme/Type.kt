package io.github.lefsurgith.target.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.lefsurgith.target.core.designsystem.R

/** Display face: expressive grotesque for titles and big numbers. */
val Bricolage = FontFamily(
    Font(R.font.bricolage_semibold, FontWeight.SemiBold),
    Font(R.font.bricolage_bold, FontWeight.Bold),
    Font(R.font.bricolage_extrabold, FontWeight.ExtraBold),
)

/** Text face: Inter for everything people read. */
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

private fun display(size: Int, line: Int, weight: FontWeight = FontWeight.ExtraBold, tracking: Double = -0.03) =
    TextStyle(
        fontFamily = Bricolage,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = line.sp,
        letterSpacing = (size * tracking).sp,
    )

private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, tracking: Double = 0.0) = TextStyle(
    fontFamily = Inter,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp,
)

internal val TargetTypography = Typography(
    displayLarge = display(52, 54),
    displayMedium = display(44, 46),
    displaySmall = display(36, 40),
    headlineLarge = display(32, 36),
    headlineMedium = display(28, 32, FontWeight.Bold),
    headlineSmall = display(24, 28, FontWeight.Bold),
    titleLarge = display(20, 26, FontWeight.Bold, -0.02),
    titleMedium = text(16, 22, FontWeight.SemiBold),
    titleSmall = text(14, 20, FontWeight.SemiBold),
    bodyLarge = text(16, 24),
    bodyMedium = text(14, 21),
    bodySmall = text(12, 17),
    labelLarge = text(14, 20, FontWeight.SemiBold),
    labelMedium = text(12, 16, FontWeight.SemiBold),
    labelSmall = text(11, 14, FontWeight.Medium, 0.2),
)
