package io.github.levithebutcher.printbook.route.usb

import io.github.levithebutcher.printbook.core.engine.ByteChannel
import io.github.levithebutcher.printbook.core.engine.CancelToken
import io.github.levithebutcher.printbook.core.engine.JobProtocol
import io.github.levithebutcher.printbook.core.engine.JobSubmission
import io.github.levithebutcher.printbook.core.engine.PrinterProbe
import io.github.levithebutcher.printbook.core.model.DocumentFormat
import io.github.levithebutcher.printbook.core.model.JobEvent
import io.github.levithebutcher.printbook.core.model.PrintFailure
import io.github.levithebutcher.printbook.core.model.PrinterState
import io.github.levithebutcher.printbook.protocol.escpr.EscprProfile
import io.github.levithebutcher.printbook.protocol.escpr.EscprWriter
import io.github.levithebutcher.printbook.protocol.ieee1284.Ieee1284DeviceId
import io.github.levithebutcher.printbook.protocol.ieee1284.PrinterLanguage
import java.io.FileInputStream
import java.io.IOException

/**
 * Job protocol for Epson EcoTank / Inkjet printers that speak **ESC/P-R** over a classic USB
 * printer-class bulk endpoint (such as the Epson L3310).
 *
 * Unlike PJL or IPP-over-USB printers, ESC/P-R models do not accept `@PJL` queries, so probing
 * relies on the IEEE 1284 Device ID string and seeds conservative capabilities via [EscprProfile].
 */
public class EscprJobProtocol(
    private val open: () -> ByteChannel,
    private val deviceId: () -> String? = { null },
    private val fallbackName: String? = null,
    private val wakeDelayMillis: Long = DEFAULT_WAKE_DELAY_MILLIS,
    private val finishDelayMillis: Long = DEFAULT_FINISH_DELAY_MILLIS,
    private val sleeper: (Long) -> Unit = { Thread.sleep(it) },
    private val ioFailure: (IOException) -> PrintFailure = { PrintFailure.UsbProblem(it.message ?: "USB write failed", it) },
    private val trace: (String) -> Unit = {},
) : JobProtocol {
    override val id: String = "escpr"

    @Throws(IOException::class)
    override fun probe(): PrinterProbe {
        val raw = deviceId()
        val parsed = raw?.let { Ieee1284DeviceId.parse(it) }
        val reportedEscpr = parsed?.languages?.contains(PrinterLanguage.ESCP) == true
        trace("escpr: deviceId=${raw ?: "unavailable"} reportedEscpr=$reportedEscpr")
        return PrinterProbe(
            capabilities = EscprProfile.capabilities(deviceIdReportedEscpr = reportedEscpr),
            state = PrinterState.UNKNOWN,
            issues = emptyList(),
            makeAndModel = parsed?.displayName ?: fallbackName,
        )
    }

    override fun submit(submission: JobSubmission, cancel: CancelToken, listener: (JobEvent) -> Unit) {
        if (submission.format != DocumentFormat.ESCPR) {
            listener(JobEvent.Failed(PrintFailure.Rejected("ESC/P-R route expected ${DocumentFormat.ESCPR.mime}, got ${submission.format.mime}")))
            return
        }
        val total = submission.payload.length()
        try {
            open().use { channel ->
                cancel.onCancel { runCatching { channel.close() } }

                // Epson EcoTank printers (e.g. L3310) start in IEEE 1284.4 (D4) packet mode or sleep.
                // Send the D4 exit + ESC @ reset preamble and settle before streaming the real job so
                // the very first print job is never silently swallowed.
                if (wakeDelayMillis > 0L && !cancel.isCancelled) {
                    channel.write(EscprWriter.EXIT_PACKET_MODE, 0, EscprWriter.EXIT_PACKET_MODE.size)
                    channel.write(EscprWriter.INIT_PRINTER, 0, EscprWriter.INIT_PRINTER.size)
                    trace("escpr: D4 wake preamble sent, waiting ${wakeDelayMillis}ms")
                    sleeper(wakeDelayMillis)
                }

                val buffer = ByteArray(CHUNK_SIZE)
                var sent = 0L
                FileInputStream(submission.payload).use { input ->
                    while (true) {
                        if (cancel.isCancelled) {
                            listener(JobEvent.Canceled)
                            return
                        }
                        val read = input.read(buffer)
                        if (read <= 0) break
                        channel.write(buffer, 0, read)
                        sent += read
                        listener(JobEvent.Sending(sent, total))
                    }
                }
                if (finishDelayMillis > 0L && !cancel.isCancelled) {
                    sleeper(finishDelayMillis)
                }
                trace("escpr: sent $sent bytes over USB")
                listener(JobEvent.Completed)
            }
        } catch (e: IOException) {
            if (cancel.isCancelled) {
                listener(JobEvent.Canceled)
            } else {
                trace("escpr: write failed: ${e.message}")
                listener(JobEvent.Failed(ioFailure(e)))
            }
        }
    }

    private companion object {
        const val CHUNK_SIZE = 16 * 1024
        const val DEFAULT_WAKE_DELAY_MILLIS = 250L
        const val DEFAULT_FINISH_DELAY_MILLIS = 150L
    }
}
