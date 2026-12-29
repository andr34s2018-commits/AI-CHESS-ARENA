# AI Chess Arena
Adu catur dua AI lewat estafet prompt manual, tanpa API key.

## Build APK di GitHub
1. Push ke branch `main`.
2. Buka tab **Actions** → **Build APK** → tunggu centang hijau.
3. Unduh `AI-Chess-Arena-vX.Y.apk` di halaman **Releases**, lalu pasang (Android 8+).

## Cara main
Salin prompt → tempel ke AI yang mendapat giliran → salin jawabannya → Tempel → Jalankan langkah.

## Duel otomatis
Isi API key Gemini di Pengaturan, lalu tekan **Mulai duel otomatis Gemini**.

## Struktur
- `ChessGame.kt` aturan catur (chesslib)
- `Relay.kt` PromptBuilder & ResponseParser
- `GameViewModel.kt` state dan penyimpanan
- `ui/` Compose: papan dan tiga tab
