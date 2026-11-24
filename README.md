# QQ MD Render (probe)

 QQ 聊天 markdown 渲染模块。

 `0.1-probe`：只 hook `TextView.setText` 打日志，不做任何渲染，
'EOF' QQ 9.1.50 的消息文本组件类名。

## 构建

GitHub 后 Actions 自动构建，产物在 artifact `qqmd-probe` 里。

## 使用

1. 安装 APK
2. LSPosed 中给模块勾选作用域 `com.tencent.mobileqq`
3. 强制停止 QQ 后重新打开
4. 清空 LSPosed 日志，发一条带 `**` 的消息
5. 收集 `MD_PROBE` 开头的日志
