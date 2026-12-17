# Gaur AI — LiteRT-LM model setup

Gaur AI 2.0 uses Google's LiteRT-LM Android runtime. It loads one `.litertlm` model file from device storage and runs inference locally. No API key or online AI service is used for chat.

## Get a compatible model

Start with the small CPU/GPU model from the LiteRT Community collection:

- Model collection: https://huggingface.co/litert-community
- Look for the **Qwen3-0.6B** repository and its `.litertlm` file.

The model is a separate download and is not included in the APK. Model files can be hundreds of MB or larger. Download the actual `.litertlm` file; do not select `.gguf`, `.task`, `.safetensors`, or `.bin` files.

## Load it in Gaur AI

1. Download the `.litertlm` model file to your phone.
2. Open Gaur AI.
3. Select **Lite**.
4. Tap **Load model** and choose the downloaded `.litertlm` file.
5. Wait while Gaur AI copies and initializes the model. Keep the app open.
6. When the status says the model is ready, send a message.

The app stores the selected model in its private app storage. LiteRT-LM initialization and chat inference run on a background thread.

## Lite and Advanced modes

Lite and Advanced are separate model slots. Load one model file for each slot if you want to use both. The app currently uses the CPU backend for broad Android compatibility; GPU acceleration is not enabled by default.

## Device compatibility

The project keeps Android 10 (API 29) as its minimum. This does not guarantee that every phone can run every model. Model loading and response speed depend on available RAM, processor, and free storage. Older phones such as the Galaxy J8 may be unable to load even a small model or may respond very slowly. If loading fails, try a smaller compatible model on a more capable device.

## Privacy and storage

Chat history is stored locally on the device. The selected model is copied into the app's private storage. Clearing app data or uninstalling the app removes its private chat and model files. Use the in-app backup option to export chat history.
