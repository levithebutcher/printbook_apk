package io.github.levithebutcher.printbook.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.github.levithebutcher.printbook.R
import io.github.levithebutcher.printbook.platform.usb.AttachedUsbPrinter
import io.github.levithebutcher.printbook.route.ipp.AddressProbeException
import io.github.levithebutcher.printbook.transport.network.DiscoveredPrinter
import io.github.levithebutcher.printbook.ui.theme.LocalPrintBookPalette
import kotlinx.coroutines.launch

/** Glassmorphic Add Printer dialog (USB OTG + mDNS Wi-Fi IPP + Manual Address). */
@Composable
fun AddPrinterDialog(
    discovered: List<DiscoveredPrinter>,
    usbPrinters: List<AttachedUsbPrinter>,
    onDismiss: () -> Unit,
    add: suspend (String) -> AddResult,
    addUsb: suspend (AttachedUsbPrinter) -> AddUsbResult,
) {
    val p = LocalPrintBookPalette.current
    var text by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    var usbFailure by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun submit(address: String = text) {
        if (busy || address.isBlank()) return
        busy = true
        error = null
        scope.launch {
            when (val result = add(address)) {
                is AddResult.Added -> onDismiss()
                AddResult.InvalidAddress -> error = R.string.add_invalid
                is AddResult.Failed -> error = when (result.reason) {
                    AddressProbeException.Reason.UNREACHABLE -> R.string.add_error_unreachable
                    AddressProbeException.Reason.NOT_A_PRINTER -> R.string.add_error_not_a_printer
                    AddressProbeException.Reason.ENCRYPTION_REQUIRED -> R.string.add_error_encryption
                    AddressProbeException.Reason.SECURE_NOT_SUPPORTED -> R.string.add_error_secure
                    AddressProbeException.Reason.AUTHENTICATION_REQUIRED -> R.string.add_error_auth
                }
            }
            busy = false
        }
    }

    fun submitUsb(printer: AttachedUsbPrinter) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            when (val result = addUsb(printer)) {
                is AddUsbResult.Added -> onDismiss()
                AddUsbResult.PermissionDenied -> error = R.string.add_usb_denied
                AddUsbResult.Unsupported -> error = R.string.add_usb_unsupported
                is AddUsbResult.Failed -> {
                    usbFailure = result.message
                    error = R.string.add_usb_failed
                }
            }
            busy = false
        }
    }

    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .background(p.surfaceElevated.copy(alpha = 0.97f))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.add_title), color = p.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    GlassCircleIconButton(label = "✕", size = 30.dp, fontSizeSp = 13, enabled = !busy, onClick = onDismiss)
                }
                HorizontalDivider(color = p.glassBorder)

                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(stringResource(R.string.add_usb_title), color = p.accent1, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    if (usbPrinters.isEmpty()) {
                        Text(stringResource(R.string.add_usb_none), color = p.textMuted, fontSize = 12.sp)
                    }
                    usbPrinters.forEach { printer ->
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { if (!busy) submitUsb(printer) },
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(printer.info.displayName, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    stringResource(if (printer.hasPermission) R.string.add_usb_allowed else R.string.add_usb_tap),
                                    color = p.textMuted,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                    if (error == R.string.add_usb_failed && usbFailure != null) {
                        Text(stringResource(R.string.add_usb_failed_detail, usbFailure.orEmpty()), color = p.error, fontSize = 11.sp)
                    }

                    Text(stringResource(R.string.add_nearby_title), color = p.accent1, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                    if (discovered.isEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = p.accent1)
                            Text(stringResource(R.string.add_nearby_searching), color = p.textPrimary, fontSize = 12.sp)
                        }
                        Text(stringResource(R.string.add_nearby_none), color = p.textMuted, fontSize = 11.sp)
                    }
                    discovered.forEach { printer ->
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { if (!busy && !printer.secure) submit(printer.address) },
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    printer.name,
                                    color = if (printer.secure) p.textMuted else p.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    if (printer.secure) stringResource(R.string.add_nearby_encrypted) else printer.host,
                                    color = p.textMuted,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }

                    Text(stringResource(R.string.add_or_enter), color = p.accent1, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it; error = null },
                        label = { Text(stringResource(R.string.add_address_label)) },
                        singleLine = true,
                        enabled = !busy,
                        isError = error != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        supportingText = { Text(stringResource(error ?: R.string.add_address_help)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (busy) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = p.accent1)
                            Text(stringResource(R.string.add_testing), color = p.textMuted, fontSize = 12.sp)
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassSecondaryButton(
                        text = stringResource(R.string.cancel),
                        onClick = onDismiss,
                        enabled = !busy,
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                    )
                    GlassPrimaryButton(
                        text = stringResource(R.string.add_button),
                        onClick = ::submit,
                        enabled = !busy && text.isNotBlank(),
                        loading = busy,
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
