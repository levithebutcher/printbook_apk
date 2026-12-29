package io.github.levithebutcher.printbook.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.levithebutcher.printbook.ui.theme.LocalPrintBookPalette
import kotlin.math.roundToInt

enum class PrintBookTab(val label: String) {
    HOME("Home"),
    PHOTO("Photo"),
    ID("ID"),
    PRINT("Print"),
}

/** Root backdrop with subtle ambient gradient orbs behind frosted glass cards. */
@Composable
fun GlassBackdrop(content: @Composable BoxScope.() -> Unit) {
    val p = LocalPrintBookPalette.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(p.background),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(p.accent1.copy(alpha = if (p.isLight) 0.16f else 0.18f), Color.Transparent),
                    center = Offset(size.width * 0.12f, size.height * 0.08f),
                    radius = size.width * 0.65f,
                ),
                center = Offset(size.width * 0.12f, size.height * 0.08f),
                radius = size.width * 0.65f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(p.accent2.copy(alpha = if (p.isLight) 0.14f else 0.16f), Color.Transparent),
                    center = Offset(size.width * 0.9f, size.height * 0.85f),
                    radius = size.width * 0.7f,
                ),
                center = Offset(size.width * 0.9f, size.height * 0.85f),
                radius = size.width * 0.7f,
            )
        }
        content()
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val p = LocalPrintBookPalette.current
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(p.glassCard)
            .border(1.dp, p.glassBorder, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        content = content,
    )
}

/**
 * Floating iOS-style frosted glassmorphic pill bottom navigation bar with:
 * - Single shared "liquid glass" droplet indicator that stretches (dual-speed springs) while sliding
 * - Full horizontal thumb drag across tabs with haptic ticks on tab boundaries
 * - Glossy top specular sheen & subtle active icon pop
 */
@Composable
fun GlassBottomNavBar(
    selectedTab: PrintBookTab,
    glassEnabled: Boolean,
    onSelect: (PrintBookTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalPrintBookPalette.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val tabs = PrintBookTab.entries
    val containerColor = if (glassEnabled) p.glassPill else p.surfaceElevated
    val borderColor = if (glassEnabled) p.glassPillBorder else p.glassBorder

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(selectedTab.ordinal.toFloat()) }
    var lastHapticTab by remember { mutableIntStateOf(selectedTab.ordinal) }
    var prevTargetIndex by remember { mutableIntStateOf(selectedTab.ordinal) }

    val targetIndex = if (isDragging) dragFraction else selectedTab.ordinal.toFloat()
    val movingRight = targetIndex >= prevTargetIndex
    if (!isDragging && prevTargetIndex != selectedTab.ordinal) {
        prevTargetIndex = selectedTab.ordinal
    }

    // Two slightly different springs: leading edge shoots forward, trailing edge follows for a slippery water stretch.
    val fastSpring = spring<Float>(dampingRatio = 0.68f, stiffness = 420f)
    val slowSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 210f)

    val leftPos by animateFloatAsState(
        targetValue = targetIndex,
        animationSpec = if (isDragging) spring(stiffness = Spring.StiffnessHigh) else if (movingRight) slowSpring else fastSpring,
        label = "droplet-left",
    )
    val rightPos by animateFloatAsState(
        targetValue = targetIndex + 1f,
        animationSpec = if (isDragging) spring(stiffness = Spring.StiffnessHigh) else if (movingRight) fastSpring else slowSpring,
        label = "droplet-right",
    )

    val highlightedIndex = if (isDragging) dragFraction.roundToInt().coerceIn(0, tabs.lastIndex) else selectedTab.ordinal

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(elevation = if (glassEnabled) 20.dp else 8.dp, shape = CircleShape, clip = false)
                .clip(CircleShape)
                .background(containerColor)
                .border(1.dp, borderColor, CircleShape)
                .padding(6.dp)
                .pointerInput(tabs.size) {
                    val slotWidthPx = size.width.toFloat() / tabs.size
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            val raw = ((offset.x / slotWidthPx) - 0.5f).coerceIn(0f, tabs.lastIndex.toFloat())
                            dragFraction = raw
                            val idx = raw.roundToInt()
                            lastHapticTab = idx
                            prevTargetIndex = idx
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val raw = ((change.position.x / slotWidthPx) - 0.5f).coerceIn(0f, tabs.lastIndex.toFloat())
                            dragFraction = raw
                            val idx = raw.roundToInt()
                            if (idx != lastHapticTab) {
                                lastHapticTab = idx
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                        onDragEnd = {
                            val chosen = dragFraction.roundToInt().coerceIn(0, tabs.lastIndex)
                            isDragging = false
                            prevTargetIndex = selectedTab.ordinal
                            if (tabs[chosen] != selectedTab) {
                                onSelect(tabs[chosen])
                            }
                        },
                        onDragCancel = {
                            isDragging = false
                        },
                    )
                },
        ) {
            val slotWidth = maxWidth / tabs.size
            val slotWidthPx = with(density) { slotWidth.toPx() }
            val startPx = leftPos.coerceAtLeast(0f) * slotWidthPx
            val endPx = rightPos.coerceAtMost(tabs.size.toFloat()) * slotWidthPx
            val pillWidthDp = with(density) { (endPx - startPx).coerceAtLeast(slotWidthPx * 0.85f).toDp() }

            // Shared slippery water-droplet indicator
            Box(
                modifier = Modifier
                    .offset { IntOffset(startPx.roundToInt(), 0) }
                    .width(pillWidthDp)
                    .height(56.dp)
                    .clip(CircleShape)
                    .background(p.activePillBrush)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (p.isLight) 0.55f else 0.18f),
                                Color.Transparent,
                                Color.White.copy(alpha = if (p.isLight) 0.18f else 0.04f),
                            ),
                        ),
                    )
                    .border(1.dp, p.accent1.copy(alpha = if (isDragging) 0.62f else 0.42f), CircleShape),
            )

            // Foreground tab icons + labels
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, tab ->
                    val active = index == highlightedIndex
                    val contentColor by animateColorAsState(
                        targetValue = if (active) (if (p.isLight) p.accent1 else Color.White) else p.textMuted,
                        label = "nav-color-$index",
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (active) 1.1f else 1f,
                        animationSpec = spring(dampingRatio = 0.52f, stiffness = 460f),
                        label = "nav-scale-$index",
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                if (tab != selectedTab) {
                                    prevTargetIndex = selectedTab.ordinal
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(tab)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                        ) {
                            TabGlyph(
                                tab = tab,
                                tint = contentColor,
                                modifier = Modifier
                                    .size(18.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    },
                            )
                            Text(
                                text = tab.label,
                                style = TextStyle(
                                    color = contentColor,
                                    fontSize = 11.sp,
                                    lineHeight = 12.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabGlyph(tab: PrintBookTab, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (tab) {
            PrintBookTab.HOME -> {
                val roof = Path().apply {
                    moveTo(w * 0.14f, h * 0.48f)
                    lineTo(w * 0.5f, h * 0.18f)
                    lineTo(w * 0.86f, h * 0.48f)
                }
                drawPath(roof, tint, style = stroke)
                val body = Path().apply {
                    moveTo(w * 0.25f, h * 0.45f)
                    lineTo(w * 0.25f, h * 0.82f)
                    lineTo(w * 0.75f, h * 0.82f)
                    lineTo(w * 0.75f, h * 0.45f)
                }
                drawPath(body, tint, style = stroke)
            }
            PrintBookTab.PHOTO -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.12f, h * 0.18f),
                    size = Size(w * 0.76f, h * 0.64f),
                    cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                    style = stroke,
                )
                drawCircle(color = tint, radius = w * 0.08f, center = Offset(w * 0.35f, h * 0.39f))
                val hills = Path().apply {
                    moveTo(w * 0.18f, h * 0.76f)
                    lineTo(w * 0.44f, h * 0.5f)
                    lineTo(w * 0.62f, h * 0.66f)
                    lineTo(w * 0.75f, h * 0.54f)
                    lineTo(w * 0.86f, h * 0.72f)
                }
                drawPath(hills, tint, style = stroke)
            }
            PrintBookTab.ID -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.1f, h * 0.2f),
                    size = Size(w * 0.8f, h * 0.6f),
                    cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                    style = stroke,
                )
                drawCircle(color = tint, radius = w * 0.1f, center = Offset(w * 0.34f, h * 0.44f), style = stroke)
                drawLine(tint, Offset(w * 0.54f, h * 0.42f), Offset(w * 0.78f, h * 0.42f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.54f, h * 0.58f), Offset(w * 0.72f, h * 0.58f), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
            }
            PrintBookTab.PRINT -> {
                drawRect(tint, topLeft = Offset(w * 0.28f, h * 0.18f), size = Size(w * 0.44f, h * 0.2f), style = stroke)
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.14f, h * 0.38f),
                    size = Size(w * 0.72f, h * 0.3f),
                    cornerRadius = CornerRadius(w * 0.1f, w * 0.1f),
                    style = stroke,
                )
                drawRect(tint, topLeft = Offset(w * 0.28f, h * 0.56f), size = Size(w * 0.44f, h * 0.26f), style = stroke)
            }
        }
    }
}
