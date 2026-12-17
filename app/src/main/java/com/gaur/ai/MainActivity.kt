package com.gaur.ai

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlinx.coroutines.delay

private val Ink = Color(0xFF101114)
private val Panel = Color(0xFF1B1D21)
private val Muted = Color(0xFF9B9DA5)
private val Accent = Color(0xFFB6C8FF)

data class ChatMessage(val role: String, val text: String)

class MainActivity : ComponentActivity() {
    private var engine: LiteRtRuntime? = null
    private var loadedMode: String? = null
    private val prefs by lazy { getSharedPreferences("gaur_ai", MODE_PRIVATE) }

    private fun save(messages: List<ChatMessage>) {
        val a = JSONArray()
        messages.forEach { a.put(JSONObject().put("role", it.role).put("text", it.text)) }
        prefs.edit().putString("messages", a.toString()).apply()
    }

    private fun load(): List<ChatMessage> = runCatching {
        val a = JSONArray(prefs.getString("messages", "[]"))
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            ChatMessage(o.getString("role"), o.getString("text"))
        }
    }.getOrDefault(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(16, 17, 20)
        window.navigationBarColor = android.graphics.Color.rgb(16, 17, 20)
        setContent {
            var messages by remember { mutableStateOf(load()) }
            var prompt by remember { mutableStateOf("") }
            var mode by remember { mutableStateOf("Lite") }
            var modelReady by remember { mutableStateOf(false) }
            var busy by remember { mutableStateOf(false) }
            var showSplash by remember { mutableStateOf(true) }
            var showSettings by remember { mutableStateOf(false) }
            var showMenu by remember { mutableStateOf(false) }
            var downloadProgress by remember { mutableStateOf(-1) }
            var autoLoadStarted by remember { mutableStateOf(false) }
            var status by remember { mutableStateOf("Preparing your offline AI…") }

            LaunchedEffect(Unit) {
                delay(1900)
                showSplash = false
                val modelFile = File(filesDir, "gaur-qwen3-0.6b.litertlm")
                val loadWasInterrupted = prefs.getBoolean("model_load_in_progress", false)
                val modelPreviouslyWorked = prefs.getBoolean("model_load_succeeded", false)

                // A native model initialization can terminate the process without throwing
                // a Kotlin exception. If that happened, never repeat the same load on launch.
                if (loadWasInterrupted || (modelFile.exists() && !modelPreviouslyWorked)) {
                    prefs.edit().putBoolean("model_load_in_progress", false).apply()
                    modelReady = false
                    busy = false
                    status = "The model could not start safely. Gaur AI has opened without loading it. Use Settings to retry only if you want to test it again."
                } else if (!autoLoadStarted) {
                    autoLoadStarted = true
                    busy = true
                    prefs.edit().putBoolean("model_load_in_progress", true).apply()
                    status = if (modelFile.exists()) "Loading your downloaded offline AI model…" else "Downloading Gaur AI model… This is a one-time download (about 328 MB). Wi-Fi recommended."
                    if (engine == null) engine = LiteRtRuntime()
                    engine!!.downloadAndLoadModel(
                        "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
                        modelFile,
                        cacheDir.absolutePath,
                        messages,
                        { percent -> runOnUiThread { downloadProgress = percent; status = "Downloading offline AI model… $percent%" } }
                    ) { error ->
                        runOnUiThread {
                            prefs.edit().putBoolean("model_load_in_progress", false).apply()
                            busy = false
                            downloadProgress = -1
                            if (error == null) {
                                prefs.edit().putBoolean("model_load_succeeded", true).apply()
                                loadedMode = mode
                                modelReady = true
                                status = "Offline AI ready."
                            } else {
                                modelReady = false
                                status = "Automatic setup failed: $error Open Settings to retry or choose a model."
                            }
                        }
                    }
                }
            }

            val pickModel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
                if (uri != null) {
                    // SAF content URIs often contain document IDs rather than filenames.
                    // Read the real filename from the provider's standard OpenableColumns metadata.
                    val displayName = contentResolver.query(
                        uri,
                        arrayOf(OpenableColumns.DISPLAY_NAME),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (cursor.moveToFirst() && nameColumn >= 0) cursor.getString(nameColumn) else null
                    } ?: uri.lastPathSegment.orEmpty()

                    if (!displayName.endsWith(".litertlm", ignoreCase = true)) {
                        status = "Please select a .litertlm model file from your Downloads."
                    } else {
                        val dest = File(filesDir, if (mode == "Lite") "lite.litertlm" else "advanced.litertlm")
                        status = "Importing and loading $mode model…"
                        busy = true
                        if (engine == null) engine = LiteRtRuntime()
                        engine!!.loadModel(uri, contentResolver, dest, cacheDir.absolutePath, messages) { error ->
                            runOnUiThread {
                                busy = false
                                if (error == null) {
                                    loadedMode = mode
                                    modelReady = true
                                    status = "$mode model ready • Running offline on this device"
                                } else {
                                    modelReady = false
                                    status = "Model load failed: $error"
                                }
                            }
                        }
                    }
                }
            }

            val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
                if (uri != null) contentResolver.openOutputStream(uri)?.use { out ->
                    val arr = JSONArray()
                    messages.forEach { arr.put(JSONObject().put("role", it.role).put("text", it.text)) }
                    out.write(arr.toString(2).toByteArray())
                }
            }
            val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) runCatching {
                    val raw = contentResolver.openInputStream(uri)!!.bufferedReader().readText()
                    val a = JSONArray(raw)
                    messages = (0 until a.length()).map {
                        val o = a.getJSONObject(it)
                        ChatMessage(o.getString("role"), o.getString("text"))
                    }
                    save(messages)
                }.onFailure { status = "Backup could not be opened: ${it.message}" }
            }

            MaterialTheme(colorScheme = darkColorScheme(
                primary = Accent,
                secondary = Color(0xFFB8A7F8),
                background = Ink,
                surface = Panel,
                onBackground = Color(0xFFF2F2F4),
                onSurface = Color(0xFFF2F2F4)
            )) {
                if (showSplash) {
                    GaurSplash()
                } else {
                    Column(
                        Modifier.fillMaxSize().background(Ink)
                    ) {
                        // ChatGPT-inspired, original Gaur AI conversation header.
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box {
                                IconButton(onClick = { showMenu = true }) {
                                    Icon(Icons.Default.Menu, "Open menu", tint = Color.White)
                                }
                                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }, modifier = Modifier.background(Panel)) {
                                    DropdownMenuItem(text = { Text("New chat", color = Color.White) }, onClick = { messages = emptyList(); save(messages); status = "New conversation"; showMenu = false }, leadingIcon = { Icon(Icons.Default.Add, null, tint = Accent) })
                                    DropdownMenuItem(text = { Text("Settings", color = Color.White) }, onClick = { showSettings = true; showMenu = false }, leadingIcon = { Icon(Icons.Default.Settings, null, tint = Accent) })
                                    DropdownMenuItem(text = { Text("Back up chat", color = Color.White) }, onClick = { backup.launch("gaur-ai-chat-backup.json"); showMenu = false })
                                    DropdownMenuItem(text = { Text("Restore backup", color = Color.White) }, onClick = { restore.launch(arrayOf("application/json", "*/*")); showMenu = false })
                                }
                            }
                            Text("Gaur AI", Modifier.weight(1f), color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                            IconButton(onClick = { messages = emptyList(); save(messages); status = "This conversation was cleared." }) {
                                Icon(Icons.Default.DeleteOutline, "Clear conversation", tint = Muted)
                            }
                            IconButton(onClick = { showSettings = true }) {
                                Icon(Icons.Default.Settings, "Settings", tint = Muted)
                            }
                        }
                        HorizontalDivider(color = Color(0xFF303238))

                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ModePill("Lite", mode == "Lite") {
                                mode = "Lite"
                                modelReady = loadedMode == "Lite" && File(filesDir, "lite.litertlm").exists()
                                status = if (modelReady) "Lite model ready • On-device" else "Tap Load model to choose a Lite .litertlm file."
                            }
                            Spacer(Modifier.width(8.dp))
                            ModePill("Advanced", mode == "Advanced") {
                                mode = "Advanced"
                                modelReady = loadedMode == "Advanced" && File(filesDir, "advanced.litertlm").exists()
                                status = if (modelReady) "Advanced model ready • On-device" else "Tap Load model to choose an Advanced .litertlm file."
                            }
                            Spacer(Modifier.weight(1f))
                            Text(if (modelReady) "Ready" else "Setting up…", color = if (modelReady) Accent else Muted, fontSize = 11.sp)
                        }
                        Text(status, Modifier.padding(horizontal = 18.dp, vertical = 2.dp), color = Muted, fontSize = 11.sp)

                        LazyColumn(
                            Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            if (messages.isEmpty()) {
                                item {
                                    Column(
                                        Modifier.fillMaxWidth().padding(top = 54.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        GaurMark(76)
                                        Spacer(Modifier.height(22.dp))
                                        Text("What can I help with?", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.SemiBold)
                                        Spacer(Modifier.height(8.dp))
                                        Text("Your private AI assistant, right on your device.", color = Muted, fontSize = 13.sp)
                                        Spacer(Modifier.height(28.dp))
                                        SuggestionCard("Study & learn", "Explain a difficult topic in simple words") { prompt = "Explain a difficult topic in simple words." }
                                        Spacer(Modifier.height(9.dp))
                                        SuggestionCard("Coding", "Help me understand and write code") { prompt = "Help me understand this coding problem." }
                                        Spacer(Modifier.height(9.dp))
                                        SuggestionCard("Writing", "Plan, improve or summarize text") { prompt = "Help me improve my writing." }
                                    }
                                }
                            }
                            items(messages) { msg ->
                                if (msg.role == "user") {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        Surface(color = Color(0xFF30343B), shape = RoundedCornerShape(22.dp), modifier = Modifier.widthIn(max = 310.dp)) {
                                            Text(msg.text, Modifier.padding(horizontal = 16.dp, vertical = 12.dp), color = Color.White, fontSize = 15.sp)
                                        }
                                    }
                                } else {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                        GaurMark(28)
                                        Spacer(Modifier.width(11.dp))
                                        Text(msg.text, Modifier.weight(1f).padding(top = 3.dp), color = Color(0xFFE7E7EA), fontSize = 15.sp, lineHeight = 22.sp)
                                    }
                                }
                            }
                            if (busy) item {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    GaurMark(28)
                                    Spacer(Modifier.width(12.dp))
                                    Text("Thinking…", color = Muted, fontSize = 14.sp)
                                }
                            }
                        }

                        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Row(
                                Modifier.fillMaxWidth().background(Color(0xFF25272C), RoundedCornerShape(28.dp)).padding(start = 16.dp, end = 7.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextField(
                                    value = prompt,
                                    onValueChange = { prompt = it },
                                    modifier = Modifier.weight(1f),
                                    placeholder = { Text("Message Gaur AI", color = Muted) },
                                    maxLines = 5,
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor = Color.Transparent,
                                        unfocusedContainerColor = Color.Transparent,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent,
                                        cursorColor = Accent
                                    )
                                )
                                IconButton(
                                    enabled = prompt.isNotBlank() && !busy,
                                    onClick = {
                                        val q = prompt.trim()
                                        prompt = ""
                                        messages = messages + ChatMessage("user", q)
                                        save(messages)
                                        busy = true
                                        if (engine == null || !modelReady) {
                                            val answer = "Please load a compatible .litertlm model for $mode mode first. Gaur AI does not use an online API."
                                            messages = messages + ChatMessage("assistant", answer)
                                            save(messages)
                                            busy = false
                                        } else {
                                            engine!!.send(q) { answer ->
                                                runOnUiThread {
                                                    messages = messages + ChatMessage("assistant", answer)
                                                    save(messages)
                                                    busy = false
                                                }
                                            }
                                        }
                                    },
                                    modifier = Modifier.size(42.dp).background(if (prompt.isNotBlank() && !busy) Accent else Color(0xFF44474E), CircleShape)
                                ) {
                                    Icon(Icons.Default.ArrowUpward, "Send", tint = Color(0xFF17191D))
                                }
                            }
                            Text(
                                "Gaur AI can make mistakes. Offline answers depend on the model you load.",
                                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 3.dp),
                                color = Color(0xFF777A83), fontSize = 10.sp
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                                TextButton(onClick = { restore.launch(arrayOf("application/json", "*/*")) }) { Text("Restore backup", color = Muted, fontSize = 11.sp) }
                                TextButton(onClick = { messages = emptyList(); save(messages); status = "All messages deleted." }) { Text("Delete chat", color = Muted, fontSize = 11.sp) }
                            }
                        }
                    }
                }
            }
            if (showSettings) {
                AlertDialog(
                    onDismissRequest = { showSettings = false },
                    containerColor = Panel,
                    title = { Text("Gaur AI settings", color = Color.White) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Offline model", color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (modelReady) "Qwen3 0.6B is downloaded and ready on this device."
                                else "Gaur AI downloads its model automatically on first launch. You can retry or import a compatible .litertlm file here.",
                                color = Muted
                            )
                            if (downloadProgress >= 0) {
                                LinearProgressIndicator(progress = { downloadProgress / 100f }, modifier = Modifier.fillMaxWidth())
                                Text("$downloadProgress% downloaded", color = Muted, fontSize = 12.sp)
                            }
                            TextButton(onClick = { showSettings = false; pickModel.launch(arrayOf("*/*")) }) { Text("Load model from file", color = Accent) }
                            TextButton(onClick = { backup.launch("gaur-ai-chat-backup.json"); showSettings = false }) { Text("Back up chat", color = Accent) }
                            TextButton(onClick = { restore.launch(arrayOf("application/json", "*/*")); showSettings = false }) { Text("Restore chat backup", color = Accent) }
                            TextButton(onClick = { messages = emptyList(); save(messages); status = "All messages deleted."; showSettings = false }) { Text("Delete all chat messages", color = Color(0xFFFF8A8A)) }
                            TextButton(onClick = {
                                showSettings = false
                                busy = true
                                modelReady = false
                                status = "Retrying model download…"
                                if (engine == null) engine = LiteRtRuntime()
                                engine!!.downloadAndLoadModel(
                                    "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
                                    File(filesDir, "gaur-qwen3-0.6b.litertlm"),
                                    cacheDir.absolutePath,
                                    messages,
                                    { percent -> runOnUiThread { downloadProgress = percent; status = "Downloading offline AI model… $percent%" } }
                                ) { error ->
                                    runOnUiThread {
                                        busy = false
                                        downloadProgress = -1
                                        modelReady = error == null
                                        loadedMode = if (error == null) mode else null
                                        status = if (error == null) "Offline AI ready." else "Download failed: $error"
                                    }
                                }
                            }) { Text("Download / retry automatic model", color = Accent) }
                        }
                    },
                    confirmButton = { TextButton(onClick = { showSettings = false }) { Text("Done", color = Accent) } },
                    dismissButton = {
                        TextButton(onClick = { showSettings = false }) { Text("Close", color = Muted) }
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        engine?.close()
        super.onDestroy()
    }
}

@Composable
private fun GaurMark(size: Int) {
    Box(
        Modifier.size(size.dp).background(
            Brush.linearGradient(listOf(Color(0xFF9BCBFF), Color(0xFF9B8BFF), Color(0xFFB7A4F6))),
            RoundedCornerShape((size * 0.30f).dp)
        ),
        contentAlignment = Alignment.Center
    ) {
        Text("G", color = Color(0xFF101114), fontSize = (size * 0.62f).sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun Gaur3DMark(size: Int) {
    Box(
        Modifier.size(size.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.offset(y = (size * 0.075f).dp)
                .size((size * 0.94f).dp)
                .background(Color(0xFF514B83), RoundedCornerShape((size * 0.30f).dp))
        )
        Box(
            Modifier.size((size * 0.94f).dp)
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFFE0EEFF), Color(0xFF9BCBFF), Color(0xFF8878D8))
                    ),
                    RoundedCornerShape((size * 0.30f).dp)
                )
                .padding((size * 0.035f).dp)
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF9BCBFF), Color(0xFF9B8BFF), Color(0xFFB7A4F6))
                    ),
                    RoundedCornerShape((size * 0.27f).dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier.fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.25f), Color.Transparent, Color.Black.copy(alpha = 0.12f))
                        ),
                        RoundedCornerShape((size * 0.27f).dp)
                    )
            )
            Text(
                "G",
                color = Color(0xFF101114),
                fontSize = (size * 0.62f).sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
private fun GaurSplash() {
    val infinite = rememberInfiniteTransition(label = "logoPulse")
    val pulse by infinite.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(850, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF191D2A), Ink))),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(Modifier.scale(pulse).size(112.dp), contentAlignment = Alignment.Center) { Gaur3DMark(112) }
        Spacer(Modifier.height(25.dp))
        Text("Gaur AI", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.alpha(if (visible) 1f else 0f))
        Spacer(Modifier.height(7.dp))
        Text("YOUR AI. YOUR DEVICE.", color = Muted, fontSize = 10.sp, letterSpacing = 3.sp)
    }
}

@Composable
private fun ModePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = if (selected) Color(0xFF303A50) else Color(0xFF202126),
        shape = RoundedCornerShape(50),
        border = if (selected) androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF657DAF)) else null
    ) {
        Text(label, Modifier.padding(horizontal = 15.dp, vertical = 8.dp), color = if (selected) Color.White else Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SuggestionCard(title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        color = Color(0xFF1C1E23),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF303238))
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
            Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, color = Muted, fontSize = 11.sp)
        }
    }
}
