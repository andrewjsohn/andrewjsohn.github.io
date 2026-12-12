package com.andrewjsohn.giveawayauditor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.andrewjsohn.giveawayauditor.GiveawayViewModel
import com.andrewjsohn.giveawayauditor.Platform
import com.andrewjsohn.giveawayauditor.UiState
import com.andrewjsohn.giveawayauditor.core.CommentScope
import com.andrewjsohn.giveawayauditor.core.Eligibility
import com.andrewjsohn.giveawayauditor.core.Settings
import com.andrewjsohn.giveawayauditor.net.PostId
import com.andrewjsohn.giveawayauditor.net.XOAuth

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: GiveawayViewModel, state: UiState, platform: Platform) {
    // Edit a draft; nothing changes (or gets logged) until Save.
    var d by remember(state.settings) { mutableStateOf(state.settings) }
    var bearer by remember { mutableStateOf("") }
    val locked = state.project.lock != null
    val dirty = d != state.settings
    val cutoffOk = d.replyCutoffUtc.isBlank() || Eligibility.parseCutoff(d.replyCutoffUtc) != null
    val postOk = PostId.parse(d.postUrl) != null
    val valid = cutoffOk && postOk && d.winners in 1..100 && d.alternates in 0..100 && d.roundDelaySeconds in 30..86_400 && d.relayList().isNotEmpty()

    ScreenColumn {
        item {
            SectionCard("1 · Connect your X account") {
                Text(if (state.signedInAs != null) "Signed in as @${state.signedInAs}" else if (state.hasBearer) "Using a pasted Bearer Token (likes may not be readable)." else "Not connected.")
                Hint(
                    "One-time setup at developer.x.com (Developer Console):\n" +
                        "1. Create a Project + App and add API credit (X API is pay-per-use).\n" +
                        "2. App → User authentication settings: OAuth 2.0 on, type \"Native App\" (public client), permissions Read.\n" +
                        "3. Callback URI / Redirect URL: ${XOAuth.REDIRECT_URI}   Website URL: any URL you own.\n" +
                        "4. Copy the OAuth 2.0 Client ID (not the API key) into the field below and Save.\n" +
                        "5. Tap Sign in and log in as the GIVEAWAY account (@${state.project.post?.authorUsername ?: "host"}). X only shows a post's likers to its author."
                )
                OutlinedButton(onClick = { platform.copy("Redirect URI", XOAuth.REDIRECT_URI) }) { Text("Copy callback URI") }
                OutlinedTextField(d.oauthClientId, { d = d.copy(oauthClientId = it.trim()) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("OAuth 2.0 Client ID") })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        if (dirty && valid) vm.saveSettings(d)
                        else if (d.oauthClientId != state.settings.oauthClientId) vm.saveSettings(state.settings.copy(oauthClientId = d.oauthClientId))
                        vm.beginSignIn()?.let(platform::openUrl)
                    }, enabled = !state.busy && d.oauthClientId.isNotBlank()) { Text(if (state.signedInAs != null) "Sign in again" else "Sign in with X") }
                    if (state.signedInAs != null) TextButton(onClick = vm::signOut) { Text("Sign out") }
                }
                Hint("Alternative (no sign-in): paste an app Bearer Token from the Developer Console. It works for reposts, followers and comments, but X may refuse likes without the host's sign-in.")
                OutlinedTextField(bearer, { bearer = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Bearer Token (optional)") },
                    visualTransformation = PasswordVisualTransformation())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.setBearer(bearer); bearer = "" }, enabled = bearer.isNotBlank()) { Text("Save token") }
                    if (state.hasBearer) TextButton(onClick = { vm.setBearer(null) }) { Text("Remove token") }
                }
                Hint("Tokens stay on this phone and are never put in the audit export.")
            }
        }

        item {
            SectionCard("2 · Giveaway rules") {
                if (locked) Text("Rules are frozen while the entry list is locked.", color = MaterialTheme.colorScheme.error)
                OutlinedTextField(d.postUrl, { d = d.copy(postUrl = it.trim()) }, Modifier.fillMaxWidth(), enabled = !locked,
                    label = { Text("Giveaway post link") }, isError = !postOk, singleLine = true)
                Toggle("Must like the post", d.requireLike, !locked) { d = d.copy(requireLike = it) }
                Toggle("Must repost (retweet) the post", d.requireRetweet, !locked) { d = d.copy(requireRetweet = it) }
                Toggle("Must follow the host", d.requireFollow, !locked) { d = d.copy(requireFollow = it) }
                Toggle("Must comment", d.requireComment, !locked) { d = d.copy(requireComment = it) }
                if (d.requireComment) {
                    for (s in CommentScope.entries) {
                        Row(Modifier.fillMaxWidth().selectable(d.commentScope == s, enabled = !locked) { d = d.copy(commentScope = s) },
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(d.commentScope == s, null, enabled = !locked)
                            Text(s.label)
                        }
                    }
                    OutlinedTextField(d.replyCutoffUtc, { d = d.copy(replyCutoffUtc = it.trim()) }, Modifier.fillMaxWidth(), enabled = !locked,
                        label = { Text("Entry deadline for comments (UTC, optional)") }, placeholder = { Text("2026-12-12T23:59:59Z") },
                        isError = !cutoffOk, singleLine = true)
                    Toggle("Search the full archive for comments (posts older than 7 days; costs more)", d.fullArchiveSearch, !locked) { d = d.copy(fullArchiveSearch = it) }
                }
                Toggle("Exclude the host's own account", d.excludeHost, !locked) { d = d.copy(excludeHost = it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Winners", d.winners, !locked, Modifier.weight(1f)) { d = d.copy(winners = it) }
                    NumberField("Alternates", d.alternates, !locked, Modifier.weight(1f)) { d = d.copy(alternates = it) }
                }
            }
        }

        item {
            SectionCard("3 · Fair draw (drand)") {
                Hint("The winner comes from a drand public randomness round (League of Entropy) that's chosen when you lock the list and published a little later. The defaults are right for most people.")
                NumberField("Seconds between lock and draw round (30–86400)", d.roundDelaySeconds, !locked, Modifier.fillMaxWidth()) { d = d.copy(roundDelaySeconds = it) }
                Hint("Leave enough time to post the commitment on X before the round (3 minutes or more is comfortable).")
                OutlinedTextField(d.drandChainHash, { d = d.copy(drandChainHash = it.trim()) }, Modifier.fillMaxWidth(), enabled = !locked,
                    label = { Text("drand chain hash (quicknet)") }, singleLine = true)
                OutlinedTextField(d.drandRelays, { d = d.copy(drandRelays = it) }, Modifier.fillMaxWidth(), enabled = !locked,
                    label = { Text("drand relays (one https URL per line)") })
                OutlinedTextField(d.apiBaseUrl, { d = d.copy(apiBaseUrl = it.trim()) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("X API base URL") })
                TextButton(onClick = { d = Settings(postUrl = d.postUrl, oauthClientId = d.oauthClientId) }, enabled = !locked) { Text("Reset these to defaults") }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.saveSettings(d) }, enabled = dirty && valid) { Text("Save settings") }
                if (dirty) TextButton(onClick = { d = state.settings }) { Text("Undo changes") }
            }
            if (!valid) Hint("Fix the highlighted fields to save.")
        }
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, onChange, enabled = enabled)
    }
}

@Composable
private fun NumberField(label: String, value: Int, enabled: Boolean, modifier: Modifier, onChange: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(
        text, { t -> text = t.filter(Char::isDigit).take(6); text.toIntOrNull()?.let(onChange) },
        modifier, enabled = enabled, singleLine = true, label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        isError = text.toIntOrNull() == null,
    )
}
