package com.example.gemmachat

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File


class MainActivity : ComponentActivity() {

    private var llmInference: LlmInference? = null
    // Callback to bridge the LlmInference result listener to the UI
    private var responseCallback: ((String, Boolean) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    ChatScreen(::initModel, ::generateResponse)
                }
            }
        }
    }

private fun initModel(): Boolean {
    return try {

        // ✅ Copy from assets → internal storage
        val modelPath = ModelLoader.copyModelIfNeeded(this)

        Log.d("modelpath------------", modelPath)

        val file = File(modelPath)

        Log.d("GemmaChat", "Internal path: $modelPath")
        Log.d("GemmaChat", "Exists: ${file.exists()}")
        Log.d("GemmaChat", "Size: ${file.length()}")

        if (!file.exists() || file.length() == 0L) {
            Log.e("GemmaChat", "Model missing ❌")
            return false
        }

        val options = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(modelPath)
            .setMaxTokens(1024)
            .setTemperature(0.8f)
            .setTopK(40)
            .setResultListener { partialResult, done ->
                responseCallback?.invoke(partialResult ?: "", done)
            }
            .build()

        llmInference = LlmInference.createFromOptions(this, options)

        Log.d("GemmaChat", "Model initialized ✅")
        true

    } catch (e: Exception) {
        Log.e("GemmaChat", "Error initializing model", e)
        false
    }
}

    private fun generateResponse(prompt: String, onResponse: (String, Boolean) -> Unit) {
        val model = llmInference
        if (model == null) {
            onResponse("Model not initialized. Please ensure gemma.task is present in external files dir.", true)
            return
        }

        // Execute prompt processing on a secondary background thread to avoid freezing the UI thread
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            try {
                // Store the callback so the ResultListener can use it
                this@MainActivity.responseCallback = onResponse
                // In 0.10.14, generateResponseAsync only takes the prompt string
                model.generateResponseAsync(prompt)
            } catch (e: Exception) {
                Log.e("GemmaChat", "Error generating response", e)
                withContext(Dispatchers.Main) {
                    onResponse("Error: ${e.message}", true)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    initModel: () -> Boolean,
    generateResponse: (String, (String, Boolean) -> Unit) -> Unit
) {
    var modelReady by remember { mutableStateOf(false) }
    var messages by remember { mutableStateOf(listOf<Pair<String, String>>()) } // Pair of Sender to Message
    var inputText by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    var isModelLoading by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Gemma 2B Offline Chat") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.primary,
                )
            )
        }
    ) { paddingValues ->
        Column(modifier = Modifier.fillMaxSize().padding(paddingValues).padding(16.dp)) {
            if (!modelReady) {
                if (isModelLoading) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, modifier = Modifier.padding(bottom = 16.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Loading 2GB model... please wait")
                    }
                } else {
                    Button(
                        onClick = {
                            isModelLoading = true
                            coroutineScope.launch(Dispatchers.IO) {
                                val success = initModel()
                                withContext(Dispatchers.Main) {
                                    modelReady = success
                                    isModelLoading = false
                                }
                            }
                        },
                        modifier = Modifier.padding(bottom = 16.dp).fillMaxWidth()
                    ) {
                        Text("Load Gemma Model")
                    }
                }
            } else {
                Text(
                    text = "Model Ready",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(messages) { msg ->
                    val isUser = msg.first == "You"
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                        ),
                        modifier = Modifier.fillMaxWidth(if (isUser) 0.8f else 0.9f)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(text = msg.first, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(text = msg.second, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Ask Gemma something...") },
                    maxLines = 3
                )
                Button(
                    onClick = {
                        if (inputText.isNotBlank()) {
                            val prompt = inputText
                            // Add user message
                            messages = messages + ("You" to prompt)
                            // Add empty Gemma message to be streamed into
                            messages = messages + ("Gemma" to "")

                            inputText = ""
                            isLoading = true
                            
                            var currentResponse = ""
                            generateResponse(prompt) { partialResult, done ->
                                coroutineScope.launch(Dispatchers.Main) {
                                    currentResponse += partialResult
                                    // Update the last message in the list
                                    messages = messages.dropLast(1) + ("Gemma" to currentResponse)
                                    if (done) {
                                        isLoading = false
                                    }
                                }
                            }
                        }
                    },
                    enabled = inputText.isNotBlank()
                ) {
                    Text(if (isLoading) "..." else "Send")
                }
            }
        }
    }
}
