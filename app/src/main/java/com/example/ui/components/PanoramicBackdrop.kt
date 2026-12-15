package com.example.ui.components

import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.DashboardCustomization
import com.example.data.local.PanoramaPreset
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class ParticleSeed(
    val xFrac: Float,
    val yFrac: Float,
    val radius: Float,
    val speed: Float,
    val alpha: Float
)

@Composable
fun PanoramicBackdrop(
    customization: DashboardCustomization,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    val infiniteTransition = rememberInfiniteTransition(label = "panorama")

    val panPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 28000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "panPhase"
    )

    val particleTick by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "particleTick"
    )

    val particles = remember {
        val rng = Random(42)
        List(36) {
            ParticleSeed(
                xFrac = rng.nextFloat(),
                yFrac = rng.nextFloat(),
                radius = 1.5f + rng.nextFloat() * 3.0f,
                speed = 0.5f + rng.nextFloat() * 1.2f,
                alpha = 0.25f + rng.nextFloat() * 0.55f
            )
        }
    }

    Box(modifier = modifier.fillMaxSize().background(ObsidianBase)) {
        val panScale = if (customization.parallaxEnabled) 1.18f else 1.02f
        val panTranslateX = if (customization.parallaxEnabled) sin(panPhase) * 38f else 0f
        val panTranslateY = if (customization.parallaxEnabled) cos(panPhase * 0.5f) * 14f else 0f

        val imageModifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = panScale
                scaleY = panScale
                translationX = panTranslateX
                translationY = panTranslateY
            }

        if (customization.panoramaId == PanoramaPreset.CUSTOM.id && !customization.customPanoramaUri.isNullOrBlank()) {
            AsyncImage(
                model = Uri.parse(customization.customPanoramaUri),
                contentDescription = "Custom panoramic wallpaper",
                contentScale = ContentScale.Crop,
                modifier = imageModifier
            )
        } else {
            val resId = when (customization.panoramaId) {
                PanoramaPreset.END_NEBULA.id -> R.drawable.img_panorama_end_nebula
                PanoramaPreset.CHERRY_SANCTUARY.id -> R.drawable.img_panorama_cherry_sanctuary
                else -> R.drawable.img_panorama_voxel_citadel
            }
            Image(
                painter = painterResource(id = resId),
                contentDescription = "Panoramic client wallpaper",
                contentScale = ContentScale.Crop,
                modifier = imageModifier
            )
        }

        // Atmospheric obsidian vignette so HUD & cards stay ultra-crisp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            ObsidianBase.copy(alpha = 0.52f),
                            ObsidianBase.copy(alpha = 0.72f),
                            ObsidianBase.copy(alpha = 0.94f)
                        )
                    )
                )
        )

        // Live Wallpaper animated ember/stardust particle layer
        if (customization.liveWallpaperEnabled) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                particles.forEach { p ->
                    val y = ((p.yFrac - particleTick * p.speed + 2f) % 1f) * h
                    val x = (p.xFrac * w + sin((particleTick * 2 * PI + p.yFrac * 10).toDouble()).toFloat() * 18f)
                    drawCircle(
                        color = accent.copy(alpha = p.alpha * 0.55f),
                        radius = p.radius * 2.1f,
                        center = Offset(x, y)
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = p.alpha * 0.75f),
                        radius = p.radius * 0.8f,
                        center = Offset(x, y)
                    )
                }
            }
        }
    }
}

@Composable
fun VelocityGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
    highlightBorder: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val borderColor = if (highlightBorder) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    } else {
        ObsidianBorder.copy(alpha = 0.7f)
    }
    val containerColor = ObsidianSurface.copy(alpha = 0.84f)
    val shape = RoundedCornerShape(cornerRadius)

    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = 4.dp,
            content = { androidx.compose.foundation.layout.Column(content = content) }
        )
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = 4.dp,
            content = { androidx.compose.foundation.layout.Column(content = content) }
        )
    }
}

@Composable
fun CompatScoreBadge(score: Int, modifier: Modifier = Modifier) {
    val color = when {
        score >= 85 -> StatusEmerald
        score >= 65 -> StatusAmber
        else -> StatusCrimson
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f))
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "$score% COMPAT",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = color
            )
        }
    }
}
