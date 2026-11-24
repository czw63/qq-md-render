# qq-md-render (probe)

QQ chat markdown renderer for Android QQ. Current build: 0.1-probe.
It only hooks TextView.setText and logs, no rendering yet.

## Build
Push to GitHub, Actions builds the APK as artifact qqmd-probe.

## Usage
1. install apk
2. enable scope com.tencent.mobileqq in LSPosed
3. force stop QQ and reopen
4. clear LSPosed log, send a message containing **
5. collect lines starting with MD_PROBE
