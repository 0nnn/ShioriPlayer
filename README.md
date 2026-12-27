<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/banner-dark.png" />
  <source media="(prefers-color-scheme: light)" srcset="docs/assets/banner-light.png" />
  <img src="docs/assets/banner-light.png" width="680" alt="Shiori" />
</picture>

<h1>Shiori</h1>

<p>
  <strong>一页词，一首歌</strong><br />
  本地优先的 Android 音乐播放器，围绕歌词阅读、假名注音与整首沉浸聆听打造。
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
  <strong>简体中文</strong> ·
  <a href="README.zh-TW.md">繁體中文</a> ·
  <a href="README.en.md">English</a> ·
  <a href="README.ja.md">日本語</a>
</p>

<p>
  <a href="https://github.com/0nnn/ShioriPlayer/releases/latest"><strong>下载正式版</strong></a> ·
  <a href="#功能特性">功能特性</a> ·
  <a href="#横屏与直排预览">横屏预览</a> ·
  <a href="#使用指南">使用指南</a> ·
  <a href="#从源码构建">构建</a> ·
  <a href="#致谢">致谢</a>
</p>

<p>
  <img src="docs/screenshots/hero-portrait.png" alt="Shiori 主页、封面播放页与双语注音歌词" />
</p>

</div>

> **Shiori（栞）** 的本意是书签——夹在书页之间，标记读过的段落。许多播放器把歌词当作附庸，而 Shiori 把排版、双语对照、汉字注音与从头静心听完一首歌的节奏放在核心位置。

---

## 下载与安装

前往 [**GitHub Releases**](https://github.com/0nnn/ShioriPlayer/releases/latest) 下载最新的 `Shiori_*.apk` 直接安装。

- **系统要求**：Android 8.1（API 27）及以上，`arm64-v8a`，正式版安装包约 **5.5 MB**

> 流体着色器动态背景需 Android 13（API 33）及以上；部分系统建议将电池策略设为「无限制」以保证息屏稳定播放。

---

## 功能特性

- **歌词排版与注音** — 原生解析 LRC / Enhanced-LRC / TTML2（AMLL），支持逐字高亮、词块平衡断行、假名注音（Ruby）、重复括号注音清扫、制作人员信息过滤与单曲时间偏移微调。
- **在线注音词库** — 接入公开词库 [shiori-ruby-dict](https://github.com/0nnn/shiori-ruby-dict)，播放日语歌曲时按需拉取并本地缓存，通过歌词指纹与上下文锚点精准匹配注音；支持自定义词库地址与远端 API。
- **横屏直排与圆弧切歌** — 中日韩歌词支持横屏直排（右注音、左旁译），默认沉浸隐藏状态栏，搭配极简竖向进度条、圆弧切歌器与横竖屏平滑旋转过渡。
- **AI 自动翻译** — 接入任意 OpenAI 兼容接口，播放时自动补全缺失译文；结果仅缓存在本地，不写入音频文件，不覆盖已有译文。
- **高规格本地播放** — 基于 AndroidX Media3 与内建 FFmpeg 解码器，支持 FLAC / ALAC / WAV / OPUS / MP3 等格式；支持 ReplayGain、USB 独占直出、音频硬件卸载、淡入淡出、交叉淡化、实时人声减弱与张力表冠睡眠定时。
- **轻量多端与系统扩展** — 支持手机与平板自适应布局、增量曲库扫描、应用内四语种切换（简中 / 繁中 / English / 日本語）；Android 13+ 支持流体着色器背景，并支持 [Lyricon（词幕）](https://github.com/tomakino/lyricon) 状态栏歌词与 ColorOS 锁屏歌词。

---

## 横屏与直排预览

<p align="center">
  <img src="docs/screenshots/landscape-lyrics.png" alt="横屏直排歌词与注音" /><br />
  <sub>横屏直排歌词：右注音 · 左旁译 · 沉浸隐藏状态栏</sub>
</p>

<p align="center">
  <img src="docs/screenshots/landscape-arc.png" alt="横屏圆弧切歌器" /><br />
  <sub>横屏圆弧切歌器：按住右侧竖条向左滑出即可选曲</sub>
</p>

---

## 使用指南

- **译文与注音切换** — 点击播放页翻译按钮开关译文，**长按**开关注音显示。
- **单曲偏移与睡眠定时** — 在播放页更多菜单中可独立微调当前歌曲歌词偏移，或旋转张力表冠设置睡眠定时（支持播完当前曲目后退出）。
- **横屏极简控制** — 轻点右侧竖条播放/暂停；上下滑动调节进度；按住向左滑出呼出圆弧歌单，松手即切歌（滑回圆心取消）。

<details>
<summary><strong>零侵入式 LRC 注音语法（展开查看）</strong></summary>

<br />

为保证带注音的 `.lrc` 文件在其他播放器中依然整洁，推荐使用方括号标签格式（不支持该语法的播放器会自动忽略）：

```lrc
# 按行注音（支持用 @N 指定该行第 N 次出现的词）
[ruby:00:12.34:青=あお;空=そら;今日@2=こんにち]
[ruby:00:12.34:{青|あお}い{空|そら}を見上げた]

# 全曲通用词典（支持上下文锚点与 @N 区分不同读音）
[ruby:*:運命=さだめ;(青)空=そら;生物@1=せいぶつ;生物@2=いきもの]
```

同时支持同目录伴随文件（`.ruby.lrc`、`.furi.lrc`、`.ttml`、`.lrc`）、音频内嵌注音标签（`LYRICS_RUBY`、`RUBY_LYRICS`、`FURIGANA_LYRICS`）、行内语法（`{漢字|かんじ}`）与标准 TTML2（`tts:ruby`）。

</details>

---

## 从源码构建

环境要求：**JDK 17**、**Android SDK 36**。

```bash
git clone https://github.com/0nnn/ShioriPlayer.git
cd ShioriPlayer
./gradlew :app:assembleRelease
```

运行纯 JVM 单元测试：

```bash
./gradlew :app:testDebugUnitTest
```

---

## 致谢

Shiori 受益于以下优秀的开源项目：

- [**FlamingoSank**](https://github.com/Yos-X/FlamingoSank) — 上游开源音乐播放器项目起点
- [**Sonify**](https://github.com/XiaoZhi0729/Sonify) — 平板自适应侧边栏、封面网格与横竖屏切换参考
- [**Lyricon（词幕）**](https://github.com/tomakino/lyricon) — 状态栏歌词协议框架

同时感谢以下核心依赖库：
[Jetpack Compose](https://developer.android.com/compose) ·
[AndroidX Media3](https://github.com/androidx/media) ·
[FFmpeg](https://ffmpeg.org) ·
[Haze](https://github.com/chrisbanes/haze) ·
[Coil](https://github.com/coil-kt/coil) ·
[TagLib](https://github.com/Kyant0/taglib) ·
[TinyPinyin](https://github.com/promeG/TinyPinyin)

## 开源许可

本项目遵循 [GNU General Public License v3.0](LICENSE) 协议开源。
