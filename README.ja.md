<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/banner-dark.png" />
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/banner-light.png" />
  <img src="docs/assets/banner-light.png" width="680" alt="Shiori" />
</picture>

<h1>Shiori</h1>

<p>
  <strong>一頁の詞、一曲の歌</strong><br />
  歌詞の読みやすさ・ルビ表示・一曲を通した没入体験にこだわった、ローカル優先の Android 音楽プレイヤー。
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
  <a href="README.en.md">English</a> ·
  <strong>日本語</strong>
</p>

<p>
  <a href="https://github.com/0nnn/ShioriPlayer/releases/latest"><strong>ダウンロード</strong></a> ·
  <a href="#主な機能">主な機能</a> ·
  <a href="#横画面縦書きプレビュー">横画面プレビュー</a> ·
  <a href="#使い方">使い方</a> ·
  <a href="#ソースからビルド">ビルド</a> ·
  <a href="#謝辞">謝辞</a>
</p>

<p>
  <img src="docs/screenshots/hero-portrait.png" alt="Shiori ホーム画面・ジャケット再生画面・ルビ対訳歌詞" />
</p>

</div>

> **Shiori（栞）** は本の頁に挟む「しおり」から名付けました。歌詞を添え物として扱うのではなく、組版・対訳・ルビ（ふりがな）・そして一曲を最初から最後まで聴き終える体験そのものを中心に据えています。

---

## ダウンロードとインストール

[**GitHub Releases**](https://github.com/0nnn/ShioriPlayer/releases/latest) から最新の `Shiori_*.apk` をダウンロードしてインストールしてください。

- **動作環境**：Android 8.1（API 27）以上、`arm64-v8a`、APK 容量 約 **5.5 MB**

> 流体シェーダー背景は Android 13（API 33）以上に対応しています。省電力制限の強い端末では、バックグラウンド再生を安定させるためバッテリー設定を「制限なし」にすることをおすすめします。

---

## 主な機能

- **歌詞組版とルビ** — LRC / Enhanced-LRC / TTML2（AMLL）にネイティブ対応。文字単位ハイライト、バランス改行、漢字ルビ、重複括弧ルビの自動除去、クレジット行除外、曲ごとのタイミング微調整を搭載。
- **オンラインルビ辞書** — 公開辞書 [shiori-ruby-dict](https://github.com/0nnn/shiori-ruby-dict) から再生時にオンデマンドで取得してローカルキャッシュし、歌詞フィンガープリントと文脈アンカーで高精度にルビを付与。カスタムリポジトリ URL や外部 API にも対応。
- **横画面の縦書き＆アーク曲選択** — 日中韓の歌詞を縦書き表示（右にルビ、左に対訳）。没入フルスクリーン、ミニマルな縦シークバー、アーク型プレイリスト切替、滑らかな縦横回転トランジションに対応。
- **AI 自動翻訳** — OpenAI 互換 API と連携し、対訳のない曲や欠けた行を再生時に自動補完。結果はローカルキャッシュのみに保存され、音声ファイルや既存の対訳を上書きしません。
- **高音質ローカル再生** — AndroidX Media3 と内蔵 FFmpeg により FLAC / ALAC / WAV / OPUS / MP3 等を再生。ReplayGain、USB ビットパーフェクト出力、オーディオオフロード、フェードイン／アウト、クロスフェード、リアルタイムボーカル低減、スリープタイマーを搭載。
- **軽量設計と外部連携** — スマホ／タブレット両対応レイアウト、差分ライブラリスキャン、アプリ内 4 言語切替（簡体字 / 繁体字 / English / 日本語）、Android 13+ 流体シェーダー背景、[Lyricon](https://github.com/tomakino/lyricon) ステータスバー歌詞、ColorOS ロック画面歌詞に対応。

---

## 横画面・縦書きプレビュー

<p align="center">
  <img src="docs/screenshots/landscape-lyrics.png" alt="横画面の縦書き歌詞とルビ表示" /><br />
  <sub>横画面の縦書き歌詞：右ルビ · 左対訳 · 没入フルスクリーン</sub>
</p>

<p align="center">
  <img src="docs/screenshots/landscape-arc.png" alt="横画面のアーク曲選択UI" /><br />
  <sub>アーク曲選択：右端の縦バーを押したまま左へドラッグして選曲</sub>
</p>

---

## 使い方

- **対訳とルビの切替** — 再生画面の翻訳ボタンをタップすると対訳を切替、**長押し**するとルビ表示を切替できます。
- **曲別オフセットとスリープタイマー** — 再生画面のメニューから曲ごとの歌詞タイミング調整や、再生中の曲終了後に停止するスリープタイマーを設定できます。
- **横画面ミニマル操作** — 右端の縦バーをタップで再生/一時停止、上下ドラッグでシーク、押したまま左へドラッグでアーク曲リストを開いて切替（中央の点へ戻すとキャンセル）。

<details>
<summary><strong>非破壊 LRC ルビ記法（開く）</strong></summary>

<br />

他のプレイヤーで開いても歌詞が崩れないよう、角括弧タグ形式のルビ記法を推奨しています（非対応プレイヤーでは自動的に無視されます）：

```lrc
# 行単位のルビ指定（@N で行内の N 番目の出現を指定）
[ruby:00:12.34:青=あお;空=そら;今日@2=こんにち]
[ruby:00:12.34:{青|あお}い{空|そら}を見上げた]

# 曲全体のルビ辞書（文脈アンカーと @N による読み分けに対応）
[ruby:*:運命=さだめ;(青)空=そら;生物@1=せいぶつ;生物@2=いきもの]
```

その他、サイドカーファイル（`.ruby.lrc`、`.furi.lrc`、`.ttml`、`.lrc`）、埋め込みタグ（`LYRICS_RUBY`、`RUBY_LYRICS`、`FURIGANA_LYRICS`）、インライン記法（`{漢字|かんじ}`）、標準 TTML2（`tts:ruby`）にも対応しています。

</details>

---

## ソースからビルド

必要環境：**JDK 17**、**Android SDK 36**。

```bash
git clone https://github.com/0nnn/ShioriPlayer.git
cd ShioriPlayer
./gradlew :app:assembleRelease
```

JVM ユニットテストの実行：

```bash
./gradlew :app:testDebugUnitTest
```

---

## 謝辞

Shiori は以下のオープンソースプロジェクトの恩恵を受けています：

- [**FlamingoSank**](https://github.com/Yos-X/FlamingoSank) — ベースとなったオープンソース音楽プレイヤー
- [**Sonify**](https://github.com/XiaoZhi0729/Sonify) — タブレット用サイドバー・グリッド・縦横レイアウト参考
- [**Lyricon**](https://github.com/tomakino/lyricon) — ステータスバー歌詞プロトコル

主な使用ライブラリ：
[Jetpack Compose](https://developer.android.com/compose) ·
[AndroidX Media3](https://github.com/androidx/media) ·
[FFmpeg](https://ffmpeg.org) ·
[Haze](https://github.com/chrisbanes/haze) ·
[Coil](https://github.com/coil-kt/coil) ·
[TagLib](https://github.com/Kyant0/taglib) ·
[TinyPinyin](https://github.com/promeG/TinyPinyin)

## ライセンス

[GNU General Public License v3.0](LICENSE) の下で公開されています。
