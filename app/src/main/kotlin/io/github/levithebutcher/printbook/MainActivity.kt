package io.github.levithebutcher.printbook

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.levithebutcher.printbook.platform.render.DocumentOpenException
import io.github.levithebutcher.printbook.ui.AddPrinterDialog
import io.github.levithebutcher.printbook.ui.AppViewModel
import io.github.levithebutcher.printbook.ui.GlassBackdrop
import io.github.levithebutcher.printbook.ui.GlassBottomNavBar
import io.github.levithebutcher.printbook.ui.GlassCard
import io.github.levithebutcher.printbook.ui.JobCard
import io.github.levithebutcher.printbook.ui.OpenResult
import io.github.levithebutcher.printbook.ui.PrintBookAboutScreen
import io.github.levithebutcher.printbook.ui.PrintBookHomeTab
import io.github.levithebutcher.printbook.ui.PrintBookIdStudioTab
import io.github.levithebutcher.printbook.ui.PrintBookPhotoStudioTab
import io.github.levithebutcher.printbook.ui.PrintBookPrintTab
import io.github.levithebutcher.printbook.ui.PrintBookSettingsScreen
import io.github.levithebutcher.printbook.ui.PrintBookTab
import io.github.levithebutcher.printbook.ui.PrintScreen
import io.github.levithebutcher.printbook.ui.theme.LocalPrintBookPalette
import io.github.levithebutcher.printbook.ui.theme.PrintBookTheme

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels { AppViewModel.Factory((application as PrintBookApp).container) }

    /** Set when a share or "open with" arrives before any printer exists, so the UI can ask for one. */
    private var needsPrinterFirst by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        cleanupStaleTempFiles()
        if (savedInstanceState == null) handleIncoming(intent)
        setContent {
            val prefs by viewModel.prefs.collectAsStateWithLifecycle()
            PrintBookTheme(themeId = prefs.themeId) {
                PrintBookApp(
                    vm = viewModel,
                    needsPrinterFirst = needsPrinterFirst,
                    onNeedsPrinterHandled = { needsPrinterFirst = false },
                    onOpen = ::open,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncoming(intent)
    }

    private fun cleanupStaleTempFiles() {
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        listOf("camera_photos", "print_temp", "shared_exports", "staging_export").forEach { dirName ->
            val dir = File(cacheDir, dirName)
            if (dir.isDirectory) {
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && f.lastModified() < cutoff) runCatching { f.delete() }
                }
            }
        }
    }

    private fun open(uri: Uri) {
        if (viewModel.openDocument(uri) == OpenResult.NoPrinter) needsPrinterFirst = true
    }

    private fun handleIncoming(intent: Intent?) {
        val uri: Uri? = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                if (viewModel.hasUnsavedUsbPrinter()) needsPrinterFirst = true
                null
            }
            Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        }
        if (uri != null) open(uri)
    }
}

@Composable
private fun PrintBookApp(
    vm: AppViewModel,
    needsPrinterFirst: Boolean,
    onNeedsPrinterHandled: () -> Unit,
    onOpen: (Uri) -> Unit,
) {
    val printers by vm.printers.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val recentFiles by vm.recentFiles.collectAsStateWithLifecycle()
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val selectedId by vm.selectedPrinterId.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val job by vm.job.collectAsStateWithLifecycle()
    val openError by vm.openError.collectAsStateWithLifecycle()
    val discovered by vm.discovered.collectAsStateWithLifecycle()
    val usbPrinters by vm.usbPrinters.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val shareDiagnostics: () -> Unit = {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, vm.diagnosticsReport(context))
        context.startActivity(Intent.createChooser(send, null))
    }

    val openUrl: (String) -> Unit = { url ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    val sendEmail: () -> Unit = {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:modernboy709@gmail.com")))
        }
    }

    val shareRepo: () -> Unit = {
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "PrintBook — offline Android photo, ID sheet & Epson L3310 USB printing app:\nhttps://github.com/levithebutcher/printbook_apk")
        context.startActivity(Intent.createChooser(send, "Share Repo Link"))
    }

    val shareApk: () -> Unit = {
        runCatching {
            val source = File(context.applicationInfo.sourceDir)
            val version = runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull() ?: "0.2.0"
            val dir = File(context.cacheDir, "shared_apk").apply { mkdirs() }
            val copy = File(dir, "PrintBook-$version.apk")
            source.copyTo(copy, overwrite = true)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", copy)
            val send = Intent(Intent.ACTION_SEND)
                .setType("application/vnd.android.package-archive")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(send, "Share PrintBook APK"))
        }
    }

    var activeTab by rememberSaveable { mutableStateOf(PrintBookTab.HOME) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var pendingPrint by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) onOpen(uri) }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (pendingPrint) {
            pendingPrint = false
            vm.session.value?.print()
        }
    }

    LaunchedEffect(needsPrinterFirst) {
        if (needsPrinterFirst) {
            activeTab = PrintBookTab.PRINT
            showAdd = true
            onNeedsPrinterHandled()
        }
    }

    val currentSession = session
    if (currentSession != null) {
        BackHandler { vm.closeSession() }
        val state by currentSession.state.collectAsStateWithLifecycle()
        PrintScreen(
            state = state,
            session = currentSession,
            jobRunning = job?.isRunning == true,
            onBack = vm::closeSession,
            onPrint = {
                if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    pendingPrint = true
                    notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    currentSession.print()
                }
            },
        )
    } else {
        val p = LocalPrintBookPalette.current
        Box(modifier = Modifier.fillMaxSize()) {
            GlassBackdrop {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding(),
                ) {
                    // Clean global top bar: PrintBook gradient title + Settings gear icon ONLY
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "PrintBook",
                            style = TextStyle(
                                brush = p.accentBrush,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.4).sp,
                            ),
                        )
                        GlassCard(
                            modifier = Modifier.size(42.dp).clip(CircleShape),
                            onClick = { showSettings = true },
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = "Settings",
                                    tint = p.textPrimary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    // Direction-aware smooth animated tab transitions
                    AnimatedContent(
                        targetState = activeTab,
                        transitionSpec = {
                            val forward = targetState.ordinal > initialState.ordinal
                            val spec = tween<androidx.compose.ui.unit.IntOffset>(260, easing = FastOutSlowInEasing)
                            val fadeSpec = tween<Float>(220, easing = FastOutSlowInEasing)
                            if (forward) {
                                (slideInHorizontally(spec) { it / 7 } + fadeIn(fadeSpec)) togetherWith
                                    (slideOutHorizontally(spec) { -it / 10 } + fadeOut(fadeSpec))
                            } else {
                                (slideInHorizontally(spec) { -it / 7 } + fadeIn(fadeSpec)) togetherWith
                                    (slideOutHorizontally(spec) { it / 10 } + fadeOut(fadeSpec))
                            }
                        },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        label = "tab-content",
                    ) { tab ->
                        when (tab) {
                            PrintBookTab.HOME -> PrintBookHomeTab(
                                printers = printers,
                                statuses = statuses,
                                selectedId = selectedId,
                                recentFiles = recentFiles,
                                onGoTab = { activeTab = it },
                                onOpenRecent = { file -> onOpen(Uri.parse(file.uriString)) },
                                onRemoveRecent = { vm.removeRecentFile(it.uriString) },
                                onPickDocument = { picker.launch(arrayOf("application/pdf", "image/*")) },
                            )
                            PrintBookTab.PHOTO -> PrintBookPhotoStudioTab(
                                studio = vm.photoStudio,
                                albumStudio = vm.albumStudio,
                                onSheetPrefsChanged = vm::persistSheetPrefs,
                                onExportSaved = { uri, fileName, summary, isPdf ->
                                    vm.recordSavedExport(
                                        uri = uri,
                                        name = fileName,
                                        subtitle = summary,
                                        kind = if (isPdf) "PDF" else "IMG",
                                    )
                                },
                                onPrintTempPdf = { file ->
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                    onOpen(uri)
                                },
                            )
                            PrintBookTab.ID -> PrintBookIdStudioTab(
                                studio = vm.idStudio,
                                onIdPrefsChanged = vm::persistIdPrefs,
                                onPickExistingPdf = {
                                    if (printers.isEmpty()) {
                                        activeTab = PrintBookTab.PRINT
                                        showAdd = true
                                    } else {
                                        picker.launch(arrayOf("application/pdf", "image/*"))
                                    }
                                },
                                onExportSaved = { uri, fileName, summary, isPdf ->
                                    vm.recordSavedExport(
                                        uri = uri,
                                        name = fileName,
                                        subtitle = summary,
                                        kind = if (isPdf) "PDF" else "IMG",
                                    )
                                },
                                onPrintTempPdf = { file ->
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                    onOpen(uri)
                                },
                            )
                            PrintBookTab.PRINT -> PrintBookPrintTab(
                                printers = printers,
                                statuses = statuses,
                                selectedId = selectedId,
                                hasUsbAttached = usbPrinters.isNotEmpty(),
                                onSelect = vm::selectPrinter,
                                onAddPrinter = { showAdd = true },
                                onRemove = { vm.removePrinter(it.id) },
                                onAllowUsb = vm::allowUsb,
                                onPickDocument = { picker.launch(arrayOf("application/pdf", "image/*")) },
                            )
                        }
                    }
                }

                // Floating liquid glass pill bottom navigation bar with thumb drag
                GlassBottomNavBar(
                    selectedTab = activeTab,
                    glassEnabled = prefs.glassmorphicNav,
                    onSelect = { activeTab = it },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }

            // Slide push/pop transition for Settings overlay
            AnimatedVisibility(
                visible = showSettings,
                enter = slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(200)),
                exit = slideOutHorizontally(tween(250, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(180)),
            ) {
                BackHandler(enabled = showSettings && !showAbout) { showSettings = false }
                PrintBookSettingsScreen(
                    prefs = prefs,
                    onBack = { showSettings = false },
                    onSelectTheme = vm::setTheme,
                    onToggleGlass = vm::setGlassmorphicNav,
                    onToggleAutoSave = vm::setAutoSaveRecent,
                    onShareDiagnostics = shareDiagnostics,
                    onClearRecents = vm::clearRecentFiles,
                    onOpenAbout = { showAbout = true },
                )
            }

            // Slide push/pop transition for About overlay (nested inside Settings)
            AnimatedVisibility(
                visible = showAbout,
                enter = slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(200)),
                exit = slideOutHorizontally(tween(250, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(180)),
            ) {
                BackHandler(enabled = showAbout) { showAbout = false }
                PrintBookAboutScreen(
                    onBack = { showAbout = false },
                    onOpenUrl = openUrl,
                    onSendEmail = sendEmail,
                    onShareRepo = shareRepo,
                    onShareApk = shareApk,
                )
            }
        }
    }

    DisposableEffect(showAdd) {
        if (showAdd) vm.startDiscovery()
        onDispose { vm.stopDiscovery() }
    }
    if (showAdd) {
        AddPrinterDialog(
            discovered = discovered,
            usbPrinters = usbPrinters,
            onDismiss = { showAdd = false },
            add = { vm.addPrinter(it) },
            addUsb = { vm.addUsbPrinter(it) },
        )
    }

    Box(
        Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(bottom = if (currentSession != null) 76.dp else 88.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(visible = job != null, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            val shown = remember { mutableStateOf(job) }
            if (job != null) shown.value = job
            shown.value?.let { current ->
                JobCard(
                    job = current,
                    onCancel = { vm.cancelJob() },
                    onReloaded = { vm.confirmReloaded() },
                    onDone = { vm.dismissJob() },
                    onShareDiagnostics = shareDiagnostics,
                )
            }
        }
    }

    openError?.let { reason ->
        AlertDialog(
            onDismissRequest = vm::clearOpenError,
            text = {
                Text(
                    stringResource(
                        when (reason) {
                            DocumentOpenException.Reason.UNREADABLE -> R.string.open_error_unreadable
                            DocumentOpenException.Reason.PASSWORD_PROTECTED -> R.string.open_error_password
                            DocumentOpenException.Reason.UNSUPPORTED_TYPE -> R.string.open_error_unsupported
                            DocumentOpenException.Reason.CORRUPT -> R.string.open_error_corrupt
                            DocumentOpenException.Reason.TOO_LARGE -> R.string.open_error_large
                        },
                    ),
                )
            },
            confirmButton = { TextButton(onClick = vm::clearOpenError) { Text(stringResource(R.string.close)) } },
        )
    }
}
