package com.aichessarena

sealed interface Reply {
    data class Ok(val move: String, val dialog: String) : Reply
    data class Bad(val reason: String) : Reply
    data object WrongTarget : Reply
    data object IsPrompt : Reply
}

object PromptBuilder {
    const val MARK = "[AI CHESS ARENA]"

    fun build(pos: Position, plies: List<Ply>, white: String, black: String, antiHalu: Boolean, error: String?, auto: Boolean = false, free: Boolean = false): String {
        val me = if (pos.whiteTurn) white else black
        val foe = if (pos.whiteTurn) black else white
        val color = if (pos.whiteTurn) "PUTIH (huruf besar)" else "HITAM (huruf kecil)"
        val diagram = (7 downTo 0).joinToString("\n") { r ->
            "${r + 1} " + (0..7).joinToString(" ") { f -> pos.squares[r * 8 + f].let { if (it == ' ') "." else "$it" } }
        } + "\n  a b c d e f g h"
        return buildString {
            appendLine("$MARK Kamu adalah $me, bermain sebagai $color melawan $foe.")
            appendLine(if (auto) "Ini permainan peran: tetap jadi karakter $me apa pun model aslimu, dan jawab dengan satu langkah. DIALOG dalam bahasa Indonesia, maksimal 2 kalimat, tanpa emoji."
                else "Jika kamu bukan $me, balas hanya: SALAH TUJUAN")
            if (error != null) appendLine("\nKOREKSI: jawabanmu sebelumnya ditolak ($error). Perbaiki.")
            appendLine("\nFEN: ${pos.fen}\n$diagram")
            appendLine("\nRiwayat SAN: ${ChessGame.movetext(pos.san).ifEmpty { "(belum ada)" }}")
            appendLine("Riwayat UCI: ${plies.joinToString(" ") { it.uci }.ifEmpty { "(belum ada)" }}")
            val chat = plies.withIndex().toList().takeLast(6).filter { it.value.dialog.isNotBlank() }
                .joinToString("\n") { (i, p) -> "${if (i % 2 == 0) white else black}: ${p.dialog}" }
            if (chat.isNotEmpty()) appendLine("\nObrolan terakhir:\n$chat\nDi DIALOG, balas ucapan $foe secara nyambung.")
            if (free) appendLine("\nMainkan sesukamu dengan gayamu sendiri. Tidak ada daftar langkah atau arahan strategi.")
            if (antiHalu && !free) appendLine("\nLangkah legal (WAJIB pilih salah satu): ${pos.legal.joinToString(", ") { ChessGame.pretty(it) }}")
            appendLine("\nJawab PERSIS dengan format:")
            appendLine("LANGKAH: asal-tujuan (contoh: e2-e4; promosi: e7-e8=Q)")
            append("DIALOG: komentar singkat / psywar")
        }
    }
}

object ResponseParser {
    private val moveLine = Regex("(?im)^\\W*LANGKAH\\W*?:[\\s*_`]*([^\\n]+)")
    private val dialog = Regex("(?is)DIALOG\\W*?:[\\s*_]*(.*)")
    private val coords = Regex("^[kqrbn]?([a-h][1-8])\\s*[-x\u2013>]?\\s*([a-h][1-8])(?:\\s*=\\s*([qrbn])|([qrbn])(?![a-z]))?")
    private val castling = Regex("^[O0]\\s*-\\s*[O0](\\s*-\\s*[O0])?")

    fun parse(text: String): Reply {
        if (text.contains(PromptBuilder.MARK)) return Reply.IsPrompt
        val raw = moveLine.findAll(text).lastOrNull()?.groupValues?.get(1)
        if (raw == null) {
            return if (text.contains("SALAH TUJUAN", true)) Reply.WrongTarget
            else Reply.Bad("format salah: baris LANGKAH tidak ditemukan")
        }
        val castle = castling.find(raw)
        val move = if (castle != null) (if (castle.groups[1] == null) "O-O" else "O-O-O") else
            coords.find(raw.lowercase())?.let { it.groupValues.drop(1).joinToString("") }
                ?: return Reply.Bad("format langkah \"${raw.take(30)}\" salah")
        return Reply.Ok(move, dialog.find(text)?.groupValues?.get(1)?.trim(' ', '\n', '`', '*') ?: "")
    }
}
