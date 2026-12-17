package com.gaur.ai

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ChatMessage(val role: String, val text: String)

class MainActivity : ComponentActivity() {
    private var engine: LlmInference? = null
    private val prefs by lazy { getSharedPreferences("gaur_ai", MODE_PRIVATE) }
    private fun save(messages: List<ChatMessage>) {
        val a = JSONArray()
        messages.forEach { a.put(JSONObject().put("role", it.role).put("text", it.text)) }
        prefs.edit().putString("messages", a.toString()).apply()
    }
    private fun load(): List<ChatMessage> = runCatching {
        val a = JSONArray(prefs.getString("messages", "[]"))
        (0 until a.length()).map { val o = a.getJSONObject(it); ChatMessage(o.getString("role"), o.getString("text")) }
    }.getOrDefault(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var messages by remember { mutableStateOf(load()) }
            var prompt by remember { mutableStateOf("") }
            var mode by remember { mutableStateOf("Lite") }
            var modelReady by remember { mutableStateOf(false) }
            var busy by remember { mutableStateOf(false) }
            var status by remember { mutableStateOf("Choose a local .task model to start chatting offline.") }
            val pickModel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
                if (uri != null) {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    val dest = File(filesDir, if (mode == "Lite") "lite.task" else "advanced.task")
                    contentResolver.openInputStream(uri)?.use { input -> dest.outputStream().use(input::copyTo) }
                    runCatching {
                        engine?.close()
                        engine = LlmInference.createFromOptions(this@MainActivity,
                            LlmInference.LlmInferenceOptions.builder().setModelPath(dest.absolutePath).setMaxTokens(512).build())
                    }.onSuccess { modelReady = true; status = "$mode model loaded on this device." }
                     .onFailure { modelReady = false; status = "Model could not load: ${it.message}" }
                }
            }
            val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
                if (uri != null) contentResolver.openOutputStream(uri)?.use { out ->
                    val arr = JSONArray(); messages.forEach { arr.put(JSONObject().put("role", it.role).put("text", it.text)) }
                    out.write(arr.toString(2).toByteArray())
                }
            }
            val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) runCatching {
                    val raw = contentResolver.openInputStream(uri)!!.bufferedReader().readText()
                    val a = JSONArray(raw); messages = (0 until a.length()).map { val o=a.getJSONObject(it); ChatMessage(o.getString("role"),o.getString("text")) }; save(messages)
                }.onFailure { status = "Could not restore backup: ${it.message}" }
            }
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFF9BB7FF), secondary = Color(0xFFB9A7FF),
                background = Color(0xFF090D18), surface = Color(0xFF151C2C)
            )) {
                Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF101A31), Color(0xFF080B13)))).padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Box(Modifier.size(42.dp).background(Brush.linearGradient(listOf(Color(0xFF74D7FF), Color(0xFF8877FF))), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                            Text("G", color = Color.White, fontSize = 25.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) { Text("Gaur AI", style = MaterialTheme.typography.titleLarge); Text("Private • On-device assistant", color = Color.LightGray, fontSize = 11.sp) }
                        IconButton(onClick = { messages = emptyList(); save(messages) }) { Icon(Icons.Default.Delete, "Clear chat") }
                        IconButton(onClick = { backup.launch("gaur-ai-chat-backup.json") }) { Icon(Icons.Default.Settings, "Backup and restore") }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = mode=="Lite", onClick = { mode="Lite"; modelReady=File(filesDir,"lite.task").exists(); status="Lite model selected. Load its .task file if needed." }, label={Text("Lite")})
                        FilterChip(selected = mode=="Advanced", onClick = { mode="Advanced"; modelReady=File(filesDir,"advanced.task").exists(); status="Advanced model selected. Load its .task file if needed." }, label={Text("Advanced")})
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { pickModel.launch(arrayOf("*/*")) }) { Text("Load model") }
                    }
                    Text(status, color=Color(0xFFB9C7E5), fontSize=11.sp)
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick={restore.launch(arrayOf("application/json","*/*"))}) { Text("Restore backup") }
                        TextButton(onClick={ messages=emptyList(); save(messages) }) { Text("Delete all chats") }
                    }
                    HorizontalDivider(color=Color(0x334C6599))
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding=PaddingValues(vertical=12.dp), verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        if (messages.isEmpty()) item { Column(Modifier.fillMaxWidth().padding(top=48.dp), horizontalAlignment=Alignment.CenterHorizontally) {
                            Text("Hello, I'm Gaur AI", style=MaterialTheme.typography.headlineSmall, color=Color.White)
                            Text("Load an offline model, then ask anything.", color=Color.LightGray)
                        } }
                        items(messages) { msg ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement=if(msg.role=="user") Arrangement.End else Arrangement.Start) {
                                Surface(color=if(msg.role=="user") Color(0xFF344D79) else Color(0xCC1C2940), shape=RoundedCornerShape(18.dp), modifier=Modifier.widthIn(max=310.dp)) {
                                    Text(msg.text, Modifier.padding(13.dp), color=Color.White)
                                }
                            }
                        }
                    }
                    Row(verticalAlignment=Alignment.CenterVertically, modifier=Modifier.fillMaxWidth().background(Color(0xCC182238), RoundedCornerShape(26.dp)).padding(horizontal=8.dp, vertical=4.dp)) {
                        TextField(value=prompt, onValueChange={prompt=it}, modifier=Modifier.weight(1f), placeholder={Text("Message Gaur AI…")}, maxLines=5, colors=TextFieldDefaults.colors(focusedContainerColor=Color.Transparent, unfocusedContainerColor=Color.Transparent))
                        IconButton(enabled=prompt.isNotBlank() && !busy, onClick={
                            val q=prompt.trim(); prompt=""; messages=messages+ChatMessage("user",q); save(messages); busy=true
                            Thread {
                                val answer = try {
                                    val f=File(filesDir, if(mode=="Lite") "lite.task" else "advanced.task")
                                    if(engine==null || !f.exists()) "Please load a compatible offline .task model for $mode mode first. No internet API is used."
                                    else engine!!.generateResponse(q)
                                } catch(e: Exception) { "I couldn't generate a response: ${e.message}" }
                                runOnUiThread { messages=messages+ChatMessage("assistant",answer); save(messages); busy=false }
                            }.start()
                        }) { Icon(Icons.Default.Send, "Send", tint=Color(0xFF9BB7FF)) }
                    }
                    Text("Offline inference • Chats stay on this device unless you export a backup", color=Color.Gray, fontSize=10.sp, modifier=Modifier.padding(6.dp))
                }
            }
        }
    }
    override fun onDestroy() { engine?.close(); super.onDestroy() }
}
