package com.sora.milo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Executors

private data class ChatLine(val text: String, val fromUser: Boolean)

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var onSpeech: ((String) -> Unit)? = null
    private var onSpeechState: ((Boolean) -> Unit)? = null
    private val askPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startListeningInternal() else onSpeechState?.invoke(false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        if (SpeechRecognizer.isRecognitionAvailable(this)) speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        setContent { MiloScreen(this) }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) tts?.language = Locale("ms", "MY")
    }

    fun speak(text: String) {
        tts?.language = Locale("ms", "MY")
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "milo_reply")
    }

    fun listen(result: (String) -> Unit, state: (Boolean) -> Unit) {
        onSpeech = result; onSpeechState = state
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startListeningInternal()
        else askPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun startListeningInternal() {
        val recognizer = speechRecognizer ?: run { onSpeechState?.invoke(false); return }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ms-MY")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ms-MY")
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { onSpeechState?.invoke(true) }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { onSpeechState?.invoke(false) }
            override fun onError(error: Int) { onSpeechState?.invoke(false) }
            override fun onResults(results: Bundle?) {
                onSpeechState?.invoke(false)
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { onSpeech?.invoke(it) }
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        recognizer.startListening(intent)
    }

    override fun onDestroy() {
        speechRecognizer?.destroy(); tts?.stop(); tts?.shutdown(); super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MiloScreen(activity: MainActivity) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("milo_settings", 0) }
    var apiKey by remember { mutableStateOf(prefs.getString("gemini_key", "") ?: "") }
    var showSettings by remember { mutableStateOf(apiKey.isBlank()) }
    var draftKey by remember { mutableStateOf(apiKey) }
    var input by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    var thinking by remember { mutableStateOf(false) }
    val messages = remember { mutableStateListOf<ChatLine>() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex) }

    fun sendMessage(raw: String) {
        val text = raw.trim()
        if (text.isEmpty() || thinking) return
        if (apiKey.isBlank()) { draftKey = apiKey; showSettings = true; return }
        messages.add(ChatLine(text, true)); input = ""; thinking = true
        scope.launch {
            val answer = withContext(Dispatchers.IO) { GeminiClient.reply(apiKey, messages.toList()) }
            messages.add(ChatLine(answer, false)); thinking = false
            if (!answer.startsWith("MILO connection error:")) activity.speak(answer)
        }
    }

    Scaffold(containerColor = Color(0xFFF5F4EF), topBar = {
        TopAppBar(
            title = { Column { Text("MILO", fontWeight = FontWeight.Black, letterSpacing = 2.sp); Text("YOUR AI COMPANION", fontSize = 9.sp, letterSpacing = 2.sp, color = Color.Gray) } },
            actions = { IconButton(onClick = { draftKey = apiKey; showSettings = true }) { Icon(Icons.Default.Settings, "Settings") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFFF5F4EF))
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp)) {
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().height(226.dp), contentAlignment = Alignment.Center) {
                RobotFace(listening, thinking)
                Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(when { listening -> "LISTENING"; thinking -> "THINKING"; else -> "READY WHEN YOU ARE" }, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold, color = Color(0xFF6B7780))
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), state = listState, verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                if (messages.isEmpty()) item {
                    Column(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Hey! I'm MILO.", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF202A31))
                        Spacer(Modifier.height(5.dp)); Text("Talk to me in Bahasa Melayu.", color = Color(0xFF68747C), fontSize = 13.sp)
                    }
                }
                items(messages) { line ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (line.fromUser) Arrangement.End else Arrangement.Start) {
                        Surface(color = if (line.fromUser) Color(0xFF202A31) else Color.White, shape = RoundedCornerShape(18.dp), shadowElevation = 1.dp, modifier = Modifier.widthIn(max = 310.dp)) {
                            Text(line.text, Modifier.padding(horizontal = 15.dp, vertical = 11.dp), color = if (line.fromUser) Color.White else Color(0xFF202A31), fontSize = 14.sp, lineHeight = 21.sp)
                        }
                    }
                }
                if (thinking) item { Text("MILO is thinking…", color = Color.Gray, fontSize = 12.sp) }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(Modifier.weight(1f).heightIn(min = 52.dp), shape = RoundedCornerShape(28.dp), color = Color.White, shadowElevation = 1.dp) {
                    Row(Modifier.padding(horizontal = 17.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicTextField(value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f), textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, color = Color(0xFF202A31)), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text), decorationBox = { inner -> if (input.isEmpty()) Text("Message MILO…", color = Color.Gray, fontSize = 14.sp); inner() })
                        IconButton(onClick = { sendMessage(input) }, enabled = input.isNotBlank() && !thinking, modifier = Modifier.size(30.dp)) { Icon(Icons.Default.Send, "Send", tint = Color(0xFF202A31)) }
                    }
                }
                FilledIconButton(onClick = { activity.listen({ recognized -> input = recognized; sendMessage(recognized) }, { listening = it }) }, enabled = !thinking, modifier = Modifier.size(54.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = if (listening) Color(0xFFDFB321) else Color(0xFF202A31))) {
                    Icon(if (listening) Icons.Default.Stop else Icons.Default.Mic, if (listening) "Stop listening" else "Speak", tint = Color.White)
                }
            }
        }
    }

    if (showSettings) AlertDialog(
        onDismissRequest = { if (apiKey.isNotBlank()) showSettings = false },
        title = { Text("Gemini API key") },
        text = { Column {
            Text("Add your personal key from Google AI Studio. It is stored on this phone and is not included in the GitHub project.", fontSize = 13.sp, lineHeight = 19.sp)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(value = draftKey, onValueChange = { draftKey = it }, label = { Text("API key") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            Spacer(Modifier.height(6.dp)); Text("Get a key: aistudio.google.com/app/apikey", fontSize = 11.sp, color = Color(0xFF64727A))
        } },
        confirmButton = { TextButton(onClick = { apiKey = draftKey.trim(); prefs.edit().putString("gemini_key", apiKey).apply(); showSettings = false }) { Text("Save") } },
        dismissButton = { if (apiKey.isNotBlank()) TextButton(onClick = { showSettings = false }) { Text("Cancel") } }
    )
}

@Composable
private fun RobotFace(listening: Boolean, thinking: Boolean) {
    val infinite = rememberInfiniteTransition(label = "robot")
    val pulse by infinite.animateFloat(initialValue = 0.94f, targetValue = 1.04f, animationSpec = infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    val eyeGlow by infinite.animateFloat(initialValue = 0.55f, targetValue = 1f, animationSpec = infiniteRepeatable(tween(if (thinking) 350 else 1000), RepeatMode.Reverse), label = "glow")
    Canvas(Modifier.size(width = 220.dp, height = 205.dp)) {
        val cx = size.width / 2f
        val bodyW = size.width * .78f
        val bodyH = size.height * .80f
        val top = size.height * .10f
        // antenna
        drawLine(Color(0xFFB98A12), Offset(cx, top + 8), Offset(cx, top - 4), 6f)
        drawCircle(Color(0xFF3D9FF5), 7f, Offset(cx, top - 7), alpha = eyeGlow)
        // arms
        drawRoundRect(Color(0xFFE0AE1C), Offset(cx - bodyW * .57f, top + bodyH * .37f), Size(bodyW * .18f, bodyH * .43f), androidx.compose.ui.geometry.CornerRadius(22f))
        drawRoundRect(Color(0xFFE0AE1C), Offset(cx + bodyW * .39f, top + bodyH * .37f), Size(bodyW * .18f, bodyH * .43f), androidx.compose.ui.geometry.CornerRadius(22f))
        // body
        drawRoundRect(brush = Brush.verticalGradient(listOf(Color(0xFFFFD84C), Color(0xFFE5AD1B))), topLeft = Offset(cx - bodyW / 2, top), size = Size(bodyW, bodyH), cornerRadius = androidx.compose.ui.geometry.CornerRadius(48f))
        // feet
        drawRoundRect(Color(0xFFBE8C16), Offset(cx - 45f, top + bodyH - 2), Size(31f, 20f), androidx.compose.ui.geometry.CornerRadius(9f))
        drawRoundRect(Color(0xFFBE8C16), Offset(cx + 14f, top + bodyH - 2), Size(31f, 20f), androidx.compose.ui.geometry.CornerRadius(9f))
        // face glass
        val face = androidx.compose.ui.geometry.Rect(cx - bodyW * .39f, top + bodyH * .18f, cx + bodyW * .39f, top + bodyH * .67f)
        drawRoundRect(Color(0xFF101D2B), face.topLeft, face.size, androidx.compose.ui.geometry.CornerRadius(36f))
        val eyeY = top + bodyH * .42f
        val eyeW = if (listening) 12f else 10f
        val eyeH = if (thinking) 25f else 32f
        val eyeColor = Color(0xFF54C8FF).copy(alpha = eyeGlow)
        drawRoundRect(eyeColor, Offset(cx - 43f, eyeY - eyeH / 2), Size(eyeW, eyeH), androidx.compose.ui.geometry.CornerRadius(12f))
        drawRoundRect(eyeColor, Offset(cx + 33f, eyeY - eyeH / 2), Size(eyeW, eyeH), androidx.compose.ui.geometry.CornerRadius(12f))
        if (!thinking) {
            drawArc(Color(0xFF54C8FF), 15f, 150f, false, Offset(cx - 19f, eyeY + 14f), Size(38f, 13f), style = Stroke(3f), alpha = .75f)
        } else {
            drawCircle(Color(0xFF54C8FF), 3f, Offset(cx, eyeY + 27f))
        }
        // cheek lights
        drawCircle(Color(0xFFFFF0B0).copy(alpha = .8f), 3f, Offset(cx - bodyW * .36f, top + bodyH * .58f))
        drawCircle(Color(0xFFFFF0B0).copy(alpha = .8f), 3f, Offset(cx + bodyW * .36f, top + bodyH * .58f))
    }
}

private object GeminiClient {
    fun reply(key: String, history: List<ChatLine>): String {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/interactions")
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20000
                readTimeout = 90000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("x-goog-api-key", key.trim())
            }

            val systemPrompt = """
                You are MILO, a capable, warm, intelligent AI companion.
                Reply in natural, standard Bahasa Melayu Malaysia unless the user explicitly asks for another language.
                Understand Malaysian Malay. Avoid awkward slang, fake dialect, and unnecessary English mixing.
                Be accurate, thoughtful and useful. Give enough detail to answer properly, but do not ramble.
                Never repeat the same generic phrases. Do not end every answer by asking what else you can help with.
                If unsure, say so honestly. Keep the conversation context.
            """.trimIndent()

            val transcript = buildString {
                append(systemPrompt)
                append("\n\nConversation:\n")
                history.takeLast(20).forEach { line ->
                    append(if (line.fromUser) "User: " else "MILO: ")
                    append(line.text)
                    append('\n')
                }
                append("\nMILO:")
            }

            val inputContent = JSONArray().put(
                JSONObject()
                    .put("type", "text")
                    .put("text", transcript)
            )
            val inputSteps = JSONArray().put(
                JSONObject()
                    .put("type", "user_input")
                    .put("content", inputContent)
            )
            val body = JSONObject()
                .put("model", "gemini-3.8-flash")
                .put("input", inputSteps)

            val output = connection.outputStream
            output.write(body.toString().toByteArray(Charsets.UTF_8))
            output.flush()
            output.close()

            val code = connection.responseCode
            val responseStream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }
            val response = responseStream?.bufferedReader()?.use { it.readText() }.orEmpty()

            if (code !in 200..299) {
                val detail = runCatching {
                    JSONObject(response).getJSONObject("error").optString("message")
                }.getOrDefault("")
                "MILO connection error (HTTP $code): ${detail.ifBlank { response.ifBlank { "Please check your API key and internet connection." } }}"
            } else {
                val json = JSONObject(response)
                val steps = json.optJSONArray("steps")
                val answer = StringBuilder()
                if (steps != null) {
                    for (i in 0 until steps.length()) {
                        val step = steps.optJSONObject(i) ?: continue
                        if (step.optString("type") != "model_output") continue
                        val content = step.optJSONArray("content") ?: continue
                        for (j in 0 until content.length()) {
                            val item = content.optJSONObject(j) ?: continue
                            if (item.optString("type") == "text") {
                                answer.append(item.optString("text"))
                            }
                        }
                    }
                }
                answer.toString().trim().ifBlank {
                    "MILO received an empty response. Please try again."
                }
            }
        } catch (e: Exception) {
            "MILO connection error: ${e.localizedMessage ?: "Please check your internet connection and API key."}"
        } finally {
            connection?.disconnect()
        }
    }
}
