package com.aichessarena

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import org.json.JSONArray
import org.json.JSONObject

class GameViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("arena", 0)

    var white by mutableStateOf(prefs.getString("white", "Claude")!!); private set
    var black by mutableStateOf(prefs.getString("black", "Gemini")!!); private set
    var antiHalu by mutableStateOf(prefs.getBoolean("anti", true)); private set
    var haluWhite by mutableIntStateOf(prefs.getInt("hw", 0)); private set
    var haluBlack by mutableIntStateOf(prefs.getInt("hb", 0)); private set
    var plies by mutableStateOf(load()); private set
    var position by mutableStateOf(ChessGame.position(plies.map { it.uci })); private set
    var error by mutableStateOf<String?>(null); private set
    var answer by mutableStateOf("")
    var message by mutableStateOf<String?>(null)

    val activeName get() = if (position.whiteTurn) white else black
    val prompt get() = PromptBuilder.build(position, plies, white, black, antiHalu, error)

    fun submit() {
        if (position.result != null) return
        if (answer.isBlank()) { message = "Tempel jawaban AI dulu"; return }
        when (val r = ResponseParser.parse(answer)) {
            Reply.IsPrompt -> message = "Itu promptnya, bukan jawaban AI"
            Reply.WrongTarget -> message = "Salah tujuan: kirim prompt ini ke $activeName"
            is Reply.Bad -> halu(r.reason)
            is Reply.Ok -> {
                val uci = ChessGame.resolve(position, r.move) ?: return halu("langkah ilegal: ${r.move}")
                update(plies + Ply(uci, "", r.dialog))
                answer = ""
                message = "Langkah sah: ${ChessGame.pretty(uci)}"
            }
        }
    }

    private fun halu(reason: String) {
        if (position.whiteTurn) haluWhite++ else haluBlack++
        error = reason
        message = "$activeName halu: $reason"
        save()
    }

    private fun update(new: List<Ply>) {
        val pos = ChessGame.position(new.map { it.uci })
        plies = new.mapIndexed { i, p -> p.copy(san = pos.san[i]) }
        position = pos
        error = null
        save()
    }

    fun undo() { if (plies.isNotEmpty()) update(plies.dropLast(1)) }
    fun reset() { haluWhite = 0; haluBlack = 0; answer = ""; update(emptyList()) }
    fun rename(w: String, b: String) { white = w; black = b; save() }
    fun toggleAnti(on: Boolean) { antiHalu = on; save() }

    fun pgn(): String {
        val score = when { position.result == null -> "*"; position.winnerWhite == true -> "1-0"
            position.winnerWhite == false -> "0-1"; else -> "1/2-1/2" }
        return "[Event \"AI Chess Arena\"]\n[White \"$white\"]\n[Black \"$black\"]\n[Result \"$score\"]\n\n" +
            "{${position.result ?: "Berlangsung"}. Total langkah ${plies.size}. Halu: $white $haluWhite, $black $haluBlack}\n" +
            "${ChessGame.movetext(position.san)} $score".trim()
    }

    private fun save() {
        val moves = JSONArray(plies.map { JSONObject().put("u", it.uci).put("s", it.san).put("d", it.dialog) })
        prefs.edit().putString("white", white).putString("black", black).putBoolean("anti", antiHalu)
            .putInt("hw", haluWhite).putInt("hb", haluBlack).putString("plies", moves.toString()).apply()
    }

    private fun load(): List<Ply> {
        val a = JSONArray(prefs.getString("plies", "[]"))
        return List(a.length()) { a.getJSONObject(it).run { Ply(getString("u"), getString("s"), getString("d")) } }
    }
}
