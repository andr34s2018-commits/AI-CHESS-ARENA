package com.aichessarena.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.aichessarena.ChessGame
import com.aichessarena.GameViewModel
import com.aichessarena.Ply
import com.aichessarena.Provider

private val Gold = Color(0xFFF2A93B)
private val Blue = Color(0xFF6FB1FF)
private val colors = darkColorScheme(
    primary = Gold, onPrimary = Color(0xFF2B1800), secondary = Blue,
    background = Color(0xFF17100C), surface = Color(0xFF17100C),
    surfaceVariant = Color(0xFF2A1D15), surfaceContainerHighest = Color(0xFF2A1D15)
)

@Composable
fun ArenaApp(vm: GameViewModel) = MaterialTheme(colors) {
    var tab by remember { mutableIntStateOf(0) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) { vm.message?.let { snackbar.showSnackbar(it); vm.message = null } }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TabRow(tab, Modifier.statusBarsPadding()) {
                listOf("Papan", "Dasbor", "Log", "Pengaturan").forEachIndexed { i, t ->
                    Tab(tab == i, { tab = i }, text = { Text(t, maxLines = 1, style = MaterialTheme.typography.labelMedium) })
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).imePadding().fillMaxSize()) {
            when (tab) { 0 -> PlayTab(vm); 1 -> DashboardTab(vm); 2 -> LogTab(vm); else -> SettingsTab(vm) }
        }
    }
}

@Composable
private fun PlayTab(vm: GameViewModel) {
    val clip = LocalClipboardManager.current
    var showPrompt by remember { mutableStateOf(false) }
    val pos = vm.position
    Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text("${vm.white}\nMenang: ${vm.winsWhite}\nHalu: ${vm.haluWhite}", color = Gold, fontWeight = if (pos.whiteTurn) FontWeight.Bold else FontWeight.Normal)
            Text("Seri: ${vm.draws}")
            Text("${vm.black}\nMenang: ${vm.winsBlack}\nHalu: ${vm.haluBlack}", color = Blue, fontWeight = if (!pos.whiteTurn) FontWeight.Bold else FontWeight.Normal)
        }
        vm.status?.let { Text(it, color = Gold) }
        ChessBoard(pos, vm.plies.lastOrNull()?.uci, vm.plies.size)
        if (pos.result == null) {
            Button({ if (vm.running) vm.stopDuel() else vm.startDuel() }, Modifier.fillMaxWidth()) {
                Text(if (vm.running) "Jeda duel" else "Mulai duel otomatis")
            }
        }
        vm.plies.withIndex().toList().takeLast(3).forEach { (i, p) -> Bubble(vm, i, p) }
        if (pos.result != null) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    val winner = pos.winnerWhite?.let { "Pemenang: ${if (it) vm.white else vm.black}" } ?: "Tidak ada pemenang"
                    Text(pos.result, style = MaterialTheme.typography.headlineSmall, color = Gold)
                    Text("$winner\nTotal langkah: ${vm.plies.size}\nHalu: ${vm.white} ${vm.haluWhite}, ${vm.black} ${vm.haluBlack}")
                    Button({ vm.reset() }) { Text("Main lagi") }
                }
            }
            return@Column
        }
        Text("Giliran ${vm.activeName}" + if (pos.checkSquare != null) ", raja sedang skak!" else "",
            color = if (pos.checkSquare != null) MaterialTheme.colorScheme.error else if (pos.whiteTurn) Gold else Blue)
        vm.error?.let { Text("Ditolak, $it", color = MaterialTheme.colorScheme.error) }
        Button({ clip.setText(AnnotatedString(vm.prompt)); vm.message = "Prompt untuk ${vm.activeName} disalin" }, Modifier.fillMaxWidth()) {
            Text(if (vm.error == null) "Salin prompt" else "Salin prompt koreksi")
        }
        TextButton({ showPrompt = !showPrompt }) { Text(if (showPrompt) "Sembunyikan prompt" else "Lihat prompt") }
        if (showPrompt) Card { Text(vm.prompt, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall) }
        OutlinedTextField(vm.answer, { vm.answer = it }, Modifier.fillMaxWidth(), label = { Text("Tempel jawaban AI") }, minLines = 3, maxLines = 8)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ vm.answer = clip.getText()?.text.orEmpty() }) { Text("Tempel") }
            Button({ vm.submit() }, Modifier.weight(1f), enabled = !vm.running) { Text("Jalankan langkah") }
        }
    }
}

@Composable
private fun LogTab(vm: GameViewModel) {
    val clip = LocalClipboardManager.current
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.padding(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ vm.undo() }, enabled = vm.plies.isNotEmpty()) { Text("Undo") }
            OutlinedButton({ confirm = true }) { Text("Reset") }
            Button({ clip.setText(AnnotatedString(vm.pgn())); vm.message = "PGN disalin" }) { Text("Salin PGN") }
        }
        if (vm.plies.isEmpty()) Text("Belum ada langkah. Salin prompt di tab Papan untuk mulai.", Modifier.padding(top = 16.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
            itemsIndexed(vm.plies) { i, p ->
                Bubble(vm, i, p)
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Reset pertandingan?") },
        text = { Text("Semua langkah dan skor halu akan dihapus.") },
        confirmButton = { TextButton({ vm.reset(); confirm = false }) { Text("Reset") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Batal") } }
    )
}

@Composable
private fun DashboardTab(vm: GameViewModel) {
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Pertandingan selesai: ${vm.winsWhite + vm.winsBlack + vm.draws}")
        StatCard(vm.white, Gold, "Menang" to vm.winsWhite, "Halu" to vm.totalHaluWhite)
        StatCard(vm.black, Blue, "Menang" to vm.winsBlack, "Halu" to vm.totalHaluBlack)
        StatCard("Hasil seri", Color.White, "Seri" to vm.draws)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Permainan selesai dalam berapa langkah", style = MaterialTheme.typography.titleMedium)
                if (vm.games.isEmpty()) Text("Belum ada permainan selesai.")
                vm.games.withIndex().toList().asReversed().take(30).forEach { (i, g) ->
                    val who = when (g.winner) { 0 -> "${vm.white} menang"; 1 -> "${vm.black} menang"; else -> "Seri" }
                    Text("#${i + 1}: $who dalam ${g.moves} langkah (${g.reason})")
                }
            }
        }
        OutlinedButton({ confirm = true }) { Text("Reset statistik") }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Reset statistik?") },
        text = { Text("Jumlah menang, seri, halu, dan riwayat permainan akan dihapus.") },
        confirmButton = { TextButton({ vm.resetScore(); confirm = false }) { Text("Reset") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Batal") } }
    )
}

@Composable
private fun StatCard(title: String, color: Color, vararg stats: Pair<String, Int>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, color = color, style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth()) {
                stats.forEach { (label, value) ->
                    Column(Modifier.weight(1f)) {
                        Text("$value", style = MaterialTheme.typography.displaySmall, color = color)
                        Text(label)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTab(vm: GameViewModel) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(2) { i ->
            val api = vm.apis[i]
            Text(if (i == 0) "Pemain 1 (jalan duluan)" else "Pemain 2", color = if (i == 0) Gold else Blue,
                style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(if (i == 0) vm.white else vm.black,
                { if (i == 0) vm.rename(it, vm.black) else vm.rename(vm.white, it) },
                Modifier.fillMaxWidth(), label = { Text("Nama AI") }, singleLine = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Provider.entries.forEach { p ->
                    FilterChip(api.provider == p, { vm.setProvider(i, p) }, label = { Text(p.label) })
                }
            }
            OutlinedTextField(api.key, { vm.setApi(i, it, api.model) }, Modifier.fillMaxWidth(),
                label = { Text("API key ${api.provider.label}") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            OutlinedTextField(api.model, { vm.setApi(i, api.key, it) }, Modifier.fillMaxWidth(), label = { Text("Model") }, singleLine = true)
            OutlinedButton({ vm.test(i) }) { Text("Tes koneksi") }
            if (vm.testResult[i].isNotEmpty()) Text(vm.testResult[i], style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Mode Bebas")
                Text("AI diberi tahu bebas bergerak tanpa aturan. Langkah ilegal tetap dijalankan dan dihitung halu.", style = MaterialTheme.typography.bodySmall)
            }
            Switch(vm.freeMode, { vm.toggleFree(it) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Mode Anti-Halu")
                Text("Hanya berlaku saat Mode Bebas mati: daftar langkah legal disertakan dan langkah ilegal ditolak.", style = MaterialTheme.typography.bodySmall)
            }
            Switch(vm.antiHalu && !vm.freeMode, { vm.toggleAnti(it) }, enabled = !vm.freeMode)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Suara AI (TTS)", Modifier.weight(1f))
            Switch(vm.ttsOn, { vm.toggleTts(it) })
        }
    }
}

@Composable
private fun Bubble(vm: GameViewModel, i: Int, p: Ply) {
    val isWhite = i % 2 == 0
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (isWhite) Alignment.Start else Alignment.End) {
        Text("${i / 2 + 1}. ${if (isWhite) vm.white else vm.black}: ${p.san} (${ChessGame.pretty(p.uci)})", color = if (isWhite) Gold else Blue)
        if (p.dialog.isNotBlank()) Card(Modifier.widthIn(max = 300.dp)) { Text(p.dialog, Modifier.padding(10.dp)) }
    }
}
