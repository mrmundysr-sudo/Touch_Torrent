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
class SearchModel(val manager: SearchManager) {
    var query by mutableStateOf("")
    var category by mutableStateOf(Category.All)
    var sort by mutableStateOf(SortBy.BEST)
    var loading by mutableStateOf(false)
    var outcome by mutableStateOf<SearchOutcome?>(null)
    var message by mutableStateOf("")

    fun sorted(list: List<Torrent>): List<Torrent> = when (sort) {
        SortBy.BEST -> list
        SortBy.SEEDERS -> list.sortedByDescending { it.seeders ?: -1 }
        SortBy.SIZE -> list.sortedByDescending { it.sizeBytes ?: -1L }
        SortBy.NAME -> list.sortedBy { it.name.lowercase() }
        SortBy.DATE -> list.sortedByDescending { it.uploadDateEpochSec ?: -1L }
    }
}

private const val PREF_PREFIX = "search_provider_"

fun enabledProviderIds(model: SearchModel, prefs: SharedPreferences): Set<String> =
    model.manager.providers.filter { prefs.getBoolean(PREF_PREFIX + it.id, it.enabledByDefault) }.map { it.id }.toSet()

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
) {
    val scope = rememberCoroutineScope()
    val rowMessage = remember { mutableStateMapOf<String, String>() }
    val enabled = remember {
        mutableStateMapOf<String, Boolean>().also { m ->
            model.manager.providers.forEach { m[it.id] = prefs.getBoolean(PREF_PREFIX + it.id, it.enabledByDefault) }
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
        Text("Providers")
        model.manager.providers.forEach { p ->
            Row {
                Checkbox(checked = enabled[p.id] ?: p.enabledByDefault, onCheckedChange = {
                    enabled[p.id] = it
                    prefs.edit().putBoolean(PREF_PREFIX + p.id, it).apply()
                })
                Text("${p.name} (${p.url})")
            }
        }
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
                model.message = "Searching..."
                try {
                    val o = model.manager.search(model.query.trim(), model.category, ids)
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
            model.sorted(o.results).forEach { t ->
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
                            scope.launch {
                                rowMessage[t.id] = "Working..."
                                rowMessage[t.id] = startDownload(t)
                            }
                        }) { Text("Download (all files)") }
                        Button(onClick = {
                            scope.launch {
                                rowMessage[t.id] = "Loading the file list..."
                                rowMessage[t.id] = chooseFiles(t)
                            }
                        }) { Text("Choose files") }
                    }
                    rowMessage[t.id]?.let { Text(it) }
                }
            }
        }
    }
}
