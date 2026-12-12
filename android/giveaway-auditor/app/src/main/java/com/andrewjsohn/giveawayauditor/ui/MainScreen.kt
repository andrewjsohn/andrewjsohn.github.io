package com.andrewjsohn.giveawayauditor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewjsohn.giveawayauditor.GiveawayViewModel
import com.andrewjsohn.giveawayauditor.Platform

private enum class Tab(val label: String) { COLLECT("Collect"), ENTRANTS("Entrants"), DRAW("Draw"), SETTINGS("Settings") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: GiveawayViewModel, platform: Platform) {
    val state by vm.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(if (state.settings.oauthClientId.isBlank() && !state.hasBearer) Tab.SETTINGS.ordinal else Tab.COLLECT.ordinal) }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(title = { Text("Giveaway Auditor") })
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t.ordinal,
                        onClick = { tab = t.ordinal },
                        icon = {
                            Icon(when (t) {
                                Tab.COLLECT -> Icons.Filled.CloudDownload
                                Tab.ENTRANTS -> Icons.Filled.People
                                Tab.DRAW -> Icons.Filled.Casino
                                Tab.SETTINGS -> Icons.Filled.Settings
                            }, contentDescription = null)
                        },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (state.status.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(state.status, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    if (state.busy) TextButton(onClick = vm::cancel) { Text("Stop") }
                }
            }
            when (Tab.entries[tab]) {
                Tab.COLLECT -> CollectScreen(vm, state, platform)
                Tab.ENTRANTS -> EntrantsScreen(vm, state, platform)
                Tab.DRAW -> DrawScreen(vm, state, platform)
                Tab.SETTINGS -> SettingsScreen(vm, state, platform)
            }
        }
    }

    state.error?.let { msg ->
        AlertDialog(
            onDismissRequest = vm::clearError,
            confirmButton = { TextButton(onClick = vm::clearError) { Text("OK") } },
            title = { Text("Something needs attention") },
            text = { Text(msg) },
        )
    }
}

@Composable
fun ScreenColumn(content: LazyListScope.() -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        content()
        item { Spacer(Modifier.height(24.dp)) }
    }
}
