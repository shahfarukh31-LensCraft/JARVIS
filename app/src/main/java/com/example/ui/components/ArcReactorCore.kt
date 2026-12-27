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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.AssistantStatus
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.AntiqueGold
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.MoltenGold
import com.example.ui.theme.ObsidianBlack
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun ArcReactorCore(
    status: AssistantStatus,
    rmsLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 236.dp
) {
    val transition = rememberInfiniteTransition(label = "arc_reactor")
    val slowRotate by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (status) {
                    AssistantStatus.THINKING -> 2600
                    AssistantStatus.LISTENING -> 5200
                    AssistantStatus.SPEAKING -> 4200
                    else -> 18000
                },
                easing = LinearEasing
            )
        ),
        label = "slow_rotate"
    )
    val counterRotate by transition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (status) {
                    AssistantStatus.THINKING -> 1800
                    AssistantStatus.LISTENING -> 3600
                    else -> 12000
                },
                easing = LinearEasing
            )
        ),
        label = "counter_rotate"
    )
    val breathe by transition.animateFloat(
        initialValue = 0.86f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathe"
    )
    val smoothRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 280f, dampingRatio = 0.7f),
        label = "rms"
    )

    val coreAccent: Color = when (status) {
        AssistantStatus.LISTENING -> ArcCyan
        AssistantStatus.THINKING -> ChampagneGold
        AssistantStatus.SPEAKING -> MoltenGold
        AssistantStatus.WAKE_ARMED -> MoltenGold
        AssistantStatus.STANDBY -> AntiqueGold
    }

    val cd = stringResource(R.string.tap_reactor_cd)
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_arc_backdrop_1798383216495)
    } else {
        null
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .semantics { contentDescription = cd }
            .testTag("arc_reactor_button")
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = coreAccent),
                role = Role.Button,
                onClick = onClick
            )
    ) {
        AsyncImage(
            model = R.drawable.img_arc_backdrop_1798383216495,
            contentDescription = null,
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (status == AssistantStatus.STANDBY) 0.28f else 0.48f)
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val maxR = minOf(this.size.width, this.size.height) / 2f

            // Ambient radial glow
            val glowRadius = maxR * (0.90f + smoothRms * 0.10f) * breathe
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        coreAccent.copy(alpha = if (status == AssistantStatus.STANDBY) 0.18f else 0.34f),
                        MoltenGold.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = glowRadius
                ),
                radius = glowRadius,
                center = center
            )

            // Outer tick ring
            rotate(degrees = slowRotate, pivot = center) {
                val tickOuter = maxR * 0.90f
                val tickInner = maxR * 0.84f
                for (i in 0 until 36) {
                    val angle = i * 10.0 * PI / 180.0
                    val isMajor = i % 3 == 0
                    val inner = if (isMajor) tickInner - maxR * 0.025f else tickInner
                    val start = Offset(
                        center.x + (cos(angle) * inner).toFloat(),
                        center.y + (sin(angle) * inner).toFloat()
                    )
                    val end = Offset(
                        center.x + (cos(angle) * tickOuter).toFloat(),
                        center.y + (sin(angle) * tickOuter).toFloat()
                    )
                    drawLine(
                        color = if (isMajor) coreAccent.copy(alpha = 0.85f) else MoltenGold.copy(alpha = 0.35f),
                        start = start,
                        end = end,
                        strokeWidth = if (isMajor) 2.5f else 1.2f,
                        cap = StrokeCap.Round
                    )
                }
            }

            // Segmented mid arc ring
            rotate(degrees = counterRotate, pivot = center) {
                val arcR = maxR * 0.72f
                val topLeft = Offset(center.x - arcR, center.y - arcR)
                val arcSize = Size(arcR * 2, arcR * 2)
                for (i in 0 until 3) {
                    drawArc(
                        color = coreAccent.copy(alpha = 0.72f),
                        startAngle = i * 120f + 12f,
                        sweepAngle = 82f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = maxR * 0.055f, cap = StrokeCap.Round)
                    )
                }
            }

            // Secondary ring reacting to audio RMS
            val pulseR = maxR * (0.54f + smoothRms * 0.09f) * breathe
            drawCircle(
                color = coreAccent.copy(alpha = 0.55f),
                radius = pulseR,
                center = center,
                style = Stroke(width = 3f)
            )

            // Inner obsidian shield
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        coreAccent.copy(alpha = 0.32f),
                        ObsidianBlack.copy(alpha = 0.90f)
                    ),
                    center = center,
                    radius = maxR * 0.45f
                ),
                radius = maxR * 0.45f,
                center = center
            )

            // Iconic Stark inverted triangular core
            val triR = maxR * (0.31f + smoothRms * 0.04f)
            val triPath = Path().apply {
                for (k in 0 until 3) {
                    val deg = 90.0 + k * 120.0
                    val rad = deg * PI / 180.0
                    val px = center.x + (cos(rad) * triR).toFloat()
                    val py = center.y + (sin(rad) * triR).toFloat()
                    if (k == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            drawPath(
                path = triPath,
                color = coreAccent.copy(alpha = 0.92f),
                style = Stroke(width = 5f, cap = StrokeCap.Round)
            )
            val innerTriR = triR * 0.58f
            val innerTriPath = Path().apply {
                for (k in 0 until 3) {
                    val deg = 90.0 + k * 120.0
                    val rad = deg * PI / 180.0
                    val px = center.x + (cos(rad) * innerTriR).toFloat()
                    val py = center.y + (sin(rad) * innerTriR).toFloat()
                    if (k == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }
            drawPath(
                path = innerTriPath,
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.95f), coreAccent),
                    center = center,
                    radius = innerTriR
                )
            )
        }
    }
}
