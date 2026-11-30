package com.andrewjsohn.memorypoker.ui.screens

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewjsohn.memorypoker.game.GRID_COLUMNS
import com.andrewjsohn.memorypoker.game.GRID_SIZE
import com.andrewjsohn.memorypoker.game.GameState
import com.andrewjsohn.memorypoker.game.PICK_COUNT
import com.andrewjsohn.memorypoker.game.RoundState
import com.andrewjsohn.memorypoker.game.SHARED_COUNT
import com.andrewjsohn.memorypoker.game.Step
import com.andrewjsohn.memorypoker.game.slotLetter
import com.andrewjsohn.memorypoker.poker.Card
import com.andrewjsohn.memorypoker.ui.BoardStage
import com.andrewjsohn.memorypoker.ui.BoardUi
import com.andrewjsohn.memorypoker.ui.components.CARD_ASPECT
import com.andrewjsohn.memorypoker.ui.components.CardBack
import com.andrewjsohn.memorypoker.ui.components.CardFace
import com.andrewjsohn.memorypoker.ui.components.CardHighlight
import com.andrewjsohn.memorypoker.ui.components.Eyebrow
import com.andrewjsohn.memorypoker.ui.components.FlipCard
import com.andrewjsohn.memorypoker.ui.components.MarkerChip
import com.andrewjsohn.memorypoker.ui.components.PlayerAvatar
import com.andrewjsohn.memorypoker.ui.components.PrimaryButton
import com.andrewjsohn.memorypoker.ui.components.SecondaryButton
import com.andrewjsohn.memorypoker.ui.components.TimerRing
import com.andrewjsohn.memorypoker.ui.components.rememberRemainingMillis
import com.andrewjsohn.memorypoker.ui.roundLabel
import com.andrewjsohn.memorypoker.ui.theme.Cinzel
import com.andrewjsohn.memorypoker.ui.theme.Palette

@Composable
fun BoardScreen(
    game: GameState,
    round: RoundState,
    step: Step.Board,
    board: BoardUi,
    onToggle: (Int) -> Unit,
    onLockIn: () -> Unit,
    onFinishMemorizing: () -> Unit,
    onStartPicking: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val useHaptics = game.settings.haptics
    val stage = board.stage
    val viewer = step.viewerId?.let { game.player(it) }
    val viewerIndex = viewer?.let { game.players.indexOf(it) } ?: 0
    val remaining = rememberRemainingMillis(board.endsAt)

    // Haptic cues: the flip, 30 seconds left to pick (as the show's dealer warns), and a 5-4-3-2-1 countdown.
    LaunchedEffect(stage) {
        if (useHaptics && stage == BoardStage.FLIP) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    val secondsLeft = remaining?.let { ((it + 999) / 1000).toInt() }
    LaunchedEffect(secondsLeft) {
        if (!useHaptics || secondsLeft == null) return@LaunchedEffect
        when {
            secondsLeft in 1..5 -> haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            stage == BoardStage.PICK && secondsLeft == 30 && board.totalMillis > 30_000 ->
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    // While the cards are face-up, block screenshots and screen recording (no photographing the board).
    val activity = LocalActivity.current
    // FLIP too: the faces stay drawn until every card has turned over.
    val secure = stage == BoardStage.MEMORIZE || stage == BoardStage.FLIP
    DisposableEffect(activity, secure) {
        val window = activity?.window
        if (secure) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (secure) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        // Header
        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Eyebrow(roundLabel(game, round))
                Spacer(Modifier.height(4.dp))
                AnimatedContent(
                    targetState = stageTitle(stage),
                    transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(200)) },
                    label = "title",
                ) { t ->
                    Text(t, style = MaterialTheme.typography.headlineSmall, color = Palette.Text, maxLines = 1)
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (viewer != null) {
                        PlayerAvatar(viewer.name, viewerIndex, size = 20.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(viewer.name, style = MaterialTheme.typography.titleSmall, color = Palette.TextDim, maxLines = 1)
                    } else {
                        Text(
                            if (stage == BoardStage.READY) "Next: private picks, one at a time" else "Everyone — eyes on the board",
                            style = MaterialTheme.typography.titleSmall,
                            color = Palette.TextDim,
                        )
                    }
                }
            }
            if (remaining != null && (stage == BoardStage.MEMORIZE || stage == BoardStage.PICK)) {
                TimerRing(remaining, board.totalMillis, size = 64.dp, warnSeconds = if (stage == BoardStage.MEMORIZE) 5 else 10)
            }
        }

        // Board + shared cards sized to the space available.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val gap = 8.dp
            val labelSpace = 30.dp
            val sectionGap = 14.dp
            val byWidth = (maxWidth - gap * (GRID_COLUMNS - 1)) / GRID_COLUMNS
            // 4 grid rows + 1 shared row, plus gaps and the shared label.
            val byHeight = ((maxHeight - gap * 3 - sectionGap - labelSpace) / 5) * CARD_ASPECT
            val cardW = minOf(byWidth, byHeight, 96.dp)
            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Grid(
                    cards = round.deal.grid,
                    cardW = cardW,
                    gap = gap,
                    faceUp = stage == BoardStage.MEMORIZE,
                    dealIn = step.memorize,
                    selection = board.selection,
                    markerColor = Palette.player(viewerIndex),
                    pickable = stage == BoardStage.PICK,
                    onToggle = {
                        if (useHaptics) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onToggle(it)
                    },
                )
                Spacer(Modifier.height(sectionGap))
                SharedRow(
                    cards = round.deal.shared,
                    cardW = cardW,
                    gap = gap,
                    revealed = stage == BoardStage.SHARED || stage == BoardStage.PICK,
                )
            }
        }

        // Footer actions. A fixed-height slot keeps the board exactly the same size and position
        // from memorize to pick: moving cards would undermine spatial memory.
        Box(
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp).heightIn(min = 112.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            when (stage) {
                BoardStage.MEMORIZE -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Hint("The board turns face-down when time runs out. Three shared cards follow.")
                    if (viewer != null) {
                        Spacer(Modifier.height(10.dp))
                        SecondaryButton("I've got it — flip now", onFinishMemorizing, Modifier.fillMaxWidth())
                    }
                }
                BoardStage.FLIP -> Hint("Remember where everything was…", Modifier.padding(bottom = 18.dp))
                BoardStage.GET_READY -> Hint("The shared cards are coming up…", Modifier.padding(bottom = 18.dp))
                BoardStage.SHARED -> Hint("Revealing the shared cards…", Modifier.padding(bottom = 18.dp))
                BoardStage.READY -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Hint("Each player now takes a private turn: the shared cards are revealed, then you pick two.")
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton("Start picking", onStartPicking, Modifier.fillMaxWidth())
                }
                BoardStage.PICK -> PickTray(
                    selection = board.selection,
                    color = Palette.player(viewerIndex),
                    onLockIn = {
                        if (useHaptics) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onLockIn()
                    },
                )
            }
        }
    }
}

private fun stageTitle(stage: BoardStage) = when (stage) {
    BoardStage.MEMORIZE -> "Memorize the board"
    BoardStage.FLIP -> "Face down"
    BoardStage.GET_READY -> "Your turn"
    BoardStage.SHARED -> "Shared cards"
    BoardStage.READY -> "Board face down"
    BoardStage.PICK -> "Pick two cards"
}

@Composable
private fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.fillMaxWidth(),
        style = MaterialTheme.typography.bodyMedium,
        color = Palette.TextDim,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun Grid(
    cards: List<Card>,
    cardW: Dp,
    gap: Dp,
    faceUp: Boolean,
    dealIn: Boolean,
    selection: List<Int>,
    markerColor: Color,
    pickable: Boolean,
    onToggle: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        for (row in 0 until GRID_SIZE / GRID_COLUMNS) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (col in 0 until GRID_COLUMNS) {
                    val i = row * GRID_COLUMNS + col
                    GridCell(
                        index = i,
                        card = cards[i],
                        width = cardW,
                        faceUp = faceUp,
                        flipDelay = (row + col) * 55,
                        dealInDelay = if (dealIn) i * 28 else -1,
                        selectedOrder = selection.indexOf(i).takeIf { it >= 0 },
                        markerColor = markerColor,
                        pickable = pickable,
                        onClick = { onToggle(i) },
                    )
                }
            }
        }
    }
}

@Composable
private fun GridCell(
    index: Int,
    card: Card,
    width: Dp,
    faceUp: Boolean,
    flipDelay: Int,
    dealInDelay: Int,
    selectedOrder: Int?,
    markerColor: Color,
    pickable: Boolean,
    onClick: () -> Unit,
) {
    val appear = remember { Animatable(if (dealInDelay >= 0) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (dealInDelay >= 0) appear.animateTo(1f, tween(380, dealInDelay, FastOutSlowInEasing))
    }
    val letter = slotLetter(index)
    Box(
        Modifier
            .width(width)
            .graphicsLayer {
                val t = appear.value
                alpha = t
                translationY = (1f - t) * 24.dp.toPx()
                scaleX = 0.9f + 0.1f * t
                scaleY = 0.9f + 0.1f * t
            }
            .testTag("slot_$letter")
            .clearAndSetSemantics {
                // Face-down cards never reveal their identity to accessibility services.
                contentDescription = if (faceUp) "$letter: ${card.rank.singular} of ${card.suit.displayName}" else "Card $letter"
                if (pickable) {
                    role = Role.Checkbox
                    selected = selectedOrder != null
                    stateDescription = if (selectedOrder != null) "Pick ${selectedOrder + 1}" else "Not picked"
                }
            }
            .then(
                if (pickable) Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick) else Modifier,
            ),
    ) {
        CardHighlight(active = selectedOrder != null, color = markerColor) {
            FlipCard(
                faceUp = faceUp,
                delayMillis = flipDelay,
                front = { CardFace(card, Modifier.fillMaxWidth()) },
                back = { CardBack(Modifier.fillMaxWidth(), letter = letter) },
            )
        }
        if (selectedOrder != null) {
            MarkerChip(
                "${selectedOrder + 1}",
                markerColor,
                Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-12).dp),
                size = 22.dp,
            )
        }
    }
}

@Composable
private fun SharedRow(cards: List<Card>, cardW: Dp, gap: Dp, revealed: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(22.dp)) {
            Box(Modifier.width(24.dp).height(1.dp).background(Palette.Gold.copy(alpha = 0.4f)))
            Text(
                "SHARED CARDS",
                modifier = Modifier.padding(horizontal = 10.dp),
                style = MaterialTheme.typography.labelSmall,
                color = Palette.Gold,
            )
            Box(Modifier.width(24.dp).height(1.dp).background(Palette.Gold.copy(alpha = 0.4f)))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            for (i in 0 until SHARED_COUNT) {
                Box(Modifier.width(cardW).testTag("shared_$i")) {
                    FlipCard(
                        faceUp = revealed,
                        delayMillis = i * 200,
                        durationMillis = 620,
                        front = { CardFace(cards[i], Modifier.fillMaxWidth()) },
                        back = {
                            CardBack(
                                Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer { alpha = 0.55f },
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PickTray(selection: List<Int>, color: Color, onLockIn: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until PICK_COUNT) {
            val slot = selection.getOrNull(i)
            val shape = RoundedCornerShape(14.dp)
            Box(
                Modifier
                    .size(52.dp)
                    .background(if (slot != null) color.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.03f), shape)
                    .border(1.5.dp, if (slot != null) color else Palette.Stroke, shape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    slot?.let { slotLetter(it) } ?: "?",
                    fontFamily = Cinzel,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    color = if (slot != null) Palette.Text else Palette.TextFaint,
                )
            }
            Spacer(Modifier.width(8.dp))
        }
        Spacer(Modifier.width(4.dp))
        PrimaryButton(
            text = if (selection.size == PICK_COUNT) "Lock in" else "Choose ${PICK_COUNT - selection.size} more",
            onClick = onLockIn,
            enabled = selection.size == PICK_COUNT,
            modifier = Modifier.weight(1f).testTag("lock_in"),
        )
    }
}
