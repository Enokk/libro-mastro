package io.github.enokk.libromastro.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Le poche preferenze che l'app ricorda tra un avvio e l'altro. */
interface Settings {
    /** RB-TRX-10: l'ultimo portafoglio selezionato nella vista Portafoglio; null se nessuno. */
    val selectedWalletId: Flow<Long?>

    suspend fun setSelectedWalletId(id: Long)
}

private val Context.dataStore by preferencesDataStore(name = "preferenze")

class DataStoreSettings(context: Context) : Settings {
    private val store = context.applicationContext.dataStore

    override val selectedWalletId: Flow<Long?> = store.data.map { it[SELECTED_WALLET] }

    override suspend fun setSelectedWalletId(id: Long) {
        store.edit { it[SELECTED_WALLET] = id }
    }

    private companion object {
        val SELECTED_WALLET = longPreferencesKey("portafoglio_selezionato")
    }
}
