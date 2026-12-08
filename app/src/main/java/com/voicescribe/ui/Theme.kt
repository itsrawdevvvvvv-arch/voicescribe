package com.voicescribe.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object C {
    val bg = Color(0xFF06050A)
    val ink = Color(0xFFF3EEFC)
    val muted = Color(0x73F3EEFC)
    val faint = Color(0x40F3EEFC)
    val hair = Color(0x18FFFFFF)

    val purple = Color(0xFF6A35E0)
    val violet = Color(0xFFA52FC4)
    val pink = Color(0xFFEC3FA4)

    val blueTop = Color(0xFF1C2F96)
    val blueMid = Color(0xFF2A52CD)
    val blueLow = Color(0xFF3F7BF0)

    val orangeTop = Color(0xFFE8502B)
    val orangeLow = Color(0xFFB21F2C)

    val glass = Brush.verticalGradient(listOf(Color(0x17FFFFFF), Color(0x08FFFFFF)))
    val cardShape = RoundedCornerShape(24.dp)
    val heroShape = RoundedCornerShape(32.dp)
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = C.cardShape,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier
            .clip(shape)
            .background(C.glass)
            .border(1.dp, C.hair, shape),
        content = content
    )
}

@Composable
fun Label(text: String, color: Color = C.muted, size: Int = 9, spacing: Int = 15) {
    Text(
        text = text.uppercase(),
        color = color,
        fontSize = size.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (spacing / 10f).sp,
        maxLines = 1
    )
}

@Composable
fun CircleButton(kind: GlyphKind, size: Dp = 38.dp, onClick: () -> Unit = {}) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(Color(0x1AFFFFFF), Color(0x0AFFFFFF))))
            .border(1.dp, Color(0x1FFFFFFF), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Glyph(kind, 15.dp, Color(0xD9F3EEFC))
    }
}

@Composable
fun ScreenHeader(title: String, onMenu: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(46.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircleButton(GlyphKind.BACK) { }
        Spacer(Modifier.weight(1f))
        Text(title, color = C.ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        CircleButton(GlyphKind.MENU, onClick = onMenu)
    }
}

enum class GlyphKind { BACK, MENU, MIC, WAVE, FOLDER, PLUS, SHARE, CHECK, DOWNLOAD, COPY, GEAR }

@Composable
fun Glyph(kind: GlyphKind, size: Dp = 16.dp, color: Color = C.ink, stroke: Float = 1.9f) {
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val st = Stroke(width = stroke * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun p(x: Float, y: Float) = Offset(x * s, y * s)
        fun path(block: Path.() -> Unit): Path = Path().apply { block() }

        when (kind) {
            GlyphKind.BACK -> drawPath(
                path { moveTo(15f * s, 5f * s); lineTo(8f * s, 12f * s); lineTo(15f * s, 19f * s) },
                color, style = st
            )
            GlyphKind.MENU -> {
                drawLine(color, p(4f, 9f), p(20f, 9f), st.width, StrokeCap.Round)
                drawLine(color, p(4f, 15f), p(20f, 15f), st.width, StrokeCap.Round)
            }
            GlyphKind.PLUS -> {
                drawLine(color, p(12f, 5f), p(12f, 19f), st.width, StrokeCap.Round)
                drawLine(color, p(5f, 12f), p(19f, 12f), st.width, StrokeCap.Round)
            }
            GlyphKind.CHECK -> drawPath(
                path { moveTo(5f * s, 12.5f * s); lineTo(10f * s, 17f * s); lineTo(19f * s, 7f * s) },
                color, style = st
            )
            GlyphKind.MIC -> {
                drawRoundRect(
                    color,
                    topLeft = p(9f, 3f),
                    size = Size(6f * s, 11f * s),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * s, 3f * s),
                    style = st
                )
                drawPath(
                    path {
                        moveTo(6f * s, 11f * s)
                        cubicTo(6f * s, 17f * s, 18f * s, 17f * s, 18f * s, 11f * s)
                    },
                    color, style = st
                )
                drawLine(color, p(12f, 17f), p(12f, 21f), st.width, StrokeCap.Round)
            }
            GlyphKind.WAVE -> {
                val xs = floatArrayOf(4f, 8f, 12f, 16f, 20f)
                val hs = floatArrayOf(5f, 9f, 6f, 10f, 5f)
                for (i in xs.indices) {
                    drawLine(color, p(xs[i], 12f - hs[i] / 2), p(xs[i], 12f + hs[i] / 2), st.width, StrokeCap.Round)
                }
            }
            GlyphKind.FOLDER -> {
                drawPath(
                    path {
                        moveTo(3f * s, 7f * s); lineTo(9f * s, 7f * s); lineTo(11f * s, 10f * s)
                        lineTo(21f * s, 10f * s); lineTo(21f * s, 19f * s); lineTo(3f * s, 19f * s); close()
                    },
                    color, style = st
                )
            }
            GlyphKind.SHARE -> {
                drawPath(
                    path { moveTo(12f * s, 16f * s); lineTo(12f * s, 4f * s); moveTo(8f * s, 8f * s); lineTo(12f * s, 4f * s); lineTo(16f * s, 8f * s) },
                    color, style = st
                )
                drawPath(
                    path { moveTo(5f * s, 14f * s); lineTo(5f * s, 20f * s); lineTo(19f * s, 20f * s); lineTo(19f * s, 14f * s) },
                    color, style = st
                )
            }
            GlyphKind.DOWNLOAD -> {
                drawPath(
                    path { moveTo(12f * s, 4f * s); lineTo(12f * s, 15f * s); moveTo(8f * s, 11f * s); lineTo(12f * s, 15f * s); lineTo(16f * s, 11f * s) },
                    color, style = st
                )
                drawLine(color, p(5f, 19f), p(19f, 19f), st.width, StrokeCap.Round)
            }
            GlyphKind.COPY -> {
                drawRoundRect(
                    color, topLeft = p(4f, 4f), size = Size(11f * s, 11f * s),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * s, 3f * s), style = st
                )
                drawRoundRect(
                    color, topLeft = p(9f, 9f), size = Size(11f * s, 11f * s),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f * s, 3f * s), style = st
                )
            }
            GlyphKind.GEAR -> {
                drawCircle(color, 3.4f * s, p(12f, 12f), style = st)
                drawCircle(color, 8.2f * s, p(12f, 12f), style = Stroke(width = st.width * 0.8f))
            }
        }
    }
}

@Composable
fun TabBar(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 10.dp)
            .height(58.dp)
            .clip(RoundedCornerShape(100))
            .background(Brush.verticalGradient(listOf(Color(0x1CFFFFFF), Color(0x0BFFFFFF))))
            .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(100))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        TabItem(GlyphKind.MIC, "Type", selected == 0) { onSelect(0) }
        TabItem(GlyphKind.WAVE, "Subtitles", selected == 1) { onSelect(1) }
        TabItem(GlyphKind.FOLDER, "Library", selected == 2) { onSelect(2) }
    }
}

@Composable
private fun TabItem(kind: GlyphKind, label: String, on: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(100))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Glyph(kind, 17.dp, if (on) C.ink else C.faint)
        Spacer(Modifier.height(3.dp))
        Text(
            label, fontSize = 8.5.sp, letterSpacing = 0.4.sp,
            color = if (on) C.ink else C.faint, fontWeight = FontWeight.SemiBold
        )
    }
}
