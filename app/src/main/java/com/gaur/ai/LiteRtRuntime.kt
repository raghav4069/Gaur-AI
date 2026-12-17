package com.gaur.ai

import android.content.ContentResolver
import android.net.Uri
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch

/**
 * Owns LiteRT-LM on one background thread. Model import, initialization,
 * inference, and resource cleanup are serialized on that thread.
 */
class LiteRtRuntime {
    private val dispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    private var engine: Engine? = null
    private var conversation: Conversation? = null

    fun loadModel(
        uri: Uri,
        resolver: ContentResolver,
        destination: File,
        cacheDir: String,
        history: List<ChatMessage>,
        onComplete: (String?) -> Unit
    ) {
        scope.launch {
            try {
                releaseCurrent()
                destination.parentFile?.mkdirs()
                val input = resolver.openInputStream(uri)
                    ?: throw IllegalStateException("Android could not open the selected model file.")
                input.use { source ->
                    destination.outputStream().use { target -> source.copyTo(target) }
                }
                if (!destination.exists() || destination.length() == 0L) {
                    throw IllegalStateException("The selected model file is empty.")
                }

                val candidate = Engine(
                    EngineConfig(
                        modelPath = destination.absolutePath,
                        backend = Backend.CPU(),
                        cacheDir = cacheDir
                    )
                )
                // Do not retain or close candidate if initialize fails.
                candidate.initialize()
                engine = candidate

                val previousMessages = history.map { item ->
                    if (item.role == "user") Message.user(item.text) else Message.model(item.text)
                }
                conversation = candidate.createConversation(
                    ConversationConfig(initialMessages = previousMessages)
                )
                onComplete(null)
            } catch (error: Exception) {
                runCatching { conversation?.close() }
                conversation = null
                runCatching { engine?.close() }
                engine = null
                onComplete(error.message ?: "The model could not be loaded.")
            }
        }
    }

    fun send(text: String, onComplete: (String) -> Unit) {
        scope.launch {
            val result = try {
                val activeConversation = conversation
                    ?: throw IllegalStateException("Load a .litertlm model first.")
                activeConversation.sendMessage(text).toString()
            } catch (error: Exception) {
                "I couldn't generate a response: ${error.message ?: "model error"}"
            }
            onComplete(result)
        }
    }

    private fun releaseCurrent() {
        conversation?.close()
        conversation = null
        engine?.close()
        engine = null
    }

    fun close() {
        scope.launch {
            runCatching { releaseCurrent() }
            dispatcher.close()
        }
    }
}
