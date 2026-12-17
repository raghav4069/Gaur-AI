# Gaur AI — LiteRT-LM model setup

Gaur AI 2.0 uses Google's LiteRT-LM Android runtime (0.18.0). It loads a `.litertlm` model file from device storage and runs inference locally. No API key or online AI service is used for chat.

## Download the model

Use this compatible small model first:

**Qwen3-0.6B — LiteRT-LM model**
- [Open the model page and download the `Qwen3-0.6B.litertlm` file](https://huggingface.co/litert-community/Qwen3-0.6B/blob/main/Qwen3-0.6B.litertlm)
- [Direct model file download (~600 MB)](https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B.litertlm)

Wait for the download to finish. The model is a separate download and is not included in the APK. Choose the actual `.litertlm` file, not a `.gguf`, `.task`, `.safetensors`, or `.bin` file.

## Load it in Gaur AI

1. Download `Qwen3-0.6B.litertlm` to your phone.
2. Open Gaur AI.
3. Select **Lite**.
4. Tap **Load model** and choose the downloaded `.litertlm` file.
5. Keep Gaur AI open while it imports and initializes the model.
6. When the status says **Lite model ready**, send a message.

The app copies the model into its private storage and initializes it in the background. Chat inference uses the CPU backend for broad Android compatibility.

## Lite and Advanced modes

Lite and Advanced are separate model slots. Load a model into each slot if you want to use both. The current build uses CPU inference; GPU acceleration is not enabled by default.

## Device compatibility

The project keeps Android 10 (API 29) as its minimum. This does not guarantee that every phone can run every model. The Qwen3-0.6B file is about 600 MB, and inference needs additional RAM for the model and its context. Older phones such as the Galaxy J8 may run out of memory, fail to initialize, or respond very slowly. The APK build succeeding does not prove that the model will run on a particular phone.

## Privacy and storage

Chat history is stored locally on the device. The selected model is copied into the app's private storage. Clearing app data or uninstalling the app removes its private chat and model files. Use the in-app backup option to export chat history.
