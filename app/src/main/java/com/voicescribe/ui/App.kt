package com.voicescribe.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun App() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st = remember { ScribeState(ctx, scope) }

    LaunchedEffect(Unit) { st.boot() }
    DisposableEffect(Unit) {
        onDispose { st.release() }
    }

    Box(Modifier.fillMaxSize()) {
        Ambient()

        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .widthIn(max = 560.dp)
                    .padding(horizontal = 18.dp)
            ) {
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    when (st.tab) {
                        0 -> VoiceScreen(st) { st.settingsOpen = true }
                        1 -> SrtScreen(st) { st.settingsOpen = true }
                        else -> LibraryScreen(st) { st.settingsOpen = true }
                    }
                }
                TabBar(st.tab) { st.tab = it }
            }
        }

        if (st.settingsOpen) SettingsScreen(st) { st.settingsOpen = false }
        if (st.modelSheetOpen) ModelSheet(st)
        st.notice?.let { NoticeBar(it) }
    }
}
