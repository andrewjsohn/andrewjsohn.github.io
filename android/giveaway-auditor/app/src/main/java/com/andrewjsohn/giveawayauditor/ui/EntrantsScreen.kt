package com.andrewjsohn.giveawayauditor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.andrewjsohn.giveawayauditor.GiveawayViewModel
import com.andrewjsohn.giveawayauditor.Platform
import com.andrewjsohn.giveawayauditor.UiState
import com.andrewjsohn.giveawayauditor.core.Candidate
import com.andrewjsohn.giveawayauditor.core.Criterion

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntrantsScreen(vm: GiveawayViewModel, state: UiState, platform: Platform) {
    val r = state.report
    var filter by rememberSaveable { mutableStateOf("ALL") }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<Candidate?>(null) }
    val locked = state.project.lock != null

    val shown = r.candidates.filter { c ->
        when (filter) {
            "ALL" -> true
            "ELIGIBLE" -> c.eligible
            "EXCLUDED" -> c.excludedReason != null
            else -> Criterion.valueOf(filter) in c.missing && c.excludedReason == null
        } && (query.isBlank() || c.username.contains(query.trim().removePrefix("@"), ignoreCase = true))
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${r.eligible.size} eligible · ${r.candidates.size} accounts found", fontWeight = FontWeight.SemiBold)
            if (r.missingSources.isNotEmpty()) Text("Not collected yet: ${r.missingSources.joinToString { it.label }} — nobody can be eligible until it is.",
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search username") })
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(filter == "ALL", { filter = "ALL" }, label = { Text("All") })
                FilterChip(filter == "ELIGIBLE", { filter = "ELIGIBLE" }, label = { Text("Eligible") })
                for (c in r.required) FilterChip(filter == c.name, { filter = c.name }, label = { Text("No ${c.label.lowercase()}") })
                FilterChip(filter == "EXCLUDED", { filter = "EXCLUDED" }, label = { Text("Excluded") })
            }
            if (!locked) Hint("Tap a red chip to confirm by hand that the person did it (e.g. you saw them in the post's Likes list in the X app). Tap a hand-confirmed chip to undo. Tap a name for more.")
        }
        HorizontalDivider()
        LazyColumn(Modifier.fillMaxSize()) {
            items(shown, key = { it.username.lowercase() }) { c ->
                Column(Modifier.fillMaxWidth().clickable { selected = c }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("@${c.username}", Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        Text(
                            if (c.eligible) "ELIGIBLE" else c.excludedReason ?: "missing ${c.missing.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (c.eligible) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (cr in r.required) {
                            val met = cr in c.met
                            val manual = vm.isManual(c.username, cr)
                            FilterChip(
                                selected = met,
                                enabled = !locked && !state.busy && (!met || manual),
                                onClick = { vm.toggleManualMark(c.username, cr) },
                                label = { Text(cr.label) },
                                leadingIcon = {
                                    Icon(if (manual) Icons.Filled.TouchApp else if (met) Icons.Filled.Check else Icons.Filled.Close, null,
                                        tint = if (met) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error)
                                },
                            )
                        }
                    }
                }
                HorizontalDivider()
            }
        }
    }

    selected?.let { c ->
        var reason by remember(c.username) { mutableStateOf("") }
        val excluded = state.project.exclusions.any { it.username.equals(c.username, ignoreCase = true) }
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text("@${c.username}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    c.userId?.let { KeyValue("User id", it) }
                    KeyValue("Did", c.met.joinToString { it.label }.ifEmpty { "—" })
                    KeyValue("Missing", c.missing.joinToString { it.label }.ifEmpty { "—" })
                    c.excludedReason?.let { KeyValue("Status", it) }
                    if (c.replyIds.isNotEmpty()) KeyValue("Replies", c.replyIds.joinToString())
                    OutlinedButton(onClick = { platform.openUrl("https://x.com/${c.username}") }) { Text("Open profile on X") }
                    c.replyIds.firstOrNull()?.let { id -> OutlinedButton(onClick = { platform.openUrl("https://x.com/${c.username}/status/$id") }) { Text("Open their reply") } }
                    if (!locked && !excluded && c.excludedReason == null) {
                        OutlinedTextField(reason, { reason = it }, Modifier.fillMaxWidth(), label = { Text("Reason to exclude (e.g. bot, duplicate account)") })
                    }
                }
            },
            confirmButton = {
                when {
                    locked -> {}
                    excluded -> TextButton(onClick = { vm.unexclude(c.username); selected = null }) { Text("Remove exclusion") }
                    c.excludedReason == null -> TextButton(onClick = { vm.exclude(c.username, reason); selected = null }, enabled = reason.isNotBlank()) { Text("Exclude") }
                }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Close") } },
        )
    }
}
