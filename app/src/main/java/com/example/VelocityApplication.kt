package com.example

import android.app.Application
import com.example.clickgui.ProximityVoiceEngine
import com.example.data.local.LauncherPreferences
import com.example.data.local.VelocityDatabase
import com.example.data.local.VelocityRepository
import com.example.data.remote.ModBrowserRepository
import com.example.engine.BedrockStorageInjector
import com.example.engine.JavaToBedrockConverter
import com.example.server.ServerHostManager

class VelocityApplication : Application() {
    val database by lazy { VelocityDatabase.getInstance(this) }
    val preferences by lazy { LauncherPreferences(this) }
    val repository by lazy {
        VelocityRepository(
            packDao = database.packDao(),
            serverDao = database.serverDao(),
            preferences = preferences
        )
    }
    val modBrowserRepository by lazy { ModBrowserRepository(this) }
    val converter by lazy { JavaToBedrockConverter(this) }
    val storageInjector by lazy { BedrockStorageInjector(this) }
    val serverHostManager by lazy { ServerHostManager() }
    val proximityVoiceEngine by lazy { ProximityVoiceEngine() }
}
