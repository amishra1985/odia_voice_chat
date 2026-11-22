# Plan

Each stage must compile (`gradlew assembleDebug`) and gets its own commit.

0. **Feasibility test** (`tools/gemini_odia_test.py`): does Gemini understand spoken Odia, and can Gemini TTS speak it? Stop here if either fails.
1. **Skeleton**: Gradle project, Compose, minSdk 29 / targetSdk 35, adaptive layout (NavigationSuiteScaffold + window size classes), Home + Settings screens with placeholder state.
2. **Settings**: EncryptedSharedPreferences for the API key. DataStore for model, voice, threshold, cooldown, language, and system prompt.
3. **Interfaces + Gemini**: `LlmClient`, `TextToSpeech`, `SpeechToText` (Gemini takes audio directly, so STT is a no-op pass-through), `WakeWordDetector`. Gemini implementations over plain HTTP (Interactions API). Push-to-talk works end to end.
4. **Audio**: AudioRecord at 16 kHz mono, a simple energy-based VAD to end the utterance, a live level meter, and AudioTrack playback for the 24 kHz TTS output.
5. **Wake word**: openWakeWord pipeline on TFLite: `melspectrogram.tflite`, then `embedding_model.tflite` (shared models from the openWakeWord release), then `hey_aaryan.tflite`. 1280-sample (80 ms) frames. Configurable threshold and cooldown.
6. **Foreground service**: `foregroundServiceType="microphone"`, a notification with a Stop action, and runtime permissions (RECORD_AUDIO, POST_NOTIFICATIONS). On Android 14+ it is only started while the app is visible.
7. **README**: build, install and sideload steps, plus a note on battery impact.

## Gemini API (checked against current docs, Nov 2026)
- Endpoint: `POST /v1beta/interactions` (Interactions API), header `Api-Revision: 2026-05-20`.
- Chat with audio input: `gemini-4-hydrogen` (configurable).
- TTS: `gemini-3.8-flash-tts`, 30 prebuilt voices, Odia listed. Output: 24 kHz mono 16-bit PCM WAV.
