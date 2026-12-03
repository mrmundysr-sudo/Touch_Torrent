package com.mundymorning.touchtorrent.search

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

@Composable
fun AddSourcePanel(model: SearchModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(SourceType.Website) }
    var advanced by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf("") }
    var definition by remember { mutableStateOf<WebsiteDefinition?>(null) }
    var testQuery by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<List<Torrent>?>(null) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var insecure by remember { mutableStateOf(false) }

    fun load(raw: String) {
        definition = null
        preview = null
        try {
            definition = WebsiteDefinition.parse(raw)
            message = "Definition loaded. Review the website below, then test a search before saving."
        } catch (e: Exception) { message = e.message ?: "Could not read this definition." }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                val raw = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use {
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(4096)
                        while (out.size() <= WebsiteDefinition.MAX_BYTES) {
                            val n = it.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                        }
                        val bytes = out.toByteArray()
                        require(bytes.size <= WebsiteDefinition.MAX_BYTES) { "Source file is too large (maximum 64 KB)." }
                        String(bytes, Charsets.UTF_8)
                    } ?: error("Could not open this file.")
                }
                load(raw)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { definition = null; preview = null; message = e.message ?: "Could not open file." }
            finally { busy = false }
        }
    }
    Button(enabled = !busy, onClick = { open = !open }) { Text(if (open) "Close source setup" else "Add a source") }
    if (open) Column {
        Text("Only add sources for content you have the right to download. You are responsible for the sources you add.")
        Button(enabled = !busy, onClick = { mode = SourceType.Website; message = "" }) { Text("Website source — on this phone") }
        Button(enabled = !busy, onClick = { mode = SourceType.Rss; message = "" }) { Text("RSS/Atom feed") }
        Button(enabled = !busy, onClick = { advanced = !advanced }) { Text("Advanced connections") }
        if (advanced) {
            Text("Jackett / Prowlarr requires a running server you can reach. It is optional.")
            Button(enabled = !busy, onClick = { mode = SourceType.Torznab; message = "" }) { Text("Jackett / Prowlarr (Torznab)") }
        }
        if (mode == SourceType.Website) {
            Text("Import a Touch Torrent source definition (.json). Searches run on this phone; no PC or server is needed.")
            Text("A normal homepage link cannot describe how to search a site. Use a compatible definition file or a direct HTTPS link to one. Only import definitions from someone you trust.")
            Button(enabled = !busy, onClick = { picker.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Choose source file") }
            OutlinedTextField(value = link, onValueChange = { link = it }, enabled = !busy,
                label = { Text("Source definition link (HTTPS)") }, modifier = Modifier.fillMaxWidth())
            Button(enabled = !busy && link.isNotBlank(), onClick = {
                definition = null; preview = null
                if (WebsiteDefinition.webUrl(link.trim()) == null) message = "Enter a direct HTTPS link without a username or password."
                else scope.launch {
                    busy = true
                    try { load(withTimeout(25_000) { Http.getText(link.trim(), maxBytes = WebsiteDefinition.MAX_BYTES, httpsOnly = true) }) }
                    catch (e: kotlinx.coroutines.TimeoutCancellationException) { message = "Import timed out. Try again." }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { message = e.message ?: "Import failed." }
                    finally { busy = false }
                }
            }) { Text("Load definition") }
            definition?.let { d ->
                Text("Source: ${d.name}")
                Text("Search website: ${d.searchUrl.replace("{q}", "…")}")
                Text("Supports HTML or JSON searches and magnet lookup on details pages. Login, JavaScript and browser challenges are not supported.")
                OutlinedTextField(value = testQuery, onValueChange = { testQuery = it; preview = null }, enabled = !busy,
                    label = { Text("Test search words") }, modifier = Modifier.fillMaxWidth())
                Button(enabled = !busy && testQuery.isNotBlank(), onClick = {
                    preview = null
                    scope.launch {
                        busy = true; message = "Testing search..."
                        try {
                            val p = WebsiteProvider(UserSource("preview", d.name, SourceType.Website, d.searchUrl, "", definition = d.json()))
                            preview = withTimeout(25_000) {
                                val results = p.search(testQuery.trim(), Category.All)
                                // Verify one deferred link as well as the search layout before allowing Save.
                                results.firstOrNull { it.downloadPageUrl != null }?.let { WebsiteProvider.resolve(it) }
                                results
                            }
                            message = "Found ${preview?.size ?: 0} result(s). Review the sample, then save this source."
                        } catch (e: kotlinx.coroutines.TimeoutCancellationException) { message = "Search timed out. Try again." }
                        catch (e: CancellationException) { throw e }
                        catch (e: Exception) { message = e.message ?: "Search test failed." }
                        finally { busy = false }
                    }
                }) { Text(if (busy) "Working..." else "Test search") }
                preview?.take(3)?.forEach { Text("• ${it.name}") }
                Button(enabled = !busy && !preview.isNullOrEmpty(), onClick = {
                    val err = model.addWebsite(d)
                    message = err ?: "Website source added and enabled."
                    if (err == null) { definition = null; preview = null; link = ""; open = false }
                }) { Text("Save website source") }
            }
        } else {
            Text(if (mode == SourceType.Rss) "Add an RSS/Atom feed" else "Add a Torznab connection")
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = url, onValueChange = { url = it; insecure = false },
                label = { Text(if (mode == SourceType.Rss) "Feed address (optional {q} search placeholder)" else "Torznab address") }, modifier = Modifier.fillMaxWidth())
            if (mode == SourceType.Torznab) OutlinedTextField(value = key, onValueChange = { key = it },
                visualTransformation = PasswordVisualTransformation(), label = { Text("API key (if required)") }, modifier = Modifier.fillMaxWidth())
            if (UrlRules.needsInsecureConsent(url)) {
                Text("This HTTP address is not encrypted. Others on the network could read searches and any API key.")
                Row { Checkbox(checked = insecure, onCheckedChange = { insecure = it }); Text("I accept unencrypted access for this source") }
            }
            Button(onClick = {
                val err = model.addSource(name, mode, url, if (mode == SourceType.Torznab) key else "", insecure)
                message = err ?: "Source added."
                if (err == null) { name = ""; url = ""; key = ""; insecure = false; open = false }
            }) { Text("Save source") }
        }
    }
    if (message.isNotBlank()) Text(message)
}
