package com.regis.estoquecarro

import android.app.Application
import android.content.Context
import com.regis.estoquecarro.backup.BackupManager
import com.regis.estoquecarro.data.AppDatabase
import com.regis.estoquecarro.data.PhotoStore
import com.regis.estoquecarro.data.StockRepository
import kotlinx.coroutines.flow.MutableStateFlow

class AppContainer(context: Context) {
    val db = AppDatabase.build(context)
    val repo = StockRepository(db)
    val photos = PhotoStore(context)
    val backup = BackupManager(context, db, photos)

    /** Sobe a cada restauração de backup; as telas de rascunho observam e limpam o que digitaram. */
    val restoreEpoch = MutableStateFlow(0)
}

class EstoqueApp : Application() {
    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    companion object {
        lateinit var container: AppContainer
            private set
    }
}
