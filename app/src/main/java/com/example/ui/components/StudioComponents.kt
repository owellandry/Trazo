package com.example.ui.components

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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.StudioAccent
import com.example.ui.theme.StudioSurfaceHigh
import com.example.ui.theme.StylusTeal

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
        // Dark machined badge backdrop
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF282A33), Color(0xFF16171C)),
                start = Offset(0f, 0f),
                end = Offset(w, h)
            ),
            cornerRadius = CornerRadius(w * 0.28f, w * 0.28f)
        )
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.04f))
            ),
            cornerRadius = CornerRadius(w * 0.28f, w * 0.28f),
            style = Stroke(width = 1.dp.toPx())
        )
        // Stylized calligraphy ink ribbon curve
        val ribbon = Path().apply {
            moveTo(w * 0.22f, h * 0.76f)
            cubicTo(w * 0.34f, h * 0.56f, w * 0.54f, h * 0.78f, w * 0.78f, h * 0.58f)
        }
        drawPath(
            path = ribbon,
            brush = Brush.horizontalGradient(listOf(StudioAccent, StylusTeal)),
            style = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        // Precision stylus nib silhouette pointing diagonally
        val nib = Path().apply {
            moveTo(w * 0.24f, h * 0.72f)
            lineTo(w * 0.42f, h * 0.36f)
            lineTo(w * 0.72f, h * 0.22f)
            lineTo(w * 0.62f, h * 0.52f)
            close()
        }
        drawPath(
            path = nib,
            brush = Brush.linearGradient(listOf(Color.White, Color(0xFFBCC4D6)))
        )
        // Nib center ink slit dot
        drawCircle(
            color = Color(0xFF14151A),
            radius = w * 0.05f,
            center = Offset(w * 0.48f, h * 0.47f)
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
    cornerRadius: Dp = 14.dp,
    borderColor: Color = Color.White.copy(alpha = 0.12f),
    backgroundAlpha: Float = 0.90f,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .shadow(
                elevation = 14.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.65f),
                spotColor = Color.Black.copy(alpha = 0.75f)
            )
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF222329).copy(alpha = backgroundAlpha),
                        Color(0xFF17181C).copy(alpha = (backgroundAlpha + 0.04f).coerceAtMost(0.98f))
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        borderColor,
                        borderColor.copy(alpha = borderColor.alpha * 0.25f)
                    )
                ),
                shape = shape
            )
    ) {
        content()
    }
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
    activeTint: Color = Color.White,
    activeContainer: Color = StudioAccent,
    inactiveTint: Color = InkSecondary,
    size: Dp = 36.dp,
    iconSize: Dp = 18.dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                if (active) {
                    Brush.verticalGradient(
                        listOf(activeContainer, activeContainer.copy(alpha = 0.82f))
                    )
                } else {
                    Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                }
            )
            .then(
                if (active) {
                    Modifier.border(
                        width = 0.8.dp,
                        color = Color.White.copy(alpha = 0.28f),
                        shape = shape
                    )
                } else Modifier
            )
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
                drawPath(bgCone, color = Color(0xFF2D2F38))

                // Filled lower portion up to thumb
                val widthAtThumb = botHalf + (topHalf - botHalf) * fraction
                val fillCone = Path().apply {
                    moveTo(cx - widthAtThumb, thumbY)
                    lineTo(cx + widthAtThumb, thumbY)
                    lineTo(cx + botHalf, size.height - bottomPad)
                    lineTo(cx - botHalf, size.height - bottomPad)
                    close()
                }
                drawPath(
                    fillCone,
                    brush = Brush.verticalGradient(
                        colors = listOf(accentColor, accentColor.copy(alpha = 0.55f)),
                        startY = thumbY,
                        endY = size.height - bottomPad
                    )
                )
            } else {
                // Opacity bar: subtle alpha fade from transparent bottom to vivid top
                val trackW = 6.dp.toPx()
                drawRoundRect(
                    color = Color(0xFF262830),
                    topLeft = Offset(cx - trackW / 2f, topPad),
                    size = Size(trackW, usableH),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                )
                val activeH = (size.height - bottomPad) - thumbY
                if (activeH > 0f) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(liveColor.copy(alpha = 0.92f), liveColor.copy(alpha = 0.12f)),
                            startY = topPad,
                            endY = size.height - bottomPad
                        ),
                        topLeft = Offset(cx - trackW / 2f, thumbY),
                        size = Size(trackW, activeH),
                        cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                    )
                }
            }

            // Machined horizontal capsule thumb with subtle dark center notch
            val thumbW = 20.dp.toPx()
            val thumbH = 8.dp.toPx()
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.45f),
                topLeft = Offset(cx - thumbW / 2f, thumbY - thumbH / 2f + 1.2.dp.toPx()),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(thumbH / 2f, thumbH / 2f)
            )
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color.White, Color(0xFFD5D8E2))),
                topLeft = Offset(cx - thumbW / 2f, thumbY - thumbH / 2f),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(thumbH / 2f, thumbH / 2f)
            )
            drawLine(
                color = Color(0xFF20222A),
                start = Offset(cx - 4.dp.toPx(), thumbY),
                end = Offset(cx + 4.dp.toPx(), thumbY),
                strokeWidth = 1.4.dp.toPx(),
                cap = StrokeCap.Round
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
                    color = Color(0xFF2B2D36),
                    start = Offset(pad, cy),
                    end = Offset(size.width - pad, cy),
                    strokeWidth = 3.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(accentColor.copy(alpha = 0.7f), accentColor),
                        startX = pad,
                        endX = thumbX.coerceAtLeast(pad + 1f)
                    ),
                    start = Offset(pad, cy),
                    end = Offset(thumbX, cy),
                    strokeWidth = 3.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = Color.Black.copy(alpha = 0.5f),
                    radius = 8.dp.toPx(),
                    center = Offset(thumbX, cy + 1.dp.toPx())
                )
                drawCircle(
                    brush = Brush.verticalGradient(listOf(Color.White, Color(0xFFD0D4DF))),
                    radius = 6.5.dp.toPx(),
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
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = InkMuted,
        modifier = modifier
    )
}
