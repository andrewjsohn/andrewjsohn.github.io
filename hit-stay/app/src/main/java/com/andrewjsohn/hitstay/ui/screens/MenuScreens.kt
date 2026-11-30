package com.andrewjsohn.hitstay.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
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
import com.andrewjsohn.hitstay.game.DECK_COMPOSITION
import com.andrewjsohn.hitstay.game.HitStaySettings
import com.andrewjsohn.hitstay.game.MAX_PLAYERS
import com.andrewjsohn.hitstay.game.MIN_PLAYERS
import com.andrewjsohn.hitstay.ui.SetupUi
import com.andrewjsohn.hitstay.ui.components.CardBack
import com.andrewjsohn.hitstay.ui.components.Eyebrow
import com.andrewjsohn.hitstay.ui.components.LimitDie
import com.andrewjsohn.hitstay.ui.components.NumberCard
import com.andrewjsohn.hitstay.ui.components.OrnamentDivider
import com.andrewjsohn.hitstay.ui.components.Panel
import com.andrewjsohn.hitstay.ui.components.PlayerAvatar
import com.andrewjsohn.hitstay.ui.components.PrimaryButton
import com.andrewjsohn.hitstay.ui.components.SecondaryButton
import com.andrewjsohn.hitstay.ui.theme.Cinzel
import com.andrewjsohn.hitstay.ui.theme.Inter
import com.andrewjsohn.hitstay.ui.theme.Palette

@Composable
fun HomeScreen(onPlay: () -> Unit, onRules: () -> Unit, onPlayNetwork: () -> Unit = {}, animate: Boolean = true) {
    val enter = if (animate) rememberEntrance("home") else 1f
    val bob by rememberInfiniteTransition(label = "float").animateFloat(
        if (animate) -1f else 0f,
        if (animate) 1f else 0f,
        infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bob",
    )
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(190.dp).width(300.dp), contentAlignment = Alignment.Center) {
                    val fan = listOf<Int?>(5, -1, null, 7)
                    fan.forEachIndexed { i, v ->
                        val off = i - 1.5f
                        Box(
                            Modifier
                                .width(82.dp)
                                .graphicsLayer {
                                    rotationZ = off * 12f * enter
                                    translationX = off * 44.dp.toPx() * enter
                                    translationY = (kotlin.math.abs(off) * 10.dp.toPx() + bob * (if (i % 2 == 0) 4 else -4).dp.toPx()) * enter
                                    transformOrigin = TransformOrigin(0.5f, 1.2f)
                                    shadowElevation = 12.dp.toPx()
                                    shape = RoundedCornerShape(10.dp)
                                },
                        ) {
                            if (v != null) NumberCard(v, Modifier.fillMaxWidth()) else CardBack(Modifier.fillMaxWidth(), label = "?")
                        }
                    }
                    LimitDie(9, size = 70.dp, modifier = Modifier.align(Alignment.BottomEnd).graphicsLayer { translationY = 14.dp.toPx() + bob * 3.dp.toPx(); rotationZ = 8f })
                }
                Spacer(Modifier.height(34.dp))
                Eyebrow("Get close. Don't go over.", Modifier.graphicsLayer { alpha = enter })
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.graphicsLayer { alpha = enter; translationY = (1 - enter) * 30f }) {
                    Text("HIT", style = MaterialTheme.typography.displayLarge.copy(brush = Palette.GoldGradient, fontSize = 58.sp, lineHeight = 60.sp))
                    Text(",", style = MaterialTheme.typography.displayLarge.copy(fontSize = 58.sp, lineHeight = 60.sp), color = Palette.Crimson)
                    Spacer(Modifier.width(14.dp))
                    Text("STAY", style = MaterialTheme.typography.displayLarge.copy(fontSize = 58.sp, lineHeight = 60.sp), color = Palette.Text)
                }
                Spacer(Modifier.height(18.dp))
                OrnamentDivider(Modifier.width(200.dp))
                Spacer(Modifier.height(18.dp))
                Text(
                    "A die sets the limit. Bet on your hidden cards,\nthen hit or stay. Last player with chips wins.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Palette.TextDim,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer { alpha = enter },
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(bottom = 20.dp).graphicsLayer { alpha = enter }) {
            PrimaryButton("Pass and play", onPlay, Modifier.fillMaxWidth().testTag("play"))
            Spacer(Modifier.height(12.dp))
            SecondaryButton("Play on several phones", onPlayNetwork, Modifier.fillMaxWidth().testTag("play_network"))
            Spacer(Modifier.height(4.dp))
            Text(
                "How to play",
                style = MaterialTheme.typography.labelLarge,
                color = Palette.TextDim,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onRules).padding(vertical = 14.dp),
            )
        }
    }
}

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
    fun settings(t: (HitStaySettings) -> HitStaySettings) = onChange { it.copy(settings = t(it.settings)) }
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        TopBar("New game", onBack, onRules)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Section("Players")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (n in MIN_PLAYERS..MAX_PLAYERS) {
                    val selected = n == setup.playerCount
                    val bg by animateColorAsState(if (selected) Palette.Gold else Color.White.copy(alpha = 0.04f), label = "count")
                    Box(
                        Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.RadioButton) { onChange { it.copy(playerCount = n) } }
                            .semantics { contentDescription = "$n players"; this.selected = selected }
                            .testTag("count_$n"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.widthIn(max = 44.dp).fillMaxWidth().aspectRatio(1f).clip(CircleShape).background(bg)
                                .border(1.dp, if (selected) Palette.GoldBright else Palette.StrokeSoft, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("$n", fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = if (selected) Palette.Ink else Palette.TextDim)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Panel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    setup.activeNames.forEachIndexed { i, name ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}", fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Palette.TextFaint, modifier = Modifier.width(22.dp))
                            PlayerAvatar(name, i, size = 32.dp)
                            Spacer(Modifier.width(12.dp))
                            NameField(name, Modifier.weight(1f)) { v ->
                                onChange { st -> st.copy(names = st.names.toMutableList().also { it[i] = v.take(16) }) }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Seats go clockwise in this order; the first player moves one seat each round." + if (setup.playerCount > 5) " The show had 5 players; 6 is a house rule." else "",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.TextFaint,
            )
            Text(
                "Shuffle seats",
                style = MaterialTheme.typography.labelLarge,
                color = Palette.Gold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onShuffle).padding(vertical = 8.dp),
            )

            Section("Chips")
            Panel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    LabelValue("Starting chips", "${s.startChips}", if (s.startChips == 30) "show rule" else null)
                    Spacer(Modifier.height(10.dp))
                    ChipRow(HitStaySettings.START_CHIP_OPTIONS, s.startChips, { "$it" }) { v -> settings { it.copy(startChips = v) } }
                    Spacer(Modifier.height(16.dp))
                    LabelValue("Base bet +1 every", "${s.raiseBaseEvery} rounds", if (s.raiseBaseEvery == 10) "show rule" else null)
                    Spacer(Modifier.height(10.dp))
                    ChipRow(HitStaySettings.RAISE_EVERY_OPTIONS, s.raiseBaseEvery, { "$it" }) { v -> settings { it.copy(raiseBaseEvery = v) } }
                    Spacer(Modifier.height(6.dp))
                    Text("Everyone puts in the base bet (1 chip at first) before the die is rolled.", style = MaterialTheme.typography.bodySmall, color = Palette.TextFaint)
                }
            }

            Section("Table")
            Panel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    ToggleRow("Draw for first player", "Pick the first seat at random, like the show's lottery ball. Off: seat 1 starts.", setup.randomFirst) { v -> onChange { it.copy(randomFirst = v) } }
                    Spacer(Modifier.height(14.dp))
                    ToggleRow("Haptics", "Vibrate on actions and the die roll.", s.haptics) { v -> settings { it.copy(haptics = v) } }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
        PrimaryButton("Start game", onStart, Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 16.dp).testTag("start_game"))
    }
}

@Composable
fun RulesScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        TopBar("How to play", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Hit, Stay is blackjack with a moving target and secret cards. Win chips by ending closest to the limit without going over. Lose all your chips and you're out; the last player with chips wins.",
                style = MaterialTheme.typography.bodyLarge,
                color = Palette.TextDim,
            )
            Spacer(Modifier.height(20.dp))
            Step(1, "Base bet & limit", "Everyone puts in the base bet (1 chip; +1 after every 10 rounds). Then an eight-sided die marked 5–12 sets this round's limit.")
            Step(2, "Three cards, one shown", "Each player gets three cards and secretly chooses one to turn face-up. All chosen cards are revealed together.")
            Step(3, "First betting round", "Starting with the first player: bet, call, raise or fold (there is no checking). Nobody can put in more this round than the poorest player still in it has. Betting ends when everyone left has matched the highest bet.")
            Step(4, "Hit or stay", "From the first player, one card at a time: hit to take a face-up card, or stay to stop for good. You may keep hitting even after going over (a −1 might save you). It ends when everyone stays or the deck runs out.")
            Step(5, "Second betting round", "Same as the first (skipped if someone is all in).")
            Step(6, "Showdown", "Closest to the limit without going over takes the whole pot. Same total: more cards wins. Still tied: split. Everyone over: split among everyone still in. Odd chips go to the player nearest the first player. If everyone else folds, the last player takes the pot without showing.")
            Step(7, "Elimination", "Run out of chips and you're out. Players are ranked by the order they go out. The first player passes one seat clockwise each round.")

            Eyebrow("The deck · 35 cards")
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                DECK_COMPOSITION.forEach { (v, n) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        NumberCard(v, Modifier.width(36.dp))
                        Spacer(Modifier.height(4.dp))
                        Text("×$n", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("No zeros. The deck is reshuffled every round.", style = MaterialTheme.typography.bodySmall, color = Palette.TextFaint)

            Spacer(Modifier.height(24.dp))
            Eyebrow("Pass and play", color = Palette.TextDim)
            Spacer(Modifier.height(8.dp))
            Text(
                "• Choosing your face-up card happens behind a \"pass the phone\" screen.\n" +
                    "• At the table everything shown is public. To check your hidden cards, press and hold the peek panel; they vanish when you let go.\n" +
                    "• Pass the phone to whoever's name is on the action panel; they tap \"I'm …\" before their peek and buttons appear.\n" +
                    "• Table talk and bluffing are part of the game, as on the show, but nobody ever has to show a folded hand.",
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.TextDim,
            )
            Spacer(Modifier.height(24.dp))
            Eyebrow("Several phones", color = Palette.TextDim)
            Spacer(Modifier.height(8.dp))
            Text(
                "• Put every phone on the same Wi-Fi, or have everyone join one phone's hotspot. No internet or account is needed.\n" +
                    "• One player taps \"Host a table\" and plays too; the others tap \"Join a table\" and pick it, or type the join code shown on the host's phone.\n" +
                    "• Each phone only ever receives its owner's hidden cards. Choose, peek and act on your own phone.\n" +
                    "• The host's phone runs the game, so keep the app open there. If a phone drops out it can rejoin its seat; meanwhile the host can fold or stay for it.",
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.TextDim,
            )
            Spacer(Modifier.height(24.dp))
            Eyebrow("Show rules vs. house rules", color = Palette.TextDim)
            Spacer(Modifier.height(8.dp))
            Text(
                "From the show: the deck, the 5–12 die, 30 starting chips, the base bet and its schedule, one card shown of three, call/raise/fold with the poorest-player cap, hit/stay order, the showdown and tie rules, and elimination order.\n\n" +
                    "House rules: pass-and-play or one phone each, peeking, a lowered base bet if someone can't afford it, and adjustable starting chips. The show's players also had 10 bonus chips and Pieces converted to chips.",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.TextDim,
            )
            Spacer(Modifier.height(20.dp))
            Text(
                "Based on \"Hit, Stay\" (힛, 스테이), the Day 6 main match of The Devil's Plan: Dead Again (Season 3). Fan-made; not affiliated with Netflix.",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.TextFaint,
            )
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun Step(n: Int, title: String, body: String) {
    Row(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Box(
            Modifier.size(30.dp).background(Palette.Gold.copy(alpha = 0.1f), CircleShape).border(1.dp, Palette.Gold.copy(alpha = 0.6f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("$n", fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Palette.Gold)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.Text)
            Spacer(Modifier.height(2.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        }
    }
}

@Composable
fun TopBar(title: String, onBack: () -> Unit, onRules: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onBack).semantics { contentDescription = "Back" }.testTag("back"),
            contentAlignment = Alignment.Center,
        ) { Text("←", fontSize = 22.sp, color = Palette.Text) }
        Text(title, style = MaterialTheme.typography.headlineSmall, color = Palette.Text, modifier = Modifier.weight(1f).padding(start = 4.dp))
        if (onRules != null) {
            Box(
                Modifier.padding(end = 4.dp).size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onRules).semantics { contentDescription = "How to play" },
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
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.04f)).padding(horizontal = 12.dp, vertical = 10.dp)) { inner() }
        },
    )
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
                Modifier.weight(1f).height(40.dp).clip(shape)
                    .background(if (sel) Palette.Gold else Color.White.copy(alpha = 0.04f))
                    .border(1.dp, if (sel) Palette.GoldBright else Palette.StrokeSoft, shape)
                    .clickable(role = Role.RadioButton) { onSelect(o) }
                    .semantics { this.selected = sel },
                contentAlignment = Alignment.Center,
            ) {
                Text(label(o), style = MaterialTheme.typography.labelLarge, color = if (sel) Palette.Ink else Palette.TextDim, maxLines = 1)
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
