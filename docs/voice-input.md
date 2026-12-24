# Voice input

Open Settings → Voice input, or tap the microphone in a normal text field. The first tap opens settings when no mode has been selected, including after an upgrade. Installing a voice IME does not opt the user in.

| Mode | Requirements | Processing |
| --- | --- | --- |
| Local | Microphone access and an imported Whisper model | KeliBoard runs a vendored `whisper.cpp` engine inside the keyboard process. |
| System on-device | Android 12 or later, microphone access and a compatible recognition service | Android selects the on-device service. Pack inspection and download requests require Android 13. Download callbacks require Android 14. |
| External | An available voice IME | Switches keyboards. The other IME controls recording and may use a server. |

Local and system modes check microphone access before use. Press the microphone in the voice panel to start and the check mark to finish. Cancel to dismiss the panel. Switching editors, hiding the keyboard or destroying the service ends the session. Password fields, email addresses, non-text editors and supported noMicrophoneKey options suppress the action.

## Local model installation

1. Choose a curated Whisper model or import a custom one.
2. Curated models are the official MIT-licensed single-file GGML weights from [ggml-org/whisper.cpp](https://huggingface.co/ggerganov/whisper.cpp). Open the download link in a browser and import the resulting `.bin` file.
3. The importer checks the byte count and SHA-256 digest, confirms the GGML header, and atomically renames a staging file into private no-backup storage. Removing a model deletes only the imported copy; browser downloads are left alone.

Custom models can be imported freely from any compatible `whisper.cpp` GGML `.bin` file on the device. No checksum is required for custom files, but the importer validates the GGML header and file size before activation. Custom models are stored separately and appear in the keyboard voice panel switcher alongside curated models.

The vendored `whisper.cpp` v1.9.6 (`ggml`) runtime is built from source with NDK 28 from `app/src/main/jni/whisper/Android.mk`; its MIT license is shipped in `app/src/main/assets/voice-licenses/whisper.cpp-MIT.txt`. Warm model contexts are cached for up to 90 seconds and released when the keyboard reports low memory or a model is removed. Recordings are limited to 30 seconds, Whisper's optimal window. By default the active keyboard language is passed to Whisper; auto-detection can be enabled in Settings. Large models can exhaust memory.

## Build and distribution review

Use the repository's usual Gradle commands. No external voice dependency, prebuilt AAR or Ivy repository is used: the runtime is compiled from the vendored `whisper.cpp` / `ggml` sources, and the native module uses deterministic flags (fixed source path remapping, `--build-id=none`, fixed page size) to support reproducible and F-Droid builds. There is no bootstrap script or prefilled voice-libs directory.

Curated model files are independent downloads pinned by SHA-256 in `app/src/main/java/helium314/keyboard/latin/VoiceCatalog.kt`. Review license and provenance before changing the pins.

The keyboard requests RECORD_AUDIO only when the user activates a voice mode and declares the microphone optional. It declares no INTERNET permission. The browser, system speech service and external IME have their own permissions. Do not infer their network behavior from the keyboard manifest.
