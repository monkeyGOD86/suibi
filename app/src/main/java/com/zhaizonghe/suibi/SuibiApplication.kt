package com.zhaizonghe.suibi

import android.app.Application
import androidx.room.Room
import com.zhaizonghe.suibi.data.*
import com.zhaizonghe.suibi.data.sync.CloudSync

class SuibiApplication : Application() {
    val container by lazy { AppContainer(this) }
}

class AppContainer(app: Application) {
    private val database = Room.databaseBuilder(app, NoteDatabase::class.java, "suibi.db").build()
    val settings = SettingsRepository(app)
    val notes = NoteRepository(app, database.notes(), settings)
    val cloud = CloudSync(app, notes, settings)
    val location = LocationService(app)
    val weather = WeatherService()
}
