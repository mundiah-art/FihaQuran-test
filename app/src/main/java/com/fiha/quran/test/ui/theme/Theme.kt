package com.fiha.quran.test.ui.theme

import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fiha.quran.test.QuranColors

private val FihaLightColorScheme = lightColorScheme(
    primary = Color(0xFF1565C0),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6E4FF),
    onPrimaryContainer = Color(0xFF001B3E),
    secondary = Color(0xFF4F6078),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD3E4FF),
    onSecondaryContainer = Color(0xFF0B1D32),
    tertiary = Color(0xFF2E7D6B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFB5F0DF),
    onTertiaryContainer = Color(0xFF00201A),
    background = Color(0xFFFAFBFD),
    onBackground = Color(0xFF1A1C1E),
    surface = Color(0xFFFAFBFD),
    onSurface = Color(0xFF1A1C1E),
    surfaceVariant = Color(0xFFE0E5EC),
    onSurfaceVariant = Color(0xFF525A65),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F6FA),
    surfaceContainer = Color(0xFFEDF1F7),
    surfaceContainerHigh = Color(0xFFE6ECF4),
    surfaceContainerHighest = Color(0xFFDDE5EF),
    outline = Color(0xFF747C88),
    outlineVariant = Color(0xFFC8D0DC),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

private val FihaDarkColorScheme = darkColorScheme(
    primary = Color(0xFF82B7FF),
    onPrimary = Color(0xFF002F65),
    primaryContainer = Color(0xFF00458E),
    onPrimaryContainer = Color(0xFFD6E4FF),
    secondary = Color(0xFFB6C8E2),
    onSecondary = Color(0xFF203248),
    secondaryContainer = Color(0xFF374860),
    onSecondaryContainer = Color(0xFFD3E4FF),
    tertiary = Color(0xFF99D3C3),
    onTertiary = Color(0xFF00382E),
    tertiaryContainer = Color(0xFF125043),
    onTertiaryContainer = Color(0xFFB5F0DF),
    background = Color(0xFF101317),
    onBackground = Color(0xFFE2E6EC),
    surface = Color(0xFF101317),
    onSurface = Color(0xFFE2E6EC),
    surfaceVariant = Color(0xFF2A313A),
    onSurfaceVariant = Color(0xFFA8B3C0),
    surfaceContainerLowest = Color(0xFF0B0E11),
    surfaceContainerLow = Color(0xFF161A20),
    surfaceContainer = Color(0xFF1B2027),
    surfaceContainerHigh = Color(0xFF232932),
    surfaceContainerHighest = Color(0xFF2C333E),
    outline = Color(0xFF7D8794),
    outlineVariant = Color(0xFF353E49),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val FihaTypography = Typography(
    titleLarge = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.1.sp,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontSize = 16.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.3.sp,
    ),
)

private val FihaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * Menerapkan tampilan edge-to-edge dengan status bar dan navigation bar transparan
 * yang otomatis menyesuaikan warna ikon untuk mode terang/gelap.
 */
fun ComponentActivity.applyFihaEdgeToEdge(darkTheme: Boolean) {
    val barStyle = if (darkTheme) {
        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
    } else {
        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
    }
    enableEdgeToEdge(
        statusBarStyle = barStyle,
        navigationBarStyle = barStyle,
    )
}

@Composable
fun FihaQuranTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit,
) {
    SideEffect {
        QuranColors.isDark = darkTheme
    }
    MaterialTheme(
        colorScheme = if (darkTheme) FihaDarkColorScheme else FihaLightColorScheme,
        typography = FihaTypography,
        shapes = FihaShapes,
        content = content,
    )
}
