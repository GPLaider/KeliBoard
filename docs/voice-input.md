# Voice input

Open Settings → Voice input, or tap the microphone in a normal text field. The first tap opens settings when no mode has been selected, including after an upgrade. Installing a voice IME does not opt the user in.

| Mode | Requirements | Processing |
| --- | --- | --- |
| Local | Android 8 or later, microphone access and an imported model | KeliBoard runs sherpa-onnx inside the keyboard process. The tar reader uses FileTime. |
| System on-device | Android 12 or later, microphone access and a compatible recognition service | Android selects the on-device service. Pack inspection and download requests require Android 13. Download callbacks require Android 14. |
| External | An available voice IME | Switches keyboards. The other IME controls recording and may use a server. |

Local and system modes check microphone access before use. Press the microphone in the voice panel to start and the check mark to finish. Cancel to dismiss the panel. Switching editors, hiding the keyboard or destroying the service ends the session. Password fields, email addresses, non-text editors and supported noMicrophoneKey options suppress the action.

## Local model installation

1. Choose a model and open the download in a browser. The browser handles the transfer from [k2-fsa releases](https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models).
2. Use the Android document picker to select the original tar.bz2 archive. Allow space for the downloaded file, a temporary copy and the extracted model.
3. The importer checks the byte count and SHA-256 before decompression. It writes only the expected components to a staging directory in private no-backup storage. The app installs that directory after every component is present. Removing the model leaves the browser download alone.

The APK contains the recognition runtime. Model weights are separate downloads. Zipformer Streaming supports interim text in compatible editors. Other local models transcribe after recording. Local sessions have a 60-second limit for streaming and 28 seconds otherwise. Large models can exhaust memory. The catalog contains model-specific terms, including a non-commercial Korean Moonshine model. Review each upstream license before redistribution.

## Build and distribution review

Use the repository's usual Gradle commands. The first build needs Maven Central and the [sherpa-onnx 2.0.3 release](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v2.0.3). Gradle resolves four Apache Commons JARs and the sherpa-onnx Android AAR as five non-transitive inputs. The GitHub repository is restricted to one module. The coordinate is a local Ivy mapping to a release asset. The filenames and SHA-256 values live in app/voice-deps.sha256. No bootstrap script or prefilled voice-libs directory is required. An offline build requires a populated Gradle cache.

Review artifact provenance, licenses, ABI support and hashes before changing the pins. The hashes detect byte changes. They cannot establish how the published binaries were built. The three newer model archives had publisher-provided digests. The five older Zipformer and Whisper pins were calculated from the initial downloads.

The native AAR substantially increases APK size. Its prebuilt JNI and ONNX Runtime components need a source-build plan and license review for F-Droid. Review the optional model catalog, particularly restricted models, separately. No F-Droid build or reproducibility claim is made here. Consider a distribution variant without the bundled runtime if required by maintainers.

The keyboard requests RECORD_AUDIO and declares the microphone optional. It has no INTERNET permission. The browser, system speech service and external IME have their own permissions. Do not infer their network behavior from the keyboard manifest.
