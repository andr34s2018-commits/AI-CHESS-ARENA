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

/** Aturan catur ditangani chesslib; posisi selalu dibangun ulang dari riwayat UCI. */
object ChessGame {
    private fun find(board: Board, uci: String): Move? =
        board.legalMoves().firstOrNull { it.toString().equals(uci, ignoreCase = true) }

    fun position(ucis: List<String>): Position {
        val board = Board()
        val list = MoveList()
        ucis.forEach { u -> find(board, u)?.let { board.doMove(it); list.add(it) } }
        val squares = (0 until 64).map { i ->
            val p = board.getPiece(Square.squareAt(i)) // 0 = a1
            if (p == Piece.NONE) ' ' else p.fenSymbol.first()
        }
        val white = board.sideToMove == Side.WHITE
        val result = when {
            board.isMated -> "Skakmat"
            board.isStaleMate -> "Stalemate"
            board.isInsufficientMaterial -> "Remis: materi tidak cukup"
            board.isRepetition -> "Remis: posisi berulang tiga kali"
            board.halfMoveCounter >= 100 -> "Remis: aturan 50 langkah"
            else -> null
        }
        return Position(
            board.fen, squares, white,
            if (result == null) board.legalMoves().map { it.toString().lowercase() } else emptyList(),
            if (board.isKingAttacked) board.getKingSquare(board.sideToMove).ordinal else null,
            result, if (result == "Skakmat") !white else null,
            list.toSanArray().toList()
        )
    }

    /** Mengubah input (e2e4, e7e8q, O-O) menjadi UCI legal, atau null. */
    fun resolve(pos: Position, move: String): String? {
        val rank = if (pos.whiteTurn) "1" else "8"
        if (move.startsWith("O") && pos.squares[if (pos.whiteTurn) 4 else 60].lowercaseChar() != 'k') return null
        val uci = when (move) {
            "O-O" -> "e${rank}g$rank"
            "O-O-O" -> "e${rank}c$rank"
            else -> move
        }
        return pos.legal.firstOrNull { it == uci } ?: pos.legal.firstOrNull { it == uci + "q" }
    }

    fun pretty(uci: String) = uci.substring(0, 2) + "-" + uci.substring(2, 4) +
        if (uci.length > 4) "=" + uci.substring(4).uppercase() else ""

    fun movetext(san: List<String>) = san.chunked(2).withIndex()
        .joinToString(" ") { (i, m) -> "${i + 1}. ${m.joinToString(" ")}" }
}
