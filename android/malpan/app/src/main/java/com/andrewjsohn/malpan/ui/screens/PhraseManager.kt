package com.andrewjsohn.malpan.ui.screens

import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewjsohn.malpan.data.Category
import com.andrewjsohn.malpan.data.Phrase
import com.andrewjsohn.malpan.ui.theme.LocalPalette
import kotlinx.coroutines.launch

class PhraseManagerActions(
    val add: (String, Phrase) -> Unit = { _, _ -> },
    val edit: (String, Int, Phrase) -> Unit = { _, _, _ -> },
    val delete: (String, Int) -> Unit = { _, _ -> },
    val move: (String, Int, Int) -> Unit = { _, _, _ -> },
    val reset: () -> Unit = {},
    val suggestEnglish: suspend (String) -> String? = { null },
    val close: () -> Unit = {},
)

/** Add, change, reorder and delete phrases in every topic. */
@Composable
fun PhraseManager(categories: List<Category>, actions: PhraseManagerActions, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    var catId by remember { mutableStateOf(categories.firstOrNull()?.id ?: "") }
    val cat = categories.firstOrNull { it.id == catId } ?: categories.firstOrNull()
    var editing by remember { mutableStateOf<Pair<Int, Phrase>?>(null) } // index −1 = new
    var confirmReset by remember { mutableStateOf(false) }

    Column(modifier.fillMaxSize().background(p.bg).safeDrawingPadding().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 960.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("문장 관리 · Phrases", color = p.text, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            BigButton("완료 · Done", p.selected, p.selectedText, Modifier.width(HEADER_BUTTON_WIDTH).heightIn(min = 56.dp), onClick = actions.close)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            categories.forEach { c ->
                val on = c.id == cat?.id
                Box(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (on) p.selected else p.key)
                        .clickable { catId = c.id }
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Text("${c.ko} (${c.phrases.size})", color = if (on) p.selectedText else p.keyText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("+ 새 문장 · Add", p.speak, p.speakText, Modifier.weight(1f).heightIn(min = 56.dp)) { editing = -1 to Phrase("", "") }
            BigButton("기본으로 · Reset", p.action, p.actionText, Modifier.weight(1f).heightIn(min = 56.dp)) { confirmReset = true }
        }
        if (cat != null) {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(cat.phrases) { i, ph ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.panel).padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                            Text(ph.ko, color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            if (ph.en.isNotBlank()) Text(ph.en, color = p.textDim, fontSize = 15.sp)
                        }
                        IconButton(onClick = { actions.move(cat.id, i, -1) }, enabled = i > 0) { Icon(Icons.Filled.ArrowUpward, "Up") }
                        IconButton(onClick = { actions.move(cat.id, i, 1) }, enabled = i < cat.phrases.size - 1) { Icon(Icons.Filled.ArrowDownward, "Down") }
                        IconButton(onClick = { editing = i to ph }) { Icon(Icons.Filled.Edit, "Edit") }
                        IconButton(onClick = { actions.delete(cat.id, i) }) { Icon(Icons.Filled.Delete, "Delete", tint = p.danger) }
                    }
                }
            }
        }
    }

    editing?.let { (index, phrase) ->
        var ko by remember(index, phrase) { mutableStateOf(phrase.ko) }
        var en by remember(index, phrase) { mutableStateOf(phrase.en) }
        val scope = rememberCoroutineScope()
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (index < 0) "새 문장 · New phrase" else "문장 고치기 · Edit phrase") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(ko, { ko = it }, label = { Text("한국어") }, textStyle = androidx.compose.ui.text.TextStyle(fontSize = 22.sp))
                    OutlinedTextField(en, { en = it }, label = { Text("English (what staff hear)") }, textStyle = androidx.compose.ui.text.TextStyle(fontSize = 18.sp))
                    TextButton(onClick = { scope.launch { actions.suggestEnglish(ko)?.let { en = it } } }, enabled = ko.isNotBlank()) {
                        Text("영어 자동 번역 · Auto-translate")
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = ko.isNotBlank(), onClick = {
                    val ph = Phrase(ko.trim(), en.trim())
                    if (cat != null) { if (index < 0) actions.add(cat.id, ph) else actions.edit(cat.id, index, ph) }
                    editing = null
                }) { Text("저장 · Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("취소 · Cancel") } },
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("기본 문장으로 되돌릴까요?") },
            text = { Text("Restore the built-in phrases? Your changes to them are lost. 내 문장 (My phrases) are kept.") },
            confirmButton = { TextButton(onClick = { actions.reset(); confirmReset = false }) { Text("되돌리기 · Reset") } },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("취소 · Cancel") } },
        )
    }
}
