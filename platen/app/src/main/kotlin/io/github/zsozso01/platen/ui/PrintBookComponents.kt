package io.github.zsozso01.platen.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.zsozso01.platen.ui.theme.LocalPrintBookPalette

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

/** Floating iOS-style frosted glassmorphic pill bottom navigation bar with 4 tabs. */
@Composable
fun GlassBottomNavBar(
    selectedTab: PrintBookTab,
    glassEnabled: Boolean,
    onSelect: (PrintBookTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalPrintBookPalette.current
    val containerColor = if (glassEnabled) p.glassPill else p.surfaceElevated
    val borderColor = if (glassEnabled) p.glassPillBorder else p.glassBorder

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(elevation = if (glassEnabled) 20.dp else 8.dp, shape = CircleShape, clip = false)
                .clip(CircleShape)
                .background(containerColor)
                .border(1.dp, borderColor, CircleShape)
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PrintBookTab.entries.forEach { tab ->
                val active = tab == selectedTab
                val contentColor by animateColorAsState(
                    targetValue = if (active) (if (p.isLight) p.accent1 else Color.White) else p.textMuted,
                    label = "nav-color",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(CircleShape)
                        .then(
                            if (active) {
                                Modifier
                                    .background(p.activePillBrush)
                                    .border(1.dp, p.accent1.copy(alpha = 0.42f), CircleShape)
                            } else {
                                Modifier
                            },
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSelect(tab) },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        TabGlyph(tab = tab, tint = contentColor, modifier = Modifier.size(18.dp))
                        Text(
                            text = tab.label,
                            color = contentColor,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        )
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
                    moveTo(w * 0.12f, h * 0.48f)
                    lineTo(w * 0.5f, h * 0.14f)
                    lineTo(w * 0.88f, h * 0.48f)
                }
                drawPath(roof, tint, style = stroke)
                val body = Path().apply {
                    moveTo(w * 0.24f, h * 0.44f)
                    lineTo(w * 0.24f, h * 0.86f)
                    lineTo(w * 0.76f, h * 0.86f)
                    lineTo(w * 0.76f, h * 0.44f)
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
                drawRect(tint, topLeft = Offset(w * 0.28f, h * 0.14f), size = Size(w * 0.44f, h * 0.22f), style = stroke)
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.12f, h * 0.36f),
                    size = Size(w * 0.76f, h * 0.36f),
                    cornerRadius = CornerRadius(w * 0.1f, w * 0.1f),
                    style = stroke,
                )
                drawRect(tint, topLeft = Offset(w * 0.28f, h * 0.58f), size = Size(w * 0.44f, h * 0.28f), style = stroke)
            }
        }
    }
}
