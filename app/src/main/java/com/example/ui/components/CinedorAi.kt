package com.example.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import android.content.Context
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import com.example.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.MediaItem
import com.example.ui.theme.CinetorRed
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import com.example.ui.theme.ThemeState
import com.example.data.model.isSeriesLike
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.material3.LocalTextStyle
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.border

/** One chat bubble. Cinedor Ai's bubbles can carry posters the viewer can tap. */
data class AiMessage(
    val fromUser: Boolean,
    val text: String,
    val items: List<MediaItem> = emptyList(),
    /** A poster photo the user sent (small preview for the bubble, and the JPEG as base64 for the AI). */
    val thumb: android.graphics.Bitmap? = null,
    val imageB64: String = ""
)

/**
 * Cinedor Ai: describe a movie or series in your own words (Bangla, Banglish or English) and it
 * finds it. The worker's AI turns the description into likely titles; the app then looks those
 * titles up in Cinedor's own catalog, so every suggestion is something you can actually watch.
 */
object CinedorAi {
    private const val DEFAULT_URL = "https://fragrant-dust-19c9.khanbhai19u.workers.dev/ai"

    /** True while the chat is on screen (the bottom navigation bar hides). */
    var isOpen by mutableStateOf(false)

    /** True while the chat was opened from the floating Cinedor button (it covers the whole app). */
    var overlayOpen by mutableStateOf(false)

    /** Catalog search, set by MainActivity (the screen itself has no view model). */
    var searcher: (suspend (String) -> List<MediaItem>)? = null

    /** What the viewer watched and saved (set by MainActivity), so the AI can suggest from it. */
    var tasteProvider: (() -> String)? = null

    data class Answer(val reply: String, val titles: List<String>, val keywords: List<String>)

    suspend fun ask(context: Context, history: List<AiMessage>): Answer = withContext(Dispatchers.IO) {
        val token = CinedorCloud.authToken(context)
            ?: throw IllegalStateException("সাইন-ইন হচ্ছে না। ইন্টারনেট চেক করুন। (Admin: Firebase এ Anonymous sign-in চালু আছে কিনা দেখুন)")
        val msgs = JSONArray()
        // The viewer's watch history and My List go first, so "suggest from my history" works.
        tasteProvider?.invoke()?.takeIf { it.isNotBlank() }?.let { taste ->
            msgs.put(
                JSONObject().put("role", "user").put(
                    "content",
                    "(Background about me, not a question. Use it when I ask for suggestions or about my history.) $taste"
                )
            )
            msgs.put(JSONObject().put("role", "assistant").put("content", "ঠিক আছে, আপনার দেখা আর সেভ করা মুভিগুলো মনে রাখলাম।"))
        }
        history.takeLast(8).forEach { m ->
            msgs.put(JSONObject().put("role", if (m.fromUser) "user" else "assistant").put("content", m.text))
        }
        val conn = (URL(DEFAULT_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 45000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            val payload = JSONObject().put("messages", msgs)
            // A poster photo: the AI reads the title on it and looks at the artwork.
            history.lastOrNull()?.takeIf { it.fromUser && it.imageB64.isNotBlank() }?.let {
                payload.put("image", "data:image/jpeg;base64," + it.imageB64)
            }
            conn.outputStream.use { it.write(payload.toString().toByteArray()) }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val j = runCatching { JSONObject(body) }.getOrNull() ?: throw IllegalStateException("Cinedor Ai is busy. Try again.")
            if (!j.optBoolean("ok")) throw IllegalStateException(j.optString("error").ifBlank { "Cinedor Ai is busy. Try again." })
            fun list(name: String) = j.optJSONArray(name)?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty()
            Answer(j.optString("reply"), list("titles"), list("keywords"))
        } finally {
            conn.disconnect()
        }
    }

    /** Reads a picture the user chose and shrinks it (max ~1024 px, JPEG) so it uploads fast. Returns preview + base64. */
    suspend fun loadPoster(context: Context, uri: android.net.Uri): Pair<android.graphics.Bitmap, String>? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
            val raw = context.contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return@runCatching null
            val scale = 1024f / maxOf(raw.width, raw.height)
            val bmp = if (scale < 1f) android.graphics.Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt(), (raw.height * scale).toInt(), true) else raw
            val out = java.io.ByteArrayOutputStream()
            bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, out)
            val thumbScale = 360f / maxOf(bmp.width, bmp.height)
            val thumb = if (thumbScale < 1f) android.graphics.Bitmap.createScaledBitmap(bmp, (bmp.width * thumbScale).toInt(), (bmp.height * thumbScale).toInt(), true) else bmp
            thumb to android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
        }.getOrNull()
    }

    /** Looks every suggested title up in the catalog; best match of each title first. */
    suspend fun findPosters(answer: Answer, search: suspend (String) -> List<MediaItem>): List<MediaItem> = coroutineScope {
        // Each title as named, plus its short form ("Title: Part Two" -> "Title"), without the year.
        val queries = (answer.titles + answer.keywords)
            .flatMap { t ->
                val clean = t.replace(Regex("\\s*\\(\\d{4}\\)\\s*$"), "").trim()
                listOf(clean, clean.substringBefore(":").substringBefore(" - ").trim())
            }
            .filter { it.length >= 2 }.distinct().take(10)
        val results = queries.map { q ->
            async { q to (kotlinx.coroutines.withTimeoutOrNull(12_000) { runCatching { search(q) }.getOrDefault(emptyList()) } ?: emptyList()) }
        }.awaitAll()
        fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9\\u0980-\\u09ff]+"), " ").trim()
        val out = LinkedHashMap<String, MediaItem>()
        // First pass: titles that really match what the AI named.
        results.forEach { (q, list) ->
            val nq = norm(q)
            list.firstOrNull { norm(it.title).contains(nq) || nq.contains(norm(it.title)) }?.let { out.putIfAbsent(it.source + it.id, it) }
        }
        // Then a few more results from each search.
        results.forEach { (_, list) -> list.take(3).forEach { out.putIfAbsent(it.source + it.id, it) } }
        out.values.take(12).toList()
    }
}

/** Chat kept while the app is open, so leaving and coming back keeps the conversation. */
internal val chatHistory = mutableStateListOf<AiMessage>()

/**
 * Full-screen Cinedor Ai chat: a bare header, the logo while nothing is asked yet, answers as plain text
 * with the best match as a wide card, and a slim message bar that sits above the keyboard.
 */
@Composable
fun CinedorAiScreen(
    onBack: () -> Unit,
    onSearch: suspend (String) -> List<MediaItem>,
    onOpenMedia: (MediaItem) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messages = chatHistory
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    androidx.activity.compose.BackHandler(onBack = onBack)
    // The bottom navigation bar hides while the chat is open.
    androidx.compose.runtime.DisposableEffect(Unit) {
        CinedorAi.isOpen = true
        onDispose { CinedorAi.isOpen = false }
    }
    LaunchedEffect(messages.size, busy) {
        val last = messages.size + (if (busy) 1 else 0) - 1
        if (last >= 0) listState.animateScrollToItem(last)
    }

    val sendRef = remember { androidx.compose.runtime.mutableStateOf<(String, android.graphics.Bitmap?, String) -> Unit>({ _, _, _ -> }) }
    // Send a poster or a photo/screenshot of a scene: the AI finds the movie.
    val pickPoster = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) scope.launch {
            val loaded = CinedorAi.loadPoster(context, uri)
            if (loaded == null) com.example.i18n.Toast.makeText(context, "ছবিটা খোলা যায়নি", com.example.i18n.Toast.LENGTH_SHORT).show()
            else sendRef.value(input, loaded.first, loaded.second)
        }
    }
    // Speak instead of typing: the phone's own speech recognizer opens, the words are sent as the question.
    val speak = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { r ->
        val said = r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!said.isNullOrBlank()) sendRef.value(said, null, "")
    }
    fun startVoice() {
        val intent = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
            putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "মুভির নাম বা গল্প বলুন…")
        }
        runCatching { speak.launch(intent) }.onFailure {
            com.example.i18n.Toast.makeText(context, "এই ফোনে ভয়েস টাইপ নেই (Google অ্যাপ লাগবে)", com.example.i18n.Toast.LENGTH_LONG).show()
        }
    }

    fun send(text: String, thumb: android.graphics.Bitmap? = null, imageB64: String = "") {
        val q = text.trim()
        if ((q.isEmpty() && imageB64.isBlank()) || busy) return
        messages.add(AiMessage(true, q.ifBlank { "📷 এই ছবিটা কোন মুভির?" }, thumb = thumb, imageB64 = imageB64))
        input = ""
        busy = true
        scope.launch {
            val reply = runCatching {
                val answer = kotlinx.coroutines.withTimeout(50_000) { CinedorAi.ask(context, messages.toList()) }
                // Poster lookup never holds the answer back for long.
                val posters = kotlinx.coroutines.withTimeoutOrNull(20_000) { CinedorAi.findPosters(answer, onSearch) }.orEmpty()
                val text2 = when {
                    posters.isNotEmpty() -> answer.reply.ifBlank { "এগুলো দেখুন 👇" }
                    answer.titles.isNotEmpty() -> answer.reply +
                        "\n\nএই নামগুলো পেয়েছি, কিন্তু এখন Cinedor এ নেই: " + answer.titles.joinToString(", ")
                    else -> answer.reply.ifBlank { "দুঃখিত, বুঝতে পারিনি। আরেকটু বিস্তারিত বলবেন?" }
                }
                AiMessage(false, text2.trim(), posters)
            }.getOrElse {
                val msg = if (it is kotlinx.coroutines.TimeoutCancellationException) "Cinedor Ai উত্তর দিতে দেরি করছে। একটু পরে আবার চেষ্টা করুন।"
                else if (it is java.io.IOException) com.example.data.remote.NetworkErrors.friendly(it)
                else it.message ?: "Cinedor Ai এখন ব্যস্ত। একটু পরে আবার চেষ্টা করুন।"
                AiMessage(false, "⚠️ $msg")
            }
            // The picture is only needed for the question it belongs to; drop it from memory afterwards.
            messages.indices.filter { messages[it].imageB64.isNotBlank() }.forEach { i -> messages[i] = messages[i].copy(imageB64 = "") }
            messages.add(reply)
            busy = false
        }
    }

    sendRef.value = { t, th, b -> send(t, th, b) }

    // Where the messages are: snow falls only there, fading out at the header and the message bar.
    val area = remember { androidx.compose.runtime.mutableStateOf(0f to 0f) }
    val snow by androidx.compose.animation.core.animateFloatAsState(if (messages.isEmpty()) 1f else 0.32f, label = "snow")
    Box(Modifier.fillMaxSize().glassBackground()) {
    // The winter look of the other pages, behind the messages and quieter once there is something to read.
    // The same Admin switch turns it off.
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = snow; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val (top, bottom) = area.value
                if (bottom > top) {
                    val fade = 28.dp.toPx()
                    drawRect(
                        Brush.verticalGradient(
                            (top / size.height) to Color.Transparent, ((top + fade) / size.height) to Color.Black,
                            ((bottom - fade) / size.height) to Color.Black, (bottom / size.height) to Color.Transparent
                        ),
                        blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                    )
                }
            }
    ) { WinterSnowOverlay(plain = true) }
    Column(
        Modifier
            .fillMaxSize()
            // Shrink above the keyboard (or the phone's navigation bar), never push the header away.
            .windowInsetsPadding(
                WindowInsets.ime.union(WindowInsets.navigationBars)
                    .only(androidx.compose.foundation.layout.WindowInsetsSides.Bottom)
            )
    ) {
        // Header: no box, just a thin line under it.
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 7.dp, end = 7.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                Icon(AiBack, contentDescription = "Back", tint = TextPrimary, modifier = Modifier.size(24.dp))
            }
            AiLogo(30.dp)
            Spacer(Modifier.width(10.dp))
            Text("Cinedor Ai", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, modifier = Modifier.weight(1f))
            if (messages.isNotEmpty()) {
                Box(Modifier.size(48.dp).clip(CircleShape).clickable(enabled = !busy) { messages.clear() }, contentAlignment = Alignment.Center) {
                    Icon(AiNew, contentDescription = "New chat", tint = TextPrimary, modifier = Modifier.size(23.dp))
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(0.7.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, TextPrimary.copy(alpha = 0.13f), Color.Transparent))))

        Box(
            Modifier.weight(1f).fillMaxWidth().clipToBounds()
                .onGloballyPositioned { val y = it.positionInRoot().y; area.value = y to y + it.size.height }
        ) {
            if (messages.isEmpty()) {
                Box(
                    Modifier.align(Alignment.Center).size(150.dp).testTag("ai_logo")
                        .border(1.2.dp, CinetorRed.copy(alpha = 0.55f), CircleShape).padding(13.dp)
                        .border(0.7.dp, TextPrimary.copy(alpha = 0.13f), CircleShape),
                    contentAlignment = Alignment.Center
                ) { AiLogo(72.dp) }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                // The mini player lies over the bottom of the list.
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = if (PipState.inAppMini) 84.dp else 14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                itemsIndexed(messages) { _, m -> AiBubble(m, onOpenMedia) }
                if (busy) item { TypingBubble() }
            }
        }

        // Message bar, above the keyboard and the phone's navigation
        val soft = TextPrimary.copy(alpha = 0.08f)
        val line = TextPrimary.copy(alpha = 0.13f)
        val field = RoundedCornerShape(25.dp)
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Box(
                Modifier.size(50.dp).clip(CircleShape).background(soft).border(0.7.dp, line, CircleShape)
                    .clickable(enabled = !busy) { pickPoster.launch("image/*") },
                contentAlignment = Alignment.Center
            ) { Icon(AiPlus, contentDescription = "Send a poster or a scene photo", tint = TextPrimary, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(8.dp))
            Row(
                Modifier.weight(1f).heightIn(min = 50.dp).clip(field).background(soft).border(0.8.dp, line, field).padding(start = 18.dp, end = 5.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                androidx.compose.foundation.text.BasicTextField(
                    value = input,
                    onValueChange = { input = it.take(2000) },  // room to tell a whole story
                    modifier = Modifier.weight(1f).align(Alignment.CenterVertically).testTag("ai_input"),
                    maxLines = 6,
                    textStyle = LocalTextStyle.current.copy(color = TextPrimary, fontSize = 15.sp, lineHeight = 21.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(CinetorRed),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send(input) }),
                    decorationBox = { inner ->
                        Box(Modifier.heightIn(min = 48.dp).padding(vertical = 9.dp), contentAlignment = Alignment.CenterStart) {
                            if (input.isEmpty()) Text("নাম, গল্প লিখুন বা বলুন…", color = TextPrimary.copy(alpha = 0.55f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            inner()
                        }
                    }
                )
                Spacer(Modifier.width(8.dp))
                // One button: speak while the field is empty, send once something is written.
                val written = input.isNotBlank()
                Box(
                    Modifier.padding(bottom = 5.dp).size(40.dp).clip(CircleShape).background(ThemeState.current.accent)
                        .clickable(enabled = !busy) { if (written) send(input) else startVoice() },
                    contentAlignment = Alignment.Center
                ) {
                    if (busy) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    else Icon(if (written) AiUp else AiMic, contentDescription = if (written) "Send" else "Speak", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
    }
}

private fun aiIcon(vararg paths: String, filled: Boolean = false): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
        val ink = androidx.compose.ui.graphics.SolidColor(Color.White)
        paths.forEach {
            addPath(
                androidx.compose.ui.graphics.vector.addPathNodes(it), fill = if (filled) ink else null, stroke = ink, strokeLineWidth = 1.7f,
                strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round, strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round
            )
        }
    }.build()
private val AiBack by lazy { aiIcon("M15 5 L8 12 L15 19") }
private val AiNew by lazy { aiIcon("M12 5 H7 A2.5 2.5 0 0 0 4.5 7.5 V17 A2.5 2.5 0 0 0 7 19.5 H16.5 A2.5 2.5 0 0 0 19 17 V12", "M18.2 4.2 A1.6 1.6 0 0 1 20.4 6.4 L12.6 14.2 L9.6 14.9 L10.3 11.9 Z") }
private val AiPlus by lazy { aiIcon("M12 5 V19", "M5 12 H19") }
private val AiMic by lazy { aiIcon("M12 3.5 A3 3 0 0 1 15 6.5 V11.5 A3 3 0 0 1 9 11.5 V6.5 A3 3 0 0 1 12 3.5 Z", "M5.8 11.5 A6.2 6.2 0 0 0 18.2 11.5", "M12 17.8 V20.5") }
private val AiUp by lazy { aiIcon("M12 19 V5.5", "M6 11.2 L12 5.2 L18 11.2") }
private val AiNext by lazy { aiIcon("M9.5 6 L15.5 12 L9.5 18") }
private val AiPlay by lazy { aiIcon("M8.5 5.8 L18 12 L8.5 18.2 Z", filled = true) }

@Composable
private fun AiLogo(size: androidx.compose.ui.unit.Dp) = androidx.compose.foundation.Image(
    painter = androidx.compose.ui.res.painterResource(com.example.R.drawable.cinedor_logo), contentDescription = null, modifier = Modifier.size(size)
)

private fun MediaItem.aiLine(): String = listOf(year, if (isSeriesLike) "Series" else "Movie").filter { it.isNotBlank() }.joinToString(" · ")

@Composable
private fun AiBubble(m: AiMessage, onOpenMedia: (MediaItem) -> Unit) {
    if (m.fromUser) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Column(
                Modifier.widthIn(max = 290.dp).clip(RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp))
                    .background(ThemeState.current.accent.copy(alpha = 0.34f)).padding(horizontal = 16.dp, vertical = 11.dp)
            ) {
                m.thumb?.let { bmp ->
                    androidx.compose.foundation.Image(
                        bitmap = bmp.asImageBitmap(), contentDescription = "Poster",
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.widthIn(max = 180.dp).height(220.dp).clip(RoundedCornerShape(14.dp))
                    )
                    Spacer(Modifier.height(8.dp))
                }
                androidx.compose.material3.Text(m.text, color = TextPrimary, fontSize = 15.sp, lineHeight = 21.sp)
            }
        }
        return
    }
    Column(Modifier.fillMaxWidth()) {
        if (m.text.isNotBlank()) Text(m.text, color = TextPrimary, fontSize = 15.5.sp, lineHeight = 24.sp)
        val found = remember(m) { m.items.distinctBy { it.source + it.id } }
        found.firstOrNull()?.let { best ->
            // The best match, wide; its Play opens the title and the video starts.
            Box(
                Modifier.padding(top = 14.dp).fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(22.dp))
                    .background(TextPrimary.copy(alpha = 0.08f)).clickable { onOpenMedia(best) }.testTag("ai_best")
            ) {
                val wide = best.backdropUrl.isNotBlank() && best.backdropUrl != best.posterUrl
                coil.compose.AsyncImage(
                    model = if (wide) best.backdropUrl else best.posterUrl, contentDescription = best.title,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    // Only a tall poster: its upper part, where the faces are.
                    alignment = if (wide) Alignment.Center else androidx.compose.ui.BiasAlignment(0f, -0.35f),
                    modifier = Modifier.fillMaxSize()
                )
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))))
                Row(Modifier.align(Alignment.BottomStart).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        androidx.compose.material3.Text(best.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(best.aiLine(), color = Color.White.copy(alpha = 0.72f), fontSize = 12.5.sp)
                    }
                    Box(Modifier.size(44.dp).clip(CircleShape).background(ThemeState.current.accent), contentAlignment = Alignment.Center) {
                        Icon(AiPlay, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(21.dp))
                    }
                }
            }
        }
        found.drop(1).forEach { item ->
            Row(
                Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onOpenMedia(item) }.padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FastPosterImage(url = item.posterUrl, contentDescription = null, thumbWidth = 160, modifier = Modifier.size(50.dp, 70.dp).clip(RoundedCornerShape(12.dp)))
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    androidx.compose.material3.Text(item.title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(item.aiLine(), color = TextPrimary.copy(alpha = 0.6f), fontSize = 12.5.sp)
                }
                Icon(AiNext, contentDescription = null, tint = TextPrimary.copy(alpha = 0.5f), modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Three bouncing dots while Cinedor Ai thinks. */
@Composable
private fun TypingBubble() {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "typing")
    Row(verticalAlignment = Alignment.CenterVertically) {
        AiLogo(24.dp)
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(3) { i ->
                val y by t.animateFloat(
                    initialValue = 0f, targetValue = 1f,
                    animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                        androidx.compose.animation.core.keyframes {
                            durationMillis = 900
                            0f at (i * 150)
                            1f at (i * 150 + 200)
                            0f at (i * 150 + 400)
                        }
                    ),
                    label = "dot$i"
                )
                Box(Modifier.padding(bottom = (y * 6).dp).size(8.dp).clip(CircleShape).background(CinetorRed.copy(alpha = 0.55f + y * 0.45f)))
            }
        }
    }
}
