package me.atri.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.atri.data.datastore.PreferencesStore
import me.atri.data.db.AtriDatabase

class UserDataManager(
    private val database: AtriDatabase,
    private val preferencesStore: PreferencesStore
) {
    suspend fun clearLocalDataAndResetUser() {
        withContext(Dispatchers.IO) {
            database.clearAllTables()
        }
        preferencesStore.clearLocalFlags()
    }
}
