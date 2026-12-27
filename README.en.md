<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/banner-dark.png" />
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/banner-light.png" />
  <img src="docs/assets/banner-light.png" width="680" alt="Shiori" />
</picture>

<h1>Shiori</h1>

<p>
  <strong>A page of lyrics, a whole song.</strong><br />
  A local-first Android music player crafted for lyric reading, furigana ruby annotations, and uninterrupted listening.
</p>

<p>
  <a href="https://github.com/0nnn/ShioriPlayer/releases/latest">
    <img src="https://img.shields.io/github/v/release/0nnn/ShioriPlayer?style=flat-square&label=Release&color=D63348" alt="Latest Release" />
  </a>
  <img src="https://img.shields.io/badge/Android-8.1%2B-3DDC84?style=flat-square" alt="Android 8.1+" />
  <img src="https://img.shields.io/badge/APK-~5.5%20MB-6E7681?style=flat-square" alt="APK ~5.5 MB" />
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-GPL--3.0-4C8BF5?style=flat-square" alt="GPL-3.0" />
  </a>
</p>

<p>
  <a href="README.md">简体中文</a> ·
  <a href="README.zh-TW.md">繁體中文</a> ·
  <strong>English</strong> ·
  <a href="README.ja.md">日本語</a>
</p>

<p>
  <a href="https://github.com/0nnn/ShioriPlayer/releases/latest"><strong>Download</strong></a> ·
  <a href="#features">Features</a> ·
  <a href="#landscape--vertical-reading">Landscape</a> ·
  <a href="#guide">Guide</a> ·
  <a href="#build-from-source">Build</a> ·
  <a href="#credits">Credits</a>
</p>

<p>
  <img src="docs/screenshots/hero-portrait.png" alt="Shiori Home, Now Playing artwork, and furigana lyrics" />
</p>

</div>

> **Shiori (栞)** means *bookmark* in Japanese — slipped between pages to mark a passage worth lingering on. Instead of treating lyrics as an afterthought, Shiori centers typography, bilingual translations, kanji furigana, and listening to each song from start to finish.

---

## Download & Install

Grab the latest `Shiori_*.apk` from [**GitHub Releases**](https://github.com/0nnn/ShioriPlayer/releases/latest).

- **Requirements**: Android 8.1 (API 27) or higher, `arm64-v8a`, ~**5.5 MB** release APK

> Fluid shader backgrounds require Android 13 (API 33) or higher. On aggressive battery-saving ROMs, set Shiori's battery policy to Unrestricted for reliable screen-off playback.

---

## Features

- **Lyrics & Furigana** — Native LRC, Enhanced-LRC, and TTML2 (AMLL) support with word-by-word highlight, balanced line wrapping, ruby/furigana annotations, redundant parenthetical ruby cleanup, credit line filtering, and per-track timing offset.
- **Online Ruby Dictionary** — Fetches on demand during playback and caches locally from [shiori-ruby-dict](https://github.com/0nnn/shiori-ruby-dict) using MinHash lyric fingerprinting and context-anchored rules, with optional custom repository and API endpoints.
- **Landscape Vertical Reading & Arc Switcher** — Vertical CJK lyric layout (ruby on the right, translation on the left), immersive full-screen mode, minimal vertical scrubber, arc playlist switcher, and smooth portrait/landscape rotation transitions.
- **AI Auto-Translation** — Connect any OpenAI-compatible endpoint to fill missing translations on the fly. Results are cached locally only — audio files are never touched and existing translations are never overwritten.
- **High-Resolution Local Playback** — Powered by AndroidX Media3 and bundled FFmpeg decoders for FLAC, ALAC, WAV, OPUS, MP3, and more. Includes ReplayGain, USB bit-perfect output, audio offload, fade in/out, crossfade, real-time vocal attenuation, and a tension-crown sleep timer.
- **Lightweight & Adaptive** — Responsive phone and tablet layouts, incremental library scanning, in-app language switching (Simplified Chinese / Traditional Chinese / English / Japanese), Android 13+ fluid shader backgrounds, [Lyricon](https://github.com/tomakino/lyricon) status-bar lyrics, and ColorOS lock-screen lyrics.

---

## Landscape & Vertical Reading

<p align="center">
  <img src="docs/screenshots/landscape-lyrics.png" alt="Landscape vertical CJK lyrics with ruby annotations" /><br />
  <sub>Vertical CJK lyrics: furigana on the right · translation on the left · immersive full screen</sub>
</p>

<p align="center">
  <img src="docs/screenshots/landscape-arc.png" alt="Landscape arc playlist switcher" /><br />
  <sub>Arc playlist switcher: press and drag left from the right vertical scrubber to switch tracks</sub>
</p>

---

## Guide

- **Translation & Furigana** — Tap the translation button on Now Playing to toggle translations; **long-press** it to toggle furigana ruby display.
- **Per-Track Offset & Sleep Timer** — Open the Now Playing overflow menu to fine-tune lyric timing for the current song, or dial the tension-crown sleep timer (with stop-after-current-track support).
- **Landscape Minimal Controls** — Tap the right vertical bar to play/pause, drag vertically to seek, or press and drag left to open the arc switcher (return to the center dot to cancel).

<details>
<summary><strong>Non-Intrusive LRC Ruby Syntax (expand)</strong></summary>

<br />

To keep ruby-annotated `.lrc` files clean in other players, use bracketed `[ruby:...]` tags (unsupported players ignore them automatically):

```lrc
# Per-line ruby rules (use @N to target the Nth occurrence in the line)
[ruby:00:12.34:青=あお;空=そら;今日@2=こんにち]
[ruby:00:12.34:{青|あお}い{空|そら}を見上げた]

# Song-wide rules (supports context anchors and @N occurrence indices)
[ruby:*:運命=さだめ;(青)空=そら;生物@1=せいぶつ;生物@2=いきもの]
```

Also supported: sidecar files (`.ruby.lrc`, `.furi.lrc`, `.ttml`, `.lrc`), embedded audio tags (`LYRICS_RUBY`, `RUBY_LYRICS`, `FURIGANA_LYRICS`), inline ruby syntax (`{漢字|かんじ}`), and standard TTML2 (`tts:ruby`).

</details>

---

## Build from Source

Requirements: **JDK 17**, **Android SDK 36**.

```bash
git clone https://github.com/0nnn/ShioriPlayer.git
cd ShioriPlayer
./gradlew :app:assembleRelease
```

Run JVM unit tests:

```bash
./gradlew :app:testDebugUnitTest
```

---

## Credits

Shiori builds upon these open-source projects:

- [**FlamingoSank**](https://github.com/Yos-X/FlamingoSank) — Upstream open-source music player origin
- [**Sonify**](https://github.com/XiaoZhi0729/Sonify) — Tablet adaptive rail, cover grid, and orientation layout reference
- [**Lyricon**](https://github.com/tomakino/lyricon) — Status-bar lyrics protocol

Core libraries:
[Jetpack Compose](https://developer.android.com/compose) ·
[AndroidX Media3](https://github.com/androidx/media) ·
[FFmpeg](https://ffmpeg.org) ·
[Haze](https://github.com/chrisbanes/haze) ·
[Coil](https://github.com/coil-kt/coil) ·
[TagLib](https://github.com/Kyant0/taglib) ·
[TinyPinyin](https://github.com/promeG/TinyPinyin)

## License

Licensed under the [GNU General Public License v3.0](LICENSE).
