Build an Android voice assistant app in Kotlin with Jetpack Compose. Start with a short plan, then build it in stages and verify the build compiles after each stage. The is for self learning purpose. So the app should be simple and easy to understand. 

## Goal
A hands-free voice chat app that:
1. Listens continuously for my custom wake word "Hey Aaryna" using my own trained openWakeWord model.
2. After the wake word, records my speech until I stop talking.
3. Sends it to Google Gemini with my own API key.
4. Replies by voice, in Odia (or in the language I spoke).
5. I can configure the system prompt, wake word threshold, and voice in a settings screen.

## Requirements
- Single APK that adapts to phone, tablet and foldable screens (Compose adaptive layouts). minSdk 29, targetSdk 35.
- Wake word:
  - Model files are in '[path to model: "C:\Users\amita\Downloads\hey_aaryan.tflite", format: TFLite]'.
  - Reproduce the openWakeWord pipeline on-device: melspectrogram model, then embedding model, then my classifier. 16 kHz mono audio, 80 ms frames.
  - Use ONNX Runtime Mobile or TFLite, whichever matches my model.
  - Make the detection threshold and a cooldown configurable.
  - Check the openWakeWord repo for the exact preprocessing and the two shared feature models. Don't guess.
- Always-on listening: a foreground service with foregroundServiceType="microphone", a persistent notification with a stop button, and runtime permission handling for RECORD_AUDIO and POST_NOTIFICATIONS. Handle Android 14+ foreground service rules.
- Conversation:
  - Voice activity detection to end the utterance.
  - Gemini audio input, so no separate speech-to-text step if Gemini handles it well. Keep the conversation history for the session.
  - A system prompt that tells Gemini to reply in Odia unless I speak another language.
  - Gemini TTS for the spoken reply, with a voice selector.
- Settings screen:
  - Gemini API key, stored with EncryptedSharedPreferences. Never hardcode it or log it.
  - Model name, voice, wake word threshold, and language.
  - A manual push-to-talk button as a fallback.
- Put each service behind an interface (WakeWordDetector, SpeechToText, LlmClient, TextToSpeech), so I can swap in another provider later, for example Sarvam AI if Gemini's Odia quality is poor.
- Home screen: show state (idle, listening, recording, thinking, speaking), a transcript, and a live audio level.

## First step before any app code
Write a small standalone script, or a debug screen, to test two things and report the results to me:
1. Does Gemini understand spoken Odia audio?
2. Does Gemini TTS produce intelligible Odia speech?
Use the current Gemini API docs to pick model names. Don't rely on memory. If either test fails, stop and tell me before building further.

## Working style
- Look up current docs for the Gemini API, ONNX Runtime/TFLite Android and openWakeWord rather than assuming API shapes.
- Commit after each working stage with clear messages.
- Add a README with build, install and sideload steps, plus a note on the battery impact of always-on listening.
- Ask me before any decision that is expensive to undo. Otherwise decide, and tell me what you decided.