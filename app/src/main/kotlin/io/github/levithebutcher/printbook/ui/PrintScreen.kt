package io.github.levithebutcher.printbook.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.github.levithebutcher.printbook.R
import io.github.levithebutcher.printbook.core.engine.Decision
import io.github.levithebutcher.printbook.core.engine.ManualDuplexOptions
import io.github.levithebutcher.printbook.core.engine.Pass
import io.github.levithebutcher.printbook.core.engine.PrintPlan
import io.github.levithebutcher.printbook.core.engine.SettingKind
import io.github.levithebutcher.printbook.core.engine.printsBothSides
import io.github.levithebutcher.printbook.core.engine.reloadGuide
import io.github.levithebutcher.printbook.core.model.ColorMode
import io.github.levithebutcher.printbook.core.model.MarginSetting
import io.github.levithebutcher.printbook.core.model.Margins
import io.github.levithebutcher.printbook.core.model.MediaSize
import io.github.levithebutcher.printbook.core.model.MediaSource
import io.github.levithebutcher.printbook.core.model.MediaType
import io.github.levithebutcher.printbook.core.model.Orientation
import io.github.levithebutcher.printbook.core.model.PageSelection
import io.github.levithebutcher.printbook.core.model.PagesPerSheet
import io.github.levithebutcher.printbook.core.model.PrinterCapabilities
import io.github.levithebutcher.printbook.core.model.Quality
import io.github.levithebutcher.printbook.core.model.Scaling
import io.github.levithebutcher.printbook.core.model.Severity
import io.github.levithebutcher.printbook.core.model.Sides
import io.github.levithebutcher.printbook.ui.theme.LocalPrintBookPalette
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private enum class PrintAccordion { SIDES, PAGES, LAYOUT, DETAILS }

/**
 * Redesigned PrintBook PrintScreen in the app's glassmorphic palette:
 * - Compact live sheet preview + auto-detected paper badge
 * - Minimal always-visible primary card (Copies, Color, Paper, Media Type, Quality + live DPI)
 * - Default-closed collapsible accordions (Two-Sided, Pages, Layout, Printer Details)
 * - Sticky bottom summary & Print action bar
 */
@Composable
fun PrintScreen(
    state: PrintUiState,
    session: PrintSession,
    jobRunning: Boolean,
    onBack: () -> Unit,
    onPrint: () -> Unit,
) {
    val p = LocalPrintBookPalette.current
    val ready = state.caps as? CapsState.Ready
    val plan = (state.plan as? PlanState.Ready)?.plan
    var openAccordion by remember { mutableStateOf<PrintAccordion?>(null) }

    GlassBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // Custom glass top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlassCard(modifier = Modifier.size(38.dp).clip(CircleShape), onClick = onBack) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = p.textPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = state.documentName,
                        color = p.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val sub = state.autoDetectedLabel ?: if (state.pageCount == 1) "1 page" else "${state.pageCount} pages"
                    Text(text = sub, color = p.textMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (state.printer?.isUsb == true) {
                    Text(
                        text = "USB",
                        color = p.success,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.success.copy(alpha = 0.14f))
                            .border(1.dp, p.success.copy(alpha = 0.32f), CircleShape)
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                }
            }
            HorizontalDivider(color = p.glassBorder)

            // Main scrollable body
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Compact Live Preview
                item { GlassPreviewCard(state, session) }

                // Printer switcher / capability load status
                if (state.printers.size > 1 || state.caps !is CapsState.Ready) {
                    item { PrinterStatusCard(state, session) }
                }

                // Ready controls
                if (ready != null) {
                    val caps = ready.capabilities
                    item { QuickPrintCard(state, session, caps, plan) }

                    // Collapsible Accordions (default closed!)
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val s = state.settings
                            val sides = if (s.booklet) plan?.layout?.requiredSides ?: Sides.TWO_SIDED_SHORT_EDGE else s.sides
                            val sidesBadge = when (sides) {
                                Sides.ONE_SIDED -> "One-sided"
                                Sides.TWO_SIDED_LONG_EDGE -> "Long edge"
                                Sides.TWO_SIDED_SHORT_EDGE -> "Short edge"
                            }
                            PrintAccordionCard(
                                title = "Two-Sided",
                                badge = sidesBadge,
                                expanded = openAccordion == PrintAccordion.SIDES,
                                onToggle = { openAccordion = if (openAccordion == PrintAccordion.SIDES) null else PrintAccordion.SIDES },
                            ) {
                                PrintCapsule(
                                    items = listOf(Sides.ONE_SIDED, Sides.TWO_SIDED_LONG_EDGE, Sides.TWO_SIDED_SHORT_EDGE),
                                    selected = sides,
                                    enabled = !s.booklet,
                                    labelOf = {
                                        when (it) {
                                            Sides.ONE_SIDED -> "1-Sided"
                                            Sides.TWO_SIDED_LONG_EDGE -> "Long edge"
                                            Sides.TWO_SIDED_SHORT_EDGE -> "Short edge"
                                        }
                                    },
                                    onSelect = { v -> session.update { it.copy(sides = v) } },
                                )
                                SidesHelpGlass(plan, sides, s.manualBacksLastToFirst) { r ->
                                    session.update { it.copy(manualBacksLastToFirst = r) }
                                }
                            }

                            val pagesBadge = state.pageRangeText.ifBlank {
                                when (s.pages.parity) {
                                    PageSelection.Parity.ALL -> "All"
                                    PageSelection.Parity.ODD_ONLY -> "Odd"
                                    PageSelection.Parity.EVEN_ONLY -> "Even"
                                }
                            }
                            PrintAccordionCard(
                                title = "Pages",
                                badge = pagesBadge,
                                expanded = openAccordion == PrintAccordion.PAGES,
                                onToggle = { openAccordion = if (openAccordion == PrintAccordion.PAGES) null else PrintAccordion.PAGES },
                            ) {
                                OutlinedTextField(
                                    value = state.pageRangeText,
                                    onValueChange = session::setPageRange,
                                    label = { Text(stringResource(R.string.pages_range_label)) },
                                    placeholder = { Text(stringResource(R.string.pages_hint)) },
                                    singleLine = true,
                                    isError = state.pageRangeInvalid,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                PrintCapsule(
                                    items = listOf(PageSelection.Parity.ALL, PageSelection.Parity.ODD_ONLY, PageSelection.Parity.EVEN_ONLY),
                                    selected = s.pages.parity,
                                    labelOf = {
                                        when (it) {
                                            PageSelection.Parity.ALL -> "All"
                                            PageSelection.Parity.ODD_ONLY -> "Odd"
                                            PageSelection.Parity.EVEN_ONLY -> "Even"
                                        }
                                    },
                                    onSelect = { parity -> session.update { it.copy(pages = it.pages.copy(parity = parity)) } },
                                )
                                GlassSwitchRow("Reverse order", s.reverseOrder) { r -> session.update { it.copy(reverseOrder = r) } }
                            }

                            val layoutBadge = when (val sc = s.scaling) {
                                Scaling.ActualSize -> "Actual Size"
                                Scaling.FitToPage -> "Fit"
                                Scaling.ShrinkToFit -> "Shrink"
                                Scaling.Fill -> "Fill"
                                is Scaling.Custom -> "${sc.percent}%"
                            }
                            PrintAccordionCard(
                                title = "Layout",
                                badge = layoutBadge,
                                expanded = openAccordion == PrintAccordion.LAYOUT,
                                onToggle = { openAccordion = if (openAccordion == PrintAccordion.LAYOUT) null else PrintAccordion.LAYOUT },
                            ) {
                                PrintScalingControl(s.scaling) { sc -> session.update { it.copy(scaling = sc) } }
                                PrintCapsule(
                                    items = listOf(Orientation.AUTO, Orientation.PORTRAIT, Orientation.LANDSCAPE),
                                    selected = s.orientation,
                                    labelOf = {
                                        when (it) {
                                            Orientation.AUTO -> "Auto"
                                            Orientation.PORTRAIT -> "Portrait"
                                            Orientation.LANDSCAPE -> "Landscape"
                                        }
                                    },
                                    onSelect = { o -> session.update { it.copy(orientation = o) } },
                                )
                                GlassDropdown(
                                    label = stringResource(R.string.setting_pages_per_sheet),
                                    options = PagesPerSheet.SUPPORTED.sorted().map { it to stringResource(R.string.pages_per_sheet_n, it) },
                                    selected = s.pagesPerSheet.count,
                                    enabled = !s.booklet,
                                ) { n -> session.update { it.copy(pagesPerSheet = it.pagesPerSheet.copy(count = n)) } }
                                if (s.pagesPerSheet.count > 1 && !s.booklet) {
                                    GlassSwitchRow(stringResource(R.string.pages_per_sheet_border), s.pagesPerSheet.border) { b ->
                                        session.update { it.copy(pagesPerSheet = it.pagesPerSheet.copy(border = b)) }
                                    }
                                }
                                if (state.pageCount > 1) {
                                    GlassSwitchRow(stringResource(R.string.setting_booklet), s.booklet) { b ->
                                        session.update { it.copy(booklet = b) }
                                    }
                                }
                                GlassMarginsControl(s.margins, state.customMarginMm, session)
                                if (caps.trays.size > 1) {
                                    val trayOpts = listOf<Pair<MediaSource?, String>>(null to stringResource(R.string.tray_auto)) + caps.trays.map { it to it.id }
                                    GlassDropdown(stringResource(R.string.setting_tray), trayOpts, s.tray) { t ->
                                        session.update { it.copy(tray = t) }
                                    }
                                }
                            }

                            val hasWarning = state.plan is PlanState.Impossible ||
                                plan?.decisions?.any { it.outcome == Decision.Outcome.IGNORED || it.outcome == Decision.Outcome.APPROXIMATED } == true
                            PrintAccordionCard(
                                title = "Printer Details",
                                badge = if (hasWarning) "Note" else "Ready",
                                badgeColor = if (hasWarning) Color(0xFFF59E0B) else p.success,
                                expanded = openAccordion == PrintAccordion.DETAILS,
                                onToggle = { openAccordion = if (openAccordion == PrintAccordion.DETAILS) null else PrintAccordion.DETAILS },
                            ) {
                                if (state.plan is PlanState.Impossible) {
                                    Text(stringResource(R.string.print_cannot_plan, state.plan.reason), color = p.error, fontSize = 12.sp)
                                }
                                if (plan != null) {
                                    val notable = plan.decisions.filter { it.outcome != Decision.Outcome.BY_PRINTER || it.detail != null }
                                        .filter { it.outcome != Decision.Outcome.BY_APP || it.detail != null || it.setting == SettingKind.SIDES }
                                    notable.forEach { d ->
                                        val warn = d.outcome == Decision.Outcome.IGNORED || d.outcome == Decision.Outcome.APPROXIMATED
                                        val txt = if (d.setting == SettingKind.SIDES && d.outcome == Decision.Outcome.BY_APP) {
                                            stringResource(R.string.note_manual_duplex)
                                        } else {
                                            d.detail ?: stringResource(R.string.note_by_app)
                                        }
                                        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (warn) Icon(Icons.Default.Warning, null, tint = Color(0xFFF59E0B), modifier = Modifier.size(14.dp).padding(top = 2.dp))
                                            Text(txt, color = if (warn) Color(0xFFF59E0B) else p.textMuted, fontSize = 11.sp)
                                        }
                                    }
                                    Text("Route: ${plan.route} • ${plan.format.mime}", color = p.textMuted, fontSize = 11.sp)
                                    plan.raster?.let {
                                        Text("Raster: ${it.dpi} dpi • ${it.pwgType}", color = p.textMuted, fontSize = 11.sp)
                                    }
                                    if (state.printer?.isUsb == true) {
                                        Text("USB Wakeup: Enabled", color = p.textMuted, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(12.dp)) }
            }

            // Sticky bottom bar
            HorizontalDivider(color = p.glassBorder)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.surfaceElevated.copy(alpha = 0.94f))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = buildBottomSummary(plan, state, ready?.capabilities),
                        color = p.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    state.printer?.let {
                        Text("to ${it.name}", color = p.textMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Button(
                    onClick = onPrint,
                    enabled = plan != null && !state.pageRangeInvalid && !jobRunning,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 26.dp, vertical = 12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent1),
                ) {
                    if (jobRunning) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = if (p.isLight) Color.White else Color(0xFF081018), modifier = Modifier.size(16.dp))
                    } else {
                        Text(
                            stringResource(R.string.print_button),
                            color = if (p.isLight) Color.White else Color(0xFF081018),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickPrintCard(
    state: PrintUiState,
    session: PrintSession,
    caps: PrinterCapabilities,
    plan: PrintPlan?,
) {
    val p = LocalPrintBookPalette.current
    val s = state.settings
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Copies stepper
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Copies", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassCircleMini("−", enabled = s.copies > 1) { session.update { it.copy(copies = (it.copies - 1).coerceAtLeast(1)) } }
                    Text(s.copies.toString(), color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp), textAlign = TextAlign.Center)
                    GlassCircleMini("+", enabled = s.copies < 99) { session.update { it.copy(copies = (it.copies + 1).coerceAtMost(99)) } }
                }
            }
            if (s.copies > 1) {
                GlassSwitchRow("Collate copies", s.collate) { c -> session.update { it.copy(collate = c) } }
            }

            // Color capsule
            val colorOptions = buildList {
                add(ColorMode.AUTO)
                if (ColorMode.COLOR in caps.colorModes || caps.colorModes.size <= 1) add(ColorMode.COLOR)
                add(ColorMode.MONOCHROME)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Color", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                PrintCapsule(
                    items = colorOptions,
                    selected = s.color,
                    labelOf = {
                        when (it) {
                            ColorMode.AUTO -> "Auto"
                            ColorMode.COLOR -> "Color"
                            ColorMode.MONOCHROME -> "Mono"
                        }
                    },
                    onSelect = { c -> session.update { it.copy(color = c) } },
                    modifier = Modifier.width(196.dp),
                )
            }

            // Paper + Media Type 2-column row
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val sizes = caps.mediaSizes
                if (sizes.isNotEmpty()) {
                    val options = sizes.map { it to compactPaperLabel(it) }
                    val selected = s.paper?.let { chosen -> sizes.firstOrNull { it.samePaperAs(chosen) } }
                        ?: caps.defaultMedia?.let { d -> sizes.firstOrNull { it.samePaperAs(d) } }
                    GlassDropdown(
                        label = "Paper",
                        options = options,
                        selected = selected,
                        modifier = Modifier.weight(1f),
                    ) { m -> session.update { it.copy(paper = m) } }
                }
                if (caps.mediaTypes.isNotEmpty()) {
                    val typeOpts = caps.mediaTypes.map { t -> t to friendlyMediaType(t) }
                    val selectedType = s.paperType?.let { chosen -> caps.mediaTypes.firstOrNull { it.id == chosen.id } } ?: caps.mediaTypes.first()
                    GlassDropdown(
                        label = "Media Type",
                        options = typeOpts,
                        selected = selectedType,
                        modifier = Modifier.weight(1f),
                    ) { t -> session.update { it.copy(paperType = t) } }
                }
            }

            // Quality capsule + live DPI hint
            val liveDpi = plan?.raster?.dpi ?: 360
            val qualityTag = if (plan?.format == io.github.levithebutcher.printbook.core.model.DocumentFormat.ESCPR) {
                when (s.quality) {
                    Quality.DRAFT -> "$liveDpi dpi • Standard"
                    Quality.NORMAL -> "$liveDpi dpi • High"
                    Quality.HIGH -> "$liveDpi dpi • Photo RPM"
                }
            } else {
                "$liveDpi dpi"
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Quality", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(qualityTag, color = p.textMuted, fontSize = 11.sp)
                }
                PrintCapsule(
                    items = listOf(Quality.DRAFT, Quality.NORMAL, Quality.HIGH),
                    selected = s.quality,
                    labelOf = {
                        when (it) {
                            Quality.DRAFT -> "Draft"
                            Quality.NORMAL -> "Normal"
                            Quality.HIGH -> "High"
                        }
                    },
                    onSelect = { q -> session.update { it.copy(quality = q) } },
                )
            }
        }
    }
}

@Composable
private fun GlassPreviewCard(state: PrintUiState, session: PrintSession) {
    val p = LocalPrintBookPalette.current
    val preview = state.sheetPreview
    val front = state.previewFront
    val back = state.previewBack
    val current = state.previewSheet
    val count = preview?.sheets?.size ?: 0
    val labels = preview?.labels?.getOrNull(current)

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 210.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (preview == null || front == null) {
                    CircularProgressIndicator(color = p.accent1, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                } else if (!preview.twoSided) {
                    Image(
                        bitmap = remember(front) { front.asImageBitmap() },
                        contentDescription = stringResource(R.string.preview_front_desc, current + 1, labels?.first.orEmpty()),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .heightIn(max = 196.dp)
                            .aspectRatio(preview.aspect)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.White),
                    )
                } else {
                    Row(Modifier.widthIn(max = 320.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Front", color = p.textMuted, fontSize = 10.sp, modifier = Modifier.padding(bottom = 3.dp))
                            Image(
                                bitmap = remember(front) { front.asImageBitmap() },
                                contentDescription = stringResource(R.string.preview_front_desc, current + 1, labels?.first.orEmpty()),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxWidth().aspectRatio(preview.aspect).clip(RoundedCornerShape(4.dp)).background(Color.White),
                            )
                        }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Back", color = p.textMuted, fontSize = 10.sp, modifier = Modifier.padding(bottom = 3.dp))
                            val face = Modifier.fillMaxWidth().aspectRatio(preview.aspect).clip(RoundedCornerShape(4.dp)).background(Color.White)
                            if (labels?.second == null) {
                                Box(face.border(1.dp, Color(0xFFD4D4D8), RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
                                    Text("Blank", color = Color.Gray, fontSize = 11.sp)
                                }
                            } else if (back == null) {
                                Box(face, contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                }
                            } else {
                                Image(
                                    bitmap = remember(back) { back.asImageBitmap() },
                                    contentDescription = stringResource(R.string.preview_back_desc, current + 1, labels.second.orEmpty()),
                                    contentScale = ContentScale.Fit,
                                    modifier = face,
                                )
                            }
                        }
                    }
                }
            }

            if (count > 1) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassCircleMini("‹", enabled = current > 0) { session.setPreviewSheet(current - 1) }
                    Text("${current + 1} / $count", color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    GlassCircleMini("›", enabled = current < count - 1) { session.setPreviewSheet(current + 1) }
                }
                if (preview != null) {
                    val listState = rememberLazyListState()
                    LaunchedEffect(current) { if (current in preview.labels.indices) listState.animateScrollToItem(current) }
                    LazyRow(state = listState, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        itemsIndexed(preview.labels) { i, (fp, bp) ->
                            val lbl = if (preview.twoSided) "${fp ?: "–"}|${bp ?: "–"}" else (fp ?: "–")
                            val sel = i == current
                            Text(
                                text = lbl,
                                color = if (sel) p.textPrimary else p.textMuted,
                                fontSize = 11.sp,
                                fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (sel) p.accent1.copy(alpha = 0.22f) else p.surfaceElevated.copy(alpha = 0.50f))
                                    .border(1.dp, if (sel) p.accent1.copy(alpha = 0.78f) else p.glassBorder, CircleShape)
                                    .clickable { session.setPreviewSheet(i) }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            state.autoDetectedLabel?.let { badge ->
                Text(
                    text = badge,
                    color = p.textPrimary,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(p.surfaceElevated.copy(alpha = 0.72f))
                        .border(1.dp, p.glassBorder, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun PrinterStatusCard(state: PrintUiState, session: PrintSession) {
    val p = LocalPrintBookPalette.current
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.printers.size > 1) {
                GlassDropdown(
                    label = stringResource(R.string.print_choose_printer),
                    options = state.printers.map { it to it.name },
                    selected = state.printer ?: state.printers.first(),
                    onSelect = session::selectPrinter,
                )
            }
            when (val caps = state.caps) {
                CapsState.Loading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(color = p.accent1, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Text("Connecting to ${state.printer?.name.orEmpty()}…", color = p.textMuted, fontSize = 12.sp)
                }
                is CapsState.Failed -> {
                    Text(caps.message, color = p.error, fontSize = 12.sp)
                    TextButton(onClick = session::retryCapabilities, contentPadding = PaddingValues(0.dp)) {
                        Text(stringResource(R.string.print_retry), color = p.accent1, fontSize = 12.sp)
                    }
                }
                is CapsState.Ready -> {
                    caps.issues.filter { it.severity != Severity.INFO }.forEach {
                        Text(issueText(it), color = p.error, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun PrintAccordionCard(
    title: String,
    badge: String,
    badgeColor: Color? = null,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val p = LocalPrintBookPalette.current
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(
                    text = "$badge ${if (expanded) "▴" else "▾"}",
                    color = badgeColor ?: p.textMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            AnimatedVisibility(visible = expanded) {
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

@Composable
private fun <T> PrintCapsule(
    items: List<T>,
    selected: T,
    enabled: Boolean = true,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val p = LocalPrintBookPalette.current
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(p.surfaceElevated.copy(alpha = 0.72f))
            .border(1.dp, p.glassBorder, CircleShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items.forEach { item ->
            val isSel = item == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(if (isSel) p.accent1.copy(alpha = 0.22f) else Color.Transparent)
                    .border(
                        width = if (isSel) 1.dp else 0.dp,
                        color = if (isSel) p.accent1.copy(alpha = 0.78f) else Color.Transparent,
                        shape = CircleShape,
                    )
                    .clickable(enabled = enabled) { onSelect(item) }
                    .padding(vertical = 6.dp, horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = labelOf(item),
                    color = when {
                        isSel -> p.textPrimary
                        enabled -> p.textMuted
                        else -> p.textMuted.copy(alpha = 0.45f)
                    },
                    fontSize = 11.sp,
                    fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun <T> GlassDropdown(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onSelect: (T) -> Unit,
) {
    val p = LocalPrintBookPalette.current
    var expanded by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.first == selected }?.second ?: options.firstOrNull()?.second.orEmpty()
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = p.textMuted, fontSize = 11.sp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(p.surfaceElevated.copy(alpha = 0.65f))
                .border(1.dp, p.glassBorder, RoundedCornerShape(12.dp))
                .clickable(enabled = enabled) { expanded = true }
                .padding(horizontal = 10.dp, vertical = 9.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(current, color = p.textPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Icon(Icons.Default.ArrowDropDown, null, tint = p.textMuted, modifier = Modifier.size(18.dp))
            }
        }
        if (expanded) {
            Dialog(onDismissRequest = { expanded = false }) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .background(p.surfaceElevated.copy(alpha = 0.94f))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(label, color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            TextButton(onClick = { expanded = false }, contentPadding = PaddingValues(0.dp)) {
                                Text("✕", color = p.textMuted, fontSize = 14.sp)
                            }
                        }
                        options.forEach { (value, text) ->
                            val isSel = value == selected
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isSel) p.accent1.copy(alpha = 0.22f) else p.glassCard)
                                    .border(1.dp, if (isSel) p.accent1.copy(alpha = 0.78f) else p.glassBorder, RoundedCornerShape(14.dp))
                                    .clickable {
                                        expanded = false
                                        onSelect(value)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = text,
                                    color = if (isSel) p.textPrimary else p.textMuted,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                                )
                                if (isSel) {
                                    Text("✓", color = p.accent1, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassSwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPrintBookPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = p.textPrimary, fontSize = 12.sp)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun GlassCircleMini(label: String, enabled: Boolean, onClick: () -> Unit) {
    val p = LocalPrintBookPalette.current
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(p.surfaceElevated.copy(alpha = 0.72f))
            .border(1.dp, p.glassBorder, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (enabled) p.textPrimary else p.textMuted.copy(alpha = 0.35f), fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SidesHelpGlass(plan: PrintPlan?, sides: Sides, backsLastToFirst: Boolean, onBacksLastToFirst: (Boolean) -> Unit) {
    val p = LocalPrintBookPalette.current
    var open by rememberSaveable { mutableStateOf(backsLastToFirst) }
    if (plan == null) return
    if (plan.needsReload) {
        val guide = remember(plan, backsLastToFirst) { plan.reloadGuide(ManualDuplexOptions(reverseBackOrder = backsLastToFirst)) }
        val longEdge = (guide?.binding ?: plan.manualDuplex?.binding ?: sides) != Sides.TWO_SIDED_SHORT_EDGE
        val layout = plan.layout
        Text(stringResource(R.string.flip_intro), color = p.textMuted, fontSize = 11.sp)
        if (guide != null) {
            val printed = guide.firstPrinted
            FlipSteps(
                longEdge = longEdge,
                firstFront = layout.pagesLabel(guide.firstFront).orEmpty(),
                firstBack = layout.pagesLabel(printed?.back),
                firstBackFront = layout.pagesLabel(printed?.front),
            )
        }
        Text(
            text = if (open) "Hide reload options ▴" else "Wrong order? Reload options ▾",
            color = p.accent1,
            fontSize = 11.sp,
            modifier = Modifier.clickable { open = !open },
        )
        if (open) {
            GlassSwitchRow(stringResource(R.string.sides_backs_reversed), backsLastToFirst, onBacksLastToFirst)
        }
    } else if (plan.printsBothSides) {
        Text(stringResource(R.string.sides_by_printer), color = p.textMuted, fontSize = 11.sp)
    }
}

@Composable
private fun PrintScalingControl(scaling: Scaling, onChange: (Scaling) -> Unit) {
    var customText by rememberSaveable {
        mutableStateOf(if (scaling is Scaling.Custom) scaling.percent.toString() else "100")
    }
    LaunchedEffect(scaling) {
        if (scaling is Scaling.Custom && customText.toIntOrNull() != scaling.percent) {
            customText = scaling.percent.toString()
        }
    }
    val selected = when (scaling) {
        Scaling.ActualSize -> 0
        Scaling.FitToPage -> 1
        Scaling.ShrinkToFit -> 2
        else -> 3
    }
    PrintCapsule(
        items = listOf(0, 1, 2, 3),
        selected = selected,
        labelOf = {
            when (it) {
                0 -> "Actual"
                1 -> "Fit"
                2 -> "Shrink"
                else -> "Custom"
            }
        },
        onSelect = {
            onChange(
                when (it) {
                    0 -> Scaling.ActualSize
                    1 -> Scaling.FitToPage
                    2 -> Scaling.ShrinkToFit
                    else -> Scaling.Custom(customText.toIntOrNull()?.coerceIn(1, 1000) ?: 100)
                },
            )
        },
    )
    if (selected == 3) {
        OutlinedTextField(
            value = customText,
            onValueChange = { t ->
                customText = t.filter(Char::isDigit).take(4)
                customText.toIntOrNull()?.takeIf { it in 1..1000 }?.let { onChange(Scaling.Custom(it)) }
            },
            label = { Text(stringResource(R.string.scaling_percent)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun GlassMarginsControl(margins: MarginSetting, customMm: String, session: PrintSession) {
    val kind = when (margins) {
        MarginSetting.PrinterDefault -> 0
        MarginSetting.None -> 1
        is MarginSetting.Custom -> 2
    }
    fun custom(mm: String): MarginSetting = MarginSetting.Custom(Margins.uniform(((mm.toDoubleOrNull() ?: 10.0).coerceIn(0.0, 100.0) * 100).toInt()))
    PrintCapsule(
        items = listOf(0, 1, 2),
        selected = kind,
        labelOf = {
            when (it) {
                0 -> "Default"
                1 -> "None"
                else -> "Custom"
            }
        },
        onSelect = { k -> session.update { it.copy(margins = when (k) { 0 -> MarginSetting.PrinterDefault; 1 -> MarginSetting.None; else -> custom(customMm) }) } },
    )
    if (kind == 2) {
        OutlinedTextField(
            value = customMm,
            onValueChange = { text ->
                val cleaned = text.filter { it.isDigit() || it == '.' }.take(5)
                session.setCustomMargin(cleaned)
                session.update { it.copy(margins = custom(cleaned)) }
            },
            label = { Text(stringResource(R.string.margins_mm)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun friendlyMediaType(type: MediaType): String = when (type.id.lowercase()) {
    "stationery" -> "Plain Paper"
    "photographic-matte", "matte" -> "Epson Matte"
    "photographic-glossy", "glossy" -> "Premium Glossy"
    "epson-photo-glossy", "lcpp" -> "Photo Paper Glossy"
    "epson-semigloss", "semigloss" -> "Premium Semigloss"
    "epson-ultra-glossy", "platina" -> "Ultra Glossy"
    "photographic", "photo" -> "Glossy Photo"
    else -> type.id.replace('-', ' ').replaceFirstChar { it.uppercase() }
}

private fun compactPaperLabel(m: MediaSize): String {
    val s = min(m.widthMm, m.heightMm)
    val l = max(m.widthMm, m.heightMm)
    return when {
        abs(s - 101.6) < 2.0 && abs(l - 152.4) < 2.0 -> "4×6\""
        abs(s - 127.0) < 2.0 && abs(l - 177.8) < 2.0 -> "5×7\""
        abs(s - 105.0) < 2.0 && abs(l - 148.0) < 2.0 -> "A6"
        abs(s - 148.0) < 2.0 && abs(l - 210.0) < 2.0 -> "A5"
        abs(s - 210.0) < 2.0 && abs(l - 297.0) < 2.0 -> "A4"
        abs(s - 215.9) < 2.0 && abs(l - 279.4) < 2.0 -> "Letter"
        abs(s - 215.9) < 2.0 && abs(l - 355.6) < 2.0 -> "Legal"
        else -> paperLabel(m)
    }
}

private fun buildBottomSummary(plan: PrintPlan?, state: PrintUiState, caps: PrinterCapabilities?): String {
    val paperName = (plan?.layout?.sheet ?: state.settings.paper ?: caps?.defaultMedia)?.let(::compactPaperLabel) ?: "Auto"
    val perCopy = state.sheetPreview?.sheets?.size ?: 0
    val total = perCopy * state.settings.copies.coerceAtLeast(1)
    val sheetTxt = if (total == 1) "1 sheet" else "$total sheets"
    val mediaTxt = state.settings.paperType?.let(::friendlyMediaType)
    return listOfNotNull(paperName, sheetTxt, mediaTxt).joinToString(" • ")
}
