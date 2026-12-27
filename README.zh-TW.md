<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/banner-dark.png" />
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/banner-light.png" />
  <img src="docs/assets/banner-light.png" width="680" alt="Shiori" />
</picture>

<h1>Shiori</h1>

<p>
  <strong>一頁詞，一首歌</strong><br />
  本地優先的 Android 音樂播放器，圍繞歌詞閱讀、假名注音與整首沉浸聆聽打造。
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
  <strong>繁體中文</strong> ·
  <a href="README.en.md">English</a> ·
  <a href="README.ja.md">日本語</a>
</p>

<p>
  <a href="https://github.com/0nnn/ShioriPlayer/releases/latest"><strong>下載正式版</strong></a> ·
  <a href="#功能特性">功能特性</a> ·
  <a href="#橫螢幕與直排預覽">橫螢幕預覽</a> ·
  <a href="#使用指南">使用指南</a> ·
  <a href="#從原始碼建置">建置</a> ·
  <a href="#致謝">致謝</a>
</p>

<p>
  <img src="docs/screenshots/hero-portrait.png" alt="Shiori 主頁、封面播放頁與雙語注音歌詞" />
</p>

</div>

> **Shiori（栞）** 的本意是書籤——夾在書頁之間，標記讀過的段落。許多播放器把歌詞當作附庸，而 Shiori 把排版、雙語對照、漢字注音與從頭靜心聽完一首歌的節奏放在核心位置。

---

## 下載與安裝

前往 [**GitHub Releases**](https://github.com/0nnn/ShioriPlayer/releases/latest) 下載最新的 `Shiori_*.apk` 直接安裝。

- **系統需求**：Android 8.1（API 27）及以上，`arm64-v8a`，正式版安裝包約 **5.5 MB**

> 流體著色器動態背景需 Android 13（API 33）及以上；部分系統建議將電池策略設為「無限制」以確保關閉螢幕時穩定播放。

---

## 功能特性

- **歌詞排版與注音** — 原生解析 LRC / Enhanced-LRC / TTML2（AMLL），支援逐字高亮、詞塊平衡斷行、假名注音（Ruby）、重複括號注音清掃、製作人員資訊過濾與單曲時間偏移微調。
- **線上注音詞庫** — 接入公開詞庫 [shiori-ruby-dict](https://github.com/0nnn/shiori-ruby-dict)，播放日語歌曲時按需拉取並本地快取，透過歌詞指紋與上下文錨點精準匹配注音；支援自訂詞庫位址與遠端 API。
- **橫螢幕直排與圓弧切歌** — 中日韓歌詞支援橫螢幕直排（右注音、左旁譯），預設沉浸隱藏狀態列，搭配極簡直向進度條、圓弧切歌器與橫直螢幕平滑旋轉過渡。
- **AI 自動翻譯** — 接入任意 OpenAI 相容介面，播放時自動補全缺失譯文；結果僅快取於本地，不寫入音訊檔案，不覆蓋已有譯文。
- **高規格本地播放** — 基於 AndroidX Media3 與內建 FFmpeg 解碼器，支援 FLAC / ALAC / WAV / OPUS / MP3 等格式；支援 ReplayGain、USB 獨佔直出、音訊硬體卸載、淡入淡出、交叉淡化、即時人聲減弱與張力錶冠睡眠定時。
- **輕量多端與系統擴充** — 支援手機與平板自適應版面、增量曲庫掃描、應用內四語種切換（简中 / 繁中 / English / 日本語）；Android 13+ 支援流體著色器背景，並支援 [Lyricon（詞幕）](https://github.com/tomakino/lyricon) 狀態列歌詞與 ColorOS 鎖定畫面歌詞。

---

## 橫螢幕與直排預覽

<p align="center">
  <img src="docs/screenshots/landscape-lyrics.png" alt="橫螢幕直排歌詞與注音" /><br />
  <sub>橫螢幕直排歌詞：右注音 · 左旁譯 · 沉浸隱藏狀態列</sub>
</p>

<p align="center">
  <img src="docs/screenshots/landscape-arc.png" alt="橫螢幕圓弧切歌器" /><br />
  <sub>橫螢幕圓弧切歌器：按住右側直條向左滑出即可選曲</sub>
</p>

---

## 使用指南

- **譯文與注音切換** — 點擊播放頁翻譯按鈕開關譯文，**長按**開關注音顯示。
- **單曲偏移與睡眠定時** — 在播放頁更多選單中可獨立微調目前歌曲歌詞偏移，或旋轉張力錶冠設定睡眠定時（支援播完目前曲目後退出）。
- **橫螢幕極簡控制** — 輕點右側直條播放/暫停；上下滑動調整進度；按住向左滑出呼出圓弧歌單，放手即切歌（滑回圓心取消）。

<details>
<summary><strong>零侵入式 LRC 注音語法（展開查看）</strong></summary>

<br />

為確保帶注音的 `.lrc` 檔案在其他播放器中依然整潔，建議使用方括號標籤格式（不支援該語法的播放器會自動忽略）：

```lrc
# 按行注音（支援用 @N 指定該行第 N 次出現的詞）
[ruby:00:12.34:青=あお;空=そら;今日@2=こんにち]
[ruby:00:12.34:{青|あお}い{空|そら}を見上げた]

# 全曲通用詞典（支援上下文錨點與 @N 區分不同讀音）
[ruby:*:運命=さだめ;(青)空=そら;生物@1=せいぶつ;生物@2=いきもの]
```

同時支援同目錄伴隨檔案（`.ruby.lrc`、`.furi.lrc`、`.ttml`、`.lrc`）、音訊內嵌注音標籤（`LYRICS_RUBY`、`RUBY_LYRICS`、`FURIGANA_LYRICS`）、行內語法（`{漢字|かんじ}`）與標準 TTML2（`tts:ruby`）。

</details>

---

## 從原始碼建置

環境需求：**JDK 17**、**Android SDK 36**。

```bash
git clone https://github.com/0nnn/ShioriPlayer.git
cd ShioriPlayer
./gradlew :app:assembleRelease
```

執行純 JVM 單元測試：

```bash
./gradlew :app:testDebugUnitTest
```

---

## 致謝

Shiori 受益於以下優秀的開源專案：

- [**FlamingoSank**](https://github.com/Yos-X/FlamingoSank) — 上游開源音樂播放器專案起點
- [**Sonify**](https://github.com/XiaoZhi0729/Sonify) — 平板自適應側邊欄、封面網格與橫直螢幕切換參考
- [**Lyricon（詞幕）**](https://github.com/tomakino/lyricon) — 狀態列歌詞協定框架

同時感謝以下核心相依函式庫：
[Jetpack Compose](https://developer.android.com/compose) ·
[AndroidX Media3](https://github.com/androidx/media) ·
[FFmpeg](https://ffmpeg.org) ·
[Haze](https://github.com/chrisbanes/haze) ·
[Coil](https://github.com/coil-kt/coil) ·
[TagLib](https://github.com/Kyant0/taglib) ·
[TinyPinyin](https://github.com/promeG/TinyPinyin)

## 開源授權

本專案遵循 [GNU General Public License v3.0](LICENSE) 授權條款開源。
