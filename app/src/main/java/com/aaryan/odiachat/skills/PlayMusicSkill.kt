package com.aaryan.odiachat.skills

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import com.aaryan.odiachat.providers.Skill
import org.json.JSONObject

/**
 * "Play Rangabati." Asks a music app to search for the song and play it, using Android's
 * standard MEDIA_PLAY_FROM_SEARCH intent (the same one Google Assistant uses).
 *
 * Order of preference:
 *  1. YouTube Music, if installed.
 *  2. Any other music app that supports play-from-search (Spotify, ...).
 *  3. YouTube Music's search page (opens the app or the browser; you tap the song yourself).
 */
class PlayMusicSkill(private val context: Context) : Skill {
  override val name = "play_music"
  override val description =
    "Play a song, artist, album or playlist in YouTube Music (or another music app). " +
      "Use it when the user asks to play or listen to music."
  override val parameters = schema(
    "query" to prop(
      "string",
      "What to play, written in English (Latin) letters because music apps search best that way, " +
        "e.g. 'Rangabati' or 'Rangabati Jitendra Haripal', never in Odia script",
    ),
    required = listOf("query"),
  )

  override suspend fun run(args: JSONObject): String {
    val query = args.optString("query").trim()
    if (query.isEmpty()) return "Error: nothing to play was given."
    // The model sometimes writes the query in Odia script despite the description; music apps
    // find almost nothing that way, so send it back to be rewritten.
    if (query.any { it.code in 0x0B00..0x0B7F }) {
      return "Error: write the query in English (Latin) letters, e.g. 'Rangabati' instead of " +
        "'ରଙ୍ଗବତୀ', then call play_music again."
    }
    if (!AppLauncher.canOpenApps(context)) return AppLauncher.BLOCKED

    val pm = context.packageManager
    val playFromSearch = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
      .putExtra(SearchManager.QUERY, query) // no "focus" extra = a plain search, as the docs show

    // 1) YouTube Music
    val youTubeMusic = Intent(playFromSearch).setPackage(YOUTUBE_MUSIC)
    if (youTubeMusic.resolveActivity(pm) != null) {
      AppLauncher.start(context, youTubeMusic)
      return "Started playing '$query' in YouTube Music."
    }
    // 2) Any other music app that supports it
    val other = pm.queryIntentActivities(playFromSearch, 0).firstOrNull()
    if (other != null) {
      val app = other.loadLabel(pm)
      AppLauncher.start(context, Intent(playFromSearch).setPackage(other.activityInfo.packageName))
      return "Started playing '$query' in $app."
    }
    // 3) YouTube Music search page
    val search = Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/search?q=" + Uri.encode(query)))
    if (search.resolveActivity(pm) != null) {
      AppLauncher.start(context, search)
      return "No music app could play it directly, so I opened YouTube Music search results for " +
        "'$query'. The user needs to tap the song."
    }
    return "Error: there is no music app or browser on this device."
  }

  private companion object {
    const val YOUTUBE_MUSIC = "com.google.android.apps.youtube.music"
  }
}
