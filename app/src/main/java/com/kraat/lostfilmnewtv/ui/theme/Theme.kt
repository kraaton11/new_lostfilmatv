package com.kraat.lostfilmnewtv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.imageResource
import androidx.tv.material3.MaterialTheme as TvMaterialTheme
import androidx.tv.material3.Shapes as TvShapes
import androidx.tv.material3.Typography as TvTypography
import androidx.tv.material3.darkColorScheme as tvDarkColorScheme
import androidx.tv.material3.lightColorScheme as tvLightColorScheme
import com.kraat.lostfilmnewtv.R

@Composable
fun LostFilmTheme(theme: AppTheme = AppTheme.CLASSIC, content: @Composable () -> Unit) {
    val colors = theme.colors()
    val isLight = theme == AppTheme.PORCELAIN
    val materialScheme = remember(colors, isLight) {
        val scheme = if (isLight) lightColorScheme() else darkColorScheme()
        scheme.copy(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            surfaceTint = colors.accent,
            secondary = colors.accentSecondary,
            onSecondary = colors.onAccentSecondary,
            background = colors.backgroundPrimary,
            surface = colors.backgroundSurface,
            surfaceVariant = colors.panelSurfaceStrong,
            onBackground = colors.textPrimary,
            onSurface = colors.textPrimary,
            onSurfaceVariant = colors.textSecondary,
            outline = colors.textMuted,
            outlineVariant = colors.panelBorder,
            surfaceContainer = colors.backgroundSurface,
            surfaceContainerHigh = colors.panelSurfaceStrong,
            error = colors.statusError,
            errorContainer = colors.errorSurface,
            onErrorContainer = colors.textPrimary,
        )
    }
    val tvScheme = remember(colors, isLight) {
        val scheme = if (isLight) tvLightColorScheme() else tvDarkColorScheme()
        scheme.copy(
            primary = colors.accent,
            onPrimary = colors.onAccent,
            surfaceTint = colors.accent,
            secondary = colors.accentSecondary,
            onSecondary = colors.onAccentSecondary,
            background = colors.backgroundPrimary,
            surface = colors.backgroundSurface,
            surfaceVariant = colors.panelSurfaceStrong,
            onBackground = colors.textPrimary,
            onSurface = colors.textPrimary,
            onSurfaceVariant = colors.textSecondary,
            inverseOnSurface = colors.backgroundPrimary,
            border = colors.textMuted,
            borderVariant = colors.panelBorder,
            error = colors.statusError,
            errorContainer = colors.errorSurface,
            onErrorContainer = colors.textPrimary,
        )
    }
    val resources = LocalResources.current
    val logo = remember(resources) {
        lazy { ImageBitmap.imageResource(resources, R.drawable.ic_lf_logo) }
    }
    CompositionLocalProvider(
        LocalLostFilmColors provides colors,
        LocalLogoBitmap provides logo,
    ) {
        TvMaterialTheme(
            colorScheme = tvScheme,
            shapes = TelevisionShapes,
            typography = TelevisionTypography,
        ) {
            MaterialTheme(
                colorScheme = materialScheme,
                shapes = MaterialShapes,
                typography = MaterialTypography,
                content = content,
            )
        }
    }
}

private val MaterialShapes = Shapes(
    extraSmall = LostFilmShapes.Small,
    small = LostFilmShapes.Medium,
    medium = LostFilmShapes.Large,
    large = LostFilmShapes.ExtraLarge,
    extraLarge = LostFilmShapes.Panel,
)

private val TelevisionShapes = TvShapes(
    extraSmall = LostFilmShapes.Small,
    small = LostFilmShapes.Medium,
    medium = LostFilmShapes.Large,
    large = LostFilmShapes.ExtraLarge,
    extraLarge = LostFilmShapes.Panel,
)

private val MaterialTypography = Typography(
    headlineMedium = LostFilmTypography.ScreenTitle,
    titleLarge = LostFilmTypography.PanelTitle,
)

private val TelevisionTypography = TvTypography(
    headlineMedium = LostFilmTypography.ScreenTitle,
    titleLarge = LostFilmTypography.PanelTitle,
)

private val LocalLogoBitmap = staticCompositionLocalOf<Lazy<ImageBitmap>?> { null }

@Composable
internal fun logoBitmap(): ImageBitmap =
    LocalLogoBitmap.current?.value ?: ImageBitmap.imageResource(R.drawable.ic_lf_logo)
