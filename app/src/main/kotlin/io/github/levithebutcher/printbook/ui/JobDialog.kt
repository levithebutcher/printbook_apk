package io.github.levithebutcher.printbook.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.levithebutcher.printbook.R
import io.github.levithebutcher.printbook.core.model.JobEvent
import io.github.levithebutcher.printbook.job.JobUiState
import io.github.levithebutcher.printbook.job.ReloadUi
import io.github.levithebutcher.printbook.ui.theme.LocalPrintBookPalette

/** One-line status for a running job, also used by the home screen banner. */
@Composable
fun jobStatusText(job: JobUiState): String = when (val e = job.latest) {
    is JobEvent.Preparing -> stringResource(R.string.job_preparing, e.page, e.totalPages)
    is JobEvent.Sending -> if (e.totalBytes != null && e.totalBytes!! > 0) stringResource(R.string.job_sending_percent, (e.bytesSent * 100 / e.totalBytes!!).toInt()) else stringResource(R.string.job_sending)
    is JobEvent.Accepted -> stringResource(R.string.job_accepted)
    is JobEvent.Printing -> e.sheetsDone?.let { stringResource(R.string.job_printing_sheets, it) } ?: stringResource(R.string.job_printing)
    is JobEvent.Attention -> e.issues.firstOrNull()?.let { issueText(it) } ?: stringResource(R.string.job_attention_title)
    JobEvent.NeedsReload -> stringResource(R.string.job_reload_title)
    else -> stringResource(R.string.job_starting)
}

/**
 * Glassmorphic floating job card over the bottom of the screen.
 */
@Composable
fun JobCard(
    job: JobUiState,
    onCancel: () -> Unit,
    onReloaded: () -> Unit,
    onDone: () -> Unit,
    onShareDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalPrintBookPalette.current
    val finished = job.finished
    val latest = job.latest
    val phase = when {
        finished == JobEvent.Completed -> JobPhase.DONE
        finished != null && finished != JobEvent.Canceled -> JobPhase.FAILED
        job.waitingForReload || latest is JobEvent.Attention -> JobPhase.WAITING
        latest is JobEvent.Printing || latest is JobEvent.Accepted -> JobPhase.PRINTING
        else -> JobPhase.WORKING
    }
    val position = printPosition(job, phase)
    val shape = RoundedCornerShape(22.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .shadow(16.dp, shape, clip = false)
            .clip(shape)
            .background(p.surfaceElevated.copy(alpha = 0.96f))
            .border(1.dp, p.glassBorder, shape),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (position != null) {
                    PrintingArt(job.thumbs[job.faces.getOrNull(position.face)], position.fraction, Modifier.width(80.dp))
                } else {
                    PrinterArt(phase, Modifier.width(72.dp))
                }
                Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = job.documentName,
                        color = p.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            job.waitingForReload -> stringResource(R.string.job_reload_title)
                            finished == JobEvent.Completed -> stringResource(R.string.job_done_title)
                            finished == JobEvent.Canceled -> stringResource(R.string.job_canceled)
                            finished is JobEvent.Failed -> stringResource(R.string.job_failed_title)
                            finished is JobEvent.Detached -> stringResource(R.string.job_detached_title)
                            job.printingBacks && position != null && position.stage == PrintStage.PRINTING -> stringResource(R.string.job_back_of, position.face + 1, job.faces.size)
                            position != null && position.stage == PrintStage.PRINTING -> stringResource(R.string.job_sheet_of, position.face + 1, job.faces.size)
                            else -> jobStatusText(job)
                        },
                        fontSize = 12.sp,
                        color = if (phase == JobPhase.FAILED || latest is JobEvent.Attention) p.error else p.textMuted,
                    )
                    if (finished == null && !job.waitingForReload) {
                        val progress = when (latest) {
                            is JobEvent.Sending -> latest.totalBytes?.takeIf { it > 0 }?.let { latest.bytesSent.toFloat() / it }
                            is JobEvent.Preparing -> if (latest.totalPages > 0) (latest.page - 1f) / latest.totalPages else null
                            else -> null
                        }
                        val barMod = Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(999.dp))
                        if (progress != null) {
                            LinearProgressIndicator(
                                progress = { progress.coerceIn(0f, 1f) },
                                color = p.accent1,
                                trackColor = p.glassCard,
                                modifier = barMod,
                            )
                        } else {
                            LinearProgressIndicator(
                                color = p.accent1,
                                trackColor = p.glassCard,
                                modifier = barMod,
                            )
                        }
                    }
                }
            }

            when {
                job.waitingForReload -> {
                    ReloadSteps(job.reload, job.reload?.let { job.thumbs[it.firstSheetSide] })
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassSecondaryButton(text = stringResource(R.string.job_cancel), onClick = onCancel, height = 42.dp, modifier = Modifier.weight(1f))
                        GlassPrimaryButton(text = stringResource(R.string.job_reload_continue), onClick = onReloaded, height = 42.dp, modifier = Modifier.weight(1f))
                    }
                }
                finished != null -> {
                    val detail = when (finished) {
                        is JobEvent.Detached -> stringResource(R.string.job_detached) + "\n\n" + finished.reason
                        is JobEvent.Failed -> failureText(finished.failure)
                        JobEvent.Completed -> stringResource(R.string.job_done_body)
                        else -> null
                    }
                    if (detail != null) {
                        Text(detail, color = p.textMuted, fontSize = 12.sp)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                        if (finished is JobEvent.Failed || finished is JobEvent.Detached) {
                            GlassSecondaryButton(text = stringResource(R.string.diagnostics_share), onClick = onShareDiagnostics, height = 40.dp)
                        }
                        GlassPrimaryButton(text = stringResource(R.string.done), onClick = onDone, height = 40.dp)
                    }
                }
                else -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    GlassSecondaryButton(text = stringResource(R.string.job_cancel), onClick = onCancel, height = 38.dp)
                }
            }
        }
    }
}

@Composable
private fun ReloadSteps(reload: ReloadUi?, firstThumb: Bitmap?) {
    val p = LocalPrintBookPalette.current
    if (reload == null) {
        Text(stringResource(R.string.job_reload_generic), color = p.textMuted, fontSize = 12.sp)
        return
    }
    Column(
        Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PileArt("", flip = true, longEdge = reload.longEdge, modifier = Modifier.width(104.dp), showAxis = true)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (firstThumb != null) {
                    Image(
                        remember(firstThumb) { firstThumb.asImageBitmap() },
                        contentDescription = stringResource(R.string.job_reload_first_desc, reload.firstSheetPages),
                        modifier = Modifier
                            .width(56.dp)
                            .aspectRatio(firstThumb.width.toFloat() / firstThumb.height)
                            .background(Color.White)
                            .border(1.dp, p.glassBorder),
                    )
                } else {
                    Box(
                        Modifier
                            .width(56.dp)
                            .aspectRatio(0.707f)
                            .background(Color.White)
                            .border(1.dp, p.glassBorder),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(reload.firstSheetPages, fontSize = 10.sp, color = Color.Black)
                    }
                }
                Text(stringResource(R.string.job_reload_first_caption), color = p.textMuted, fontSize = 10.sp)
            }
        }
        Text(pluralStringResource(R.plurals.job_reload_take, reload.sheetCount, reload.sheetCount), color = p.textPrimary, fontSize = 12.sp)
        Text(stringResource(if (reload.longEdge) R.string.job_reload_flip_long else R.string.job_reload_flip_short), color = p.textPrimary, fontSize = 12.sp)
        Text(stringResource(R.string.job_reload_first, reload.firstSheetPages), color = p.textPrimary, fontSize = 12.sp)
        if (reload.firstSheetBackBlank) {
            Text(stringResource(R.string.job_reload_first_blank), color = p.accent1, fontSize = 12.sp)
        } else if (reload.blankBackPages != null) {
            Text(stringResource(R.string.job_reload_blank, reload.blankBackPages), color = p.accent1, fontSize = 12.sp)
        }
    }
}

enum class PrintStage { PREPARING, PRINTING }

data class PrintPosition(val face: Int, val fraction: Float, val stage: PrintStage)

@Composable
fun printPosition(job: JobUiState, phase: JobPhase): PrintPosition? {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val running = job.finished == null
    LaunchedEffect(running) {
        while (running) {
            withFrameMillis { now = System.currentTimeMillis() }
        }
    }
    val n = job.faces.size
    if (n == 0 || phase == JobPhase.WAITING || phase == JobPhase.FAILED || job.finished != null && job.finished != JobEvent.Completed) return null
    if (job.finished == JobEvent.Completed) return PrintPosition(n - 1, 1f, PrintStage.PRINTING)
    val start = job.printStartMs ?: return PrintPosition(0, 0f, PrintStage.PREPARING)
    val sheetMs = job.sheetMs.coerceAtLeast(1_000L).toFloat()
    val estimated = job.sheetsDone?.let { done -> done + ((now - (job.sheetDoneAtMs ?: start)) / sheetMs).coerceIn(0f, 0.95f) }
        ?: ((now - start) / sheetMs)
    val received = job.sendFraction * n
    val position = minOf(estimated, received, n - 0.02f).coerceAtLeast(0f)
    val face = position.toInt().coerceAtMost(n - 1)
    return PrintPosition(face, position - face, PrintStage.PRINTING)
}
