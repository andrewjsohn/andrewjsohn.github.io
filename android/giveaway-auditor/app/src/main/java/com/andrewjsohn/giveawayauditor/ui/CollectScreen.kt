package com.andrewjsohn.giveawayauditor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.andrewjsohn.giveawayauditor.GiveawayViewModel
import com.andrewjsohn.giveawayauditor.Platform
import com.andrewjsohn.giveawayauditor.UiState
import com.andrewjsohn.giveawayauditor.core.Criterion
import com.andrewjsohn.giveawayauditor.core.SourceEntry
import com.andrewjsohn.giveawayauditor.net.PostId
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val TIME = DateTimeFormatter.ofPattern("MMM d HH:mm 'UTC'").withZone(ZoneOffset.UTC)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CollectScreen(vm: GiveawayViewModel, state: UiState, platform: Platform) {
    var importFor by remember { mutableStateOf<Criterion?>(null) }
    val locked = state.project.lock != null
    val post = state.project.post

    ScreenColumn {
        if (state.signedInAs == null && !state.hasBearer) {
            item {
                SectionCard("Connect X first", warn = true) {
                    Text("Open Settings, enter your X app's Client ID and sign in as the giveaway account. Until then you can still import lists by hand.")
                }
            }
        }
        if (locked) item { SectionCard("Entry list is locked") { Text("Collection is frozen. To change entries, discard the lock on the Draw tab (this is recorded in the audit log).") } }

        item {
            SectionCard("Giveaway post") {
                val wanted = PostId.parse(state.settings.postUrl)
                KeyValue("Post", state.settings.postUrl)
                if (post != null && post.postId == wanted) {
                    KeyValue("Host", "@${post.authorUsername}")
                    post.createdAt?.let { KeyValue("Posted", it) }
                    KeyValue("Likes / reposts / replies", "${post.likeCount ?: "?"} / ${post.retweetCount ?: "?"} / ${post.replyCount ?: "?"}")
                    post.authorFollowers?.let { KeyValue("Host followers", "$it") }
                    if (post.text.isNotEmpty()) Hint(post.text.take(200))
                } else {
                    Hint("Not loaded yet.")
                }
                val hasData = state.project.sources.values.any { s -> s.entries.any { it.origin == SourceEntry.ORIGIN_API } }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = vm::loadPost, enabled = !state.busy && !locked) { Text(if (post == null) "Load post" else "Reload counts") }
                    if (hasData) {
                        Button(onClick = vm::updateAll, enabled = !state.busy && !locked) { Text("Update: new entries only") }
                        OutlinedButton(onClick = vm::fetchAll, enabled = !state.busy && !locked) { Text("Re-fetch everything") }
                    } else {
                        Button(onClick = vm::fetchAll, enabled = !state.busy && !locked) { Text("Fetch all from X") }
                    }
                }
                if (hasData) Hint("Update asks X only for likes, reposts, follows and replies newer than what you already have and adds them " +
                    "to your lists, so you pay only for the new ones (plus a small overlap). It never removes anyone, so someone who un-likes or unfollows " +
                    "afterwards stays counted. Re-fetch everything downloads and bills every list again (and refreshes changed usernames).")
                val hours = post?.createdAt?.let { runCatching { (System.currentTimeMillis() - Instant.parse(it).toEpochMilli()) / 3_600_000 }.getOrNull() }
                val haveComments = state.project.sources[Criterion.COMMENT]?.entries.orEmpty().any { it.origin == SourceEntry.ORIGIN_API }
                if (hours != null && hours >= 6 * 24 && !state.settings.fullArchiveSearch) {
                    Text(
                        when {
                            hours >= 7 * 24 && haveComments -> "This post is over 7 days old, so X's search no longer reaches its first replies. " +
                                "The replies you already collected are kept; Update adds new ones."
                            hours >= 7 * 24 -> "This post is over 7 days old. Recent search can't see its first replies any more: turn on full-archive search in Settings, or import the commenters."
                            else -> "Recent search only covers 7 days. Fetch the comments before ${post.createdAt?.let { TIME.format(Instant.parse(it).plusSeconds(7 * 86400)) }}."
                        },
                        color = if (hours >= 7 * 24 && haveComments) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        for (c in state.settings.required()) {
            item(key = c.name) {
                val src = state.project.sources[c]
                val manual = state.project.manualMarks.count { it.criterion == c }
                SectionCard("${c.label}: ${src?.entries?.size ?: 0} accounts" + if (manual > 0) " + $manual confirmed by you" else "") {
                    if (src == null) Hint("Not collected yet.") else {
                        Hint("${src.method}\n${TIME.format(Instant.ofEpochMilli(src.fetchedAtMs))}${if (!src.complete) " — INCOMPLETE" else ""}${if (src.note.isNotEmpty()) "\n${src.note}" else ""}")
                    }
                    Hint(when (c) {
                        Criterion.LIKE -> "X leaves out likes from deleted, suspended and protected accounts. To count someone X didn't list, check the post's Likes in the X app, then tap the Like chip next to them on the Entrants tab. Or import a list."
                        Criterion.RETWEET -> "X leaves out some reposters (deleted, suspended or protected accounts, and sometimes more). Use \"Check each entrant\" below to look through the posts of entrants who are missing only a repost."
                        Criterion.FOLLOW -> "Reads the host's full follower list (1,000 per request, about 15,000 per 15 minutes)."
                        Criterion.COMMENT -> "Replies found by search (${if (state.settings.fullArchiveSearch) "full archive" else "last 7 days"}). Counts: ${state.settings.commentScope.label.lowercase()}."
                    })
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.fetch(c) }, enabled = !state.busy && !locked) { Text("Fetch from X") }
                        OutlinedButton(onClick = { importFor = c }, enabled = !state.busy && !locked) { Text("Import list") }
                        if (src != null) TextButton(onClick = { vm.clearSource(c) }, enabled = !state.busy && !locked) { Text("Clear") }
                    }
                    if (c == Criterion.RETWEET) {
                        val todo = vm.repostCandidates().size
                        OutlinedButton(onClick = vm::checkRepostsPerEntrant, enabled = !state.busy && !locked && todo > 0) {
                            Text("Check each entrant ($todo to check)")
                        }
                        Hint("Checks entrants who did everything else but weren't in the reposter list. Checked so far: ${state.project.repostTimelineChecked.size}.")
                    }
                }
            }
        }

        item {
            val r = state.report
            SectionCard("Summary") {
                Text("${r.eligible.size} eligible of ${r.candidates.size} accounts found", fontWeight = FontWeight.SemiBold)
                if (r.missingSources.isNotEmpty()) Text("Still to collect: ${r.missingSources.joinToString { it.label }}", color = MaterialTheme.colorScheme.error)
                for (c in r.required) {
                    val n = r.candidates.count { c in it.missing && it.excludedReason == null }
                    if (n > 0) Hint("$n accounts missing: ${c.label}")
                }
            }
        }
    }

    importFor?.let { c ->
        ImportDialog(c, platform, onDismiss = { importFor = null }) { label, text ->
            vm.importList(c, text, label)
            importFor = null
        }
    }
}

@Composable
private fun ImportDialog(c: Criterion, platform: Platform, onDismiss: () -> Unit, onImport: (String, String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import: ${c.label}") },
        text = {
            androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Hint("Paste usernames (one per line, @ optional, profile links OK) of accounts that ${c.verb}. They are added to this list and recorded in the audit log.")
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().heightIn(min = 140.dp), placeholder = { Text("@someone\n@another") })
                OutlinedButton(onClick = { platform.pickImportFile { name, t -> onImport("file $name", t) } }) { Text("Open a .txt / .csv file instead") }
            }
        },
        confirmButton = { TextButton(onClick = { onImport("pasted list", text) }, enabled = text.isNotBlank()) { Text("Import") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
