package io.github.zsozso01.platen.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.zsozso01.platen.data.PrintBookPrefs
import io.github.zsozso01.platen.ui.theme.LocalPrintBookPalette
import io.github.zsozso01.platen.ui.theme.PrintBookThemeId
import io.github.zsozso01.platen.ui.theme.paletteFor

/**
 * Dedicated Settings screen (ONLY Settings; About is a separate sub-screen reached via Info -> About).
 */
@Composable
fun PrintBookSettingsScreen(
    prefs: PrintBookPrefs,
    onBack: () -> Unit,
    onSelectTheme: (PrintBookThemeId) -> Unit,
    onToggleGlass: (Boolean) -> Unit,
    onToggleAutoSave: (Boolean) -> Unit,
    onShareDiagnostics: () -> Unit,
    onClearRecents: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val p = LocalPrintBookPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.surface)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Top bar
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = p.textPrimary)
            }
            Text("Settings", color = p.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        HorizontalDivider(color = p.glassBorder)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Color Theme picker (all 6 glassmorphic themes)
            SettingsSection(title = "Color Theme") {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Active Theme", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text(prefs.themeId.displayName, color = p.accent1, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    val rows = PrintBookThemeId.entries.chunked(3)
                    rows.forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { themeId ->
                                val preview = paletteFor(themeId)
                                val selected = prefs.themeId == themeId
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(preview.accent1.copy(alpha = if (selected) 0.24f else 0.12f))
                                        .border(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) preview.accent1 else p.glassBorder,
                                            shape = RoundedCornerShape(12.dp),
                                        )
                                        .clickable { onSelectTheme(themeId) }
                                        .padding(vertical = 10.dp, horizontal = 6.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = when (themeId) {
                                            PrintBookThemeId.OCEAN -> "Ocean"
                                            PrintBookThemeId.EMERALD -> "Emerald"
                                            PrintBookThemeId.SUNSET -> "Sunset"
                                            PrintBookThemeId.VIOLET -> "Violet"
                                            PrintBookThemeId.MONO -> "Mono"
                                            PrintBookThemeId.FROST -> "Light Frost"
                                        },
                                        color = p.textPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Customization toggles
            SettingsSection(title = "Customization") {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onToggleGlass(!prefs.glassmorphicNav) }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Glassmorphic Nav Bar", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("Frosted glass look on bottom pill", color = p.textMuted, fontSize = 11.sp)
                        }
                        Switch(checked = prefs.glassmorphicNav, onCheckedChange = onToggleGlass)
                    }
                    HorizontalDivider(color = p.glassBorder)
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onToggleAutoSave(!prefs.autoSaveRecent) }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Auto-save Recent Files", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("Show opened files on Home tab", color = p.textMuted, fontSize = 11.sp)
                        }
                        Switch(checked = prefs.autoSaveRecent, onCheckedChange = onToggleAutoSave)
                    }
                    HorizontalDivider(color = p.glassBorder)
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable(onClick = onClearRecents).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Clear Recent Files List", color = p.error, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            // Printer Engine settings
            SettingsSection(title = "Printer") {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Default USB Driver", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text("ESC/P-R (Offline)", color = p.accent1, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                    HorizontalDivider(color = p.glassBorder)
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable(onClick = onShareDiagnostics).padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("Share USB Diagnostics", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("Export VID/PID & USB interface log", color = p.textMuted, fontSize = 11.sp)
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = p.textMuted)
                    }
                }
            }

            // Separate entry point to the About screen
            SettingsSection(title = "Info") {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenAbout).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("About", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("PrintBook v1.0.0 • Developer & Privacy", color = p.textMuted, fontSize = 11.sp)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = p.textMuted)
                }
            }
        }
    }
}

/**
 * Separate About screen matching the user's TapDeck screenshot layout.
 */
@Composable
fun PrintBookAboutScreen(
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onSendEmail: () -> Unit,
    onShareApp: () -> Unit,
) {
    val p = LocalPrintBookPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.surface)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = p.textPrimary)
            }
            Text("About", color = p.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        HorizontalDivider(color = p.glassBorder)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Hero header (exact TapDeck style)
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(p.activePillBrush)
                        .border(1.dp, p.accent1.copy(alpha = 0.4f), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("PB", color = p.accent1, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
                Text("PrintBook", color = p.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("Version 1.0.0", color = p.textMuted, fontSize = 13.sp)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(top = 6.dp),
                ) {
                    PillButton("GitHub") { onOpenUrl("https://github.com/levithebutcher") }
                    PillButton("Email", onClick = onSendEmail)
                }
            }

            // Developer card (exact TapDeck layout)
            SettingsSection(title = "Developer") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(p.accent1.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("LB", color = p.accent1, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("levithebutcher", color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("@levithebutcher", color = p.textMuted, fontSize = 12.sp)
                        }
                    }
                    HorizontalDivider(color = p.glassBorder)
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.glassCard)
                            .border(1.dp, p.glassBorder, CircleShape)
                            .clickable { onOpenUrl("https://github.com/levithebutcher") }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text("GitHub", color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            // App card (exact TapDeck layout)
            SettingsSection(title = "App") {
                Column(Modifier.fillMaxWidth()) {
                    AboutInfoRow("Privacy Policy", "100% offline, no tracking or data collection")
                    HorizontalDivider(color = p.glassBorder)
                    AboutInfoRow("Permissions", "USB Host (OTG) & local file access")
                    HorizontalDivider(color = p.glassBorder)
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable(onClick = onShareApp).padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, tint = p.accent1, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("Share", color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text("Share PrintBook with others", color = p.textMuted, fontSize = 12.sp)
                        }
                    }
                }
            }

            Text(
                text = "Open-source credits: Platen (Apache-2.0) • IDSheet-Studio (MIT) • ImageToolbox (Apache-2.0) • epson-inkjet-printer-escpr reference (GPL-2.0)",
                color = p.textMuted,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            )
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    val p = LocalPrintBookPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = p.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(p.surfaceElevated)
                .border(1.dp, p.glassBorder, RoundedCornerShape(18.dp)),
        ) {
            content()
        }
    }
}

@Composable
private fun PillButton(label: String, onClick: () -> Unit) {
    val p = LocalPrintBookPalette.current
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(p.accent1.copy(alpha = 0.16f))
            .border(1.dp, p.accent1.copy(alpha = 0.34f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
    ) {
        Text(label, color = p.accent1, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun AboutInfoRow(title: String, subtitle: String) {
    val p = LocalPrintBookPalette.current
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(title, color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Text(subtitle, color = p.textMuted, fontSize = 12.sp)
    }
}
