package io.github.enokk.libromastro.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.enokk.libromastro.movement.MONTH_START_DAY_DEFAULT
import io.github.enokk.libromastro.movement.isValidMonthStartDay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Le due viste tra cui l'app ricorda l'ultima usata (RB-NAV-01). */
enum class MainView { WALLET, TOTAL }

/** Le poche preferenze che l'app ricorda tra un avvio e l'altro. */
interface Settings {
    /** RB-TRX-10: l'ultimo portafoglio selezionato nella vista Portafoglio; null se nessuno. */
    val selectedWalletId: Flow<Long?>

    suspend fun setSelectedWalletId(id: Long)

    /** RB-TRX-06: il giorno d'inizio del mese, da 1 a 28; all'inizio 1. */
    val monthStartDay: Flow<Int>

    suspend fun setMonthStartDay(day: Int)

    /** RB-NAV-01: l'ultima vista usata tra Portafoglio e Totale; al primo avvio Portafoglio. */
    val lastView: Flow<MainView>

    suspend fun setLastView(view: MainView)

    /** RB-NAS-02: saldi e totale sono nascosti; alla prima installazione no. */
    val amountsHidden: Flow<Boolean>

    suspend fun setAmountsHidden(hidden: Boolean)
}

private val Context.dataStore by preferencesDataStore(name = "preferenze")

class DataStoreSettings(context: Context) : Settings {
    private val store = context.applicationContext.dataStore

    override val selectedWalletId: Flow<Long?> = store.data.map { it[SELECTED_WALLET] }

    override suspend fun setSelectedWalletId(id: Long) {
        store.edit { it[SELECTED_WALLET] = id }
    }

    override val monthStartDay: Flow<Int> =
        store.data.map { prefs -> prefs[MONTH_START_DAY]?.takeIf(::isValidMonthStartDay) ?: MONTH_START_DAY_DEFAULT }

    override suspend fun setMonthStartDay(day: Int) {
        if (isValidMonthStartDay(day)) store.edit { it[MONTH_START_DAY] = day }
    }

    override val lastView: Flow<MainView> =
        store.data.map { prefs -> if (prefs[LAST_VIEW] == MainView.TOTAL.name) MainView.TOTAL else MainView.WALLET }

    override suspend fun setLastView(view: MainView) {
        store.edit { it[LAST_VIEW] = view.name }
    }

    override val amountsHidden: Flow<Boolean> = store.data.map { it[AMOUNTS_HIDDEN] ?: false }

    override suspend fun setAmountsHidden(hidden: Boolean) {
        store.edit { it[AMOUNTS_HIDDEN] = hidden }
    }

    private companion object {
        val AMOUNTS_HIDDEN = booleanPreferencesKey("importi_nascosti")
        val SELECTED_WALLET = longPreferencesKey("portafoglio_selezionato")
        val MONTH_START_DAY = intPreferencesKey("giorno_inizio_mese")
        val LAST_VIEW = stringPreferencesKey("ultima_vista")
    }
}
