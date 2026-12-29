package com.aichessarena.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.aichessarena.Position

private val glyphs = mapOf('k' to "♚", 'q' to "♛", 'r' to "♜", 'b' to "♝", 'n' to "♞", 'p' to "♟")
private fun square(s: String) = (s[1] - '1') * 8 + (s[0] - 'a')

@Composable
fun ChessBoard(pos: Position, lastMove: String?, count: Int) {
    val progress = remember(count) { Animatable(0f) }
    LaunchedEffect(count) { progress.animateTo(1f, tween(350)) }
    val from = lastMove?.let { square(it.substring(0, 2)) }
    val to = lastMove?.let { square(it.substring(2, 4)) }

    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f)) {
        val cell = maxWidth / 8
        val fs = with(LocalDensity.current) { (cell * 0.72f).toSp() }
        repeat(64) { i ->
            val file = i % 8
            val rank = i / 8
            val base = if ((file + rank) % 2 == 0) Color(0xFF80533A) else Color(0xFFD9B98C)
            Box(Modifier.offset(cell * file, cell * (7 - rank)).size(cell).background(base)) {
                if (i == from || i == to) Box(Modifier.fillMaxSize().background(Color(0x88F2B233)))
                if (i == pos.checkSquare) Box(Modifier.fillMaxSize().background(Color(0xCCD32F2F)))
                if (file == 0) Text("${rank + 1}", Modifier.padding(2.dp), Color.Black, style = TextStyle(fontSize = fs * 0.22f))
                if (rank == 0) Text("${'a' + file}", Modifier.align(Alignment.BottomEnd).padding(horizontal = 2.dp), Color.Black, style = TextStyle(fontSize = fs * 0.22f))
            }
        }
        pos.squares.forEachIndexed { i, piece ->
            if (piece == ' ') return@forEachIndexed
            var x = (i % 8).toFloat()
            var y = 7f - i / 8
            if (i == to && from != null) {
                val left = 1f - progress.value
                x += (from % 8 - x) * left
                y += (7f - from / 8 - y) * left
            }
            val isWhite = piece.isUpperCase()
            Box(Modifier.offset(cell * x, cell * y).size(cell).zIndex(if (i == to) 1f else 0f), Alignment.Center) {
                Text(
                    glyphs.getValue(piece.lowercaseChar()) + "\uFE0E",
                    color = if (isWhite) Color(0xFFFFF4D6) else Color(0xFF12315C),
                    style = TextStyle(fontSize = fs, shadow = Shadow(if (isWhite) Color.Black else Color(0xFF9CC8FF), Offset(0f, 2f), 5f))
                )
            }
        }
    }
}
