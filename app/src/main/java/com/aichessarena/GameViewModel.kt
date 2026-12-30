package com.aichessarena

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

data class PlayerApi(val provider: Provider, val key: String, val model: String)

data class GameRecord(val winner: Int, val moves: Int, val reason: String)

class GameViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("arena", 0)

    var white by mutableStateOf(prefs.getString("white", "AI 1")!!); private set
    var black by mutableStateOf(prefs.getString("black", "AI 2")!!); private set
    var antiHalu by mutableStateOf(prefs.getBoolean("anti", true)); private set
    var haluWhite by mutableIntStateOf(prefs.getInt("hw", 0)); private set
    var haluBlack by mutableIntStateOf(prefs.getInt("hb", 0)); private set
    var plies by mutableStateOf(load()); private set
    var position by mutableStateOf(ChessGame.position(plies.map { it.uci })); private set
    var error by mutableStateOf<String?>(null); private set
    var answer by mutableStateOf("")
    var message by mutableStateOf<String?>(null)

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

    fun resetScore() { winsWhite = 0; winsBlack = 0; draws = 0; totalHaluWhite = 0; totalHaluBlack = 0; storeGames(emptyList()); saveScore() }

    private fun saveScore() = prefs.edit().putInt("ww", winsWhite).putInt("wb", winsBlack).putInt("dr", draws)
        .putInt("tw", totalHaluWhite).putInt("tb", totalHaluBlack).apply()

    private suspend fun speakLast() {
        val i = plies.lastIndex
        if (ttsOn && i >= 0) speaker.speak(plies[i].dialog, i % 2 == 0)
    }

    override fun onCleared() = speaker.shutdown()

    var apis by mutableStateOf(listOf(loadApi(0), loadApi(1))); private set
    var totalHaluWhite by mutableIntStateOf(prefs.getInt("tw", 0)); private set
    var totalHaluBlack by mutableIntStateOf(prefs.getInt("tb", 0)); private set

    private fun loadApi(i: Int, p: Provider = Provider.valueOf(prefs.getString("prov$i", "GEMINI")!!)) =
        PlayerApi(p, prefs.getString("key$i${p.name}", "")!!, prefs.getString("model$i${p.name}", p.defaultModel)!!)

    fun setProvider(i: Int, p: Provider) {
        prefs.edit().putString("prov$i", p.name).apply()
        apis = apis.mapIndexed { n, old -> if (n == i) loadApi(i, p) else old }
    }

    fun setApi(i: Int, key: String, model: String) {
        val p = apis[i].provider
        prefs.edit().putString("key$i${p.name}", key).putString("model$i${p.name}", model).apply()
        apis = apis.mapIndexed { n, old -> if (n == i) PlayerApi(p, key, model) else old }
    }

    var testResult by mutableStateOf(listOf("", "")); private set

    private fun showTest(i: Int, text: String) { testResult = testResult.mapIndexed { n, old -> if (n == i) text else old } }

    fun test(i: Int) {
        val api = apis[i]
        if (api.key.isBlank()) return showTest(i, "Isi API key dulu")
        showTest(i, "Menguji ${api.model}...")
        viewModelScope.launch {
            showTest(i, try {
                val reply = withContext(Dispatchers.IO) { AiClient.ask(api.provider, api.key, api.model, "Balas hanya dengan kata: OK") }
                "Berhasil. Jawaban: ${reply.take(80)}"
            } catch (e: Exception) {
                "Gagal. ${e.message}"
            })
        }
    }

    fun startDuel() {
        if (running || position.result != null) return
        val missing = apis.indexOfFirst { it.key.isBlank() }
        if (missing >= 0) { message = "Isi API key ${if (missing == 0) white else black} di Pengaturan"; return }
        running = true
        job = viewModelScope.launch {
            var fails = 0
            var retries = 0
            var end: String? = null
            while (position.result == null && end == null) {
                status = "$activeName sedang berpikir..."
                val api = apis[if (position.whiteTurn) 0 else 1]
                val models = (listOf(api.model) + api.provider.backups).distinct()
                val model = models[retries % models.size]
                val started = System.currentTimeMillis()
                val text = PromptBuilder.build(position, plies, white, black, antiHalu, error, auto = true, free = freeMode)
                try {
                    val reply = withContext(Dispatchers.IO) { AiClient.ask(api.provider, api.key, model, text) }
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
                    val temporary = e is java.net.SocketTimeoutException ||
                        (e is ApiError && e.code in listOf(404, 408, 429, 500, 502, 503))
                    if (temporary && ++retries <= 6) {
                        status = "$model gagal: ${e.message}\nMencoba lagi..."
                        delay(if (retries % 3 == 0) 30_000L else 3_000L)
                    } else end = "Duel dijeda. ${e.message}"
                }
            }
            status = end
            running = false
        }
    }

    fun stopDuel() { job?.cancel(); speech?.cancel(); speaker.stop(); running = false; status = null }

    var freeMode by mutableStateOf(prefs.getBoolean("free", true)); private set
    var games by mutableStateOf(loadGames()); private set

    fun toggleFree(on: Boolean) { freeMode = on; error = null; prefs.edit().putBoolean("free", on).apply() }

    private fun loadGames(): List<GameRecord> {
        val a = JSONArray(prefs.getString("games", "[]"))
        return List(a.length()) { a.getJSONObject(it).run { GameRecord(getInt("w"), getInt("n"), getString("r")) } }
    }

    private fun storeGames(list: List<GameRecord>) {
        games = list
        val a = JSONArray(list.map { JSONObject().put("w", it.winner).put("n", it.moves).put("r", it.reason) })
        prefs.edit().putString("games", a.toString()).apply()
    }

    private fun finishGame() {
        val result = position.result ?: return
        score(1)
        val winner = when (position.winnerWhite) { true -> 0; false -> 1; null -> -1 }
        storeGames(games + GameRecord(winner, plies.size, result))
    }

    val activeName get() = if (position.whiteTurn) white else black
    val prompt get() = PromptBuilder.build(position, plies, white, black, antiHalu, error, free = freeMode)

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
                val uci = ChessGame.resolve(position, r.move, freeMode) ?: return halu("langkah ilegal: ${r.move}").let { false }
                val illegal = uci !in position.legal
                val mover = activeName
                if (illegal) countHalu()
                update(plies + Ply(uci, "", r.dialog))
                finishGame()
                message = if (illegal) "$mover halu, langkah ilegal tetap dijalankan: ${ChessGame.pretty(uci)}"
                    else "Langkah sah: ${ChessGame.pretty(uci)}"
                return true
            }
        }
        return false
    }

    private fun countHalu() {
        if (position.whiteTurn) { haluWhite++; totalHaluWhite++ } else { haluBlack++; totalHaluBlack++ }
        saveScore()
    }

    private fun halu(reason: String) {
        countHalu()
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
        if (position.result != null) { score(-1); storeGames(games.dropLast(1)) }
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
