package com.andrewjsohn.giveawayauditor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewjsohn.giveawayauditor.GiveawayViewModel
import com.andrewjsohn.giveawayauditor.Platform
import com.andrewjsohn.giveawayauditor.UiState
import com.andrewjsohn.giveawayauditor.core.AuditLog
import kotlinx.coroutines.delay
import java.net.URLEncoder
import java.time.Instant

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DrawScreen(vm: GiveawayViewModel, state: UiState, platform: Platform) {
    val lock = state.project.lock
    val draw = state.project.draw
    var nowSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    LaunchedEffect(lock?.round, draw) {
        while (lock != null && draw == null) { nowSec = System.currentTimeMillis() / 1000; delay(1000) }
    }
    var discard by remember { mutableStateOf(false) }
    var reset by remember { mutableStateOf(false) }
    var showLog by remember { mutableStateOf(false) }

    ScreenColumn {
        item {
            SectionCard("1 · Lock the entry list") {
                if (lock == null) {
                    Text("${state.report.eligible.size} eligible entrants right now.")
                    Hint("Locking freezes the list, records its SHA-256 fingerprint, and picks a drand round about ${state.settings.roundDelaySeconds}s in the future. " +
                        "Nobody can know that round's random value until drand publishes it, so the list can't be tuned to a result.")
                    Button(onClick = vm::lockList, enabled = !state.busy && state.report.ready) { Text("Lock list & pick drand round") }
                } else {
                    KeyValue("Locked", Instant.ofEpochMilli(lock.lockedAtMs).toString())
                    KeyValue("Eligible", "${lock.entries.size}")
                    KeyValue("List SHA-256", lock.listSha256)
                    KeyValue("drand round", "${lock.round} at ${GiveawayViewModel.fmt(lock.roundTimeSec)}")
                    KeyValue("Picks", "${lock.winners} winner(s) + ${lock.picks - lock.winners} alternate(s)")
                }
            }
        }
        if (lock != null) {
            item {
                SectionCard("2 · Publish the commitment now") {
                    Hint("Post this on X before the round time. The post's timestamp is your public proof that the list and the round were fixed before anyone could know the result.")
                    Mono(lock.commitmentText)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { platform.openUrl("https://x.com/intent/post?text=" + URLEncoder.encode(lock.commitmentText, "UTF-8")) }) { Text("Post on X") }
                        OutlinedButton(onClick = { platform.copy("Commitment", lock.commitmentText) }) { Text("Copy") }
                    }
                    val c = state.project.commitment
                    if (c != null) {
                        val early = c.postedAtMs < lock.roundTimeSec * 1000
                        KeyValue("Commitment post", c.url)
                        Text(
                            if (early) "✓ Posted ${Instant.ofEpochMilli(c.postedAtMs)}, before the round." else "✗ Posted ${Instant.ofEpochMilli(c.postedAtMs)}, AFTER the round. Reviewers will see this.",
                            color = if (early) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Hint("Then paste the link to your post here so the audit bundle can prove when it was made (the time is read from the post's id).")
                    var link by remember { mutableStateOf("") }
                    OutlinedTextField(link, { link = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Link to your commitment post") })
                    OutlinedButton(onClick = { vm.recordCommitment(link); link = "" }, enabled = link.isNotBlank()) { Text(if (c == null) "Save link" else "Replace link") }
                }
            }
            item {
                SectionCard("3 · Draw") {
                    if (draw == null) {
                        val wait = lock.roundTimeSec - nowSec
                        if (wait > 0) {
                            Text("Round ${lock.round} arrives in ${wait / 60}:${"%02d".format(wait % 60)}", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        } else {
                            Text("Round ${lock.round} is out.")
                        }
                        if (state.project.commitment == null) Hint("Tip: post the commitment and save its link above before drawing.")
                        Button(onClick = vm::drawWinners, enabled = !state.busy && wait <= 0) { Text("Draw the winner") }
                        if (wait > 0) {
                            TextButton(onClick = { discard = true }, enabled = !state.busy) { Text("Discard this lock…") }
                        } else {
                            Hint("The round is public, so this lock can no longer be discarded (that would allow a re-roll).")
                        }
                    } else {
                        for (p in draw.picks) {
                            Text(
                                (if (p.isAlternate) "Alternate ${p.rank - lock.winners}: " else "🏆 Winner${if (lock.winners > 1) " ${p.rank}" else ""}: ") + "@${p.username}",
                                fontSize = if (p.isAlternate) 15.sp else 22.sp, fontWeight = if (p.isAlternate) FontWeight.Normal else FontWeight.Bold,
                                color = if (p.isAlternate) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                            )
                        }
                        Hint("Alternates are already fixed, in order, in case a winner is disqualified or doesn't respond.")
                        KeyValue("Randomness", draw.randomness)
                        KeyValue("Relays agreeing", draw.relaysAgreeing.joinToString("\n"))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { platform.openUrl("https://x.com/${draw.picks.first().username}") }) { Text("Open winner's profile") }
                            OutlinedButton(onClick = { platform.copy("Result", vm.resultText()) }) { Text("Copy announcement") }
                        }
                    }
                }
            }
        }
        item {
            SectionCard("4 · Audit bundle") {
                Hint("A ZIP with the frozen list, every source list, all accounts and what they did, the audit log, and verify.py, which re-checks everything without this app. Anyone can also re-run the draw with drand's own dchoose tool.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = platform::saveAuditZip) { Text("Save ZIP") }
                    OutlinedButton(onClick = platform::shareAuditZip) { Text("Share ZIP") }
                }
                val broken = AuditLog.firstBroken(state.project.log)
                Hint("Audit log: ${state.project.log.size} events, hash chain ${if (broken == null) "intact" else "BROKEN at event $broken"}.")
                TextButton(onClick = { showLog = !showLog }) { Text(if (showLog) "Hide log" else "Show log") }
                if (showLog) {
                    for (e in state.project.log.reversed()) {
                        Mono("#${e.seq} ${Instant.ofEpochMilli(e.atMs)} ${e.type}\n" + e.details.entries.joinToString("\n") { "  ${it.key}: ${it.value}" })
                    }
                }
            }
        }
        item {
            OutlinedButton(onClick = { reset = true }, Modifier.fillMaxWidth()) { Text("Start a new giveaway…") }
        }
    }

    if (discard) {
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { discard = false },
            title = { Text("Discard the lock?") },
            text = {
                androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Only possible before the drand round is out. The discarded lock stays in the audit log with your reason, and any commitment you posted stays on X, so reviewers will see it. Say why you're redoing it.")
                    OutlinedTextField(reason, { reason = it }, Modifier.fillMaxWidth(), label = { Text("Reason") })
                }
            },
            confirmButton = { TextButton(onClick = { vm.discardLock(reason); discard = false }, enabled = reason.isNotBlank()) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { discard = false }) { Text("Keep") } },
        )
    }
    if (reset) {
        AlertDialog(
            onDismissRequest = { reset = false },
            title = { Text("Start a new giveaway?") },
            text = { Text("This clears every list, the lock and the draw. Save the audit ZIP first. A summary of this giveaway (its log head, list hash, round and winners) is kept on the phone and the next giveaway's log starts by referring to it, so a restart can't be hidden from reviewers.") },
            confirmButton = { TextButton(onClick = { vm.newGiveaway(); reset = false }) { Text("Clear everything") } },
            dismissButton = { TextButton(onClick = { reset = false }) { Text("Cancel") } },
        )
    }
}
