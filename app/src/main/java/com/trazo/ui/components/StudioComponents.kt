package com.trazo.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.trazo.ui.theme.InkMuted
import com.trazo.ui.theme.InkPrimary
import com.trazo.ui.theme.InkSecondary
import com.trazo.ui.theme.StudioAccent
import com.trazo.ui.theme.StudioBorder
import com.trazo.ui.theme.StudioSurface
import com.trazo.ui.theme.StudioSurfaceHigh

/**
 * Custom minimalist geometric Stylus Nib emblem for Trazo Studio branding.
 */
@Composable
fun TrazoBrandEmblem(
    modifier: Modifier = Modifier.size(30.dp)
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val radius = CornerRadius(w * 0.22f, w * 0.22f)
        drawRoundRect(color = StudioSurfaceHigh, cornerRadius = radius)
        drawRoundRect(
            color = StudioBorder,
            cornerRadius = radius,
            style = Stroke(width = 1.dp.toPx())
        )
        drawLine(
            color = InkPrimary,
            start = Offset(w * 0.30f, h * 0.68f),
            end = Offset(w * 0.70f, h * 0.32f),
            strokeWidth = w * 0.075f,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Machined specular frosted-glass studio container (Procreate / Adobe Fresco aesthetic).
 * Uses a subtle top-lit 1dp vertical gradient border that mimics brushed anodized glass.
 */
@Composable
fun StudioGlassPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    borderColor: Color = StudioBorder,
    backgroundAlpha: Float = 0.96f,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier,
        shape = shape,
        color = StudioSurface.copy(alpha = backgroundAlpha.coerceIn(0.9f, 1f)),
        border = BorderStroke(1.dp, borderColor),
        content = content
    )
}

/**
 * Refined monochrome studio toolbar button with crisp active glow pill.
 */
@Composable
fun StudioToolIconButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean = false,
    enabled: Boolean = true,
    activeTint: Color = com.trazo.ui.theme.OnStudioAccent,
    activeContainer: Color = StudioAccent,
    inactiveTint: Color = InkSecondary,
    size: Dp = 36.dp,
    iconSize: Dp = 18.dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(if (active) activeContainer else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = when {
                !enabled -> InkMuted.copy(alpha = 0.35f)
                active -> activeTint
                else -> inactiveTint
            },
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Authentic Procreate / Adobe Fresco Left-Edge Vertical Precision Slider.
 * - When [isTaperedSizeTrack] is true: draws a classic tapered cone (wide top -> pinpoint bottom)
 *   that visually communicates brush diameter without clutter.
 * - When false (Opacity mode): draws a subtle checkered-to-solid alpha gradient bar tinted with [liveColor].
 */
@Composable
fun StudioVerticalSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    accentColor: Color = StudioAccent,
    liveColor: Color = Color.White,
    isTaperedSizeTrack: Boolean = false,
    onDraggingChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val fraction = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start))
        .coerceIn(0f, 1f)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .width(36.dp)
            .height(126.dp)
            .clip(RoundedCornerShape(10.dp))
            .pointerInput(valueRange) {
                detectTapGestures { offset ->
                    val f = (1f - (offset.y / size.height.toFloat())).coerceIn(0f, 1f)
                    onValueChange(valueRange.start + f * (valueRange.endInclusive - valueRange.start))
                }
            }
            .pointerInput(valueRange) {
                detectDragGestures(
                    onDragStart = { onDraggingChanged(true) },
                    onDragEnd = { onDraggingChanged(false) },
                    onDragCancel = { onDraggingChanged(false) }
                ) { change, _ ->
                    change.consume()
                    val f = (1f - (change.position.y / size.height.toFloat())).coerceIn(0f, 1f)
                    onValueChange(valueRange.start + f * (valueRange.endInclusive - valueRange.start))
                }
            }
    ) {
        Canvas(
            modifier = Modifier
                .width(26.dp)
                .height(112.dp)
        ) {
            val cx = size.width / 2f
            val topPad = 8.dp.toPx()
            val bottomPad = 8.dp.toPx()
            val usableH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
            val thumbY = topPad + (1f - fraction) * usableH

            if (isTaperedSizeTrack) {
                // Iconic tapered trapezoid track: wide at top (11dp), pinpoint at bottom (3dp)
                val topHalf = 5.5.dp.toPx()
                val botHalf = 1.6.dp.toPx()
                val bgCone = Path().apply {
                    moveTo(cx - topHalf, topPad)
                    lineTo(cx + topHalf, topPad)
                    lineTo(cx + botHalf, size.height - bottomPad)
                    lineTo(cx - botHalf, size.height - bottomPad)
                    close()
                }
                drawPath(bgCone, color = StudioSurfaceHigh)

                val widthAtThumb = botHalf + (topHalf - botHalf) * fraction
                val fillCone = Path().apply {
                    moveTo(cx - widthAtThumb, thumbY)
                    lineTo(cx + widthAtThumb, thumbY)
                    lineTo(cx + botHalf, size.height - bottomPad)
                    lineTo(cx - botHalf, size.height - bottomPad)
                    close()
                }
                drawPath(fillCone, color = accentColor)
            } else {
                // Opacity bar: subtle alpha fade from transparent bottom to vivid top
                val trackW = 6.dp.toPx()
                drawRoundRect(
                    color = StudioSurfaceHigh,
                    topLeft = Offset(cx - trackW / 2f, topPad),
                    size = Size(trackW, usableH),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                )
                val activeH = (size.height - bottomPad) - thumbY
                if (activeH > 0f) {
                    drawRoundRect(
                        color = liveColor,
                        topLeft = Offset(cx - trackW / 2f, thumbY),
                        size = Size(trackW, activeH),
                        cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                    )
                }
            }

            val thumbW = 16.dp.toPx()
            val thumbH = 4.dp.toPx()
            drawRoundRect(
                color = InkPrimary,
                topLeft = Offset(cx - thumbW / 2f, thumbY - thumbH / 2f),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(thumbH / 2f, thumbH / 2f)
            )
        }
    }
}

/**
 * Precision horizontal pro slider with machined specular thumb and tabular readout pill.
 */
@Composable
fun StudioSlimSlider(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    accentColor: Color = StudioAccent,
    modifier: Modifier = Modifier
) {
    val fraction = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start))
        .coerceIn(0f, 1f)

    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = InkSecondary
            )
            Surface(
                color = StudioSurfaceHigh,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.08f))
            ) {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelSmall,
                    color = InkPrimary,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                )
            }
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(valueRange) {
                    detectTapGestures { offset ->
                        val f = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onValueChange(valueRange.start + f * (valueRange.endInclusive - valueRange.start))
                    }
                }
                .pointerInput(valueRange) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val f = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onValueChange(valueRange.start + f * (valueRange.endInclusive - valueRange.start))
                    }
                }
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp)
            ) {
                val cy = size.height / 2f
                val pad = 8.dp.toPx()
                val usableW = (size.width - pad * 2f).coerceAtLeast(1f)
                val thumbX = pad + fraction * usableW

                drawLine(
                    color = StudioSurfaceHigh,
                    start = Offset(pad, cy),
                    end = Offset(size.width - pad, cy),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = accentColor,
                    start = Offset(pad, cy),
                    end = Offset(thumbX, cy),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = InkPrimary,
                    radius = 6.dp.toPx(),
                    center = Offset(thumbX, cy)
                )
            }
        }
    }
}

@Composable
fun StudioSectionHeader(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = InkMuted,
        modifier = modifier
    )
}
