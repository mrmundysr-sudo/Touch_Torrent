package com.mundymorning.touchtorrent.search

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

enum class SortBy(val label: String) {
    BEST("Best match"), SEEDERS("Seeders"), SIZE("Size"), NAME("Name"), DATE("Newest"),
}

/** Search state that survives switching tabs. */
class SearchModel(val manager: SearchManager, private val prefs: SharedPreferences) {
    /** Sources the user added; saved as soon as they change. */
    var userSources by mutableStateOf(SourceStore.decode(prefs.getString(SOURCES_KEY, null)))
        private set
    val providers: List<SearchProvider> get() = manager.providers(userSources)

    /** Returns an error message, or null when the source was added. */
    fun addSource(name: String, type: SourceType, url: String, apiKey: String, allowInsecure: Boolean): String? {
        SourceStore.validate(name, url, allowInsecure)?.let { return it }
        if (userSources.size >= SourceStore.MAX_SOURCES) return "You can add at most ${SourceStore.MAX_SOURCES} sources."
        val next = userSources + UserSource(SourceStore.newId(), name.trim(), type, url.trim(), apiKey.trim(), allowInsecure && UrlRules.needsInsecureConsent(url))
        userSources = next
        prefs.edit().putString(SOURCES_KEY, SourceStore.encode(next)).apply()
        return null
    }

    fun removeSource(id: String) {
        val next = userSources.filterNot { it.id == id }
        userSources = next
        prefs.edit().putString(SOURCES_KEY, SourceStore.encode(next)).remove(PREF_PREFIX + id).apply()
    }

    var query by mutableStateOf("")
    var category by mutableStateOf(Category.All)
    var sort by mutableStateOf(SortBy.BEST)
    var loading by mutableStateOf(false)
    var outcome by mutableStateOf<SearchOutcome?>(null)
    var message by mutableStateOf("")

    /** How many results are shown; "Show more" adds another page. */
    var shown by mutableStateOf(PAGE_SIZE)

    fun sorted(list: List<Torrent>): List<Torrent> = when (sort) {
        SortBy.BEST -> list
        SortBy.SEEDERS -> list.sortedByDescending { it.seeders ?: -1 }
        SortBy.SIZE -> list.sortedByDescending { it.sizeBytes ?: -1L }
        SortBy.NAME -> list.sortedBy { it.name.lowercase() }
        SortBy.DATE -> list.sortedByDescending { it.uploadDateEpochSec ?: -1L }
    }
}

private const val PREF_PREFIX = "search_provider_"
private const val PAGE_SIZE = 50

/** Downloads of everything in a result at or above this size ask for confirmation first (5 GB). */
private const val BIG_DOWNLOAD_BYTES = 5L * 1024 * 1024 * 1024
private const val SOURCES_KEY = "search_user_sources"

fun enabledProviderIds(model: SearchModel, prefs: SharedPreferences): Set<String> =
    model.providers.filter { prefs.getBoolean(PREF_PREFIX + it.id, it.enabledByDefault) }.map { it.id }.toSet()

/**
 * Search tab: query, category, provider on/off, sorting, and per-result actions.
 * [startDownload] downloads all files of a result; [chooseFiles] opens its file list on the Transfers tab.
 * Both return a message to show. Searching itself is not held back by the wifi-only rule (only transfers are).
 */
@Composable
fun SearchScreen(
    model: SearchModel,
    prefs: SharedPreferences,
    startDownload: suspend (Torrent) -> String,
    chooseFiles: suspend (Torrent) -> String,
    /** Free space where downloads are saved, in bytes, or -1 if unknown. */
    freeBytes: () -> Long = { -1L },
) {
    val scope = rememberCoroutineScope()
    val rowMessage = remember { mutableStateMapOf<String, String>() }
    var confirm by remember { mutableStateOf<Torrent?>(null) }
    val startNow: (Torrent) -> Unit = { x ->
        scope.launch {
            rowMessage[x.id] = "Working..."
            rowMessage[x.id] = startDownload(x)
        }
    }
    val enabled = remember {
        mutableStateMapOf<String, Boolean>().also { m ->
            model.providers.forEach { m[it.id] = prefs.getBoolean(PREF_PREFIX + it.id, it.enabledByDefault) }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Text("Search")
        OutlinedTextField(
            value = model.query,
            onValueChange = { model.query = it },
            label = { Text("What do you want to find?") },
            modifier = Modifier.fillMaxWidth(),
        )
        Text("Category: ${model.category}")
        Column {
            Category.values().toList().chunked(3).forEach { row ->
                Row {
                    row.forEach { c ->
                        Button(onClick = { model.category = c }) { Text(if (model.category == c) "● $c" else "$c") }
                    }
                }
            }
        }
        Text("Sources")
        model.providers.forEach { p ->
            Row {
                Checkbox(checked = enabled[p.id] ?: p.enabledByDefault, onCheckedChange = {
                    enabled[p.id] = it
                    prefs.edit().putBoolean(PREF_PREFIX + p.id, it).apply()
                })
                Text("${p.name} (${p.url})")
            }
            if (p.canRefresh) {
                Button(onClick = {
                    scope.launch {
                        rowMessage["refresh:" + p.id] = "Updating the catalog..."
                        rowMessage["refresh:" + p.id] = try {
                            p.refresh()
                        } catch (e: Exception) {
                            "Update failed: ${e.message}"
                        }
                    }
                }) { Text("Update ${p.name} now") }
                rowMessage["refresh:" + p.id]?.let { Text(it) }
            }
            if (p.id.startsWith(SourceStore.USER_ID_PREFIX)) {
                Button(onClick = {
                    model.removeSource(p.id)
                    enabled.remove(p.id)
                }) { Text("Remove ${p.name}") }
            }
        }
        var showAdd by remember { mutableStateOf(false) }
        var addName by remember { mutableStateOf("") }
        var addUrl by remember { mutableStateOf("") }
        var addKey by remember { mutableStateOf("") }
        var addType by remember { mutableStateOf(SourceType.Torznab) }
        var addInsecure by remember { mutableStateOf(false) }
        var addMessage by remember { mutableStateOf("") }
        Button(onClick = { showAdd = !showAdd }) { Text(if (showAdd) "Close" else "Add a source") }
        if (showAdd) {
            Text("Only add sources for content you have the right to download. You are responsible for the sources you add.")
            Row {
                SourceType.values().forEach { t ->
                    Button(onClick = { addType = t }) { Text(if (addType == t) "● ${t.label}" else t.label) }
                }
            }
            OutlinedTextField(
                value = addName,
                onValueChange = { addName = it },
                label = { Text("Name") },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = addUrl,
                onValueChange = { addUrl = it },
                label = { Text(if (addType == SourceType.Torznab) "Torznab address" else "Feed address (use {q} for the search words)") },
                modifier = Modifier.fillMaxWidth(),
            )
            if (addType == SourceType.Torznab) {
                OutlinedTextField(
                    value = addKey,
                    onValueChange = { addKey = it },
                    label = { Text("API key (if the source needs one)") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (UrlRules.needsInsecureConsent(addUrl)) {
                Text(
                    "Warning: this address is not encrypted (http://). Anyone on the same network, such as public wifi " +
                        "or your mobile carrier, could read your searches, the results and any API key you enter. " +
                        "Do not use a key or password that you also use anywhere else.",
                )
                Row {
                    Checkbox(checked = addInsecure, onCheckedChange = { addInsecure = it })
                    Text("I understand and accept this risk for this source")
                }
            }
            Button(onClick = {
                val err = model.addSource(addName, addType, addUrl, if (addType == SourceType.Torznab) addKey else "", addInsecure)
                if (err == null) {
                    addName = ""
                    addUrl = ""
                    addKey = ""
                    addInsecure = false
                    addMessage = "Source added."
                    showAdd = false
                } else {
                    addMessage = err
                }
            }) { Text("Save source") }
        }
        if (addMessage.isNotEmpty()) Text(addMessage)
        Button(enabled = !model.loading, onClick = {
            val ids = enabledProviderIds(model, prefs)
            if (model.query.isBlank()) {
                model.message = "Type something to search for."
                return@Button
            }
            if (ids.isEmpty()) {
                model.message = "No provider is turned on. Tick at least one above."
                return@Button
            }
            scope.launch {
                model.loading = true
                model.shown = PAGE_SIZE
                model.message = "Searching..."
                try {
                    val o = model.manager.search(model.query.trim(), model.category, model.providers, ids)
                    model.outcome = o
                    model.message = "${o.results.size} result(s) from ${o.searched.joinToString()}."
                } catch (e: Exception) {
                    model.message = "Search failed: ${e.message}"
                }
                model.loading = false
            }
        }) { Text(if (model.loading) "Searching..." else "Search") }
        if (model.message.isNotEmpty()) Text(model.message)
        val o = model.outcome
        if (o != null) {
            o.errors.forEach { (name, err) -> Text("$name failed: $err") }
            Text("Sort by")
            Row {
                SortBy.values().take(3).forEach { s ->
                    Button(onClick = { model.sort = s }) { Text(if (model.sort == s) "● ${s.label}" else s.label) }
                }
            }
            Row {
                SortBy.values().drop(3).forEach { s ->
                    Button(onClick = { model.sort = s }) { Text(if (model.sort == s) "● ${s.label}" else s.label) }
                }
            }
            val allSorted = model.sorted(o.results)
            allSorted.take(model.shown).forEach { t ->
                Column(Modifier.padding(vertical = 8.dp)) {
                    Text(t.name)
                    Text(
                        "${formatSize(t.sizeBytes)} · ${t.providerName}" +
                            (t.category?.let { " · $it" } ?: "") +
                            (t.seeders?.let { " · $it seeders" } ?: ""),
                    )
                    t.note?.let { Text(it) }
                    Row {
                        Button(onClick = {
                            val s = t.sizeBytes
                            if (s != null && s >= BIG_DOWNLOAD_BYTES) confirm = t else startNow(t)
                        }) { Text("Download (all files)") }
                        Button(onClick = {
                            scope.launch {
                                rowMessage[t.id] = "Loading the file list..."
                                rowMessage[t.id] = chooseFiles(t)
                            }
                        }) { Text("Choose files") }
                    }
                    rowMessage[t.id]?.let { Text(it) }
                    if (confirm?.id == t.id) {
                        val size = t.sizeBytes ?: 0L
                        val free = freeBytes()
                        val fits = free < 0 || size <= free
                        Text(
                            "This download is ${formatSize(size)}" +
                                (if (free >= 0) " and this phone has ${formatSize(free)} free." else ".") +
                                (if (fits) " Download everything?" else " It will not fit. Free up space or use Choose files to pick part of it."),
                        )
                        Row {
                            if (fits) {
                                Button(onClick = {
                                    confirm = null
                                    startNow(t)
                                }) { Text("Download anyway") }
                            }
                            Button(onClick = { confirm = null }) { Text("Cancel") }
                        }
                    }
                }
            }
            if (allSorted.size > model.shown) {
                Button(onClick = { model.shown += PAGE_SIZE }) { Text("Show more (${allSorted.size - model.shown} more)") }
            }
        }
    }
}
