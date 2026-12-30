package io.github.otnansirk.nontoon.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.otnansirk.nontoon.data.HistoryStore
import io.github.otnansirk.nontoon.data.NontoonError
import io.github.otnansirk.nontoon.data.PageToken
import io.github.otnansirk.nontoon.data.VideoItem
import io.github.otnansirk.nontoon.data.VideoRepository
import io.github.otnansirk.nontoon.ui.Icons
import io.github.otnansirk.nontoon.ui.components.IconAction
import io.github.otnansirk.nontoon.ui.components.MessageState
import io.github.otnansirk.nontoon.ui.components.asNontoon
import io.github.otnansirk.nontoon.ui.components.userText
import io.github.otnansirk.nontoon.ui.theme.Obsidian
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SearchScreen(
    initialQuery: String?,
    history: HistoryStore,
    onBack: () -> Unit,
    onOpen: (VideoItem) -> Unit,
    onQueryChanged: (String) -> Unit,
) {
    var field by remember { mutableStateOf(TextFieldValue(initialQuery.orEmpty(), TextRange(initialQuery.orEmpty().length))) }
    var submitted by rememberSaveable { mutableStateOf(initialQuery) }
    var editing by remember { mutableStateOf(initialQuery == null) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var results by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
    var next by remember { mutableStateOf<PageToken?>(null) }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<NontoonError?>(null) }
    var attempt by remember { mutableStateOf(0) }
    val pastSearches by history.searches.collectAsState()
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    // Voice search through the system speech recognizer (no own speech engine, no mic permission needed)
    val context = androidx.compose.ui.platform.LocalContext.current
    val voiceIntent = remember {
        android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Search videos")
    }
    val canVoice = remember { context.packageManager.queryIntentActivities(voiceIntent, 0).isNotEmpty() }
    val keyboard = LocalSoftwareKeyboardController.current

    fun submit(q: String) {
        val query = q.trim()
        if (query.isEmpty()) return
        field = TextFieldValue(query, TextRange(query.length))
        editing = false
        keyboard?.hide()
        submitted = query
        onQueryChanged(query)
        scope.launch { history.addSearch(query) }
    }
    val voice = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { r ->
        val q = r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!q.isNullOrBlank()) { field = TextFieldValue(q, TextRange(q.length)); submit(q) }
    }

    // Run the search whenever the submitted query changes
    LaunchedEffect(submitted, attempt) {
        val q = submitted ?: return@LaunchedEffect
        loading = true; error = null; results = emptyList(); next = null
        runCatching { VideoRepository.search(q) }
            .onSuccess { results = it.items.distinctBy { v -> v.url }; next = it.next }
            .onFailure { error = it.asNontoon() }
        loading = false
    }

    // Suggestions while typing (debounced)
    LaunchedEffect(field.text, editing) {
        if (!editing) return@LaunchedEffect
        val q = field.text.trim()
        if (q.isEmpty()) { suggestions = emptyList(); return@LaunchedEffect }
        delay(250)
        suggestions = runCatching { VideoRepository.suggestions(q) }.getOrDefault(emptyList())
    }

    LaunchedEffect(editing) { if (editing) runCatching { focus.requestFocus() } }

    fun loadMore() {
        val token = next ?: return
        if (loadingMore) return
        loadingMore = true
        scope.launch {
            runCatching { VideoRepository.searchMore(token) }.onSuccess { page ->
                val seen = results.map { it.url }.toHashSet()
                results = results + page.items.filter { seen.add(it.url) }
                next = page.next
            }
            loadingMore = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconAction(Icons.Back, "Back", onBack)
            Row(
                Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Obsidian.Panel)
                    .padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f)) {
                    if (field.text.isEmpty()) Text("Search videos", fontSize = 15.sp, color = Obsidian.TextDim)
                    BasicTextField(
                        value = field,
                        onValueChange = { field = it; editing = true },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 15.sp, color = Obsidian.Text),
                        cursorBrush = SolidColor(Obsidian.Selected),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit(field.text) }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus)
                    )
                }
                if (field.text.isNotEmpty()) {
                    IconAction(Icons.Close, "Clear", { field = TextFieldValue(""); editing = true }, tint = Obsidian.TextMuted)
                }
            }
            if (field.text.isEmpty() && canVoice) IconAction(Icons.Mic, "Voice search", {
                runCatching { voice.launch(voiceIntent) }
            })
            else IconAction(Icons.Search, "Search", { submit(field.text) })
        }

        if (editing) {
            val q = field.text.trim()
            val past = pastSearches.filter { q.isEmpty() || it.contains(q, ignoreCase = true) }.take(if (q.isEmpty()) 10 else 3)
            val remote = suggestions.filter { s -> past.none { it.equals(s, ignoreCase = true) } }
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
                items(past, key = { "p:$it" }) { s ->
                    SuggestionRow(s, Icons.History, onClick = { submit(s) }, onFill = { field = TextFieldValue(s, TextRange(s.length)) })
                }
                items(remote, key = { "r:$it" }) { s ->
                    SuggestionRow(s, Icons.Search, onClick = { submit(s) }, onFill = { field = TextFieldValue("$s ", TextRange(s.length + 1)) })
                }
            }
        } else {
            when {
                loading -> Loading()
                error != null -> {
                    val (t, b) = error!!.userText()
                    MessageState(t, b, "Try again", { attempt++ })
                }
                results.isEmpty() -> MessageState("No results", "Try different words.")
                else -> VideoGrid(results, onOpen, onNearEnd = ::loadMore, footer = {
                    if (loadingMore) Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(24.dp), color = Obsidian.Progress, strokeWidth = 2.dp)
                    }
                })
            }
        }
    }
}

@Composable
private fun SuggestionRow(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, onFill: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, null, tint = Obsidian.TextMuted, modifier = Modifier.size(18.dp))
        Text(text, fontSize = 14.sp, color = Obsidian.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).widthIn(max = 800.dp))
        IconAction(Icons.ArrowUpLeft, "Use", onFill, tint = Obsidian.TextDim)
    }
}
