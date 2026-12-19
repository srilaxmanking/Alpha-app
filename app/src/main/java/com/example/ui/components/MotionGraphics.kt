package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.LocalAetherColors
import kotlin.math.PI
import kotlin.math.sin

enum class OrbVisualState {
    IDLE,
    LISTENING,
    THINKING_LOCAL,
    THINKING_CLOUD,
    SPEAKING
}

@Composable
fun AetherMotionOrb(
    state: OrbVisualState,
    voiceLevel: Float = 0f,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val aetherColors = LocalAetherColors.current

    val infiniteTransition = rememberInfiniteTransition(label = "alpha_orb_motion")

    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    OrbVisualState.IDLE -> 9000
                    OrbVisualState.LISTENING -> 2000
                    OrbVisualState.THINKING_LOCAL -> 1400
                    OrbVisualState.THINKING_CLOUD -> 1500
                    OrbVisualState.SPEAKING -> 2400
                },
                easing = LinearEasing
            )
        ),
        label = "orb_rotation"
    )

    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (state == OrbVisualState.IDLE) 2400 else 800,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_pulse"
    )

    val smoothLevel by animateFloatAsState(
        targetValue = voiceLevel.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 320f),
        label = "voice_level"
    )

    val accent = when (state) {
        OrbVisualState.THINKING_LOCAL -> aetherColors.ecoMint
        else -> colors.primary
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.alpha_logo_foreground_1796648121089),
            contentDescription = "Alpha logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize(0.84f)
                .clip(CircleShape)
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val minDim = this.size.minDimension

            if (state != OrbVisualState.IDLE) {
                drawCircle(
                    color = accent.copy(alpha = (1f - pulse) * 0.45f),
                    radius = minDim * (0.45f + smoothLevel * 0.05f),
                    center = center,
                    style = Stroke(width = minDim * 0.04f)
                )
            }

            rotate(degrees = rotation, pivot = center) {
                val arcRadius = minDim * 0.46f
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color.Transparent,
                            accent,
                            Color.White,
                            Color.Transparent
                        ),
                        center = center
                    ),
                    startAngle = 0f,
                    sweepAngle = if (state == OrbVisualState.IDLE) 140f else 220f,
                    useCenter = false,
                    topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
                    size = Size(arcRadius * 2f, arcRadius * 2f),
                    style = Stroke(width = minDim * 0.05f, cap = StrokeCap.Round)
                )
            }
        }
    }
}

@Composable
fun CyanMotionLoadingCard(
    statusLabel: String,
    isCloudMode: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val aetherColors = LocalAetherColors.current
    val infiniteTransition = rememberInfiniteTransition(label = "alpha_loading_motion")

    val shimmerProgress by infiniteTransition.animateFloat(
        initialValue = -0.3f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = FastOutSlowInEasing)
        ),
        label = "shimmer_x"
    )

    val dotPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = LinearEasing)
        ),
        label = "dot_phase"
    )

    val accent = if (isCloudMode) colors.primary else aetherColors.ecoMint

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainer,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (i in 0..2) {
                        val bounce = (sin(dotPhase + i * 1.1f) + 1f) / 2f
                        Box(
                            modifier = Modifier
                                .size((6 + bounce * 3).dp)
                                .clip(CircleShape)
                                .background(
                                    if (i == 1) Color.White else accent
                                )
                        )
                    }
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface
                )
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp)
            ) {
                val widths = listOf(0.88f, 0.64f)
                val barHeight = 5.dp.toPx()
                val spacing = 9.dp.toPx()
                val sweepX = shimmerProgress * size.width

                for (i in widths.indices) {
                    val y = i * spacing
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                colors.surfaceContainerHigh,
                                accent.copy(alpha = 0.5f),
                                colors.surfaceContainerHigh
                            ),
                            startX = sweepX - size.width * 0.35f,
                            endX = sweepX + size.width * 0.35f
                        ),
                        topLeft = Offset(0f, y),
                        size = Size(size.width * widths[i], barHeight),
                        cornerRadius = CornerRadius(barHeight / 2f, barHeight / 2f)
                    )
                }
            }
        }
    }
}

@Composable
fun VoiceWaveformBars(
    active: Boolean,
    voiceLevel: Float,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val infiniteTransition = rememberInfiniteTransition(label = "voice_bars")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = LinearEasing)
        ),
        label = "bar_phase"
    )

    Row(
        modifier = modifier.height(24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.5.dp)
    ) {
        val barCount = 7
        for (i in 0 until barCount) {
            val factor = if (active) {
                val wave = (sin(phase + i * 0.75f) + 1f) / 2f
                (0.28f + wave * 0.48f + voiceLevel * 0.34f).coerceIn(0.22f, 1f)
            } else {
                0.22f
            }
            Box(
                modifier = Modifier
                    .width(3.5.dp)
                    .height((22 * factor).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(colors.primary, Color.White)
                        )
                    )
            )
        }
    }
}
