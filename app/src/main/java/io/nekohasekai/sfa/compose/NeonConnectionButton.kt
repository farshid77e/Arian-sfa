package io.nekohasekai.sfa.compose

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.nekohasekai.sfa.R
import io.nekohasekai.sfa.constant.Status

@Composable
fun NeonConnectionButton(
    status: Status,
    onStart: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition()

    val glowAlpha by transition.animateFloat(
        initialValue = 0.40f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600),
            repeatMode = RepeatMode.Reverse,
        ),
    )

    val isBusy =
        status == Status.Starting ||
            status == Status.Stopping

    val canToggle =
        status == Status.Stopped ||
            status == Status.Started

    val buttonLabel = when (status) {
        Status.Stopped -> stringResource(R.string.action_start)
        Status.Starting -> stringResource(R.string.status_starting)
        Status.Started -> stringResource(R.string.status_started)
        Status.Stopping -> stringResource(R.string.status_stopping)
    }

    val ringBrush = Brush.sweepGradient(
        listOf(
            Color(0xFF0E9E84).copy(alpha = 0.15f),
            Color(0xFF2FE8BE).copy(alpha = glowAlpha),
            Color(0xFF74FFF0).copy(alpha = glowAlpha * 0.9f),
            Color(0xFF2FE8BE).copy(alpha = glowAlpha),
            Color(0xFF0E9E84).copy(alpha = 0.15f),
        ),
    )

    Box(
        modifier = modifier
            .size(176.dp)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF2FE8BE).copy(alpha = glowAlpha * 0.35f),
                        Color(0xFF0E9E84).copy(alpha = glowAlpha * 0.12f),
                        Color.Transparent,
                    ),
                ),
                CircleShape,
            )
            .border(
                width = 3.dp,
                brush = ringBrush,
                shape = CircleShape,
            )
            .padding(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .size(144.dp)
                .clickable(enabled = canToggle) {
                    when (status) {
                        Status.Stopped -> onStart()
                        Status.Started -> onStop()
                        else -> Unit
                    }
                },
            shape = CircleShape,
            color = Color(0xFF06171A),
            contentColor = Color(0xFFE8FFF9),
            border = BorderStroke(
                1.5.dp,
                Brush.linearGradient(
                    listOf(
                        Color(0xFF2FE8BE).copy(alpha = 0.8f),
                        Color(0xFF0E9E84).copy(alpha = 0.4f),
                    ),
                ),
            ),
            shadowElevation = 16.dp,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(42.dp),
                        color = Color(0xFF9CFFE8),
                        strokeWidth = 3.dp,
                    )
                } else {
                    Icon(
                        imageVector = if (status == Status.Started) {
                            Icons.Default.Stop
                        } else {
                            Icons.Default.PlayArrow
                        },
                        contentDescription = buttonLabel,
                        modifier = Modifier.size(48.dp),
                        tint = Color(0xFF2FE8BE),
                    )
                }

                Text(
                    text = buttonLabel,
                    color = Color(0xFFE8FFF9),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
