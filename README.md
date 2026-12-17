# Gaur AI

A privacy-first Android AI chat app for Android 10+.

## Features
- ChatGPT-inspired glass chat interface and Gaur AI branding.
- Local conversation history with rename/delete/clear controls.
- Offline model runtime integration (MediaPipe GenAI); model files are downloaded by the user and remain on-device.
- Lite and Advanced model slots. Actual model compatibility depends on device RAM, storage, and model format.
- Multilingual prompts; answer quality depends on the selected model.
- Backup/export and restore through Android's document picker. Google Drive can be selected as a document provider when installed and configured.
- GitHub Actions builds a debug APK on pushes and manual runs.

## Important limitations
No cloud API is used. The app does not bundle large model weights in the APK. Download a compatible MediaPipe `.task` model from a trusted source and select it in the app. The Galaxy J8 may only be practical with a small quantized model, and Advanced mode may be too slow or unsupported on low-memory devices.

## Build
Open this project in Android Studio, or run `./gradlew assembleDebug`. GitHub Actions uploads the APK as a workflow artifact.

## Model setup
See `MODEL_SETUP.md` for model requirements and device notes.
