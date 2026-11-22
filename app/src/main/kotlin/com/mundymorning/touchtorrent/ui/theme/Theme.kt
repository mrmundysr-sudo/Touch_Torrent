package com.mundymorning.touchtorrent.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

/**
 * All colors, typography and shapes come from this one place so Phase 3 can replace the
 * visual design without touching search, engine or media code.
 */
@Composable
fun TouchTorrentTheme(content: @Composable () -> Unit) {
    MaterialTheme(content = content)
}
