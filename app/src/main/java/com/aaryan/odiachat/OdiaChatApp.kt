package com.aaryan.odiachat

import android.app.Application
import com.aaryan.odiachat.settings.SettingsRepository

/**
 * Holds the single settings store and assistant engine for the whole app, so the screens
 * and (later) the background listening service all share the same state.
 */
class OdiaChatApp : Application() {
  lateinit var settings: SettingsRepository
    private set
  lateinit var engine: AssistantEngine
    private set

  override fun onCreate() {
    super.onCreate()
    settings = SettingsRepository(this)
    engine = AssistantEngine(this, settings)
  }
}
