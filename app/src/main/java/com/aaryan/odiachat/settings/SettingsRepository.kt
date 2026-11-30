package com.aaryan.odiachat.settings

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import com.aaryan.odiachat.mcp.McpServerConfig
import org.json.JSONArray
import org.json.JSONObject

/** All user settings except the API key (which is kept separately, encrypted). */
data class AppSettings(
  // Fast model: ~2 s per reply. "gemini-4-hydrogen" is smarter but was 15+ s in testing.
  val chatModel: String = "gemini-3.5-flash-lite",
  // "low": "minimal" is slightly faster but in testing it often answered "I'm checking..."
  // without calling any skill, or looped on failing skill calls.
  val thinkingLevel: String = "low",
  val ttsModel: String = "gemini-3.8-flash-tts",
  val voice: String = "Kore",
  // Which company does each step (see AssistantEngine). Sarvam AI is built for Indian languages.
  val sttProvider: String = PROVIDER_GEMINI,   // Gemini = no STT step, Gemini hears the audio
  val llmProvider: String = PROVIDER_GEMINI,
  val ttsProvider: String = PROVIDER_GEMINI,
  val sarvamChatModel: String = "sarvam-105b",
  val sarvamSpeaker: String = "shubh",
  val sarvamPace: Float = 1.25f,       // Sarvam speaking speed (1.0 = Sarvam's normal, which is slow)
  val wakeWordName: String = "Hey Aaryan", // the phrase, as shown in the app
  val wakeWordFile: String = "",       // name of your own uploaded .tflite; "" = built-in model
  val wakeThreshold: Float = 0.5f,     // classifier score (0..1) needed to trigger
  val cooldownSeconds: Float = 2f,     // ignore further detections for this long
  val personality: String = Personality.FRIENDLY.label, // see Personality.kt; replies are always Odia
  val userName: String = "",           // optional: Aaryan greets you by this name
  val userTitle: String = TITLE_NONE,  // "Babu", "Madam" or none: said after the name
  val extraPrompt: String = "",        // your own extra system-prompt text, added at the end
  val googleSearch: Boolean = false,   // Gemini's built-in search; needs billing on the API key
  val camera: String = "Front",        // which camera take_photo uses: "Front" or "Back"
  val followUp: Boolean = true,        // after a reply, listen again without the wake word
  val keepScreenOn: Boolean = true,    // stay in front (and keep the mic) while the app is open
  val haKeepAwakeEntity: String = "",  // e.g. number.portal_screen_timeout_minutes (see HaKeepAwake)
)

/** The 30 prebuilt Gemini TTS voices (from the Gemini speech-generation docs). */
val GEMINI_VOICES = listOf(
  "Zephyr", "Puck", "Charon", "Kore", "Fenrir", "Leda", "Orus", "Aoede", "Callirrhoe", "Autonoe",
  "Enceladus", "Iapetus", "Umbriel", "Algieba", "Despina", "Erinome", "Algenib", "Rasalgethi",
  "Laomedeia", "Achernar", "Alnilam", "Schedar", "Gacrux", "Pulcherrima", "Achird",
  "Zubenelgenubi", "Vindemiatrix", "Sadachbia", "Sadaltager", "Sulafat",
)

const val PROVIDER_GEMINI = "Gemini"
const val PROVIDER_SARVAM = "Sarvam"
val PROVIDERS = listOf(PROVIDER_GEMINI, PROVIDER_SARVAM)

/** Sarvam "bulbul:v3" speakers (from the Sarvam text-to-speech docs). */
val SARVAM_SPEAKERS = listOf(
  "shubh", "aditya", "ritu", "priya", "neha", "rahul", "pooja", "rohan", "simran", "kavya", "amit",
  "dev", "ishita", "shreya", "ratan", "varun", "manan", "sumit", "roopa", "kabir", "aayan",
  "ashutosh", "advait", "anand", "tanya", "tarun", "sunny", "mani", "gokul", "vijay", "shruti",
  "suhani", "mohit", "kavitha", "rehan", "soham", "rupali",
)

/** Gemini thinking levels. Note: "minimal" is not supported by Gemini 4 models (use "low"). */
val THINKING_LEVELS = listOf("minimal", "low", "medium", "high")

/**
 * Loads and saves settings.
 *  - Normal settings: plain SharedPreferences.
 *  - Gemini and Sarvam API keys: EncryptedSharedPreferences (AES, key held in the Android Keystore).
 *
 * Note: androidx.security-crypto is deprecated upstream but still works. Because only this
 * class touches it, replacing it later (e.g. with direct Keystore use) is a one-file change.
 */
class SettingsRepository(context: Context) {
  private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

  @Suppress("DEPRECATION")
  private val securePrefs = EncryptedSharedPreferences.create(
    context,
    "secure_settings",
    MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
  )

  init {
    // One-time update: move saved "minimal" thinking to "low" (see AppSettings.thinkingLevel).
    if (!prefs.getBoolean("migratedThinkingLow", false)) {
      val edit = prefs.edit().putBoolean("migratedThinkingLow", true)
      if (prefs.getString("thinkingLevel", null) == "minimal") edit.putString("thinkingLevel", "low")
      edit.apply()
    }
  }

  private val _settings = MutableStateFlow(load())
  val settings: StateFlow<AppSettings> = _settings

  private val _hasApiKey = MutableStateFlow(apiKey().isNotEmpty())
  val hasApiKey: StateFlow<Boolean> = _hasApiKey

  private fun load(): AppSettings {
    val d = AppSettings()
    return AppSettings(
      chatModel = prefs.getString("chatModel", d.chatModel)!!,
      thinkingLevel = prefs.getString("thinkingLevel", d.thinkingLevel)!!,
      ttsModel = prefs.getString("ttsModel", d.ttsModel)!!,
      voice = prefs.getString("voice", d.voice)!!,
      sttProvider = prefs.getString("sttProvider", d.sttProvider)!!,
      llmProvider = prefs.getString("llmProvider", d.llmProvider)!!,
      ttsProvider = prefs.getString("ttsProvider", d.ttsProvider)!!,
      sarvamChatModel = prefs.getString("sarvamChatModel", d.sarvamChatModel)!!,
      sarvamSpeaker = prefs.getString("sarvamSpeaker", d.sarvamSpeaker)!!,
      sarvamPace = prefs.getFloat("sarvamPace", d.sarvamPace),
      wakeWordName = prefs.getString("wakeWordName", d.wakeWordName)!!,
      wakeWordFile = prefs.getString("wakeWordFile", d.wakeWordFile)!!,
      wakeThreshold = prefs.getFloat("wakeThreshold", d.wakeThreshold),
      cooldownSeconds = prefs.getFloat("cooldownSeconds", d.cooldownSeconds),
      personality = Personality.fromLabel(prefs.getString("personality", null)).label,
      userName = prefs.getString("userName", d.userName)!!,
      userTitle = prefs.getString("userTitle", d.userTitle)!!,
      extraPrompt = prefs.getString("extraPrompt", d.extraPrompt)!!,
      googleSearch = prefs.getBoolean("googleSearch", d.googleSearch),
      camera = prefs.getString("camera", d.camera)!!,
      followUp = prefs.getBoolean("followUp", d.followUp),
      keepScreenOn = prefs.getBoolean("keepScreenOn", d.keepScreenOn),
      haKeepAwakeEntity = prefs.getString("haKeepAwakeEntity", d.haKeepAwakeEntity)!!,
    )
  }

  fun save(s: AppSettings) {
    prefs.edit()
      .putString("chatModel", s.chatModel.trim())
      .putString("thinkingLevel", s.thinkingLevel)
      .putString("ttsModel", s.ttsModel.trim())
      .putString("voice", s.voice)
      .putString("sttProvider", s.sttProvider)
      .putString("llmProvider", s.llmProvider)
      .putString("ttsProvider", s.ttsProvider)
      .putString("sarvamChatModel", s.sarvamChatModel.trim())
      .putString("sarvamSpeaker", s.sarvamSpeaker)
      .putFloat("sarvamPace", s.sarvamPace)
      .putString("wakeWordName", s.wakeWordName.trim().ifEmpty { AppSettings().wakeWordName })
      .putString("wakeWordFile", s.wakeWordFile)
      .putFloat("wakeThreshold", s.wakeThreshold)
      .putFloat("cooldownSeconds", s.cooldownSeconds)
      .putString("personality", s.personality)
      .putString("userName", s.userName.trim())
      .putString("userTitle", s.userTitle)
      .putString("extraPrompt", s.extraPrompt.trim())
      .putBoolean("googleSearch", s.googleSearch)
      .putString("camera", s.camera)
      .putBoolean("followUp", s.followUp)
      .putBoolean("keepScreenOn", s.keepScreenOn)
      .putString("haKeepAwakeEntity", s.haKeepAwakeEntity.trim())
      .apply()
    _settings.value = load()
  }

  // --- MCP servers (stored encrypted, because they can contain access tokens) ---

  private val _mcpServers = MutableStateFlow(loadMcpServers())
  val mcpServers: StateFlow<List<McpServerConfig>> = _mcpServers

  private fun loadMcpServers(): List<McpServerConfig> {
    val json = JSONArray(securePrefs.getString("mcpServers", "[]"))
    return List(json.length()) {
      val o = json.getJSONObject(it)
      McpServerConfig(o.getString("name"), o.getString("url"), o.optString("token"))
    }
  }

  private fun saveMcpServers(list: List<McpServerConfig>) {
    val json = JSONArray(list.map { JSONObject().put("name", it.name).put("url", it.url).put("token", it.token) })
    securePrefs.edit().putString("mcpServers", json.toString()).apply()
    _mcpServers.value = list
  }

  fun addMcpServer(server: McpServerConfig) =
    saveMcpServers(_mcpServers.value.filter { it.name != server.name } + server)

  fun removeMcpServer(name: String) = saveMcpServers(_mcpServers.value.filter { it.name != name })

  private val _hasSarvamKey = MutableStateFlow(sarvamApiKey().isNotEmpty())
  val hasSarvamKey: StateFlow<Boolean> = _hasSarvamKey

  /** The Sarvam AI API key. Never log this value. */
  fun sarvamApiKey(): String = securePrefs.getString("sarvamApiKey", "") ?: ""

  fun saveSarvamApiKey(key: String) {
    securePrefs.edit().putString("sarvamApiKey", key.trim()).apply()
    _hasSarvamKey.value = key.isNotBlank()
  }

  /** The Gemini API key. Never log this value. */
  fun apiKey(): String = securePrefs.getString("geminiApiKey", "") ?: ""

  fun saveApiKey(key: String) {
    securePrefs.edit().putString("geminiApiKey", key.trim()).apply()
    _hasApiKey.value = key.isNotBlank()
  }
}
