package com.radikkoplayer

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.preferencesDataStore

val Context.stationDataStore by preferencesDataStore(name = "station_usage")


class App : Application() {

    companion object {
        lateinit var instance: App
            private set

        val context: Context
            get() = instance.applicationContext
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }
}
