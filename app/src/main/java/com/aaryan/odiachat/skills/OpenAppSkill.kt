package com.aaryan.odiachat.skills

import android.content.Context
import android.content.Intent
import com.aaryan.odiachat.providers.Skill
import org.json.JSONObject

/**
 * "Open YouTube." Finds an installed app by its name and launches it.
 * (Needs the <queries> entry in AndroidManifest.xml to see other apps on Android 11+.)
 *
 * Android doesn't let background apps open other apps; see [AppLauncher].
 */
class OpenAppSkill(private val context: Context) : Skill {
  override val name = "open_app"
  override val description =
    "Open an app installed on this device, by its name (e.g. 'YouTube', 'Camera'). Call it " +
      "whenever the user asks to open or start an app; never say an app is opening without calling it."
  override val parameters = schema(
    "app_name" to prop("string", "The app's name as shown on the home screen"),
    required = listOf("app_name"),
  )

  override suspend fun run(args: JSONObject): String {
    val wanted = args.optString("app_name").trim().lowercase()
    if (wanted.isEmpty()) return "Error: no app name given."
    if (!AppLauncher.canOpenApps(context)) return AppLauncher.BLOCKED
    val pm = context.packageManager
    val launchable = pm.queryIntentActivities(
      Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0,
    )
    val apps = launchable.map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
    val match = apps.firstOrNull { it.first.lowercase() == wanted }
      ?: apps.firstOrNull { it.first.lowercase().contains(wanted) || wanted.contains(it.first.lowercase()) }
      ?: return "No app called '$wanted'. Installed apps: ${apps.joinToString { it.first }.take(800)}"

    val intent = pm.getLaunchIntentForPackage(match.second)
      ?: return "Error: '${match.first}' can't be opened."
    AppLauncher.start(context, intent)
    return "Opened ${match.first}."
  }
}
