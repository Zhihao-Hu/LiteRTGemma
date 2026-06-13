# LiteRTGemma

On-device AI chat app powered by [Google LiteRT-LM](https://ai.google.dev/edge/litert-lm), running **Gemma 4** language models entirely on your Android phone — no cloud, no API keys, no internet required for inference.

## Features

- **Fully offline** — models run locally after one-time download
- **Two Gemma 4 models**: 12B (flagship) and E4B (lightweight)
- **GPU acceleration** via OpenCL/Vulkan, with automatic CPU fallback
- **Streaming responses** — real-time token output like ChatGPT
- **Memory adaptive** — auto-adjusts context length based on available RAM
- **Foreground services** — keeps the app alive during model loading and download
- **Chinese-friendly** — system prompt defaults to Chinese responses

## Download

[![GitHub release](https://img.shields.io/github/v/release/Zhihao-Hu/LiteRTGemma)](https://github.com/Zhihao-Hu/LiteRTGemma/releases)

Download the latest APK from the [Releases](https://github.com/Zhihao-Hu/LiteRTGemma/releases) page.

## Requirements

| Requirement | Minimum |
|-------------|---------|
| Android | 8.0 (API 26) |
| RAM (E4B model) | 8 GB |
| RAM (12B model) | 12 GB |
| Storage (E4B model) | ~3.7 GB free |
| Storage (12B model) | ~6.7 GB free |
| GPU | Recommended (OpenCL/Vulkan) |

> On devices with less than 12GB RAM, the 12B model will show a warning and may fail to load. Use the E4B model instead.

## Models

| Model | Size | Context | Description |
|-------|------|---------|-------------|
| Gemma 4 12B | 6.7 GB | Up to 32K | Flagship reasoning, dynamically scaled |
| Gemma 4 E4B | 3.65 GB | Up to 32K | Lightweight and fast |

Models are downloaded on first launch from HuggingFace mirror. They are stored under `Android/data/com.example.litertgemma/files/models/`.

## Build from Source

### Prerequisites

- Android Studio Hedgehog (2024.1+) or newer
- Android SDK 36
- JDK 17
- Kotlin 2.0+

### Steps

```bash
git clone https://github.com/Zhihao-Hu/LiteRTGemma.git
cd LiteRTGemma
```

Open the project in Android Studio, sync Gradle, and run on a device or emulator.

## Tech Stack

- **Kotlin** + **Jetpack Compose** — modern declarative UI
- **LiteRT-LM** — Google's on-device LLM inference engine
- **OkHttp** — model download with HTTP/2
- **Kotlin Coroutines + Flow** — async streaming and state management
- **ViewModel + StateFlow** — lifecycle-aware reactive UI state

## Architecture

```
app/src/main/java/com/example/litertgemma/
├── MainActivity.kt              # Single-activity Compose entry
├── GemmaApplication.kt          # App-level initialization
├── ui/
│   ├── ChatScreen.kt            # Chat UI, model picker, download progress
│   └── theme/Theme.kt           # Material 3 theme
├── viewmodel/
│   └── ChatViewModel.kt         # Chat state, streaming inference, model lifecycle
└── model/
    ├── ModelInfo.kt             # Model metadata and download URLs
    ├── ModelManager.kt          # LiteRT Engine init (GPU/CPU backend selection)
    ├── ModelDownloader.kt       # OkHttp streaming download with progress
    ├── ModelLoadService.kt      # Foreground service for model loading
    └── ModelDownloadService.kt  # Foreground service for background download
```

## License

MIT
