package com.aichessarena

import com.github.bhlangonijr.chesslib.*
import com.github.bhlangonijr.chesslib.move.Move
import com.github.bhlangonijr.chesslib.move.MoveList

data class Ply(val uci: String, val san: String, val dialog: String)

data class Position(
    val fen: String, val squares: List<Char>, val whiteTurn: Boolean,
    val legal: List<String>, val checkSquare: Int?, val result: String?, val winnerWhite: Boolean?,
    val san: List<String>
)

/** Aturan catur dari chesslib. Langkah ilegal (Mode Bebas) diterapkan langsung ke papan. */
object ChessGame {
    const val MAX_PLY = 300
    fun index(s: String) = (s[1] - '1') * 8 + (s[0] - 'a')

    private fun squaresOf(board: Board) = List(64) { i ->
        val p = board.getPiece(Square.squareAt(i)) // 0 = a1
        if (p == Piece.NONE) ' ' else p.fenSymbol.first()
    }

    private fun legalMoves(board: Board): List<Move> = runCatching { board.legalMoves() }.getOrDefault(emptyList())

    private fun forced(board: Board, uci: String, ply: Int): Pair<List<Char>, String> {
        val sq = squaresOf(board).toMutableList()
        val from = index(uci)
        val to = index(uci.substring(2))
        val piece = sq[from]
        val half = if (piece.lowercaseChar() == 'p' || sq[to] != ' ') 0 else board.halfMoveCounter + 1
        sq[to] = if (uci.length > 4) { if (piece.isUpperCase()) uci[4].uppercaseChar() else uci[4] } else piece
        sq[from] = ' '
        val placement = (7 downTo 0).joinToString("/") { r ->
            val row = sq.subList(r * 8, r * 8 + 8).joinToString("") { if (it == ' ') "1" else "$it" }
            Regex("1+").replace(row) { it.value.length.toString() }
        }
        val castle = board.fen.split(" ")[2].filter {
            when (it) {
                'K' -> sq[4] == 'K' && sq[7] == 'R'
                'Q' -> sq[4] == 'K' && sq[0] == 'R'
                'k' -> sq[60] == 'k' && sq[63] == 'r'
                'q' -> sq[60] == 'k' && sq[56] == 'r'
                else -> false
            }
        }.ifEmpty { "-" }
        val side = if (board.sideToMove == Side.WHITE) "b" else "w"
        return sq to "$placement $side $castle - $half ${(ply + 1) / 2 + 1}"
    }

    fun position(ucis: List<String>): Position {
        val board = Board()
        val san = mutableListOf<String>()
        for ((i, u) in ucis.withIndex()) {
            val white = board.sideToMove == Side.WHITE
            val move = legalMoves(board).firstOrNull { it.toString().equals(u, ignoreCase = true) }
            var fen: String? = null
            val after = if (move != null) {
                san += runCatching { MoveList(board.fen).apply { add(move) }.toSanArray()[0] }.getOrDefault(pretty(u))
                board.doMove(move)
                squaresOf(board)
            } else {
                san += pretty(u) + " (ilegal)"
                forced(board, u, i).also { fen = it.second }.first
            }
            if ('K' !in after || 'k' !in after) {
                return Position(fen ?: board.fen, after, !white, emptyList(), null, "Raja dimakan", white, san)
            }
            fen?.let { board.loadFromFen(it) }
        }
        val white = board.sideToMove == Side.WHITE
        val legal = legalMoves(board)
        val check = runCatching { board.isKingAttacked }.getOrDefault(false)
        val result = when {
            legal.isEmpty() -> if (check) "Skakmat" else "Stalemate"
            board.isInsufficientMaterial -> "Remis: materi tidak cukup"
            board.isRepetition -> "Remis: posisi berulang tiga kali"
            board.halfMoveCounter >= 100 -> "Remis: aturan 50 langkah"
            ucis.size >= MAX_PLY -> "Remis: batas $MAX_PLY langkah"
            else -> null
        }
        return Position(
            board.fen, squaresOf(board), white,
            if (result == null) legal.map { it.toString().lowercase() } else emptyList(),
            if (check) board.getKingSquare(board.sideToMove).ordinal else null,
            result, if (result == "Skakmat") !white else null, san
        )
    }

    /** Mengubah input (e2e4, e7e8q, O-O) menjadi UCI, atau null. free = boleh melanggar aturan. */
    fun resolve(pos: Position, move: String, free: Boolean = false): String? {
        if (pos.result != null) return null
        val rank = if (pos.whiteTurn) "1" else "8"
        val uci = when (move) {
            "O-O" -> "e${rank}g$rank"
            "O-O-O" -> "e${rank}c$rank"
            else -> move
        }
        val castleWithoutKing = move.startsWith("O") && pos.squares[if (pos.whiteTurn) 4 else 60].lowercaseChar() != 'k'
        if (castleWithoutKing) return null
        pos.legal.firstOrNull { it == uci }?.let { return it }
        pos.legal.firstOrNull { it == uci + "q" }?.let { return it }
        if (!free) return null
        val piece = pos.squares[index(uci)]
        val target = pos.squares[index(uci.substring(2))]
        fun mine(c: Char) = c != ' ' && c.isUpperCase() == pos.whiteTurn
        // Raja hanya boleh dimakan lewat langkah sah, supaya permainan tidak selesai dalam satu teleport.
        if (!mine(piece) || mine(target) || target.lowercaseChar() == 'k') return null
        val promotes = piece.lowercaseChar() == 'p' && uci[3] == if (pos.whiteTurn) '8' else '1'
        return uci.take(4) + if (promotes) uci.drop(4).ifEmpty { "q" } else ""
    }

    fun pretty(uci: String) = uci.substring(0, 2) + "-" + uci.substring(2, 4) +
        if (uci.length > 4) "=" + uci.substring(4).uppercase() else ""

    fun movetext(san: List<String>) = san.chunked(2).withIndex()
        .joinToString(" ") { (i, m) -> "${i + 1}. ${m.joinToString(" ")}" }
}
