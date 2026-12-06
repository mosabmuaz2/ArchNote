<div align="center">

<img src="docs/assets/archnote_icon.png" alt="ArchNote App Icon" width="110" height="110" />

# ArchNote

**Tablet-First Engineering & STEM Digital Notebook for Android**

[![Android](https://img.shields.io/badge/Android-10%2B%20(API%2029--36)-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg?style=flat-square)](LICENSE)
[![Latest Release](https://img.shields.io/github/v/release/mosabmuaz2/ArchNote?style=flat-square&label=Release&color=2F6FED)](https://github.com/mosabmuaz2/ArchNote/releases/latest)

[Download APK](#-download--installation-direct-apk) • [Screenshots](#-screenshots) • [Key Features](#-key-features) • [Build from Source](#-build-from-source)

</div>

---

## Overview

**ArchNote** is a 100% offline, open-source digital notebook built specifically for **engineering, architecture, and STEM students** on large Android tablets (12.5"+). Designed around a hardware-accelerated stylus pipeline and distraction-free study ergonomics, ArchNote combines ultra-low-latency handwriting, a floating ClassWiz-inspired 2D scientific calculator, offline handwritten math solving, precision engineering geometry tools, and expandable-margin PDF lecture annotation — all with zero subscriptions, zero cloud lock-in, and full vector export.

---

## 📸 Screenshots

<p align="center">
  <img src="docs/screenshots/01-library.png" alt="ArchNote Library — Folders, Covers, and Multi-Tab Workspace" width="92%" />
  <br />
  <em><b>Academic Library &amp; Multi-Tab Workspace</b> — Subject folders, procedural notebook covers, favorites, and instant document tabs.</em>
</p>

| Engineering Canvas & Parametric Ink | Floating ClassWiz 2D Scientific Calculator |
| :---: | :---: |
| <img src="docs/screenshots/02-editor-handwriting.png" alt="Engineering Canvas with Beam Diagram and Force Vector Decomposition" width="100%" /> | <img src="docs/screenshots/03-classwiz-calculator.png" alt="Floating ClassWiz-style 2D Scientific Calculator over Canvas" width="100%" /> |
| *Low-latency stylus ink, millimeter grids, dimension lines, beam supports, and force-vector diagrams.* | *Zero-IME 2D natural-display calculator (`CALC`, `EQN`, `TABLE`, `CONV`) with one-tap canvas insertion.* |

| PDF Lecture Annotation & Margin Expansion | Live-Thumbnail Page Manager Grid |
| :---: | :---: |
| <img src="docs/screenshots/04-pdf-annotation.png" alt="PDF Lecture Annotation with +50% Right Margin Expansion" width="100%" /> | <img src="docs/screenshots/05-page-manager.png" alt="Live-Thumbnail Page Manager Grid" width="100%" /> |
| *Smooth vertical/horizontal PDF scrolling with `+50% Right` and `+50% Bottom` gridded note margins.* | *Live-rendered thumbnails, bookmarks, multi-select actions, and quick page reordering.* |

---

## ✨ Key Features

### ✍️ Precision Ink & Palm-Safe Writing
- **`androidx.ink` Ultra-Low-Latency Stylus Engine:** Hardware-accelerated wet-to-dry ink rendering with `androidx.input:input-motionprediction` for fluid 120Hz tablet responsiveness.
- **Scribble-to-Erase:** Natural scratch-out gesture that discards the scribble stroke cleanly without switching tools.
- **Manual Writing Lock (`🔒`):** Toggle **"Paper & Stylus Only"** mode to lock panning/zooming and prevent accidental touch interference during long problem-solving sessions.
- **Stylus-Only Top Chrome Auto-Hide:** Keeps maximum canvas real estate while writing, paired with tablet-tuned palm rejection and a dockable floating tool rail.

### 🧮 Engineering & STEM Power Tools
- **Floating ClassWiz-Style 2D Scientific Calculator:** Dedicated `CALC`, `EQN`, `TABLE`, and `CONV` modes with a custom **Zero-IME** keypad, exact/decimal toggle (`S↔D`), history, and direct `+ Insert 2D` / `+ Result` injection onto the canvas.
- **18-Category Engineering Unit Converter:** Built-in offline conversions tailored for mechanics, thermodynamics, electromagnetism, and civil/structural engineering.
- **Offline 2D Math Notes:** On-device handwritten math recognition (ML Kit Digital Ink) coupled with symbolic & numerical evaluation (`mXparser`).
- **Parametric Engineering Drawing Tools:** Precision dimension lines, beam/support stencils, force vectors, straight-edge snapping, and alignment guides.

### 📄 PDF Lecture Annotation & Paper Studio
- **Expandable-Margin PDF Annotation:** Smooth vertical or horizontal scrolling across multi-page lecture slides with **Margin Expansion** (`Original`, `+50% Right`, `+50% Bottom`) so you never run out of room beside dense equations.
- **16 Procedural Notebook Covers:** Clean, distinct cover styles for organizing courses and subjects at a glance.
- **Physical Paper Sizes & Millimeter Accuracy:** Standard `A3`, `A4`, `A5`, `B5`, and `Letter` templates with millimeter-accurate ruled, grid, dot, and engineering paper spacing.
- **Live-Thumbnail Page Manager Grid:** Jump, bookmark, duplicate, add, delete, and reorder pages with real-time rendered previews.

### 🔍 100% Offline Search, Organization & Export
- **Unified Offline Search:** Instant full-text search across **handwriting (ML Kit), embedded PDF text, text boxes, and draggable sticky notes**.
- **Academic Library Organization:** Color-coded Subject Folders, Favorites, Trash with recovery, and multi-tab document switching.
- **Non-Flattening Vector PDF Export & Native Vector Printing:** Export crisp, scalable vector PDFs (preserving original PDF text and vector ink strokes via `PdfBox-Android`) or print directly via Android's native print framework.
- **Full `.archnote.zip` Backup & Restore:** Self-contained offline archive export/import to safeguard or migrate your entire library.

---

## 📥 Download & Installation (Direct APK)

ArchNote is distributed directly as a signed release APK on GitHub Releases:

1. Go to the [**GitHub Releases**](https://github.com/mosabmuaz2/ArchNote/releases/latest) page.
2. Under **Assets**, download **`ArchNote-v1.0.3.apk`** onto your Android tablet.
3. Open the downloaded `.apk` file in your browser or file manager.
4. If prompted by Android, tap **Settings** and enable **Install unknown apps** for your browser or file manager, then return and tap **Install**.
5. Launch **ArchNote**. *(Optional: Open **Settings** inside ArchNote for a one-time download of the offline ML Kit handwriting/math recognition model.)*

> **Device Compatibility:** Requires **Android 10+ (API 29+)** and is specifically optimized for large **Android 12–17 tablets** (11"–14.6"+) with active stylus support.

---

## 🛠 Tech Stack

| Layer | Technology | Version / Notes |
| :--- | :--- | :--- |
| **Language** | Kotlin | `2.1.21` (Coroutines, Serialization, Immutable Collections) |
| **UI & Design System** | Jetpack Compose + Material 3 Adaptive | Compose BOM `2025.05.00`, Adaptive Layouts `1.1.0` |
| **Stylus Ink Pipeline** | AndroidX Ink API + Motion Prediction | `androidx.ink:*` `1.0.0`, `input-motionprediction` `1.0.1` |
| **Persistence & Search** | Room + FTS + DataStore | Room `2.7.1` (KSP), Preferences DataStore `1.1.7` |
| **Vector PDF Engine** | PdfBox-Android | `2.0.27.0` (Non-flattening vector PDF export & text extraction) |
| **Handwriting & Math OCR** | ML Kit Digital Ink Recognition | `19.0.0` (100% on-device offline inference) |
| **Math Evaluation Engine** | mXparser | `6.1.0` (Scientific, calculus & equation evaluation) |
| **Dependency Injection** | Hilt (KSP) | `2.56.2` |

---

## 🧑‍💻 Build from Source

### Prerequisites
- **JDK 17**
- **Android SDK** (`compileSdk = 36`, `minSdk = 29`)
- Android Studio Ladybug / Meerkat+ (or Gradle CLI)

### 1. Clone & Build Debug APK

```bash
git clone https://github.com/mosabmuaz2/ArchNote.git
cd ArchNote

# Linux / macOS
./gradlew assembleDebug

# Windows (PowerShell)
.\gradlew.bat assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

### 2. Build a Signed Release APK

1. Copy the template signing config:
   ```bash
   cp keystore.properties.example keystore.properties
   ```
2. Generate a keystore (if you don't have one) and fill in your credentials inside `keystore.properties` *(gitignored)*:
   ```bash
   mkdir -p signing
   keytool -genkey -v -keystore signing/archnote-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias archnote
   ```
3. Build the R8-minified signed release APK:
   ```bash
   ./gradlew assembleRelease
   ```
   Output: `app/build/outputs/apk/release/app-release.apk`.

---

## 📄 License

ArchNote is open-source software licensed under the [MIT License](LICENSE).
