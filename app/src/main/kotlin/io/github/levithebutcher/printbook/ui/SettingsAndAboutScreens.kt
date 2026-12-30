package io.github.levithebutcher.printbook.ui

import androidx.compose.foundation.Image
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.github.levithebutcher.printbook.R
import io.github.levithebutcher.printbook.data.PrintBookPrefs
import io.github.levithebutcher.printbook.ui.theme.LocalPrintBookPalette
import io.github.levithebutcher.printbook.ui.theme.PrintBookThemeId
import io.github.levithebutcher.printbook.ui.theme.paletteFor

private const val REPO_URL = "https://github.com/levithebutcher/printbook_apk"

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
    val context = androidx.compose.ui.platform.LocalContext.current
    val versionLabel = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "0.2.0"
    }
    var showClearConfirm by remember { mutableStateOf(false) }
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
                        modifier = Modifier.fillMaxWidth().clickable { showClearConfirm = true }.padding(14.dp),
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
                        Text("PrintBook v$versionLabel • Developer & Privacy", color = p.textMuted, fontSize = 11.sp)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = p.textMuted)
                }
            }
        }
    }

    if (showClearConfirm) {
        Dialog(onDismissRequest = { showClearConfirm = false }) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.background(p.surfaceElevated.copy(alpha = 0.96f)).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Clear Recent Files?", color = p.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Removes the list from Home only. Your saved files in Documents/Pictures stay safe on your device.",
                        color = p.textMuted,
                        fontSize = 12.sp,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ActionPillButton("Cancel", Modifier.weight(1f)) { showClearConfirm = false }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .background(p.error.copy(alpha = 0.18f))
                                .border(1.dp, p.error.copy(alpha = 0.5f), CircleShape)
                                .clickable {
                                    showClearConfirm = false
                                    onClearRecents()
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("Clear", color = p.error, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

private enum class AboutDialogKind { PRIVACY, PERMISSIONS, SHARE }

/**
 * Separate symmetric About screen with bundled GitHub avatar, Developer card GitHub/Email actions,
 * and detailed popup cards for Privacy Policy, Permissions, and Share (Repo link + APK file).
 */
@Composable
fun PrintBookAboutScreen(
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onSendEmail: () -> Unit,
    onShareRepo: () -> Unit,
    onShareApk: () -> Unit,
) {
    val p = LocalPrintBookPalette.current
    var activeDialog by remember { mutableStateOf<AboutDialogKind?>(null) }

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
                .padding(horizontal = 16.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            // Symmetric clean hero header (Icon -> App Name -> Version)
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(p.activePillBrush)
                        .border(1.dp, p.accent1.copy(alpha = 0.42f), RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("PB", color = p.accent1, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val context = androidx.compose.ui.platform.LocalContext.current
                    val versionLabel = remember(context) {
                        runCatching {
                            context.packageManager.getPackageInfo(context.packageName, 0).versionName
                        }.getOrNull() ?: "0.2.0"
                    }
                    Text("PrintBook", color = p.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text("Version $versionLabel", color = p.textMuted, fontSize = 13.sp)
                }
            }

            // Developer card with bundled GitHub avatar + symmetric GitHub & Email buttons
            SettingsSection(title = "Developer") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(R.drawable.dev_avatar),
                            contentDescription = "levithebutcher avatar",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, p.accent1.copy(alpha = 0.45f), CircleShape),
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("levithebutcher", color = p.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text("@levithebutcher", color = p.textMuted, fontSize = 12.sp)
                        }
                    }
                    HorizontalDivider(color = p.glassBorder)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ActionPillButton(
                            label = "GitHub",
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenUrl(REPO_URL) },
                        )
                        ActionPillButton(
                            label = "Email",
                            modifier = Modifier.weight(1f),
                            onClick = onSendEmail,
                        )
                    }
                }
            }

            // App card (each row opens a detailed popup card)
            SettingsSection(title = "App") {
                Column(Modifier.fillMaxWidth()) {
                    AboutInfoRow(
                        title = "Privacy Policy",
                        subtitle = "100% offline, no tracking or data collection",
                        onClick = { activeDialog = AboutDialogKind.PRIVACY },
                    )
                    HorizontalDivider(color = p.glassBorder)
                    AboutInfoRow(
                        title = "Permissions",
                        subtitle = "USB Host (OTG) & local file access",
                        onClick = { activeDialog = AboutDialogKind.PERMISSIONS },
                    )
                    HorizontalDivider(color = p.glassBorder)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { activeDialog = AboutDialogKind.SHARE }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, tint = p.accent1, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Share", color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text("Share repo link or APK file", color = p.textMuted, fontSize = 12.sp)
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = p.textMuted)
                    }
                }
            }
        }
    }

    when (activeDialog) {
        AboutDialogKind.PRIVACY -> PopupCard(
            title = "Privacy Policy",
            onDismiss = { activeDialog = null },
        ) {
            PopupDetailItem("100% Offline Processing", "Your PDFs, photos, and ID sheets are processed strictly on this device and sent directly to your printer.")
            PopupDetailItem("No Tracking or Accounts", "PrintBook contains no ads, no analytics, no telemetry, and requires no sign-in or cloud account.")
            PopupDetailItem("Local Storage Only", "Preferences, saved printers, and recent file entries stay inside private app JSON files (printbook_prefs.json, printers.json, recent_files.json).")
            PopupDetailItem("Optional Network Access", "Network sockets are only used when you manually discover or print to a Wi-Fi IPP printer on your local LAN.")
        }

        AboutDialogKind.PERMISSIONS -> PopupCard(
            title = "Permissions",
            onDismiss = { activeDialog = null },
        ) {
            PopupDetailItem("USB Host (OTG)", "Required to detect and stream ESC/P-R or IPP-over-USB print jobs to your connected printer (e.g., Epson L3310).")
            PopupDetailItem("Document & Photo Picker (SAF)", "Grants temporary read access only to the specific PDF or image you choose.")
            PopupDetailItem("Notifications (Optional)", "Shows live print progress while sending pages; printing still works if denied.")
            PopupDetailItem("Connected Device Service", "Keeps an active USB print job running reliably if your screen turns off.")
            PopupDetailItem("Wi-Fi & Multicast (Optional)", "Used solely for finding local network IPP printers via mDNS.")
        }

        AboutDialogKind.SHARE -> PopupCard(
            title = "Share PrintBook",
            onDismiss = { activeDialog = null },
        ) {
            Text(
                text = "Choose how you want to share PrintBook with others:",
                color = p.textMuted,
                fontSize = 12.sp,
            )
            ActionPillButton(
                label = "Share Repo Link",
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    activeDialog = null
                    onShareRepo()
                },
            )
            ActionPillButton(
                label = "Share APK File",
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    activeDialog = null
                    onShareApk()
                },
            )
        }

        null -> Unit
    }
}

@Composable
private fun PopupCard(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val p = LocalPrintBookPalette.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(p.surfaceElevated)
                .border(1.dp, p.glassBorder, RoundedCornerShape(24.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(title, color = p.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            HorizontalDivider(color = p.glassBorder)
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                content()
            }
            Box(
                modifier = Modifier
                    .align(Alignment.End)
                    .clip(CircleShape)
                    .background(p.glassCard)
                    .border(1.dp, p.glassBorder, CircleShape)
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 20.dp, vertical = 9.dp),
            ) {
                Text("Close", color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun PopupDetailItem(heading: String, body: String) {
    val p = LocalPrintBookPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(heading, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(body, color = p.textMuted, fontSize = 12.sp, lineHeight = 17.sp)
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
private fun ActionPillButton(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val p = LocalPrintBookPalette.current
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(p.accent1.copy(alpha = 0.14f))
            .border(1.dp, p.accent1.copy(alpha = 0.34f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun AboutInfoRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val p = LocalPrintBookPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = p.textMuted, fontSize = 12.sp)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = p.textMuted)
    }
}
