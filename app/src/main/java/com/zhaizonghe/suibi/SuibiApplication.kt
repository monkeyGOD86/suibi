package com.zhaizonghe.suibi

import android.app.Application
import androidx.room.Room
import com.zhaizonghe.suibi.data.*

class SuibiApplication : Application() {
    val container by lazy { AppContainer(this) }
}

class AppContainer(app: Application) {
    private val database = Room.databaseBuilder(app, NoteDatabase::class.java, "suibi.db").build()
    val notes = NoteRepository(app, database.notes())
    val settings = SettingsRepository(app)
    val location = LocationService(app)
    val weather = WeatherService()
}
