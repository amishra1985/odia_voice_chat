# Odia Voice Chat ("Hey Aaryan")

A hands-free Android voice assistant that always replies in Odia, whatever language you speak to it in.

1. Listens on-device for the wake word **"Hey Aaryan"** (openWakeWord models on TFLite).
2. Records your question until you stop talking (simple loudness-based voice activity detection).
3. Sends the audio straight to **Google Gemini**, which understands spoken Odia. There's no separate speech-to-text step.
4. Speaks the reply with **Gemini TTS** (streamed, so it starts talking after about 1 s).

Built with Kotlin and Jetpack Compose. One APK works on phones, tablets, foldables and Meta Portal. minSdk 29, targetSdk 35.

## How it works

```
mic (16 kHz, 80 ms frames)
  └─ OpenWakeWordDetector  melspectrogram → embedding → hey_aaryan classifier
       └─ beep, then record until 1 s of silence (EnergyVad)
            └─ GeminiLlmClient   audio in → {"transcript", "reply"} (history kept by Gemini)
                 └─ GeminiTextToSpeech  streamed 24 kHz PCM → AudioPlayer
```

| File | What it does |
|---|---|
| `AssistantEngine.kt` | The conversation loop. It's the **only** place that picks providers. |
| `providers/Providers.kt` | The swappable interfaces: `WakeWordDetector`, `SpeechToText`, `LlmClient`, `TextToSpeech`. |
| `gemini/` | Gemini implementations using the Interactions API (`POST /v1beta/interactions`). |
| `wakeword/OpenWakeWordDetector.kt` | The openWakeWord streaming pipeline (see `tools/wakeword_reference.py` for the Python version). |
| `audio/` | Mic capture, voice activity detection, WAV helpers, playback, beep. |
| `skills/` | Built-in skills and `SkillRegistry` (which also loads MCP tools). |
| `mcp/` | Minimal MCP client (Streamable HTTP) and `McpSkill`, which turns each MCP tool into a skill. |
| `ListeningService.kt` | Foreground service of type `microphone`, so listening continues in the background. |
| `sarvam/` | Sarvam AI providers: speech-to-text (Saaras), chat (Sarvam-105B) and text-to-speech (Bulbul). |
| `settings/SettingsRepository.kt` | Settings. The API keys are stored with EncryptedSharedPreferences. |

**Providers.** Each step can be done by Gemini or Sarvam AI, chosen in Settings → *Providers*:

| Step | Gemini | Sarvam AI |
|---|---|---|
| Speech recognition | none: Gemini hears the audio directly | `saaras:v4`, language auto-detected (Odia = `od-IN`) |
| Chat | your Gemini chat model | `sarvam-105b`, thinking off for speed, text only (no photos) |
| Voice | Gemini TTS | `bulbul:v3`, language picked from the reply's script |

Sarvam chat only reads text, so choosing it also switches speech recognition to Sarvam. Get a Sarvam key at dashboard.sarvam.ai.

**Adding another provider**: write a class that implements the interface, then add a branch under `// Providers` in `AssistantEngine.kt`. A real speech-to-text provider's `transcribe()` returns text, and the LLM then receives text instead of audio.

## Build

Requirements: Android SDK (platform 36), and JDK 17+. Android Studio's bundled JBR works.

```bash
# Windows (Git Bash); on macOS/Linux point JAVA_HOME at your JDK
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew assembleDebug
# -> app/build/outputs/apk/debug/app-debug.apk
```

Or open the folder in Android Studio and press Run.

## Release build (to share or install without a cable)

```bash
./gradlew assembleRelease   # -> app/build/outputs/apk/release/app-release.apk
```

It's signed with the key in `~/.android/odia-voice-chat/` (`release.jks` + `keystore.properties`), which is **outside the repo and must never be committed**. Back these two files up: updates to an installed release build must be signed with the same key, otherwise Android refuses the update and the app has to be uninstalled first (losing its settings). Debug and release builds are signed differently, so they can't replace each other either.

**Installing on a phone without Developer options:** copy the APK to the phone (USB file transfer, Google Drive, email…), open it from the Files app, and allow *Install unknown apps* for that app when Android asks. Work-managed phones may block this.

### Google Play

```bash
./gradlew bundleRelease     # -> app/build/outputs/bundle/release/app-release.aab
```

Upload the `.aab` in Play Console (Test and release → a testing track → Create new release). It's signed with the same key as above, which Play treats as the *upload key*; Play then re-signs the app with its own app signing key. Every upload needs a higher `versionCode` (in `app/build.gradle.kts`), and Play requires a recent `targetSdk` (36 since August 2026).

## Install / sideload

1. On the phone or tablet, enable **Developer options → USB debugging**.
   On a **Meta Portal**: Settings → Debug → ADB Enabled.
2. Connect USB and accept the prompt on the device.
3. Install:
   ```bash
   adb devices                     # find the serial
   adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk
   ```
   Without adb: copy the APK to the device, open it in a file manager, and allow "Install unknown apps" for that file manager when asked.

## First run

1. Open **Settings**, paste your Gemini API key (from aistudio.google.com) and tap **Save key**.
   - Typing a long key on the device is painful. Tap the key field, then from your PC run
     `adb -s <serial> shell input text "YOUR_KEY"` and tap **Save key**.
   - The key is encrypted on the device (Android Keystore). It's never put in the code or logs.
2. On **Home**, tap **Start listening for "Hey Aaryan"**. Allow the microphone (and notifications on Android 13+).
3. Say **"Hey Aaryan"**, wait for the beep, and ask your question. **Push to talk** skips the wake word.
4. After Aaryan answers it **beeps again and listens for a follow-up**, so there's no need to repeat the wake word. Stay quiet for about 6 seconds and it goes back to waiting for "Hey Aaryan". You can turn this off in Settings → *Continue the conversation*.

### Start a chat from the home screen

- **Shortcut:** long-press the app icon and tap **Talk to Aaryan**. To give it its own icon, drag it onto the home screen.
- **Widget:** long-press an empty spot on the home screen, choose **Widgets**, find *Odia Voice Chat* and drag **Talk to Aaryan** onto the screen.

Both open the app and start push-to-talk right away. The app has to come to the front, because Android only lets an app use the microphone from the background while "Start listening" (the foreground service) is on. Both send the intent action `com.aaryan.odiachat.action.TALK` (see `TalkWidget.kt`, `res/xml/shortcuts.xml` and `MainActivity.ACTION_TALK`).

### Use your own wake word model

Train an openWakeWord model for any phrase, then in **Settings → Wake word** tap **Choose .tflite file** and pick it. The app checks the file is an openWakeWord classifier (input `[1, N, 96]`, output `[1, 1]`) and uses it straight away. If it isn't one, the app says why and keeps the current model. The phrase shown in the app is guessed from the file name (`hey_jarvis.tflite` becomes "Hey Jarvis"); you can edit it. **Use built-in** goes back to "Hey Aaryan".

- Only the classifier file is needed. The two shared feature models (melspectrogram and embedding) are the same for every wake word and are built in.
- Classifiers that look at a window other than 16 embeddings also work, because the app reads N from the model.
- Only `.tflite` works, not `.onnx`. After switching models, check the threshold: the Home screen shows the live score while listening.
- **Devices without a file picker** (Meta Portal): tapping **Choose .tflite file** shows a folder instead. Copy the file there and tap **Load from folder**:
  `adb push my_model.tflite /sdcard/Android/data/com.aaryan.odiachat/files/wakeword/`

### Opening apps from the background

Android doesn't let an app open other apps while it is in the background, for example when you say "Hey Aaryan" with another app on screen. So *open_app* only works while Odia Voice Chat is on screen; otherwise Aaryan tells you to open it first. (The app deliberately doesn't ask for "Display over other apps", which would lift this limit, because Google Play scrutinises that permission.)

### Settings

| Setting | Default | Notes |
|---|---|---|
| Providers | Gemini for all three steps | Switch speech recognition, chat and voice to Sarvam AI separately. Needs a Sarvam API key. |
| Sarvam voice | `shubh` | Any of the 37 `bulbul:v3` speakers. |
| Sarvam speaking speed | 1.25x | Sarvam's normal speed (1.0) sounds slow; 0.75x–2x. |
| Chat model | `gemini-3.5-flash-lite` | ~2 s per reply. `gemini-4-hydrogen` is smarter but was 15+ s in testing (use thinking `low`). |
| Thinking level | `minimal` | Lower is faster. Gemini 4 models don't support `minimal`. |
| Speech model | `gemini-3.8-flash-tts` | `gemini-3.8-flash-lite-tts` starts ~0.8 s sooner; compare the Odia quality yourself. |
| Voice | `Kore` | Any of the 30 Gemini voices. |
| Wake word threshold | 0.5 | The Home screen shows the live score while listening. Raise it if it triggers by mistake, lower it if it misses you. |
| Wake word cooldown | 2 s | Ignores repeat detections. |
| Personality | Friendly | Friendly, Funny, Roast, Caring, Angry or Romantic & flirty. The core system prompt is fixed in the app (`settings/Personality.kt`); replies are always in Odia. |
| Extra instructions | (empty) | Your own text, added to the end of the system prompt (e.g. facts about you, or how Aaryan should talk). |
| Your name | (empty) | Optional. Aaryan greets you by name, written in Odia script. Typing it in Odia script keeps the spelling consistent. |
| Address me as | Just my name | Babu or Madam, said after your name: "ଜୁହାର ଅମିତାଭ ବାବୁ". |

## Skills (tools the LLM can use)

Gemini decides when to use a skill. The app runs it and sends the result back, and Gemini answers in Odia. Each skill call appears in the conversation as a small "🔧" line.

**Every skill call costs a full extra LLM round trip (about 2 s)**, so the app avoids them: the current date, time and volume are sent along with each question (no tool needed for "what time is it?"), the system prompt tells the LLM to answer without tools unless it must act or fetch live data, several calls in one step run in parallel, and there are at most 3 tool rounds per question. Each MCP tool you add also makes every request a little bigger and slower.

| Skill | Try saying |
|---|---|
| `timer` | "Set a 5 minute timer for the tea." It beeps and speaks when done (while the app is running). |
| `set_volume` | "Set the volume to 40%." / "Louder." |
| `open_app` | "Open YouTube." (Only while the app is on screen; Android blocks this from the background.) |
| `notes` | "Add milk to my shopping list." / "What's on my list?" |
| `take_photo` | "ତୁମେ କଣ ଦେଖୁଛ?" / "What do you see?" / "Read this label." Takes one snapshot (front or back camera, Settings), Gemini looks at it and describes it. The photo appears in the conversation. Only while the app is on screen (an Android rule). **Settings → Take test photo** checks the camera. |
| Google Search | "Who won yesterday's match?" Switch it on in Settings. **Needs billing enabled** on your Gemini API key (5,000 free searches/month, then paid). Without billing, Gemini answers "quota exceeded". |
| **Your MCP servers** | Every tool from the servers you add in Settings → MCP servers. |

**Adding your own skill:** create a class in `skills/` that implements `Skill` (name, description, a JSON Schema for its parameters, and `run()`), then add it to the list in `SkillRegistry.kt`. `VolumeSkill.kt` is a simple example.

**MCP servers:** the app itself is the MCP client (Streamable HTTP, spec 2025-06-18), so servers on your home network work. Gemini's own remote-MCP feature can't reach them and doesn't support the fast Gemini 3 models. In Settings → MCP servers, enter a name, the URL and an optional Bearer token, then press **Test servers**. Tokens are stored encrypted.

- **Home Assistant:** enable the "Model Context Protocol" integration (Settings → System → AI, or Add Integration → Model Context Protocol). Then add the URL `http://<your-ha>:8123/api/mcp` with a long-lived access token (HA profile → Security → Long-lived access tokens). HA's docs only mention OAuth, but a long-lived token as the Bearer token works (tested with HA 2026.11: 22 tools such as HassTurnOn, HassLightSet, GetLiveContext). Only entities exposed to voice assistants (Settings → Voice assistants → Expose) can be controlled.
- **Public demo server for testing:** `https://gemini-api-demos.uc.r.appspot.com/mcp` (weather and rain forecast).

Each round of skill calls adds about 1.5–5 s to the reply.

## Battery impact of always-on listening

While listening, the app keeps the microphone open and runs three small neural networks on every 80 ms of audio. On the Portal Mini that's about **22 ms of CPU work per 80 ms frame**, roughly a quarter of one CPU core, all the time. Network and Gemini costs only happen after the wake word.

- **Plugged-in devices** (Portal, a tablet on a dock): no problem.
- **Phones on battery**: expect noticeably faster drain, roughly what you'd see with the screen on low brightness. Use **Stop listening** (or the notification's **Stop** button) when you don't need it, and use **Push to talk** instead.
- The live meters on the Home screen add extra CPU while the app is on screen. With the screen off, only the audio and models run.
- Android may still stop the service on some phones with aggressive battery savers. If listening stops by itself, exclude the app from battery optimisation.

## Meta Portal notes

- No Google Play Services is needed. LiteRT (TFLite) and the Gemini calls are plain libraries/HTTPS.
- Sideloaded apps only get the basic microphone, not the far-field array that "Hey Portal" uses, so speak within a metre or two.
- The app leaves the top 64 dp free for Portal's back/home overlay.
- **Only one app can record at a time** (Android 10). The app therefore opens the microphone **once** and keeps it open while the app is on screen or while "Hey Aaryan" listening is on (`audio/Microphone.kt`). Listening, recording and the level meter all share that one recording, so another app can't grab the mic in between.
- **Keep screen on** (Settings, on by default): stops the Portal's screensaver. Without it, another app's dashboard can come to the front when the screen sleeps and take the mic.
- **Another app's screen timeout:** some Home Assistant display apps lock the screen after N "idle" minutes and bring their dashboard to the front, even while you're talking to Aaryan. If that timeout is a Home Assistant `number` entity, put it in Settings → *Home Assistant screen-timeout entity* (e.g. `number.portal_screen_timeout_minutes`). While Aaryan is on screen it re-sends the same value every 3 minutes, which restarts the other app's countdown without changing its settings (`HaKeepAwake.kt`).
- If the mic is taken anyway, the app shows *"No sound from the microphone… Retrying"* and reopens it every 3 s.

## Tools

- `tools/gemini_odia_test.py`: the feasibility test (does Gemini understand spoken Odia, and speak it?). `GEMINI_API_KEY=... py tools/gemini_odia_test.py my_odia.m4a`
- `tools/wakeword_reference.py`: the wake word pipeline in Python, for checking scores on WAV files.
