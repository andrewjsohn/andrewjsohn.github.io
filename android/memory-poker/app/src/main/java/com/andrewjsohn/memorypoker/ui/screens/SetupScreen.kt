package com.andrewjsohn.memorypoker.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewjsohn.memorypoker.game.GameMode
import com.andrewjsohn.memorypoker.game.GameSettings
import com.andrewjsohn.memorypoker.game.MAX_PLAYERS
import com.andrewjsohn.memorypoker.game.MemorizeStyle
import com.andrewjsohn.memorypoker.ui.GameViewModel
import com.andrewjsohn.memorypoker.ui.SetupUi
import com.andrewjsohn.memorypoker.ui.components.Eyebrow
import com.andrewjsohn.memorypoker.ui.components.Panel
import com.andrewjsohn.memorypoker.ui.components.PlayerAvatar
import com.andrewjsohn.memorypoker.ui.components.PrimaryButton
import com.andrewjsohn.memorypoker.ui.secondsLabel
import com.andrewjsohn.memorypoker.ui.theme.Cinzel
import com.andrewjsohn.memorypoker.ui.theme.Inter
import com.andrewjsohn.memorypoker.ui.theme.Palette

@Composable
fun SetupScreen(
    setup: SetupUi,
    onChange: ((SetupUi) -> SetupUi) -> Unit,
    onShuffle: () -> Unit,
    onStart: () -> Unit,
    onBack: () -> Unit,
    onRules: () -> Unit,
) {
    val s = setup.settings
    fun settings(t: (GameSettings) -> GameSettings) = onChange { it.copy(settings = t(it.settings)) }
    val multi = setup.playerCount > 1
    val mode = setup.mode

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        TopBar("New game", onBack, onRules)
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Section("Players")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (n in 1..MAX_PLAYERS) {
                    val selected = n == setup.playerCount
                    val bg by animateColorAsState(if (selected) Palette.Gold else Color.White.copy(alpha = 0.04f), label = "count")
                    // 48dp-tall touch target around a circle that shrinks to fit narrow phones.
                    Box(
                        Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.RadioButton) { onChange { it.copy(playerCount = n) } }
                            .semantics { contentDescription = "$n player${if (n == 1) "" else "s"}"; this.selected = selected }
                            .testTag("count_$n"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .widthIn(max = 40.dp)
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(CircleShape)
                                .background(bg)
                                .border(1.dp, if (selected) Palette.GoldBright else Palette.StrokeSoft, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("$n", fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = if (selected) Palette.Ink else Palette.TextDim)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Panel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    setup.activeNames.forEachIndexed { i, name ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (mode == GameMode.LADDER) {
                                Text("${i + 1}", fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Palette.TextFaint, modifier = Modifier.width(22.dp))
                            }
                            PlayerAvatar(name, i, size = 32.dp)
                            Spacer(Modifier.width(12.dp))
                            NameField(name, Modifier.weight(1f)) { v ->
                                onChange { st -> st.copy(names = st.names.toMutableList().also { it[i] = v.take(16) }) }
                            }
                        }
                    }
                }
            }
            if (multi) {
                Spacer(Modifier.height(8.dp))
                Text(
                    if (mode == GameMode.LADDER) "Ladder order = starting rank (top is safest). " else "Pick order rotates every round. ",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.TextFaint,
                )
                Text(
                    "Shuffle order",
                    style = MaterialTheme.typography.labelLarge,
                    color = Palette.Gold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onShuffle).padding(vertical = 6.dp),
                )
            }

            Section("Mode")
            if (!multi) {
                ModeCard(
                    title = "Solo practice",
                    body = "Play alone and see how close you get to the best possible hand each round.",
                    selected = true,
                    enabled = true,
                    onClick = {},
                )
            } else {
                ModeCard(
                    title = "Showdown",
                    body = "Everyone plays every round on the same board. Best hand takes the round; most rounds wins.",
                    selected = mode == GameMode.SHOWDOWN,
                    enabled = true,
                    onClick = { onChange { it.copy(multiMode = GameMode.SHOWDOWN) } },
                    tag = "mode_showdown",
                )
                Spacer(Modifier.height(10.dp))
                ModeCard(
                    title = "Ladder — show format",
                    body = "1-on-1 duels. Players in the danger zone challenge the one above: win and keep climbing, lose and the run ends. " +
                        if (s.eliminationSpots == 1 || setup.playerCount < 4) "Last place is eliminated." else "The bottom ${s.eliminationSpots} are eliminated.",
                    selected = mode == GameMode.LADDER,
                    enabled = setup.playerCount >= 3,
                    onClick = { onChange { it.copy(multiMode = GameMode.LADDER) } },
                    note = if (setup.playerCount < 3) "Needs 3+ players" else null,
                    tag = "mode_ladder",
                )
            }

            Section("Timing")
            Panel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    LabelValue("Memorize", "${s.memorizeSeconds}s", if (s.memorizeSeconds == 20) "show rule" else null)
                    Slider(
                        value = s.memorizeSeconds.toFloat(),
                        onValueChange = { v -> settings { it.copy(memorizeSeconds = (Math.round(v / 5f) * 5).coerceIn(GameSettings.MEMORIZE_RANGE)) } },
                        valueRange = GameSettings.MEMORIZE_RANGE.first.toFloat()..GameSettings.MEMORIZE_RANGE.last.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = Palette.GoldBright,
                            activeTrackColor = Palette.Gold,
                            inactiveTrackColor = Color.White.copy(alpha = 0.1f),
                            activeTickColor = Palette.Ink.copy(alpha = 0.4f),
                            inactiveTickColor = Color.White.copy(alpha = 0.15f),
                        ),
                        modifier = Modifier.testTag("memorize_slider"),
                    )
                    Spacer(Modifier.height(6.dp))
                    LabelValue("Time to pick", secondsLabel(s.pickSeconds), if (s.pickSeconds == 60) "show rule" else null)
                    Spacer(Modifier.height(10.dp))
                    ChipRow(GameSettings.PICK_OPTIONS, s.pickSeconds, { secondsLabel(it) }) { v -> settings { it.copy(pickSeconds = v) } }
                }
            }

            Section("Rules")
            Panel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    if (mode != GameMode.LADDER) {
                        LabelValue("Rounds", "${s.rounds}", null)
                        Spacer(Modifier.height(10.dp))
                        ChipRow(GameSettings.ROUND_OPTIONS, s.rounds, { "$it" }) { v -> settings { it.copy(rounds = v) } }
                        Spacer(Modifier.height(16.dp))
                    }
                    AnimatedVisibility(multi, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                        Column {
                            LabelValue("Memorizing", if (s.memorizeStyle == MemorizeStyle.PRIVATE) "Private turns" else "Together", null)
                            Spacer(Modifier.height(10.dp))
                            Segmented(
                                listOf("Private turns", "All together"),
                                if (s.memorizeStyle == MemorizeStyle.PRIVATE) 0 else 1,
                            ) { i -> settings { it.copy(memorizeStyle = if (i == 0) MemorizeStyle.PRIVATE else MemorizeStyle.TOGETHER) } }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                if (s.memorizeStyle == MemorizeStyle.PRIVATE) "Each player gets the full show experience alone: memorize, then pick, then pass the phone."
                                else "Everyone studies the board at once. Then each player, in private, sees the shared cards and picks.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Palette.TextFaint,
                            )
                            Spacer(Modifier.height(16.dp))
                        }
                    }
                    if (mode == GameMode.SHOWDOWN) {
                        ToggleRow("Replay ties", "Identical best hands replay with new cards, as on the show.", s.replayTies) { v -> settings { it.copy(replayTies = v) } }
                        Spacer(Modifier.height(12.dp))
                    }
                    if (mode == GameMode.LADDER) {
                        LabelValue("Elimination zone", "Bottom ${s.eliminationSpots}", if (s.eliminationSpots == 2) "show rule" else null)
                        Spacer(Modifier.height(10.dp))
                        val maxZone = GameViewModel.maxZone(setup.playerCount)
                        ChipRow((1..maxZone).toList(), s.eliminationSpots, { "Bottom $it" }) { v -> settings { it.copy(eliminationSpots = v) } }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Everyone who lands in the zone gets one run, in the order they arrived (higher place first at the start). Ties are always replayed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Palette.TextFaint,
                        )
                        Spacer(Modifier.height(16.dp))
                    }
                    ToggleRow("Haptics", "Vibrate on flips, picks and the final seconds.", s.haptics) { v -> settings { it.copy(haptics = v) } }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
        PrimaryButton(
            "Start ${if (multi) "game" else "practice"}",
            onStart,
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 16.dp).testTag("start_game"),
        )
    }
}

@Composable
fun TopBar(title: String, onBack: () -> Unit, onRules: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onBack)
                .semantics { contentDescription = "Back" }
                .testTag("back"),
            contentAlignment = Alignment.Center,
        ) {
            Text("←", fontSize = 22.sp, color = Palette.Text)
        }
        Text(title, style = MaterialTheme.typography.headlineSmall, color = Palette.Text, modifier = Modifier.weight(1f).padding(start = 4.dp))
        if (onRules != null) {
            Box(
                Modifier
                    .padding(end = 4.dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onRules)
                    .semantics { contentDescription = "How to play" },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(36.dp).border(1.dp, Palette.Gold.copy(alpha = 0.5f), CircleShape), contentAlignment = Alignment.Center) {
                    Text("?", fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Palette.Gold)
                }
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(22.dp))
    Eyebrow(title)
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun NameField(value: String, modifier: Modifier, onValue: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = onValue,
        singleLine = true,
        textStyle = MaterialTheme.typography.titleMedium.copy(color = Palette.Text),
        cursorBrush = SolidColor(Palette.Gold),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
        modifier = modifier,
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.04f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) { inner() }
        },
    )
}

@Composable
private fun ModeCard(
    title: String,
    body: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    note: String? = null,
    tag: String = "",
) {
    val border by animateColorAsState(if (selected) Palette.Gold else Palette.StrokeSoft, label = "mode")
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) Palette.Gold.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.03f))
            .border(1.5.dp, border, shape)
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(16.dp)
            .testTag(tag),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier
                .padding(top = 2.dp)
                .size(20.dp)
                .border(2.dp, if (selected) Palette.Gold else Palette.TextFaint, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Box(Modifier.size(10.dp).background(Palette.Gold, CircleShape))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = if (enabled) Palette.Text else Palette.TextFaint)
                if (note != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(note, style = MaterialTheme.typography.labelSmall, color = Palette.Ember)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(body, style = MaterialTheme.typography.bodySmall, color = if (enabled) Palette.TextDim else Palette.TextFaint)
        }
    }
}

@Composable
private fun LabelValue(label: String, value: String, badge: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.titleSmall, color = Palette.Text, modifier = Modifier.weight(1f))
        if (badge != null) {
            Text(badge.uppercase(), style = MaterialTheme.typography.labelSmall, color = Palette.Gold.copy(alpha = 0.8f))
            Spacer(Modifier.width(8.dp))
        }
        Text(value, fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Palette.Gold)
    }
}

@Composable
private fun <T> ChipRow(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            val sel = o == selected
            val shape = RoundedCornerShape(12.dp)
            Box(
                Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(shape)
                    .background(if (sel) Palette.Gold else Color.White.copy(alpha = 0.04f))
                    .border(1.dp, if (sel) Palette.GoldBright else Palette.StrokeSoft, shape)
                    .clickable(role = Role.RadioButton) { onSelect(o) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label(o), style = MaterialTheme.typography.labelLarge, color = if (sel) Palette.Ink else Palette.TextDim, textAlign = TextAlign.Center, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.04f))
            .border(1.dp, Palette.StrokeSoft, shape)
            .padding(4.dp),
    ) {
        options.forEachIndexed { i, o ->
            val sel = i == selected
            Box(
                Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (sel) Palette.SurfaceHigh else Color.Transparent)
                    .border(1.dp, if (sel) Palette.Gold.copy(alpha = 0.5f) else Color.Transparent, RoundedCornerShape(10.dp))
                    .clickable(role = Role.RadioButton) { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(o, style = MaterialTheme.typography.labelLarge, color = if (sel) Palette.Gold else Palette.TextDim)
            }
        }
    }
}

@Composable
private fun ToggleRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.Text)
            Text(body, style = MaterialTheme.typography.bodySmall, color = Palette.TextFaint)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Palette.Ink,
                checkedTrackColor = Palette.Gold,
                checkedBorderColor = Palette.Gold,
                uncheckedThumbColor = Palette.TextDim,
                uncheckedTrackColor = Color.White.copy(alpha = 0.06f),
                uncheckedBorderColor = Palette.Stroke,
            ),
        )
    }
}
