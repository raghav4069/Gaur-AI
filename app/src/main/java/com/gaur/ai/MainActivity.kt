package Shadex.r21

import android.net.Uri
import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
data class ChatConversation(val id: String, val title: String, val messages: List<ChatMessage>)
data class GaurAccount(val uid: String, val username: String)

class MainActivity : ComponentActivity() {
    private fun apiKeyAlias(uid: String, provider: String) = "gaur_api_" + uid.replace(Regex("[^A-Za-z0-9_]"), "_") + "_" + provider

    private fun saveApiKey(uid: String, provider: String, value: String) {
        val alias = apiKeyAlias(uid, provider)
        val store = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        var secret = store.getKey(alias, null) as? javax.crypto.SecretKey
        if (secret == null) {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build())
            secret = generator.generateKey()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secret)
        val packed = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        getSharedPreferences("gaur_ai_$uid", MODE_PRIVATE).edit().putString("api_key_$provider", Base64.encodeToString(packed, Base64.NO_WRAP)).apply()
    }

    private fun readApiKey(uid: String, provider: String): String = runCatching {
        val packed = Base64.decode(getSharedPreferences("gaur_ai_$uid", MODE_PRIVATE).getString("api_key_$provider", null), Base64.NO_WRAP)
        val iv = packed.copyOfRange(0, 12)
        val encrypted = packed.copyOfRange(12, packed.size)
        val store = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val secret = store.getKey(apiKeyAlias(uid, provider), null) as javax.crypto.SecretKey
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, iv))
        String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }.getOrDefault("")

    private fun removeApiKey(uid: String, provider: String) {
        getSharedPreferences("gaur_ai_$uid", MODE_PRIVATE).edit().remove("api_key_$provider").apply()
        runCatching { java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(apiKeyAlias(uid, provider)) }
    }

    private fun providerKeyRequest(token: String, action: String, provider: String, password: String, apiKey: String = ""): JSONObject {
        val connection = (java.net.URL("https://gaur-ai-api.rgaur8321.workers.dev/provider-keys").openConnection() as java.net.HttpURLConnection)
        connection.requestMethod = "POST"
        connection.connectTimeout = 20000
        connection.readTimeout = 30000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.setRequestProperty("Authorization", "Bearer $token")
        val body = JSONObject().put("action", action).put("provider", provider).put("password", password)
        if (action == "save") body.put("apiKey", apiKey)
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val raw = (if (code in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        connection.disconnect()
        val result = JSONObject(raw.ifBlank { "{}" })
        if (code !in 200..299) throw Exception(result.optString("error", "API key request failed."))
        return result
    }

    private fun postRecoveryRequest(path: String, payload: JSONObject): JSONObject {
        val connection = (java.net.URL("https://gaur-ai-api.rgaur8321.workers.dev" + path).openConnection() as java.net.HttpURLConnection)
        connection.requestMethod = "POST"
        connection.connectTimeout = 20000
        connection.readTimeout = 30000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val raw = (if (code in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        connection.disconnect()
        val result = JSONObject(raw.ifBlank { "{}" })
        if (code !in 200..299) throw Exception(result.optString("error", "Recovery request failed."))
        return result
    }
    private fun updateAccountEmail(token: String, email: String, password: String): JSONObject {
        val connection = (java.net.URL("https://gaur-ai-api.rgaur8321.workers.dev/account-email").openConnection() as java.net.HttpURLConnection)
        connection.requestMethod = "POST"
        connection.connectTimeout = 20000
        connection.readTimeout = 30000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.setRequestProperty("Authorization", "Bearer $token")
        connection.outputStream.use { it.write(JSONObject().put("email", email).put("currentPassword", password).toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val raw = (if (code in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        connection.disconnect()
        val result = JSONObject(raw.ifBlank { "{}" })
        if (code !in 200..299) throw Exception(result.optString("error", "Email could not be saved."))
        return result
    }

    private fun resetAccountPassword(token: String, newPassword: String, currentPassword: String = ""): JSONObject {
        val connection = (java.net.URL("https://gaur-ai-api.rgaur8321.workers.dev/password-reset").openConnection() as java.net.HttpURLConnection)
        connection.requestMethod = "POST"
        connection.connectTimeout = 20000
        connection.readTimeout = 30000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.setRequestProperty("Authorization", "Bearer $token")
        val body = JSONObject().put("newPassword", newPassword)
        if (currentPassword.isNotBlank()) body.put("currentPassword", currentPassword)
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val raw = (if (code in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        connection.disconnect()
        val result = JSONObject(raw.ifBlank { "{}" })
        if (code !in 200..299) throw Exception(result.optString("error", "Password reset failed."))
        return result
    }

    private fun save(messages: List<ChatMessage>, uid: String) {
        val a = JSONArray()
        messages.forEach { a.put(JSONObject().put("role", it.role).put("text", it.text)) }
        getSharedPreferences("gaur_ai_$uid", MODE_PRIVATE).edit().putString("messages", a.toString()).apply()
    }

    private fun load(uid: String): List<ChatMessage> = runCatching {
        val a = JSONArray(getSharedPreferences("gaur_ai_$uid", MODE_PRIVATE).getString("messages", "[]"))
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            ChatMessage(o.getString("role"), o.getString("text"))
        }
    }.getOrDefault(emptyList())

    private fun saveConversations(uid: String, chats: List<ChatConversation>) {
        val root = JSONArray()
        chats.forEach { chat ->
            val msgs = JSONArray()
            chat.messages.forEach { msgs.put(JSONObject().put("role", it.role).put("text", it.text)) }
            root.put(JSONObject().put("id", chat.id).put("title", chat.title).put("messages", msgs))
        }
        getSharedPreferences("gaur_ai_$uid", MODE_PRIVATE).edit().putString("conversations", root.toString()).apply()
        val token = getSharedPreferences("gaur_auth", MODE_PRIVATE).getString("token", "").orEmpty()
        if (token.isNotBlank()) Thread {
            runCatching {
                val connection = (java.net.URL("https://gaur-ai-api.rgaur8321.workers.dev/chats/sync").openConnection() as java.net.HttpURLConnection)
                connection.requestMethod = "POST"
                connection.connectTimeout = 15000
                connection.readTimeout = 20000
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.setRequestProperty("Authorization", "Bearer $token")
                connection.outputStream.use { it.write(JSONObject().put("conversations", root).toString().toByteArray(Charsets.UTF_8)) }
                connection.responseCode
                connection.disconnect()
            }
        }.start()
    }

    private fun fetchCloudConversations(token: String): List<ChatConversation>? = runCatching {
        val connection = (java.net.URL("https://gaur-ai-api.rgaur8321.workers.dev/chats").openConnection() as java.net.HttpURLConnection)
        connection.requestMethod = "GET"
        connection.connectTimeout = 15000
        connection.readTimeout = 20000
        connection.setRequestProperty("Authorization", "Bearer $token")
        val code = connection.responseCode
        val raw = (if (code in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        connection.disconnect()
        if (code !in 200..299) throw Exception("Cloud chat history unavailable")
        val arr = JSONObject(raw).optJSONArray("conversations") ?: JSONArray()
        (0 until arr.length()).map { i ->
            val item = arr.getJSONObject(i)
            val msgs = item.optJSONArray("messages") ?: JSONArray()
            val parsed = (0 until msgs.length()).map { j ->
                val msg = msgs.getJSONObject(j)
                ChatMessage(msg.optString("role", "user"), msg.optString("text", ""))
            }
            ChatConversation(item.optString("id"), item.optString("title", "New chat"), parsed)
        }
    }.getOrNull()

    private fun loadConversations(uid: String): List<ChatConversation> = runCatching {
        val prefs = getSharedPreferences("gaur_ai_$uid", MODE_PRIVATE)
        val raw = prefs.getString("conversations", null)
        if (raw.isNullOrBlank()) {
            val old = load(uid)
            if (old.isEmpty()) emptyList() else listOf(ChatConversation(java.util.UUID.randomUUID().toString(), old.firstOrNull { it.role == "user" }?.text?.take(36) ?: "Previous chat", old))
        } else {
            val root = JSONArray(raw)
            (0 until root.length()).map { i ->
                val item = root.getJSONObject(i)
                val arr = item.optJSONArray("messages") ?: JSONArray()
                val msgs = (0 until arr.length()).map { j ->
                    val msg = arr.getJSONObject(j)
                    ChatMessage(msg.getString("role"), msg.getString("text"))
                }
                ChatConversation(item.getString("id"), item.optString("title", "New chat"), msgs)
            }
        }
    }.getOrDefault(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(16, 17, 20)
        window.navigationBarColor = android.graphics.Color.rgb(16, 17, 20)
        setContent {
            var messages by remember { mutableStateOf(emptyList<ChatMessage>()) }
            var conversations by remember { mutableStateOf(emptyList<ChatConversation>()) }
            var activeChatId by remember { mutableStateOf("") }
            var showHistory by remember { mutableStateOf(false) }
            var historySearch by remember { mutableStateOf("") }
            var renameTarget by remember { mutableStateOf<String?>(null) }
            var renameText by remember { mutableStateOf("") }
            var themeName by remember { mutableStateOf("Light blue") }
            val providerOptions = listOf("cloudflare" to "Cloudflare Workers AI", "rewind" to "Rewind", "gemini" to "Google Gemini", "openai" to "OpenAI", "grok" to "Grok (xAI)", "claude" to "Claude (Anthropic)")
            var selectedProvider by remember { mutableStateOf("cloudflare") }
            var providerMenuExpanded by remember { mutableStateOf(false) }
            var showKeyManager by remember { mutableStateOf(false) }
            var showPasswordReset by remember { mutableStateOf(false) }
            var resetCurrentPassword by remember { mutableStateOf("") }
            var resetNewPassword by remember { mutableStateOf("") }
            var resetConfirmPassword by remember { mutableStateOf("") }
            var resetStatus by remember { mutableStateOf("") }
            var resetBusy by remember { mutableStateOf(false) }
            var accountEmail by remember { mutableStateOf("") }
            var emailPassword by remember { mutableStateOf("") }
            var emailStatus by remember { mutableStateOf("") }
            var emailBusy by remember { mutableStateOf(false) }
            var showEmailSettings by remember { mutableStateOf(false) }
            var showForgotPassword by remember { mutableStateOf(false) }
            var forgotEmail by remember { mutableStateOf("") }
            var forgotCode by remember { mutableStateOf("") }
            var forgotNewPassword by remember { mutableStateOf("") }
            var forgotStatus by remember { mutableStateOf("") }
            var forgotBusy by remember { mutableStateOf(false) }
            var keyProvider by remember { mutableStateOf("rewind") }
            var keyInput by remember { mutableStateOf("") }
            var showKeyText by remember { mutableStateOf(false) }
            var keyPassword by remember { mutableStateOf("") }
            var keyBusy by remember { mutableStateOf(false) }
            var keyStatus by remember { mutableStateOf("") }
            val themeColors = listOf("Blue" to Color(0xFF5795FF), "Light blue" to Color(0xFFB6C8FF), "Lime" to Color(0xFFC7E85B), "Green" to Color(0xFF55C98A))
            val appAccent = themeColors.firstOrNull { it.first == themeName }?.second ?: Accent
            var selectedAgent by remember { mutableStateOf("assistant") }
            var agentMenuExpanded by remember { mutableStateOf(false) }
            var creditsBalance by remember { mutableStateOf<Int?>(null) }
            var agentUsage by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
            var prompt by remember { mutableStateOf("") }
            var busy by remember { mutableStateOf(false) }
            var showSplash by remember { mutableStateOf(true) }
            var showSettings by remember { mutableStateOf(false) }
            var showMenu by remember { mutableStateOf(false) }
            var status by remember { mutableStateOf("Online AI • Ready") }
            val authPrefs = remember { getSharedPreferences("gaur_auth", MODE_PRIVATE) }
            var sessionToken by remember { mutableStateOf(authPrefs.getString("token", null) ?: "") }
            var signedInUser by remember {
                mutableStateOf(
                    if (sessionToken.isNotBlank()) GaurAccount(authPrefs.getString("uid", "") ?: "", authPrefs.getString("username", "") ?: "")
                    else null
                )
            }
            var authBusy by remember { mutableStateOf(false) }
            var authError by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(signedInUser?.uid) {
                val uid = signedInUser?.uid
                if (uid == null) {
                    conversations = emptyList()
                    activeChatId = ""
                    messages = emptyList()
                } else {
                    val local = loadConversations(uid).ifEmpty {
                        val legacy = load(uid)
                        if (legacy.isEmpty()) emptyList() else listOf(ChatConversation(java.util.UUID.randomUUID().toString(), legacy.firstOrNull { it.role == "user" }?.text?.take(36) ?: "Previous chat", legacy))
                    }
                    conversations = local
                    activeChatId = local.firstOrNull()?.id ?: ""
                    messages = local.firstOrNull()?.messages ?: emptyList()
                    val token = sessionToken
                    Thread {
                        val cloud = fetchCloudConversations(token)
                        runOnUiThread {
                            if (signedInUser?.uid == uid && cloud != null) {
                                if (cloud.isNotEmpty()) {
                                    conversations = cloud
                                    activeChatId = cloud.firstOrNull()?.id ?: ""
                                    messages = cloud.firstOrNull()?.messages ?: emptyList()
                                    saveConversations(uid, cloud)
                                } else if (local.isNotEmpty()) {
                                    saveConversations(uid, local)
                                }
                            }
                        }
                    }.start()
                }
                creditsBalance = null
            }
            LaunchedEffect(signedInUser?.uid) {
                val uid = signedInUser?.uid
                if (uid != null) {
                    val prefs = getSharedPreferences("gaur_ai_$uid", MODE_PRIVATE)
                    themeName = prefs.getString("theme", "Light blue") ?: "Light blue"
                    selectedProvider = prefs.getString("provider", "cloudflare") ?: "cloudflare"
                }
            }
            LaunchedEffect(showSettings, signedInUser?.uid) {
                val uid = signedInUser?.uid
                if (showSettings && uid != null) Thread {
                    try {
                        val token = sessionToken.ifBlank { throw Exception("Please sign in again.") }
                        val connection = (java.net.URL("https://gaur-ai-api.rgaur8321.workers.dev/account").openConnection() as java.net.HttpURLConnection)
                        connection.requestMethod = "GET"
                        connection.connectTimeout = 20000
                        connection.readTimeout = 30000
                        connection.setRequestProperty("Authorization", "Bearer $token")
                        val code = connection.responseCode
                        val raw = (if (code in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                        connection.disconnect()
                        val data = JSONObject(raw)
                        if (code in 200..299) {
                            val usageJson = data.optJSONObject("usage") ?: JSONObject()
                            val usageMap = mutableMapOf<String, Int>()
                            usageJson.keys().forEach { key -> usageMap[key] = usageJson.optInt(key) }
                            runOnUiThread { creditsBalance = data.optInt("credits"); agentUsage = usageMap }
                        }
                    } catch (_: Exception) { }
                }.start()
            }
            LaunchedEffect(Unit) {
                delay(1200)
                showSplash = false
            }

            val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
                if (uri != null) contentResolver.openOutputStream(uri)?.use { out ->
                    val root = JSONArray()
                    conversations.forEach { chat ->
                        val msgs = JSONArray()
                        chat.messages.forEach { msgs.put(JSONObject().put("role", it.role).put("text", it.text)) }
                        root.put(JSONObject().put("id", chat.id).put("title", chat.title).put("messages", msgs))
                    }
                    out.write(root.toString(2).toByteArray())
                }
            }
            val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) runCatching {
                    val raw = contentResolver.openInputStream(uri)!!.bufferedReader().readText()
                    val a = JSONArray(raw)
                    val restored = if (a.length() > 0 && a.getJSONObject(0).has("messages")) {
                        (0 until a.length()).map { i ->
                            val item = a.getJSONObject(i)
                            val arr = item.optJSONArray("messages") ?: JSONArray()
                            val msgs = (0 until arr.length()).map { j ->
                                val msg = arr.getJSONObject(j)
                                ChatMessage(msg.optString("role", "user"), msg.optString("text", ""))
                            }
                            ChatConversation(item.optString("id", java.util.UUID.randomUUID().toString()), item.optString("title", "Restored chat"), msgs)
                        }
                    } else {
                        val legacy = (0 until a.length()).map { i ->
                            val item = a.getJSONObject(i)
                            ChatMessage(item.optString("role", "user"), item.optString("text", ""))
                        }
                        listOf(ChatConversation(java.util.UUID.randomUUID().toString(), legacy.firstOrNull { it.role == "user" }?.text?.take(36) ?: "Restored chat", legacy))
                    }
                    conversations = restored
                    val first = restored.firstOrNull()
                    activeChatId = first?.id ?: ""
                    messages = first?.messages ?: emptyList()
                    signedInUser?.uid?.let { uid -> save(messages, uid); saveConversations(uid, restored) }
                    status = "Chat backup restored."
                }.onFailure { status = "Backup could not be opened: ${it.message}" }
            }

            MaterialTheme(colorScheme = darkColorScheme(
                primary = appAccent,
                secondary = Color(0xFFB8A7F8),
                background = Ink,
                surface = Panel,
                onBackground = Color(0xFFF2F2F4),
                onSurface = Color(0xFFF2F2F4)
            )) {
                if (showSplash) {
                    GaurSplash()
                } else if (signedInUser == null) {
                    GaurLoginScreen(
                        busy = authBusy,
                        error = authError,
                        onForgotPassword = { showForgotPassword = true },
                        onAuth = { username, password, createAccount ->
                            authBusy = true
                            authError = null
                            Thread {
                                try {
                                    val endpoint = if (createAccount) "/register" else "/login"
                                    val body = JSONObject().put("username", username).put("password", password).toString()
                                    val conn = (java.net.URL("https://gaur-ai-api.rgaur8321.workers.dev$endpoint").openConnection() as java.net.HttpURLConnection)
                                    conn.requestMethod = "POST"
                                    conn.connectTimeout = 20000
                                    conn.readTimeout = 30000
                                    conn.doOutput = true
                                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                                    val code = conn.responseCode
                                    val raw = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                                    conn.disconnect()
                                    val data = JSONObject(raw)
                                    if (code !in 200..299) throw Exception(data.optString("error", "Sign-in failed."))
                                    val token = data.getString("token")
                                    val uid = data.getString("uid")
                                    val name = data.getString("username")
                                    authPrefs.edit().putString("token", token).putString("uid", uid).putString("username", name).apply()
                                    runOnUiThread {
                                        sessionToken = token
                                        signedInUser = GaurAccount(uid, name)
                                        authBusy = false
                                    }
                                } catch (e: Exception) {
                                    runOnUiThread {
                                        authError = e.message ?: "Could not connect. Check your internet."
                                        authBusy = false
                                    }
                                }
                            }.start()
                        }
                    )
                } else {
                    Column(
                        Modifier.fillMaxSize().background(Ink)
                    ) {
                        // ChatGPT-inspired, original Gaur AI conversation header.
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { showMenu = true }) { Icon(Icons.Default.Menu, "Open menu", tint = Color.White) }
                            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                DropdownMenuItem(text = { Text("New chat") }, onClick = {
                                    val fresh = ChatConversation(java.util.UUID.randomUUID().toString(), "New chat", emptyList())
                                    conversations = listOf(fresh) + conversations
                                    activeChatId = fresh.id
                                    messages = emptyList()
                                    signedInUser?.uid?.let { saveConversations(it, conversations) }
                                    showMenu = false
                                })
                                DropdownMenuItem(text = { Text("Chat history") }, onClick = { showHistory = true; showMenu = false })
                                DropdownMenuItem(text = { Text("Settings") }, onClick = { showSettings = true; showMenu = false })
                            }
                            Surface(color = Color(0xFF263B32), shape = RoundedCornerShape(50)) {
                                Text("●  Online", Modifier.padding(horizontal = 11.dp, vertical = 6.dp), color = Color(0xFF9DE2B8), fontSize = 11.sp)
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(status, color = Muted, fontSize = 11.sp)
                            Spacer(Modifier.weight(1f))
                            Box {
                                TextButton(onClick = { agentMenuExpanded = true }) {
                                    Text("✦ " + (listOf("assistant" to "Assistant", "study" to "Study", "think" to "Think", "code" to "Code", "writer" to "Writer", "translator" to "Translate", "research" to "Research").firstOrNull { it.first == selectedAgent }?.second ?: "Assistant") + " ▾", color = appAccent, fontSize = 11.sp)
                                }
                                DropdownMenu(expanded = agentMenuExpanded, onDismissRequest = { agentMenuExpanded = false }) {
                                    listOf("assistant" to "Gaur Assistant", "study" to "Gaur Study Agent", "think" to "Gaur Think Agent", "code" to "Gaur Code Agent", "writer" to "Gaur Writer Agent", "translator" to "Gaur Translator Agent", "research" to "Gaur Research Agent").forEach { item ->
                                        DropdownMenuItem(text = { Text(item.second) }, onClick = { selectedAgent = item.first; agentMenuExpanded = false })
                                    }
                                }
                            }
                        }

                        Text(
                            when (selectedAgent) {
                                "assistant" -> "Why I'm here: General help, explanations, everyday questions and guidance."
                                "study" -> "Why I'm here: Teach school and college topics, explain concepts and prepare you for exams."
                                "think" -> "Why I'm here: Work through maths, logic and difficult problems carefully."
                                "code" -> "Why I'm here: Write code, debug errors and help build software."
                                "writer" -> "Why I'm here: Help create, improve and organise clear original writing."
                                "translator" -> "Why I'm here: Translate languages while preserving meaning and tone."
                                "research" -> "Why I'm here: Organise research, compare information and separate facts from uncertainty."
                                else -> "Choose an agent for a specialised kind of help."
                            },
                            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp),
                            color = Muted,
                            fontSize = 11.sp
                        )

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
                                        Text("Your AI assistant, connected to the internet.", color = Muted, fontSize = 13.sp)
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
                                        cursorColor = appAccent
                                    )
                                )
                                IconButton(
                                    enabled = prompt.isNotBlank() && !busy,
                                    onClick = {
                                        val q = prompt.trim()
                                        prompt = ""
                                        val history = messages + ChatMessage("user", q)
                                        messages = history
                                        val activeUid = signedInUser?.uid ?: return@IconButton
                                        val activeAgent = selectedAgent
                                        save(history, activeUid)
                                        conversations = conversations.map { c -> if (c.id == activeChatId) c.copy(messages = history, title = if (c.title == "New chat") q.take(36) else c.title) else c }
                                        saveConversations(activeUid, conversations)
                                        busy = true
                                        status = "Connecting to Gaur AI…"
                                        Thread {
                                            try {
                                                val payload = JSONArray()
                                                history.takeLast(20).forEach { item ->
                                                    payload.put(JSONObject()
                                                        .put("role", if (item.role == "assistant") "assistant" else "user")
                                                        .put("content", item.text))
                                                }
                                                val idToken = sessionToken.ifBlank { throw Exception("Please sign in again.") }
                                                val provider = selectedProvider
                                                val requestBody = JSONObject().put("messages", payload).put("agent", activeAgent)
                                                    .put("provider", provider).toString()
                                                val connection = (java.net.URL("https://gaur-ai-api.rgaur8321.workers.dev/chat").openConnection() as java.net.HttpURLConnection)
                                                connection.requestMethod = "POST"
                                                connection.connectTimeout = 30000
                                                connection.readTimeout = 120000
                                                connection.doOutput = true
                                                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                                                connection.setRequestProperty("Authorization", "Bearer $idToken")
                                                connection.outputStream.use { it.write(requestBody.toByteArray(Charsets.UTF_8)) }
                                                val code = connection.responseCode
                                                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                                                val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                                                connection.disconnect()
                                                val response = JSONObject(raw)
                                                val answer = if (code in 200..299) response.optString("reply", "I couldn't generate a reply. Please try again.")
                                                    else response.optString("error", "Gaur AI is temporarily unavailable. Please try again.")
                                                runOnUiThread {
                                                    messages = messages + ChatMessage("assistant", answer)
                                                    if (response.has("credits")) creditsBalance = response.optInt("credits")
                                                    save(messages, activeUid)
                                                    conversations = conversations.map { c -> if (c.id == activeChatId) c.copy(messages = messages) else c }
                                                    saveConversations(activeUid, conversations)
                                                    busy = false
                                                    status = "Online AI • Ready"
                                                }
                                            } catch (error: Exception) {
                                                runOnUiThread {
                                                    messages = messages + ChatMessage("assistant", "I couldn't connect to Gaur AI. Check your internet connection and try again.")
                                                    save(messages, activeUid)
                                                    conversations = conversations.map { c -> if (c.id == activeChatId) c.copy(messages = messages) else c }
                                                    saveConversations(activeUid, conversations)
                                                    busy = false
                                                    status = "Connection problem"
                                                }
                                            }
                                        }.start()
                                    },
                                    modifier = Modifier.size(42.dp).background(if (prompt.isNotBlank() && !busy) appAccent else Color(0xFF44474E), CircleShape)
                                ) {
                                    Icon(Icons.Default.ArrowUpward, "Send", tint = Color(0xFF17191D))
                                }
                            }
                            Text(
                                "Gaur AI can make mistakes. Check important information.",
                                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 3.dp),
                                color = Color(0xFF777A83), fontSize = 10.sp
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                                TextButton(onClick = { restore.launch(arrayOf("application/json", "*/*")) }) { Text("Restore backup", color = Muted, fontSize = 11.sp) }
                                TextButton(onClick = { messages = emptyList(); conversations = conversations.map { if (it.id == activeChatId) it.copy(messages = emptyList()) else it }; signedInUser?.uid?.let { save(messages, it); saveConversations(it, conversations) }; status = "Chat cleared." }) { Text("Delete chat", color = Muted, fontSize = 11.sp) }
                            }
                        }
                    }
                }
            }
            if (showHistory) {
                AlertDialog(
                    onDismissRequest = { showHistory = false },
                    containerColor = Panel,
                    title = { Text("Chat history", color = Color.White) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = historySearch, onValueChange = { historySearch = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Search chats") })
                            LazyColumn(modifier = Modifier.heightIn(max = 390.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(conversations.filter { it.title.contains(historySearch, true) }) { chat ->
                                    Column(Modifier.fillMaxWidth().background(Color(0xFF25272C), RoundedCornerShape(12.dp)).padding(10.dp)) {
                                        TextButton(onClick = {
                                            activeChatId = chat.id
                                            messages = chat.messages
                                            showHistory = false
                                        }) { Text(chat.title, color = Color.White) }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            TextButton(onClick = { renameTarget = chat.id; renameText = chat.title }) { Text("Rename", color = appAccent) }
                                            TextButton(onClick = {
                                                conversations = conversations.filterNot { it.id == chat.id }
                                                if (activeChatId == chat.id) {
                                                    if (conversations.isEmpty()) {
                                                        val fresh = ChatConversation(java.util.UUID.randomUUID().toString(), "New chat", emptyList())
                                                        conversations = listOf(fresh)
                                                        activeChatId = fresh.id
                                                        messages = emptyList()
                                                    } else {
                                                        val next = conversations.first()
                                                        activeChatId = next.id
                                                        messages = next.messages
                                                    }
                                                }
                                                signedInUser?.uid?.let { saveConversations(it, conversations) }
                                            }) { Text("Delete", color = Color(0xFFFF8A8A)) }
                                        }
                                    }
                                }
                            }
                            if (conversations.isEmpty()) Text("No saved chats yet.", color = Muted)
                        }
                    },
                    confirmButton = { TextButton(onClick = { showHistory = false }) { Text("Done", color = appAccent) } }
                )
            }
            if (renameTarget != null) {
                AlertDialog(
                    onDismissRequest = { renameTarget = null },
                    containerColor = Panel,
                    title = { Text("Rename chat", color = Color.White) },
                    text = { OutlinedTextField(value = renameText, onValueChange = { renameText = it.take(60) }, singleLine = true, label = { Text("Chat name") }) },
                    confirmButton = { TextButton(onClick = {
                        conversations = conversations.map { if (it.id == renameTarget) it.copy(title = renameText.ifBlank { "New chat" }) else it }
                        signedInUser?.uid?.let { saveConversations(it, conversations) }
                        renameTarget = null
                    }) { Text("Save", color = appAccent) } },
                    dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel", color = Muted) } }
                )
            }
            if (showSettings) {
                AlertDialog(
                    onDismissRequest = { showSettings = false },
                    containerColor = Panel,
                    title = { Text("Gaur AI settings", color = Color.White) },
                    text = {
                        Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Account security", color = Color.White, fontWeight = FontWeight.SemiBold)
                            OutlinedButton(onClick = {
                                resetCurrentPassword = ""
                                resetNewPassword = ""
                                resetConfirmPassword = ""
                                resetStatus = ""
                                showPasswordReset = true
                            }, modifier = Modifier.fillMaxWidth()) { Text("Reset account password", color = appAccent) }
                            Text("If you signed in within the last 10 minutes, you can reset without entering the old password. After 10 minutes, current-password verification is required.", color = Muted, fontSize = 11.sp)
                            Divider(color = Color(0xFF353840))
                            OutlinedButton(onClick = {
                                accountEmail = ""
                                emailPassword = ""
                                emailStatus = ""
                                showEmailSettings = true
                            }, modifier = Modifier.fillMaxWidth()) { Text("Add / update recovery email", color = appAccent) }
                            Text("Add an email address to prepare account recovery. Email recovery becomes active after the server email sender is configured.", color = Muted, fontSize = 11.sp)
                            Text("Appearance", color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text("Choose your accent colour", color = Muted, fontSize = 12.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                themeColors.forEach { option ->
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Surface(
                                            modifier = Modifier.size(42.dp).clickable {
                                                themeName = option.first
                                                signedInUser?.uid?.let { getSharedPreferences("gaur_ai_$it", MODE_PRIVATE).edit().putString("theme", themeName).apply() }
                                            },
                                            color = option.second,
                                            shape = CircleShape,
                                            border = if (themeName == option.first) androidx.compose.foundation.BorderStroke(3.dp, Color.White) else null
                                        ) {}
                                        Text(option.first, color = Muted, fontSize = 9.sp)
                                    }
                                }
                            }
                            Divider(color = Color(0xFF353840))
                            Text("AI provider", color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text("Cloudflare Workers AI is the default. Select another provider to use your own API key.", color = Muted, fontSize = 12.sp)
                            Box {
                                OutlinedButton(onClick = { providerMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text(providerOptions.firstOrNull { it.first == selectedProvider }?.second ?: "Cloudflare Workers AI", color = appAccent)
                                }
                                DropdownMenu(expanded = providerMenuExpanded, onDismissRequest = { providerMenuExpanded = false }) {
                                    providerOptions.forEach { option ->
                                        DropdownMenuItem(text = { Text(option.second) }, onClick = {
                                            selectedProvider = option.first
                                            signedInUser?.uid?.let { getSharedPreferences("gaur_ai_$it", MODE_PRIVATE).edit().putString("provider", option.first).apply() }
                                            providerMenuExpanded = false
                                        })
                                    }
                                }
                            }
                            if (selectedProvider != "cloudflare") Text("Your chosen provider may charge separately for API usage. Gaur credits still apply to successful replies.", color = Muted, fontSize = 11.sp)
                            OutlinedButton(onClick = {
                                keyProvider = if (selectedProvider == "cloudflare") "rewind" else selectedProvider
                                keyInput = ""
                                keyPassword = ""
                                keyStatus = ""
                                showKeyManager = true
                            }, modifier = Modifier.fillMaxWidth()) { Text("Manage API keys", color = appAccent) }
                            Text("API keys are encrypted in your Cloudflare account and shared across your signed-in devices. Enter your Gaur password to view, save or remove a key.", color = Muted, fontSize = 11.sp)
                            Divider(color = Color(0xFF353840))
                            Text("Gaur credits", color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text(creditsBalance?.let { "$it / 10,000 credits remaining" } ?: "Loading your account credits…", color = appAccent, fontSize = 14.sp)
                            Text("Each successful AI reply uses 1 credit. Credits are linked to your Gaur username, shared across agents, and do not expire or reset automatically.", color = Muted, fontSize = 12.sp)
                            listOf("assistant" to "Assistant", "study" to "Study", "think" to "Think", "code" to "Code", "writer" to "Writer", "translator" to "Translator", "research" to "Research").forEach { agent ->
                                val used = agentUsage[agent.first] ?: 0
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(agent.second, color = Muted, fontSize = 12.sp)
                                    Text("$used used", color = Muted, fontSize = 12.sp)
                                }
                                LinearProgressIndicator(progress = { (used / 10000f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = appAccent, trackColor = Color(0xFF353840))
                            }
                            Text("Signed in as: @${signedInUser?.username ?: "unknown"}", color = Muted, fontSize = 12.sp)
                            TextButton(onClick = {
                                authPrefs.edit().clear().apply()
                                sessionToken = ""
                                signedInUser = null
                                showSettings = false
                            }) { Text("Sign out", color = Color(0xFFFF8A8A)) }
                            Divider(color = Color(0xFF353840))
                            TextButton(onClick = { backup.launch("gaur-ai-chat-backup.json"); showSettings = false }) { Text("Back up chat", color = appAccent) }
                            TextButton(onClick = { restore.launch(arrayOf("application/json", "*/*")); showSettings = false }) { Text("Restore chat backup", color = appAccent) }
                            TextButton(onClick = {
                                messages = emptyList()
                                val fresh = ChatConversation(java.util.UUID.randomUUID().toString(), "New chat", emptyList())
                                conversations = listOf(fresh)
                                activeChatId = fresh.id
                                signedInUser?.uid?.let { save(messages, it); saveConversations(it, conversations) }
                                status = "All chats cleared."
                                showSettings = false
                            }) { Text("Delete all chat messages", color = Color(0xFFFF8A8A)) }
                        }
                    },
                    confirmButton = { TextButton(onClick = { showSettings = false }) { Text("Done", color = appAccent) } },
                    dismissButton = { TextButton(onClick = { showSettings = false }) { Text("Close", color = Muted) } }
                )
            }

            if (showForgotPassword) {
                AlertDialog(
                    onDismissRequest = { if (!forgotBusy) showForgotPassword = false },
                    containerColor = Panel,
                    title = { Text("Recover Gaur account", color = Color.White) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Enter the recovery email saved in Settings. A 6-digit code will be sent if it matches an account.", color = Muted, fontSize = 12.sp)
                            OutlinedTextField(value = forgotEmail, onValueChange = { forgotEmail = it.take(254) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Recovery email") })
                            OutlinedTextField(value = forgotCode, onValueChange = { forgotCode = it.filter { ch -> ch.isDigit() }.take(6) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("6-digit code") })
                            OutlinedTextField(value = forgotNewPassword, onValueChange = { forgotNewPassword = it.take(128) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("New password (8+ characters)") }, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                            if (forgotStatus.isNotBlank()) Text(forgotStatus, color = appAccent, fontSize = 11.sp)
                        }
                    },
                    confirmButton = {
                        Column(horizontalAlignment = Alignment.End) {
                            TextButton(enabled = !forgotBusy && forgotEmail.contains("@"), onClick = {
                                forgotBusy = true; forgotStatus = "Sending code…"; val email = forgotEmail.trim()
                                Thread {
                                    try { postRecoveryRequest("/forgot-password", JSONObject().put("email", email)); runOnUiThread { forgotStatus = "If the email is registered, a code has been sent. Check your inbox."; forgotBusy = false } }
                                    catch (e: Exception) { runOnUiThread { forgotStatus = e.message ?: "Could not send code."; forgotBusy = false } }
                                }.start()
                            }) { Text("Send code", color = appAccent) }
                            TextButton(enabled = !forgotBusy && forgotEmail.contains("@") && forgotCode.length == 6 && forgotNewPassword.length >= 8, onClick = {
                                forgotBusy = true; forgotStatus = "Resetting password…"; val email = forgotEmail.trim(); val code = forgotCode; val password = forgotNewPassword
                                Thread {
                                    try { postRecoveryRequest("/password-reset-email", JSONObject().put("email", email).put("code", code).put("newPassword", password)); runOnUiThread { forgotStatus = "Password reset successfully. You can sign in now."; forgotCode = ""; forgotNewPassword = ""; forgotBusy = false } }
                                    catch (e: Exception) { runOnUiThread { forgotStatus = e.message ?: "Password reset failed."; forgotBusy = false } }
                                }.start()
                            }) { Text("Reset password", color = appAccent) }
                        }
                    },
                    dismissButton = { TextButton(enabled = !forgotBusy, onClick = { showForgotPassword = false }) { Text("Close", color = Muted) } }
                )
            }
            if (showEmailSettings) {
                AlertDialog(
                    onDismissRequest = { if (!emailBusy) showEmailSettings = false },
                    containerColor = Panel,
                    title = { Text("Recovery email", color = Color.White) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            OutlinedTextField(value = accountEmail, onValueChange = { accountEmail = it.take(254) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Email address") })
                            OutlinedTextField(value = emailPassword, onValueChange = { emailPassword = it.take(128) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Current Gaur password") }, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                            Text("Your current password is required to change the recovery address.", color = Muted, fontSize = 11.sp)
                            if (emailStatus.isNotBlank()) Text(emailStatus, color = appAccent, fontSize = 11.sp)
                        }
                    },
                    confirmButton = {
                        TextButton(enabled = !emailBusy && accountEmail.contains("@") && emailPassword.length >= 8, onClick = {
                            emailBusy = true
                            emailStatus = "Saving recovery email…"
                            val token = sessionToken
                            val address = accountEmail.trim()
                            val password = emailPassword
                            Thread {
                                try {
                                    updateAccountEmail(token, address, password)
                                    runOnUiThread { emailStatus = "Recovery email saved."; emailPassword = ""; emailBusy = false }
                                } catch (e: Exception) {
                                    runOnUiThread { emailStatus = e.message ?: "Could not save email."; emailBusy = false }
                                }
                            }.start()
                        }) { Text(if (emailBusy) "Please wait…" else "Save email", color = appAccent) }
                    },
                    dismissButton = { TextButton(enabled = !emailBusy, onClick = { showEmailSettings = false }) { Text("Close", color = Muted) } }
                )
            }

            if (showPasswordReset) {
                AlertDialog(
                    onDismissRequest = { if (!resetBusy) showPasswordReset = false },
                    containerColor = Panel,
                    title = { Text("Reset Gaur account password", color = Color.White) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Text("New password must contain at least 8 characters.", color = Muted, fontSize = 12.sp)
                            OutlinedTextField(value = resetCurrentPassword, onValueChange = { resetCurrentPassword = it.take(128) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Current password (only if sign-in is over 10 min)") }, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                            OutlinedTextField(value = resetNewPassword, onValueChange = { resetNewPassword = it.take(128) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("New password") }, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                            OutlinedTextField(value = resetConfirmPassword, onValueChange = { resetConfirmPassword = it.take(128) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Confirm new password") }, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                            if (resetStatus.isNotBlank()) Text(resetStatus, color = appAccent, fontSize = 11.sp)
                        }
                    },
                    confirmButton = {
                        TextButton(enabled = !resetBusy && resetNewPassword.length >= 8 && resetNewPassword == resetConfirmPassword, onClick = {
                            resetBusy = true
                            resetStatus = "Updating password securely…"
                            val token = sessionToken
                            val fresh = resetNewPassword
                            val current = resetCurrentPassword
                            Thread {
                                try {
                                    resetAccountPassword(token, fresh, current)
                                    runOnUiThread {
                                        resetStatus = "Password updated. Use your new password next time you sign in."
                                        resetCurrentPassword = ""
                                        resetNewPassword = ""
                                        resetConfirmPassword = ""
                                        resetBusy = false
                                    }
                                } catch (e: Exception) {
                                    runOnUiThread { resetStatus = e.message ?: "Password reset failed."; resetBusy = false }
                                }
                            }.start()
                        }) { Text(if (resetBusy) "Please wait…" else "Update password", color = appAccent) }
                    },
                    dismissButton = {
                        TextButton(enabled = !resetBusy, onClick = { showPasswordReset = false }) { Text("Close", color = Muted) }
                    }
                )
            }

            if (showKeyManager) {
                AlertDialog(
                    onDismissRequest = { if (!keyBusy) showKeyManager = false },
                    containerColor = Panel,
                    title = { Text("Cloud API key vault", color = Color.White) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            providerOptions.filter { it.first != "cloudflare" }.forEach { option ->
                                Row(Modifier.fillMaxWidth().clickable {
                                    keyProvider = option.first
                                    keyInput = ""
                                    showKeyText = false
                                    keyStatus = ""
                                }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(selected = keyProvider == option.first, onClick = {
                                        keyProvider = option.first
                                        keyInput = ""
                                        showKeyText = false
                                        keyStatus = ""
                                    })
                                    Text(option.second, color = Color.White, fontSize = 13.sp)
                                }
                            }
                            OutlinedTextField(value = keyPassword, onValueChange = { keyPassword = it.take(128) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Gaur account password") }, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                            OutlinedTextField(value = keyInput, onValueChange = { keyInput = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Provider API key") }, visualTransformation = if (showKeyText) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(), trailingIcon = { TextButton(onClick = { showKeyText = !showKeyText }) { Text(if (showKeyText) "Hide" else "Show", color = appAccent) } })
                            Text("Unlock first to view an existing key. Keys are encrypted in Cloudflare and are never included in GitHub source code.", color = Muted, fontSize = 10.sp)
                            if (keyStatus.isNotBlank()) Text(keyStatus, color = appAccent, fontSize = 11.sp)
                        }
                    },
                    confirmButton = {
                        Row {
                            TextButton(enabled = !keyBusy && keyPassword.length >= 8, onClick = {
                                val token = sessionToken; val provider = keyProvider; val password = keyPassword
                                keyBusy = true; keyStatus = "Checking password…"
                                Thread {
                                    try {
                                        val result = providerKeyRequest(token, "get", provider, password)
                                        runOnUiThread { keyInput = result.optString("apiKey", ""); keyStatus = "Key unlocked."; showKeyText = false; keyBusy = false }
                                    } catch (e: Exception) {
                                        runOnUiThread { keyStatus = e.message ?: "Could not unlock key."; keyBusy = false }
                                    }
                                }.start()
                            }) { Text("Unlock", color = appAccent) }
                            TextButton(enabled = !keyBusy && keyPassword.length >= 8 && keyInput.isNotBlank(), onClick = {
                                val token = sessionToken; val provider = keyProvider; val password = keyPassword; val value = keyInput.trim()
                                keyBusy = true; keyStatus = "Encrypting and saving to Cloudflare…"
                                Thread {
                                    try {
                                        providerKeyRequest(token, "save", provider, password, value)
                                        runOnUiThread { keyStatus = "Saved securely to your Gaur account."; keyBusy = false }
                                    } catch (e: Exception) {
                                        runOnUiThread { keyStatus = e.message ?: "Could not save key."; keyBusy = false }
                                    }
                                }.start()
                            }) { Text("Save", color = appAccent) }
                        }
                    },
                    dismissButton = {
                        Row {
                            TextButton(enabled = !keyBusy && keyPassword.length >= 8, onClick = {
                                val token = sessionToken; val provider = keyProvider; val password = keyPassword
                                keyBusy = true; keyStatus = "Removing key…"
                                Thread {
                                    try {
                                        providerKeyRequest(token, "delete", provider, password)
                                        runOnUiThread { keyInput = ""; keyStatus = "Key removed from Cloudflare."; keyBusy = false }
                                    } catch (e: Exception) {
                                        runOnUiThread { keyStatus = e.message ?: "Could not remove key."; keyBusy = false }
                                    }
                                }.start()
                            }) { Text("Remove", color = Color(0xFFFF8A8A)) }
                            TextButton(enabled = !keyBusy, onClick = { showKeyManager = false }) { Text("Close", color = Muted) }
                        }
                    }
                )
            }
        }
    }

}


@Composable
private fun GaurLoginScreen(
    busy: Boolean,
    error: String?,
    onForgotPassword: () -> Unit,
    onAuth: (String, String, Boolean) -> Unit
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var createAccount by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF191D2A), Ink))).padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Gaur3DMark(100)
        Spacer(Modifier.height(22.dp))
        Text(if (createAccount) "Create your Gaur account" else "Welcome to Gaur AI", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(if (createAccount) "Choose a username and password." else "Sign in with your Gaur username.", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(25.dp))
        OutlinedTextField(
            value = username, onValueChange = { username = it.trim().lowercase().take(24) },
            modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Username") },
            placeholder = { Text("e.g. raghav_10") }, enabled = !busy,
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = Accent, unfocusedBorderColor = Muted, focusedLabelColor = Accent, unfocusedLabelColor = Muted)
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = password, onValueChange = { password = it.take(128) },
            modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Password") },
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            enabled = !busy,
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = Accent, unfocusedBorderColor = Muted, focusedLabelColor = Accent, unfocusedLabelColor = Muted)
        )
        if (createAccount) {
            Spacer(Modifier.height(7.dp))
            Text("3–24 characters for username; password at least 8 characters.", color = Muted, fontSize = 10.sp)
        }
        if (error != null) {
            Spacer(Modifier.height(12.dp))
            Text(error, color = Color(0xFFFF9A9A), fontSize = 12.sp)
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = { onAuth(username, password, createAccount) },
            enabled = !busy && username.length >= 3 && password.length >= 8,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color(0xFF17191D))
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Text(if (createAccount) "Create account" else "Log in", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        TextButton(onClick = { createAccount = !createAccount }) {
            Text(if (createAccount) "Already have an account? Log in" else "New here? Create an account", color = Accent, fontSize = 12.sp)
        }
        if (!createAccount) TextButton(onClick = onForgotPassword) { Text("Forgot password?", color = Accent, fontSize = 12.sp) }
        Text("Your account and credits stay separate from other users.", color = Muted, fontSize = 10.sp)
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
