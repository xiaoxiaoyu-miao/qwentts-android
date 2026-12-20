# Qwen Voice (qwentts-android)

Android 本地 Qwen3-TTS 语音合成应用 · **v2.1.1（CPU 稳定版）**

## 功能

- 本地 Qwen3-TTS GGUF 推理（arm64-v8a，CPU）
- CustomVoice 内置音色 / Base 声音克隆（参考 WAV + 原文）
- 声音克隆支持选择文件，或直接在按钮旁录音并自动保存为参考音频
- Shizuku API：QQ 语音 SILK 转码 + 草稿注入（ShizukuProvider 已接入）
- Base 克隆按文本长度限制 `--max-new`，避免 EOS 漏采样时一直推理

## 构建

```bash
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
./gradlew :app:assembleDebug
```

需要 Android SDK 36、Build-Tools 36.0.0、NDK 28.2.13676358、JDK 17。  
`app/src/main/jniLibs/arm64-v8a/` 已包含 CPU 推理库。

## 说明

Vulkan GPU 版本另见 2.2.x；2.1.1 为纯 CPU 版本，兼容性更稳。
