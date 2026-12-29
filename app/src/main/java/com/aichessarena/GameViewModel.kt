package com.aichessarena

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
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

    var apiKey by mutableStateOf(prefs.getString("key", "")!!); private set
    var modelWhite by mutableStateOf(prefs.getString("mw", "gemini-3.5-flash-lite")!!); private set
    var modelBlack by mutableStateOf(prefs.getString("mb", "gemini-3.5-flash-lite")!!); private set
    var running by mutableStateOf(false); private set
    var status by mutableStateOf<String?>(null); private set
    private var job: Job? = null
    private var speech: Job? = null
    private val speaker = Speaker(app)
    var ttsOn by mutableStateOf(prefs.getBoolean("tts", true)); private set
    var winsWhite by mutableIntStateOf(prefs.getInt("ww", 0)); private set
    var winsBlack by mutableIntStateOf(prefs.getInt("wb", 0)); private set
    var draws by mutableIntStateOf(prefs.getInt("dr", 0)); private set

    fun toggleTts(on: Boolean) {
        ttsOn = on
        if (!on) speaker.stop()
        prefs.edit().putBoolean("tts", on).apply()
    }

    private fun score(delta: Int) {
        when (position.winnerWhite) {
            true -> winsWhite = (winsWhite + delta).coerceAtLeast(0)
            false -> winsBlack = (winsBlack + delta).coerceAtLeast(0)
            null -> draws = (draws + delta).coerceAtLeast(0)
        }
        saveScore()
    }

    fun resetScore() { winsWhite = 0; winsBlack = 0; draws = 0; saveScore() }

    private fun saveScore() = prefs.edit().putInt("ww", winsWhite).putInt("wb", winsBlack).putInt("dr", draws).apply()

    private suspend fun speakLast() {
        val i = plies.lastIndex
        if (ttsOn && i >= 0) speaker.speak(plies[i].dialog, i % 2 == 0)
    }

    override fun onCleared() = speaker.shutdown()

    fun setApi(key: String, white: String, black: String) {
        apiKey = key; modelWhite = white; modelBlack = black
        prefs.edit().putString("key", key).putString("mw", white).putString("mb", black).apply()
    }

    fun startDuel() {
        if (running || position.result != null) return
        if (apiKey.isBlank()) { message = "Isi API key Gemini di Pengaturan"; return }
        running = true
        job = viewModelScope.launch {
            var fails = 0
            var retries = 0
            var end: String? = null
            while (position.result == null && end == null) {
                status = "$activeName sedang berpikir..."
                val chosen = if (position.whiteTurn) modelWhite else modelBlack
                val models = (listOf(chosen) + listOf("gemini-3.5-flash-lite", "gemini-3.1-flash-lite", "gemini-flash-lite-latest")).distinct()
                val model = models[retries % models.size]
                val key = apiKey
                val started = System.currentTimeMillis()
                val text = PromptBuilder.build(position, plies, white, black, antiHalu, error, auto = true)
                try {
                    val reply = withContext(Dispatchers.IO) { Gemini.ask(key, model, text) }
                    retries = 0
                    if (play(reply)) {
                        fails = 0
                        status = "Mendengarkan komentar..."
                        speakLast()
                    } else fails++
                    if (fails >= 3) end = "Duel dijeda setelah 3 kali gagal. Jawaban terakhir: ${reply.take(150).ifBlank { "(kosong)" }}"
                    else if (position.result == null) delay((5_000 - (System.currentTimeMillis() - started)).coerceAtLeast(700))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (e is ApiError && e.code in listOf(404, 429, 503) && ++retries <= 6) {
                        status = "$model gagal (HTTP ${e.code}), mencoba lagi..."
                        delay(if (retries % 3 == 0) 30_000L else 3_000L)
                    } else end = "Duel dijeda. ${e.message}"
                }
            }
            status = end
            running = false
        }
    }

    fun stopDuel() { job?.cancel(); speech?.cancel(); speaker.stop(); running = false; status = null }

    val activeName get() = if (position.whiteTurn) white else black
    val prompt get() = PromptBuilder.build(position, plies, white, black, antiHalu, error)

    fun submit() {
        if (position.result != null) return
        if (answer.isBlank()) { message = "Tempel jawaban AI dulu"; return }
        if (play(answer)) {
            answer = ""
            speech?.cancel()
            speech = viewModelScope.launch { speakLast() }
        }
    }

    private fun play(text: String): Boolean {
        when (val r = ResponseParser.parse(text)) {
            Reply.IsPrompt -> message = "Itu promptnya, bukan jawaban AI"
            Reply.WrongTarget -> message = "Salah tujuan: kirim prompt ini ke $activeName"
            is Reply.Bad -> halu(r.reason)
            is Reply.Ok -> {
                val uci = ChessGame.resolve(position, r.move) ?: return halu("langkah ilegal: ${r.move}").let { false }
                update(plies + Ply(uci, "", r.dialog))
                if (position.result != null) score(1)
                message = "Langkah sah: ${ChessGame.pretty(uci)}"
                return true
            }
        }
        return false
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

    fun undo() {
        stopDuel()
        if (plies.isEmpty()) return
        if (position.result != null) score(-1)
        update(plies.dropLast(1))
    }
    fun reset() { stopDuel(); haluWhite = 0; haluBlack = 0; answer = ""; update(emptyList()) }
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
