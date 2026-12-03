package com.clearpath.app

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import io.socket.client.Ack
import io.socket.client.IO
import io.socket.client.Socket
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.platform.LocalContext


//private const val SERVER_URL = "http//localhost:3000"
private val SLOT = Regex("\\[[^\\]]+\\]")

//Colors for chat screen
private val Teal = Color(0xFF3D7F7A)
private val Cream = Color(0xFFF8F6F1)
private val Ink = Color(0xFF2B2A27)
private val Muted = Color(0xFF8A8780)
private val Line = Color(0xFFE5E3DC)
private val DisabledGray = Color(0xFFD4D2CD)


// ---- Data ----
data class ScriptTemplate(val category: String, val index: Int, val template: String) {
    val slots: List<String> = SLOT.findAll(template).map { it.value.trim('[', ']') }.toList()
}

data class ChatMessage(
    val id: Long,
    val text: String,
    val time: String?,
    val isMine: Boolean
)


// ---- Screen ----
@Composable
fun ChatScreen(onLogout: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val scripts = remember { loadScripts(context) }

    val user = FirebaseAuth.getInstance().currentUser
    var client by remember { mutableStateOf<ChatClient?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }

    // Connects with a fresh token; retries once if the server says "not logged in"
    DisposableEffect(refreshTick) {
        var disposed = false
        var created: ChatClient? = null
        user?.getIdToken(refreshTick > 0)?.addOnSuccessListener { r ->
            if (disposed) return@addOnSuccessListener
            val c = ChatClient(user.uid, r.token.orEmpty()) {
                if (refreshTick == 0) refreshTick++ else onLogout()
            }
            created = c
            client = c
            c.connect()
        }
        onDispose { disposed = true; created?.disconnect() }
    }

    val c = client

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Cream)
            .systemBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Custody Schedule", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Text(
                    if (c?.connected == true) "You & Parent 2" else "Connecting…",
                    fontSize = 12.sp, color = Muted
                )
            }
            TextButton(onClick = onLogout) { Text("Log out") }
        }
        HorizontalDivider()

        c?.error?.let {
            Text(it, color = Color(0xFFB00020), fontSize = 12.sp, modifier = Modifier.padding(8.dp))
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (tab == 0) {
                ChatTab(
                    messages = c?.messages ?: emptyList<ChatMessage>(),
                    scripts = scripts,
                    enabled = c?.connected == true,
                    onSend = { t, blanks -> c?.send(t, blanks) }
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Q&A coming soon", color = Muted)
                }
            }
        }

        // Bottom navigation
        HorizontalDivider()
        Row(modifier = Modifier.fillMaxWidth().background(Color.White)) {
            NavTab("Chat", selected = tab == 0, modifier = Modifier.weight(1f)) { tab = 0 }
            NavTab("Q&A", selected = tab == 1, modifier = Modifier.weight(1f)) { tab = 1 }
        }
    }
}

@Composable
private fun NavTab(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = modifier) {
        Text(
            label,
            color = if (selected) Teal else Muted,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

private data class Draft(val template: ScriptTemplate, val blanks: List<String>, val text: String)

@Composable
private fun ChatTab(
    messages: List<ChatMessage>,
    scripts: List<ScriptTemplate>,
    enabled: Boolean,
    onSend: (ScriptTemplate, List<String>) -> Unit
) {
    val listState = rememberLazyListState()
    var showPanel by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf<Draft?>(null) }
    var pending by remember { mutableStateOf<ScriptTemplate?>(null) }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(messages, key = { it.id }) { MessageBubble(it) }
        }

        if (showPanel) {
            ScriptPanel(scripts = scripts, onPick = { t ->
                if (t.slots.isEmpty()) {
                    draft = Draft(t, emptyList(), t.template)
                    showPanel = false
                } else {
                    pending = t
                }
            })
            Spacer(Modifier.height(8.dp))
        }

        Row(
            modifier = Modifier.fillMaxWidth().background(Color.White).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(onClick = { showPanel = !showPanel }) { Text("Scripts", color = Ink) }
            Spacer(Modifier.width(8.dp))
            val fieldShape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(fieldShape)
                    .border(BorderStroke(1.dp, Line), fieldShape)
                    .clickable { showPanel = true }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    draft?.text ?: "Pick a script",
                    color = if (draft == null) Muted else Ink,
                    fontSize = 14.sp,
                    maxLines = 3
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                enabled = enabled && draft != null,
                onClick = {
                    draft?.let { onSend(it.template, it.blanks) }
                    draft = null
                    showPanel = false
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Teal,
                    disabledContainerColor = DisabledGray,
                    disabledContentColor = Color.White
                )
            ) { Text("Send") }
        }
    }

    pending?.let { t ->
        BlanksDialog(
            t,
            onDismiss = { pending = null },
            onDone = { blanks ->
                var i = 0
                draft = Draft(t, blanks, SLOT.replace(t.template) { blanks[i++] })
                pending = null
                showPanel = false
            }
        )
    }
}

@Composable
private fun ScriptPanel(scripts: List<ScriptTemplate>, onPick: (ScriptTemplate) -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(shape)
            .background(Color.White)
            .border(BorderStroke(1.dp, Line), shape)
            .heightIn(max = 280.dp)
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        scripts.groupBy { it.category }.forEach { (category, items) ->
            Text(category, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Muted)
            items.forEach { t ->
                val cardShape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(Cream)
                        .border(BorderStroke(1.dp, Line), cardShape)
                        .clickable { onPick(t) }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(t.template, color = Ink, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun BlanksDialog(
    t: ScriptTemplate,
    onDismiss: () -> Unit,
    onDone: (List<String>) -> Unit
) {
    val values = remember { mutableStateListOf<String>().apply { repeat(t.slots.size) { add("") } } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Fill in the blanks") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t.template, fontSize = 13.sp, color = Muted)
                t.slots.forEachIndexed { i, label ->
                    OutlinedTextField(
                        value = values[i],
                        onValueChange = { if (it.length <= 40) values[i] = it },
                        label = { Text(label) },
                        singleLine = true
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = values.all { it.isNotBlank() },
                onClick = { onDone(values.map { it.trim() }) }
            ) { Text("Use script") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    if (message.isMine) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            Box(
                Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(12.dp))
                    .background(Teal).padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(message.text, color = Color.White)
            }
            Text(
                listOfNotNull("You", message.time).joinToString(" · "),
                fontSize = 11.sp, color = Muted, modifier = Modifier.padding(top = 4.dp)
            )
        }
    } else {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Avatar("P")
            Spacer(Modifier.width(8.dp))
            Column {
                Box(
                    Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(12.dp))
                        .background(Color.White).padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(message.text, color = Ink)
                }
                Text(
                    listOfNotNull("Parent 2", message.time).joinToString(" · "),
                    fontSize = 11.sp, color = Muted, modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun Avatar(letter: String) {
    Box(
        modifier = Modifier.size(28.dp).clip(CircleShape).background(Teal),
        contentAlignment = Alignment.Center
    ) {
        Text(letter, color = Color.White, fontSize = 12.sp)
    }
}

