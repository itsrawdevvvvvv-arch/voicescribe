package com.voicescribe.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.voicescribe.data.Models
import com.voicescribe.data.WhModel
import kotlinx.coroutines.delay
import java.util.Locale

// ---------------------------------------------------------------- helpers

fun fmtClock(seconds: Int): String = String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)

fun fmtDuration(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
    else String.format(Locale.US, "%d:%02d", m, sec)
}

@Composable
fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(100))
            .background(if (on) Color(0x33FFFFFF) else Color(0x0DFFFFFF))
            .border(1.dp, if (on) Color(0x45FFFFFF) else Color(0x16FFFFFF), RoundedCornerShape(100))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            text, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold,
            color = if (on) C.ink else C.muted, maxLines = 1
        )
    }
}

@Composable
fun Toggle(on: Boolean, onChange: (Boolean) -> Unit) {
    Box(
        Modifier
            .size(36.dp, 21.dp)
            .clip(CircleShape)
            .background(if (on) Color(0x38FFFFFF) else Color(0x33000000))
            .border(1.dp, Color(0x26FFFFFF), CircleShape)
            .clickable { onChange(!on) },
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            Modifier
                .padding(2.dp)
                .size(15.dp)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

@Composable
fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String = "",
    secret: Boolean = false
) {
    Column(Modifier.fillMaxWidth()) {
        Label(label)
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0x0FFFFFFF))
                .border(1.dp, C.hair, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            if (value.isEmpty()) {
                Text(placeholder, color = C.faint, fontSize = 12.5.sp)
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = C.ink, fontSize = 12.5.sp),
                cursorBrush = SolidColor(C.ink),
                visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun ProgressBar(progress: Float, modifier: Modifier = Modifier, tint: Color = Color.White) {
    Box(
        modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0x33FFFFFF))
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(RoundedCornerShape(4.dp))
                .background(tint)
        )
    }
}

// ------------------------------------------------------------ voice screen

@Composable
fun VoiceScreen(st: ScribeState, onMenu: () -> Unit) {
    val ctx = LocalContext.current
    var phase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(st.recording) {
        if (!st.recording) return@LaunchedEffect
        while (true) {
            delay(130)
            phase += 0.055f
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) st.startRecording() else st.say("Microphone permission is required")
    }

    fun onTapRecord() {
        val ok = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        if (ok) st.toggleRecording() else permission.launch(Manifest.permission.RECORD_AUDIO)
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Voice Type", onMenu)
        Spacer(Modifier.height(10.dp))

        if (st.modelState != "ready") {
            ModelBanner(st)
            Spacer(Modifier.height(10.dp))
        }

        HeroCard(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            st = st,
            phase = phase,
            onTap = { onTapRecord() }
        )

        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Label("Dictation", C.muted, 10, 13)
            Spacer(Modifier.width(7.dp))
            Label("· " + if (st.modelState == "ready") "live" else "idle", C.faint, 10, 13)
        }
        Spacer(Modifier.height(12.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .height(188.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassCard(Modifier.fillMaxWidth().weight(1f)) { ModelCardInner(st) }
                OrangeCard(Modifier.fillMaxWidth().weight(1f), st)
            }
            BlueCard(Modifier.weight(1f).fillMaxHeight(), st)
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun ModelBanner(st: ScribeState) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.horizontalGradient(listOf(Color(0x26EC3FA4), Color(0x14A52FC4))))
            .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(18.dp))
            .clickable { st.modelSheetOpen = true }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Model not installed", color = C.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "${st.model.name} · ${st.model.sizeMb} MB · tap to install",
                color = C.muted, fontSize = 9.5.sp
            )
        }
        Glyph(GlyphKind.DOWNLOAD, 16.dp, C.ink)
    }
}

@Composable
private fun HeroCard(modifier: Modifier, st: ScribeState, phase: Float, onTap: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    Box(
        modifier
            .clip(C.heroShape)
            .background(
                Brush.linearGradient(
                    listOf(C.purple, C.violet, C.pink),
                    start = Offset.Zero,
                    end = Offset.Infinite
                )
            )
            .clickable(onClick = onTap)
    ) {
        // dark vignette only (no blur filters on low-end GPUs)
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0x00000000), Color(0x00000000), Color(0x40000000))
                    )
                )
        )

        Row(
            Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Label("Live session", Color(0xB3FFFFFF), 9, 16)
            Spacer(Modifier.weight(1f))
            if (st.transcript.isNotBlank()) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(100))
                        .background(Color(0x2E0F041A))
                        .clickable {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(st.transcript))
                            st.say("Transcript copied")
                        }
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Glyph(GlyphKind.COPY, 11.dp, Color(0xE6FFFFFF))
                    Spacer(Modifier.width(5.dp))
                    Text("Copy", color = Color(0xE6FFFFFF), fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.width(8.dp))
            }
            Box(
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(0x2E0F041A)),
                contentAlignment = Alignment.Center
            ) { Glyph(GlyphKind.WAVE, 13.dp, Color(0xE6FFFFFF)) }
        }

        Column(
            Modifier
                .align(Alignment.Center)
                .padding(horizontal = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            DotText(
                text = fmtClock(st.secs),
                size = 74.sp,
                gap = 5.0f,
                radius = 1.25f
            )
            Spacer(Modifier.height(6.dp))
            Label("words · ${st.words}", Color(0x8CFFFFFF), 9, 20)
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val preview = st.transcript.takeLast(130)
            if (preview.isNotBlank()) {
                Text(
                    preview,
                    color = Color(0xD9FFFFFF),
                    fontSize = 10.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            } else {
                DotWave(
                    phase = phase,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp),
                    bars = 30,
                    alphaScale = 0.85f
                )
                Spacer(Modifier.height(8.dp))
            }

            Row(
                Modifier
                    .clip(RoundedCornerShape(100))
                    .background(Color(0x3D0C0316))
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(100))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (st.recording) Color(0xFFFF5F9E) else Color(0x80FFFFFF))
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    when {
                        st.recording -> "Recording · tap to stop"
                        st.transcript.isNotBlank() -> "Tap to start again"
                        else -> "Tap to dictate"
                    },
                    color = Color(0xF2FFFFFF), fontSize = 10.sp, fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun ModelCardInner(st: ScribeState) {
    Column(
        Modifier
            .fillMaxSize()
            .clickable { st.modelSheetOpen = true }
            .padding(13.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("Model", C.muted, 8, 14)
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .clip(RoundedCornerShape(100))
                    .background(Color(0x12FFFFFF))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    when (st.modelState) {
                        "ready" -> "on-device"
                        "loading" -> "loading"
                        "error" -> "error"
                        else -> "not installed"
                    },
                    color = C.muted, fontSize = 7.5.sp, fontWeight = FontWeight.SemiBold
                )
            }
        }
        Column {
            Text(
                st.model.name,
                color = C.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text("${st.model.sizeMb} MB · ${st.model.languages}", color = C.faint, fontSize = 8.5.sp)
        }
    }
}

@Composable
private fun OrangeCard(modifier: Modifier, st: ScribeState) {
    Box(
        modifier
            .clip(C.cardShape)
            .background(Brush.linearGradient(listOf(C.orangeTop, C.orangeLow)))
            .border(1.dp, Color(0x2EFFB496), C.cardShape)
            .clickable { st.tab = 2 }
            .padding(13.dp),
        contentAlignment = Alignment.BottomStart
    ) {
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Label("SRT files", Color(0xA6FFFFFF), 8, 14)
                Spacer(Modifier.weight(1f))
                Glyph(GlyphKind.WAVE, 13.dp, Color(0xB3FFFFFF))
            }
            Spacer(Modifier.height(18.dp))
            Text("${st.library.size} exports", color = C.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text("this week", color = Color(0x99FFFFFF), fontSize = 8.5.sp)
        }
    }
}

@Composable
private fun BlueCard(modifier: Modifier, st: ScribeState) {
    Column(
        modifier
            .clip(C.cardShape)
            .background(Brush.linearGradient(listOf(C.blueTop, C.blueMid, C.blueLow)))
            .border(1.dp, Color(0x33A8C2FF), C.cardShape)
            .padding(13.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label("Auto punctuate", Color(0xB3FFFFFF), 8, 12)
            Spacer(Modifier.weight(1f))
            Toggle(on = st.refine) { st.applyRefine(it) }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .height(60.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            val heights = intArrayOf(26, 40, 54, 32, 60, 44, 30, 48, 36)
            heights.forEach { h ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(h.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0x8CFFFFFF))
                )
            }
        }

        Column {
            Text("${st.words} words", color = C.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (st.refine) "AI cleanup on" else "raw transcript",
                color = Color(0x99FFFFFF), fontSize = 8.5.sp
            )
        }
    }
}

// -------------------------------------------------------------- srt screen

@Composable
fun SrtScreen(st: ScribeState, onMenu: () -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) st.pickFile(uri)
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Audio → SRT", onMenu)
        Spacer(Modifier.height(8.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Chip("Sentence captions", !st.wordMode) { st.applyWordMode(false) }
            Spacer(Modifier.width(8.dp))
            Chip("Word by word", st.wordMode) { st.applyWordMode(true) }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                DotWave(
                    phase = 0.35f,
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .height(120.dp),
                    bars = 26,
                    alphaScale = 0.8f
                )
                Spacer(Modifier.height(10.dp))
                DotText(
                    text = if (st.pickedMs > 0) fmtDuration(st.pickedMs) else "0:00",
                    size = 46.sp,
                    gap = 4.6f,
                    radius = 1.15f
                )
                Spacer(Modifier.height(6.dp))
                Label("file duration", C.muted, 9, 20)
                Spacer(Modifier.height(10.dp))
                Ticks()
            }
        }

        SrtSheet(st) { picker.launch(arrayOf("audio/*", "video/*")) }
    }
}

@Composable
private fun Ticks() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val rows = listOf(29 to 0.26f, 19 to 0.5f, 9 to 0.26f)
        rows.forEach { (count, alpha) ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(count) { i ->
                    Box(
                        Modifier
                            .size(if (i == count / 2) 3.dp else 2.dp)
                            .clip(CircleShape)
                            .background(Color(0xCCFFFFFF).copy(alpha = if (i == count / 2) 0.9f else alpha))
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun SrtSheet(st: ScribeState, onPick: () -> Unit) {
    val shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF1A2B8C), Color(0xFF2445BD), Color(0xFF3B7BF2))))
            .border(1.dp, Color(0x33AACCFF), shape)
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 18.dp)
    ) {
        Box(
            Modifier
                .width(36.dp)
                .height(4.dp)
                .align(Alignment.CenterHorizontally)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0x47FFFFFF))
        )
        Spacer(Modifier.height(12.dp))

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("0:00", color = Color(0x9EFFFFFF), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Glyph(GlyphKind.WAVE, 14.dp, Color(0x80FFFFFF))
            Spacer(Modifier.weight(1f))
            Text(fmtDuration(st.pickedMs), color = Color(0x9EFFFFFF), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        }

        Spacer(Modifier.height(10.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0x14FFFFFF))
                .clickable(onClick = onPick)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x2EFFFFFF)),
                contentAlignment = Alignment.Center
            ) { Glyph(if (st.pickedUri == null) GlyphKind.PLUS else GlyphKind.WAVE, 14.dp, C.ink) }

            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    st.pickedName.ifBlank { "Choose from device" },
                    color = C.ink, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (st.pickedUri == null) "MP3 · WAV · M4A · MP4" else "audio + video · tap to change",
                    color = Color(0x99FFFFFF), fontSize = 8.5.sp
                )
            }
            if (st.pickedUri != null) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(100))
                        .background(Color(0x1FFFFFFF))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        st.pickedName.substringAfterLast('.', "AUDIO").uppercase().take(4),
                        color = C.ink, fontSize = 8.sp, fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        if (st.busy) {
            ProgressBar(st.progress)
            Spacer(Modifier.height(8.dp))
            Text(
                "${st.stage}  ${(st.progress * 100).toInt()}%",
                color = Color(0xCCFFFFFF), fontSize = 10.sp
            )
            Spacer(Modifier.height(10.dp))
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "AI cleanup (Groq / OpenRouter)",
                    color = Color(0xCCFFFFFF), fontSize = 10.sp
                )
                Spacer(Modifier.weight(1f))
                Toggle(on = st.refine) { st.applyRefine(it) }
            }
            Spacer(Modifier.height(10.dp))
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(RoundedCornerShape(100))
                    .background(Brush.verticalGradient(listOf(Color(0xFF2B3A72), Color(0xFF1B2450))))
                    .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(100))
                    .clickable(enabled = !st.busy && st.pickedUri != null) { st.convert() },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Glyph(GlyphKind.WAVE, 14.dp, Color(0xFF9EF7D0))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            st.busy -> "Working…"
                            st.lastFile != null -> "Convert again"
                            else -> "Convert to SRT"
                        },
                        color = C.ink, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(Color(0xD90A102C))
                    .border(1.dp, Color(0x2EFFFFFF), CircleShape)
                    .clickable { if (!st.busy) onPick() },
                contentAlignment = Alignment.Center
            ) { Glyph(GlyphKind.PLUS, 16.dp, C.ink) }
        }

        if (st.lastFile != null) {
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x1FFFFFFF))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Glyph(GlyphKind.CHECK, 14.dp, Color(0xFF9EF7D0))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        st.lastFile?.name ?: "",
                        color = C.ink, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text("${st.lastCues} cues · ${if (st.wordMode) "word timing" else "sentences"}", color = Color(0x99FFFFFF), fontSize = 8.sp)
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(100))
                        .background(Color(0x2EFFFFFF))
                        .clickable { st.lastFile?.let { st.share(it) } }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("Share", color = C.ink, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// ---------------------------------------------------------- library screen

@Composable
fun LibraryScreen(st: ScribeState, onMenu: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Library", onMenu)
        Spacer(Modifier.height(12.dp))

        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF6A2FBF), Color(0xFFA52FB4), Color(0xFFC3388F))))
                .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(26.dp))
                .padding(16.dp)
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label("This week", Color(0xA6FFFFFF), 8, 15)
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(100))
                            .background(Color(0x26FFFFFF))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) { Text(".srt", color = C.ink, fontSize = 8.sp, fontWeight = FontWeight.SemiBold) }
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        "${st.library.size}",
                        color = C.ink, fontSize = 30.sp, fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("FILES", color = Color(0x99FFFFFF), fontSize = 9.sp, modifier = Modifier.padding(bottom = 6.dp))
                    Spacer(Modifier.weight(1f))
                    Text(
                        fmtDuration(st.library.sumOf { it.ms }),
                        color = Color(0xB3FFFFFF), fontSize = 9.5.sp, modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        if (st.library.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "No subtitles yet.\nConvert an audio file to see it here.",
                    color = C.faint, fontSize = 11.sp, textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                items(st.library, key = { it.path }) { e ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Brush.verticalGradient(listOf(Color(0x14FFFFFF), Color(0x08FFFFFF))))
                            .border(1.dp, Color(0x12FFFFFF), RoundedCornerShape(18.dp))
                            .clickable { st.share(java.io.File(e.path)) }
                            .padding(11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(Brush.linearGradient(listOf(Color(0x73A05AF0), Color(0x405A3CC8)))),
                            contentAlignment = Alignment.Center
                        ) { Text("SRT", color = C.ink, fontSize = 7.sp, fontWeight = FontWeight.Bold) }

                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                e.name, color = C.ink, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${fmtDuration(e.ms)} · ${e.model} · ${e.lines} cues",
                                color = C.faint, fontSize = 9.sp
                            )
                        }
                        Glyph(GlyphKind.SHARE, 14.dp, C.faint)
                    }
                }
                item { Spacer(Modifier.height(8.dp)) }
            }
        }
    }
}

// --------------------------------------------------------- model + settings

@Composable
fun ModelSheet(st: ScribeState) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xCC06050A))
            .clickable { if (st.downloadProgress < 0f) st.modelSheetOpen = false },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF14121C), Color(0xFF0A0910))))
                .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { }
                .padding(18.dp)
                .imePadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Whisper model", color = C.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(st.deviceSummary, color = C.faint, fontSize = 9.5.sp)
                }
                CircleButton(GlyphKind.BACK) { if (st.downloadProgress < 0f) st.modelSheetOpen = false }
            }

            Spacer(Modifier.height(12.dp))

            st.modelError?.let {
                Text(it, color = Color(0xFFFFB4A8), fontSize = 10.sp)
                Spacer(Modifier.height(8.dp))
            }

            Models.all.forEach { m ->
                val installed = Models.installed(st.ctx, m)
                val heavy = m.minRamGb > Models.ramGb(st.ctx)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (m.id == st.model.id) Color(0x1FFFFFFF) else Color(0x0BFFFFFF)
                        )
                        .border(
                            1.dp,
                            if (m.id == st.model.id) Color(0x3DFFFFFF) else Color(0x12FFFFFF),
                            RoundedCornerShape(16.dp)
                        )
                        .clickable { st.selectModel(m) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(m.name, color = C.ink, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            if (installed) {
                                Spacer(Modifier.width(6.dp))
                                Glyph(GlyphKind.CHECK, 11.dp, Color(0xFF7EF0C0))
                            }
                        }
                        Text(
                            "${m.sizeMb} MB · ${m.languages} · ${m.note}",
                            color = C.faint, fontSize = 8.5.sp, maxLines = 2
                        )
                        if (heavy) {
                            Text(
                                "Tight for this device — download works but transcription will be slow",
                                color = Color(0xB3FFB4A8), fontSize = 8.sp, maxLines = 2
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            st.downloadProgress >= 0f && st.downloadingId == m.id -> "${(st.downloadProgress * 100).toInt()}%"
                            installed -> "Use"
                            else -> "Get"
                        },
                        color = if (installed) Color(0xFF9EF7D0) else C.muted,
                        fontSize = 10.sp, fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (st.downloadProgress >= 0f) {
                Spacer(Modifier.height(4.dp))
                ProgressBar(st.downloadProgress, tint = Color(0xFFF6ECFF))
                Spacer(Modifier.height(6.dp))
                Text(
                    "Downloading ${Models.byId(st.downloadingId ?: "")?.name ?: "model"} · ${(st.downloadProgress * 100).toInt()}%",
                    color = C.muted, fontSize = 9.sp
                )
            }

            Spacer(Modifier.height(6.dp))
            Text(
                "Models run fully offline inside the app. Hindi works better with multilingual models; English-only builds are smaller and faster.",
                color = C.faint, fontSize = 8.5.sp
            )
        }
    }
}

@Composable
fun SettingsScreen(st: ScribeState, onClose: () -> Unit) {
    val prefs = st.prefs
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFA06050A))
            .imePadding()
            .clickable(enabled = false) {}
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .align(Alignment.TopCenter)
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Settings", color = C.ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text("VoiceScribe 0.1 · on-device", color = C.faint, fontSize = 9.5.sp)
                }
                CircleButton(GlyphKind.BACK, onClick = onClose)
            }

            Spacer(Modifier.height(22.dp))

            Label("Transcription cleanup", C.muted, 9, 15)
            Spacer(Modifier.height(8.dp))
            Text(
                "Fix hallucinations, misheard words and spelling with a fast LLM. The audio never leaves the phone; only the transcript text is sent.",
                color = C.faint, fontSize = 10.sp
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Use AI cleanup", color = C.ink, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                Toggle(on = prefs.refine) { prefs.refine = it; st.refine = it }
            }

            Spacer(Modifier.height(16.dp))
            Label("Provider", C.muted, 9, 15)
            Spacer(Modifier.height(8.dp))
            Row {
                Chip("Groq", prefs.provider == "groq") { prefs.provider = "groq" }
                Spacer(Modifier.width(8.dp))
                Chip("OpenRouter", prefs.provider == "openrouter") { prefs.provider = "openrouter" }
            }

            Spacer(Modifier.height(14.dp))
            Field(
                label = "API key",
                value = if (prefs.provider == "groq") prefs.groqKey else prefs.openRouterKey,
                onChange = { v -> if (prefs.provider == "groq") prefs.groqKey = v else prefs.openRouterKey = v },
                placeholder = if (prefs.provider == "groq") "gsk_…" else "sk-or-v1-…",
                secret = true
            )
            Spacer(Modifier.height(12.dp))
            Field(
                label = "Model",
                value = if (prefs.provider == "groq") prefs.groqModel else prefs.openRouterModel,
                onChange = { v -> if (prefs.provider == "groq") prefs.groqModel = v else prefs.openRouterModel = v },
                placeholder = "llama-3.3-70b-versatile"
            )

            Spacer(Modifier.height(8.dp))
            Text(
                "Groq: console.groq.com/keys · OpenRouter: openrouter.ai/keys. Keys are stored on this device only.",
                color = C.faint, fontSize = 8.5.sp
            )

            Spacer(Modifier.height(22.dp))
            Label("Hindi output script", C.muted, 9, 15)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Hinglish (Roman)", prefs.script == "hinglish") { prefs.script = "hinglish" }
                Chip("Devanagari", prefs.script == "devanagari") { prefs.script = "devanagari" }
            }
            Spacer(Modifier.height(6.dp))
            Row {
                Chip("Auto", prefs.script == "auto") { prefs.script = "auto" }
            }

            Spacer(Modifier.height(22.dp))
            Label("Whisper language", C.muted, 9, 15)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Auto", prefs.language == "auto") { prefs.language = "auto" }
                Chip("Hindi", prefs.language == "hi") { prefs.language = "hi" }
                Chip("English", prefs.language == "en") { prefs.language = "en" }
            }

            Spacer(Modifier.height(22.dp))
            Label("Model", C.muted, 9, 15)
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0x0FFFFFFF))
                    .border(1.dp, C.hair, RoundedCornerShape(16.dp))
                    .clickable { st.modelSheetOpen = true }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(st.model.name, color = C.ink, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    Text("${st.model.sizeMb} MB · ${st.model.languages}", color = C.faint, fontSize = 9.sp)
                }
                Text(
                    if (st.modelState == "ready") "Ready" else "Manage",
                    color = if (st.modelState == "ready") Color(0xFF9EF7D0) else C.muted,
                    fontSize = 10.sp, fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(Modifier.height(10.dp))
            Text(
                "Device: ${st.deviceSummary}. Whisper runs on CPU with up to 4 threads; audio never leaves the phone.",
                color = C.faint, fontSize = 8.5.sp
            )

            Spacer(Modifier.height(28.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(100))
                    .background(Brush.horizontalGradient(listOf(C.purple, C.violet, C.pink)))
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Text("Done", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
fun NoticeBar(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(
            Modifier
                .padding(bottom = 92.dp, start = 22.dp, end = 22.dp)
                .clip(RoundedCornerShape(100))
                .background(Color(0xF214121C))
                .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(100))
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Text(text, color = C.ink, fontSize = 10.5.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun Ambient() {
    Box(
        Modifier
            .fillMaxSize()
            .background(C.bg)
            .background(
                Brush.radialGradient(
                    listOf(Color(0x4D5A62DC), Color(0x0006050A)),
                    center = Offset(120f, -80f),
                    radius = 900f
                )
            )
            .background(
                Brush.radialGradient(
                    listOf(Color(0x33B248C4), Color(0x0006050A)),
                    center = Offset(1200f, 300f),
                    radius = 800f
                )
            )
    )
}
