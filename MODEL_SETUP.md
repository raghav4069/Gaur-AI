# Offline model setup

Gaur AI uses MediaPipe LLM Inference and expects a compatible `.task` model file. The APK intentionally does not contain multi-gigabyte model weights.

1. Obtain a MediaPipe-compatible LLM `.task` model from an official/trusted model publisher and check its license.
2. In Gaur AI, choose Lite or Advanced, tap **Load model**, and select the matching `.task` file.
3. The app copies the model into its private app storage. Inference then runs locally without an API.

Lite and Advanced are separate model slots. The same compatible model can be selected for either slot, but quality and speed depend on model size and device hardware. Android 10 is the minimum OS; the Galaxy J8 may struggle with large models. Start with a small model and close other apps. MediaPipe model support and hardware acceleration vary by device.

The app currently supports chat backup as a JSON file using Android's document picker; choose Google Drive in that picker for cloud storage if Drive is installed. Backup is user-initiated.
