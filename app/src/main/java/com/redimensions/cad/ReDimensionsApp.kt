package com.redimensions.cad

import android.app.Application
import com.redimensions.cad.data.AppDatabase
import com.redimensions.cad.data.ProjectRepository
import com.redimensions.cad.data.SettingsStore
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class ReDimensionsApp : Application() {
    lateinit var database: AppDatabase
        private set
    lateinit var repository: ProjectRepository
        private set
    lateinit var settingsStore: SettingsStore
        private set

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        database = AppDatabase.getInstance(this)
        repository = ProjectRepository(this, database.projectDao())
        settingsStore = SettingsStore(this)
    }
}
