# DragonMine (v1.12)

Offline Simplified Chinese sentence-mining app for immersion learning — built for **Android (APK + Home Screen widgets)** and **iPad / Desktop (Python 3 local server)**, with direct `.apkg` export to AnkiDroid / AnkiMobile.

## Features
- **Screenshot Editor:** Crop with auto-zoom, cover/blur/draw over on-screen subtitles (masked Front, unblurred Back), plus 1-tap bottom subtitle bar presets and persistent Undo.
- **Offline Chinese OCR:** Bundled Tesseract WASM + `chi_sim` model to extract Simplified Chinese directly from cropped screenshots.
- **Flexible Cloze Builder:** Word & character (`1字`) segmentation, `Blank 1–4` groups, merge adjacent chips, split clozes into separate atomic cards, live cloze preview, and optional inline Front hints (`{{c1::word::hint}}`).
- **Offline Auto-Pinyin & TTS:** Phrase-aware dictionary pinyin with tone colors (bolded/highlighted for clozed words on Back) + `{{tts zh_CN}}` support in Anki.
- **Cards Manager & Backup:** Search/filter (`All / New / Exported`), inline line/image/info editing, JSON backup & restore, and optional multi-line story context on export.

## Structure
- `android/` — Native Android WebView + Java `.apkg` builder + 4x2 / 4x1 Home Screen widgets + daily reminder (`AndroidManifest.xml`, `src/`, `res/`, `assets/`).
- `server/` — Zero-dependency Python 3 server (`server.py`) for iPad Safari / desktop.

## Quick Start (Python Server)
```bash
cd server
python3 server.py
```
Open `http://localhost:8765` on your computer or `http://<your-ip>:8765` in Safari on iPad (**Share → Add to Home Screen**).

## Releases
Prebuilt `DragonMine-v1.12.apk` and `DragonMine-Server-v1.12.zip` are attached in the **Releases** tab.
