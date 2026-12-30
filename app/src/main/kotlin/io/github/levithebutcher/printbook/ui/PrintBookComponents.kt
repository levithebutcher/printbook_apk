package io.github.levithebutcher.printbook.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.github.levithebutcher.printbook.photo.SheetExportFormat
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

/** Frosted glass card with subtle spring press-scale feedback when clickable. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val p = LocalPrintBookPalette.current
    val shape = RoundedCornerShape(20.dp)
    if (onClick != null) {
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (pressed) 0.972f else 1f,
            animationSpec = spring(dampingRatio = 0.65f, stiffness = 520f),
            label = "card-press",
        )
        Box(
            modifier = modifier
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(shape)
                .background(p.glassCard)
                .border(1.dp, p.glassBorder, shape)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick),
            content = content,
        )
    } else {
        Box(
            modifier = modifier
                .clip(shape)
                .background(p.glassCard)
                .border(1.dp, p.glassBorder, shape),
            content = content,
        )
    }
}

/** Unified top bar for every sub-screen (Settings, About, PrintScreen, Photo Edit/Sheet, Album, ID Studio). */
@Composable
fun GlassTopBar(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val p = LocalPrintBookPalette.current
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlassCircleIconButton(
                label = "‹",
                enabled = true,
                size = 34.dp,
                fontSizeSp = 19,
                onClick = onBack,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = p.textPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = p.textMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                content = trailing,
            )
        }
        HorizontalDivider(color = p.glassBorder)
    }
}

/** Unified CircleShape primary pill button with subtle spring press feedback. */
@Composable
fun GlassPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    height: Dp = 48.dp,
    containerColor: Color? = null,
    contentColor: Color? = null,
) {
    val p = LocalPrintBookPalette.current
    val bg = containerColor ?: p.accent1
    val fg = contentColor ?: if (p.isLight) Color.White else Color(0xFF081018)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !loading) 0.965f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 540f),
        label = "btn-prim-scale",
    )
    Box(
        modifier = modifier
            .height(height)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .alpha(if (enabled) 1f else 0.42f)
            .clip(CircleShape)
            .background(bg)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled && !loading, onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(strokeWidth = 2.dp, color = fg, modifier = Modifier.size(18.dp))
        } else {
            Text(text = text, color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** Unified CircleShape secondary glass pill button with subtle spring press feedback. */
@Composable
fun GlassSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    textColor: Color? = null,
    borderColor: Color? = null,
) {
    val p = LocalPrintBookPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.965f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 540f),
        label = "btn-sec-scale",
    )
    Box(
        modifier = modifier
            .height(height)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .alpha(if (enabled) 1f else 0.42f)
            .clip(CircleShape)
            .background(p.glassCard)
            .border(1.dp, borderColor ?: p.glassBorder, CircleShape)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = textColor ?: p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** Shared circular mini glass button (`‹`, `−`, `+`, `↶`, `↷`, `👁`). */
@Composable
fun GlassCircleIconButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 30.dp,
    fontSizeSp: Int = 14,
) {
    val p = LocalPrintBookPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.9f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 580f),
        label = "circle-btn-scale",
    )
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .alpha(if (enabled) 1f else 0.36f)
            .clip(CircleShape)
            .background(p.surfaceElevated.copy(alpha = 0.72f))
            .border(1.dp, p.glassBorder, CircleShape)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = p.textPrimary,
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight.Medium,
            style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
        )
    }
}

/**
 * Shared glass segmented capsule with a smooth sliding liquid indicator pill.
 * Replaces all 4 duplicated capsule implementations across Photo, ID, Album & Print.
 */
@Composable
fun <T> GlassSegmentedCapsule(
    items: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    enabled: Boolean = true,
) {
    if (items.isEmpty()) return
    val p = LocalPrintBookPalette.current
    val density = LocalDensity.current
    val selIndex = items.indexOf(selected).coerceAtLeast(0)
    val animatedIdx by animateFloatAsState(
        targetValue = selIndex.toFloat(),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "capsule-slide",
    )

    BoxWithConstraints(
        modifier = modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(p.surfaceElevated.copy(alpha = 0.68f))
            .border(1.dp, p.glassBorder, CircleShape)
            .padding(3.dp),
    ) {
        val slotW = maxWidth / items.size
        val slotWpx = with(density) { slotW.toPx() }
        // Sliding liquid indicator pill
        Box(
            modifier = Modifier
                .offset { IntOffset((animatedIdx * slotWpx).roundToInt(), 0) }
                .width(slotW)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(p.accent1.copy(alpha = if (p.isLight) 0.14f else 0.22f))
                .border(1.dp, p.accent1.copy(alpha = 0.72f), CircleShape),
        )
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            items.forEachIndexed { idx, item ->
                val isSel = idx == selIndex
                val fg by animateColorAsState(
                    targetValue = when {
                        isSel -> p.textPrimary
                        enabled -> p.textMuted
                        else -> p.textMuted.copy(alpha = 0.42f)
                    },
                    label = "cap-fg-$idx",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            enabled = enabled,
                        ) { onSelect(item) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = labelOf(item),
                        color = fg,
                        fontSize = 11.sp,
                        fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Unified compact `▯ / ▭` orientation capsule used in Photo Sheet, ID Studio, and Album Studio. */
@Composable
fun GlassOrientationToggle(
    isPortrait: Boolean,
    onSelectPortrait: (Boolean) -> Unit,
    modifier: Modifier = Modifier.width(78.dp),
) {
    GlassSegmentedCapsule(
        items = listOf(true, false),
        selected = isPortrait,
        labelOf = { if (it) "▯" else "▭" },
        onSelect = onSelectPortrait,
        modifier = modifier,
    )
}

/** Shared collapsible glass accordion card with smooth size transition & rotating chevron. */
@Composable
fun GlassAccordionCard(
    title: String,
    badge: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    badgeColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalPrintBookPalette.current
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "acc-chev",
    )
    GlassCard(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.animateContentSize(spring(dampingRatio = 0.85f, stiffness = 380f))) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(badge, color = badgeColor ?: p.textMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    Text(
                        text = "▾",
                        color = badgeColor ?: p.textMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.graphicsLayer { rotationZ = rotation },
                    )
                }
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 380f)) + fadeIn(),
                exit = shrinkVertically(spring(dampingRatio = 0.85f, stiffness = 380f)) + fadeOut(),
            ) {
                Column(
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider(color = p.glassBorder)
                    content()
                }
            }
        }
    }
}

/** Theme-aware frosted toast pill (adapts automatically to Light Frost & all dark themes). */
@Composable
fun GlassToastBanner(
    message: String?,
    isError: Boolean,
    modifier: Modifier = Modifier,
) {
    val p = LocalPrintBookPalette.current
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        val accent = if (isError) p.error else p.success
        Box(
            modifier = Modifier
                .shadow(10.dp, CircleShape, clip = false)
                .clip(CircleShape)
                .background(p.surfaceElevated.copy(alpha = 0.94f))
                .border(1.dp, accent.copy(alpha = 0.55f), CircleShape)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = message.orEmpty(),
                color = accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Theme-aware frosted loading pill. */
@Composable
fun GlassLoadingOverlay(
    visible: Boolean,
    text: String,
    modifier: Modifier = Modifier,
) {
    val p = LocalPrintBookPalette.current
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        Box(
            modifier = Modifier
                .shadow(14.dp, RoundedCornerShape(18.dp), clip = false)
                .clip(RoundedCornerShape(18.dp))
                .background(p.surfaceElevated.copy(alpha = 0.95f))
                .border(1.dp, p.glassBorder, RoundedCornerShape(18.dp))
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(strokeWidth = 2.dp, color = p.accent1, modifier = Modifier.size(18.dp))
                Text(text, color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

/** Reusable glass confirmation dialog (`Settings -> Clear Recent Files`, `ID Studio -> Change`). */
@Composable
fun GlassConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
) {
    val p = LocalPrintBookPalette.current
    Dialog(onDismissRequest = onDismiss) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.background(p.surfaceElevated.copy(alpha = 0.97f)).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(title, color = p.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(message, color = p.textMuted, fontSize = 12.sp, lineHeight = 17.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassSecondaryButton(text = "Cancel", onClick = onDismiss, height = 44.dp, modifier = Modifier.weight(1f))
                    GlassPrimaryButton(
                        text = confirmLabel,
                        onClick = onConfirm,
                        height = 44.dp,
                        containerColor = if (destructive) p.error else p.accent1,
                        contentColor = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** Shared Save As dialog used by Photo Sheet, ID Studio, and Album Studio (removes 3× duplication). */
@Composable
fun GlassSaveExportDialog(
    title: String,
    dpi: Int,
    onDpiChange: (Int) -> Unit,
    onSelectFormat: (SheetExportFormat, Boolean) -> Unit,
    onDismiss: () -> Unit,
    extraSubtitleFor: (SheetExportFormat) -> String = { "" },
) {
    val p = LocalPrintBookPalette.current
    Dialog(onDismissRequest = onDismiss) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.background(p.surfaceElevated.copy(alpha = 0.97f)).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = p.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    GlassCircleIconButton(label = "✕", size = 30.dp, fontSizeSp = 13, onClick = onDismiss)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Print Quality", color = p.textMuted, fontSize = 12.sp)
                    GlassSegmentedCapsule(
                        items = listOf(300, 600),
                        selected = dpi,
                        labelOf = { "$it DPI" },
                        onSelect = onDpiChange,
                        modifier = Modifier.width(156.dp),
                    )
                }
                SheetExportFormat.entries.forEach { fmt ->
                    val folder = if (fmt == SheetExportFormat.PDF) "Documents/PrintBook" else "Pictures/PrintBook"
                    val extra = extraSubtitleFor(fmt)
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onSelectFormat(fmt, false) },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(fmt.title, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text("$extra${fmt.subtitle} • $folder", color = p.textMuted, fontSize = 10.sp)
                            }
                            TextButton(onClick = { onSelectFormat(fmt, true) }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                                Text("Share", color = p.accent1, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact floating iOS-style frosted glassmorphic pill bottom navigation bar:
 * - Sleek compact dock (`46.dp` inner height + `4.dp` padding = `54.dp`, narrower horizontal margin)
 * - Dual-speed slippery liquid droplet indicator + horizontal thumb drag with haptic ticks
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

    val fastSpring = spring<Float>(dampingRatio = 0.68f, stiffness = 430f)
    val slowSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 220f)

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
            .padding(horizontal = 28.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(elevation = if (glassEnabled) 18.dp else 8.dp, shape = CircleShape, clip = false)
                .clip(CircleShape)
                .background(containerColor)
                .border(1.dp, borderColor, CircleShape)
                .padding(4.dp)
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

            // Shared compact liquid droplet indicator
            Box(
                modifier = Modifier
                    .offset { IntOffset(startPx.roundToInt(), 0) }
                    .width(pillWidthDp)
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(p.activePillBrush)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (p.isLight) 0.52f else 0.18f),
                                Color.Transparent,
                                Color.White.copy(alpha = if (p.isLight) 0.16f else 0.04f),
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
                        targetValue = if (active) 1.09f else 1f,
                        animationSpec = spring(dampingRatio = 0.55f, stiffness = 460f),
                        label = "nav-scale-$index",
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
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
                            verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
                        ) {
                            TabGlyph(
                                tab = tab,
                                tint = contentColor,
                                modifier = Modifier
                                    .size(16.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    },
                            )
                            Text(
                                text = tab.label,
                                style = TextStyle(
                                    color = contentColor,
                                    fontSize = 10.sp,
                                    lineHeight = 11.sp,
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
