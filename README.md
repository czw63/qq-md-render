# qq-md-render

Render markdown inside QQ chat bubbles on Android, for messages sent to you
(including bot messages) as well as messages you type yourself.

## Requirements

- Android 9+
- LSPosed >= 1.9.0 (modern libxposed API), Zygisk or equivalent
- QQ 9.x (tested with 9.1.50, versionCode 9048)

## Install

1. Download the APK from Releases.
2. Install it, then enable the module in LSPosed with scope `com.tencent.mobileqq`.
3. Force stop QQ and reopen.

## What gets rendered

- headings, bold, italic, strikethrough, inline code
- links (red, underlined)
- ordered / unordered / nested lists (large bullets)
- task lists (rendered as `✓` / `○` characters, no blue checkbox)
- block quotes with a wide stripe
- fenced code blocks, tap one to open a dialog and copy its content
- tables, drawn as inline bitmap so they always line up
- horizontal rules

## Not rendered

- math (KaTeX) -- stays as source text
- images inside markdown (remote images are not loaded)
- table cells are bitmaps, so text inside a table can not be selected

## Build

Push to GitHub, the workflow in `.github/workflows/build.yml` builds a debug APK
and uploads it as the `qqmd-probe` artifact.

## Notes

Only `AIOMsgTextView` (plain text messages) and `MarkdownTextView` (bot markdown
messages) are touched. Everything else, including cards, images, files and
system notices, is left alone.
