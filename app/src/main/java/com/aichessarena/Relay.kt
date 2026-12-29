package com.aichessarena

sealed interface Reply {
    data class Ok(val move: String, val dialog: String) : Reply
    data class Bad(val reason: String) : Reply
    data object WrongTarget : Reply
    data object IsPrompt : Reply
}

object PromptBuilder {
    const val MARK = "[AI CHESS ARENA]"

    fun build(pos: Position, plies: List<Ply>, white: String, black: String, antiHalu: Boolean, error: String?): String {
        val me = if (pos.whiteTurn) white else black
        val foe = if (pos.whiteTurn) black else white
        val color = if (pos.whiteTurn) "PUTIH (huruf besar)" else "HITAM (huruf kecil)"
        val diagram = (7 downTo 0).joinToString("\n") { r ->
            "${r + 1} " + (0..7).joinToString(" ") { f -> pos.squares[r * 8 + f].let { if (it == ' ') "." else "$it" } }
        } + "\n  a b c d e f g h"
        return buildString {
            appendLine("$MARK Kamu adalah $me, bermain sebagai $color melawan $foe.")
            appendLine("Jika kamu bukan $me, balas hanya: SALAH TUJUAN")
            if (error != null) appendLine("\nKOREKSI: jawabanmu sebelumnya ditolak ($error). Perbaiki.")
            appendLine("\nFEN: ${pos.fen}\n$diagram")
            appendLine("\nRiwayat SAN: ${ChessGame.movetext(pos.san).ifEmpty { "(belum ada)" }}")
            appendLine("Riwayat UCI: ${plies.joinToString(" ") { it.uci }.ifEmpty { "(belum ada)" }}")
            val chat = plies.withIndex().toList().takeLast(6).filter { it.value.dialog.isNotBlank() }
                .joinToString("\n") { (i, p) -> "${if (i % 2 == 0) white else black}: ${p.dialog}" }
            if (chat.isNotEmpty()) appendLine("\nObrolan terakhir:\n$chat\nDi DIALOG, balas ucapan $foe secara nyambung.")
            if (antiHalu) appendLine("\nLangkah legal (WAJIB pilih salah satu): ${pos.legal.joinToString(", ") { ChessGame.pretty(it) }}")
            appendLine("\nJawab PERSIS dengan format:")
            appendLine("LANGKAH: asal-tujuan (contoh: e2-e4; promosi: e7-e8=Q)")
            append("DIALOG: komentar singkat / psywar")
        }
    }
}

object ResponseParser {
    private val moveLine = Regex("(?im)^\\W*LANGKAH\\W*?:[\\s*_`]*([A-Za-z0-9=\\-+#]+)")
    private val dialog = Regex("(?is)DIALOG\\W*?:[\\s*_]*(.*)")
    private val coords = Regex("([a-h][1-8])[-x]?([a-h][1-8])=?([qrbn])?[+#]?")

    fun parse(text: String): Reply {
        if (text.contains(PromptBuilder.MARK)) return Reply.IsPrompt
        val raw = moveLine.findAll(text).lastOrNull()?.groupValues?.get(1)
        if (raw == null) {
            return if (text.contains("SALAH TUJUAN", true)) Reply.WrongTarget
            else Reply.Bad("format salah: baris LANGKAH tidak ditemukan")
        }
        val castle = raw.uppercase().replace('0', 'O').trimEnd('+', '#')
        val move = if (castle == "O-O" || castle == "O-O-O") castle else
            coords.matchEntire(raw.lowercase())?.let { it.groupValues.drop(1).joinToString("") }
                ?: return Reply.Bad("format langkah \"$raw\" salah")
        return Reply.Ok(move, dialog.find(text)?.groupValues?.get(1)?.trim(' ', '\n', '`', '*') ?: "")
    }
}
