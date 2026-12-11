# Thoughts

Thoughts is an experimental Android notes app built as a learning project during the **AI Expert** training offered by Antonio Leiva. This MVP explores how AI can help people work with their own notes on-device, and what current local models can and cannot do on Android hardware.

**Current version: 0.1.0.** This is a course project and an early MVP, not a stable consumer release. It may contain defects, and its behavior and model quality are not guaranteed beyond the documented, tested scope.

## What it does

- Create and edit Markdown notes, organize them with tags, and search the local library.
- Summarize selected notes. Multi-note summaries keep a separate section for each source note.
- Ask questions across the note library, with retrieved source notes available in the answer flow.
- Export and import a local backup.
- Run generation and semantic retrieval on the Android device. The models are downloaded during setup; AI inference works offline after setup.
- Use the interface in English or Spanish. English is the first-launch default, independent of the device language.

AI outputs are drafts for the user to review. The supported quality scope is notes and requests in the same language: English with English, or Spanish with Spanish. Cross-language and mixed-language use may work, but has no quality guarantee. The app displays this guidance in Ask and Transform.

## Demo

This demo shows how to summarize notes and ask questions offline. The video is in Spanish.

https://github.com/user-attachments/assets/11046134-abba-47e7-af01-dbaf0ed926f6

[Download the original MP4](https://raw.githubusercontent.com/Juan-P-L/Thoughts/main/docs/demo/Thoughts_demo.mp4).

## Screenshots

| Write | Ask with sources | Summarize |
|:---:|:---:|:---:|
| <img src="docs/readme/screenshots/notes.png" width="240" alt="Note editor with tags"> | <img src="docs/readme/screenshots/ask-ai.png" width="240" alt="Ask AI answer with source note expanded"> | <img src="docs/readme/screenshots/summary.png" width="240" alt="Summary screen"> |

## Models and storage

The current app uses Gemma 4 E2B for text generation and EmbeddingGemma 300M for note retrieval. Both model packs are downloaded once through the app's setup flow. Together they occupy about **2.77 GB**; around **6 GB of free storage** is recommended for download and verification.

The model artifacts have separate terms: Gemma 4 E2B is provided under Apache License 2.0, while EmbeddingGemma is subject to the [Gemma Terms of Use](model-packs/GEMMA_TERMS.md). Review the applicable terms before using or redistributing those artifacts.

## Technical overview

- Native Android app written in Kotlin with Jetpack Compose and Material 3.
- Local note storage and vector search with ObjectBox; hybrid retrieval combines lexical and semantic ranking.
- LiteRT-LM for on-device text generation and MediaPipe Text Embedder for embeddings.
- English and Spanish UI resources; no accounts, backend, synchronization, or cloud AI.

## Build from source

Requirements: Android Studio or Android SDK tooling, Android SDK 37, and JDK 21. The project includes the Gradle wrapper. On Windows, run the commands from Git Bash or WSL.

```bash
./init.sh
```

The startup script runs the Gradle version check and builds the debug app (`assembleDebug`). To install the resulting debug build, connect an Android device with USB debugging enabled and run:

```bash
./gradlew installDebug
```

The app supports Android 10 (API 29) and later. Model downloads and AI use require a compatible device with enough memory and storage; actual performance depends on the device.

## Project status and limitations

The agreed MVP scope has been implemented and accepted, including offline on-device inference, English and Spanish same-language scenarios, note indexing and recovery, accessibility checks, and physical-device acceptance. This describes the tested project scope; it is not a guarantee of error-free operation on every device or input.

Known limits include:

- Cross-language retrieval, translation, and mixed-language inputs are best effort.
- The app is designed and validated as a phone-first MVP, not as a tablet, desktop, web, or iOS product.
- It has no accounts, cloud sync, collaboration, or remote AI service.
- Additional Transform modes, advanced diagnostics, and exhaustive performance/model comparisons are outside the current MVP.

## Licensing

The app source code currently has no declared license. The model licenses and terms are listed separately above and in [`model-packs/`](model-packs/); they do not set a license for the app source.
