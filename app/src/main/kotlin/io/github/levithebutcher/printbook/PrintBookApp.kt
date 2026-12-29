package io.github.levithebutcher.printbook

import android.app.Application
import io.github.levithebutcher.printbook.data.PrintBookPreferencesStore
import io.github.levithebutcher.printbook.data.PrinterStore
import io.github.levithebutcher.printbook.data.RecentFilesStore
import io.github.levithebutcher.printbook.job.DiagnosticsLog
import io.github.levithebutcher.printbook.job.JobManager
import io.github.levithebutcher.printbook.job.PrinterRouter
import io.github.levithebutcher.printbook.platform.discovery.NsdPrinterDiscovery
import io.github.levithebutcher.printbook.platform.render.DocumentOpener
import io.github.levithebutcher.printbook.platform.usb.UsbPrinterMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

/** The app's long-lived objects. Small enough that a plain container beats a DI framework. */
class AppContainer(app: Application) {
    /** Outlives every screen: print jobs run here. */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val printerStore = PrinterStore(File(app.filesDir, "printers.json"))
    val prefsStore = PrintBookPreferencesStore(File(app.filesDir, "printbook_prefs.json"))
    val recentFilesStore = RecentFilesStore(File(app.filesDir, "recent_files.json"))
    val documentOpener = DocumentOpener(app)
    val diagnostics = DiagnosticsLog()

    /** Listens for USB printers for as long as the process lives: a job must notice an unplugged cable too. */
    val usbMonitor = UsbPrinterMonitor(app).also { it.start() }
    val printerRouter = PrinterRouter(usbMonitor, diagnostics)
    val jobManager = JobManager(app, applicationScope, printerRouter, diagnostics)
    val discovery = NsdPrinterDiscovery(app)
}

class PrintBookApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
