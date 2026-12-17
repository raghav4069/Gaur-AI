# Offline model setup

Gaur AI runs text generation locally. The APK does **not** include model weights; you must select a model file separately.

## What should I load?

For this project’s current MediaPipe LLM Inference engine, select a **MediaPipe LLM Inference-compatible `.task` model bundle**. A reasonable first test is a **Gemma 3 1B quantized `.task` build** from the official Google AI Edge model documentation. Do not select a random GGUF, `.safetensors`, or ordinary `.bin` file: the current app loader expects a compatible `.task` bundle.

Official guidance:
- Android LLM Inference guide: https://ai.google.dev/edge/mediapipe/solutions/genai/llm_inference/android
- Model overview and downloads: https://ai.google.dev/edge/mediapipe/solutions/genai/llm_inference

## Load it in Gaur AI

1. Download a compatible `.task` model file to your phone.
2. Open Gaur AI and choose **Lite**.
3. Tap **Load model** and select the downloaded `.task` file.
4. Wait for the app to confirm that the model is ready.
5. Start with short questions; larger prompts need more memory.

The Lite and Advanced buttons are separate model slots. You can load the same compatible file in either slot, or use a smaller model for Lite and a larger one for Advanced if your device can handle them.

## Important device note

Google's current MediaPipe Android guide says its LLM Inference API is optimized for newer high-end phones (for example, Pixel 8 and Galaxy S23 or later), and the API is now in maintenance-only mode with LiteRT-LM recommended for new development. A Galaxy J8 is much older and may be unable to run even a small modern LLM reliably, or may run it very slowly / run out of memory. The app can still open and its chat interface can be tested without a model, but offline AI replies require a compatible model and sufficient device resources.

## Chat backups

Chat history is stored locally on the phone. Use **Restore backup** or the backup action to export/import a JSON file. If Google Drive is available in Android's document picker, you can choose it as the file location. This is a manual backup, not automatic sync.
