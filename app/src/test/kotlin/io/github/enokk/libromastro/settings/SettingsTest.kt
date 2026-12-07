package io.github.enokk.libromastro.settings

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Le preferenze salvate (RB-NAV-01, RB-TRX-06, RB-TRX-10) e "oggi" (RB-NAV-03). */
@RunWith(AndroidJUnit4::class)
class SettingsTest {

    // RB-NAV-01: al primo avvio Portafoglio; poi l'ultima vista usata. RB-TRX-06: giorno d'inizio 1 finché non si sceglie.
    @Test
    fun settings_startFromTheDefaults_andRememberTheChoices() = runBlocking {
        val settings = DataStoreSettings(ApplicationProvider.getApplicationContext())
        assertEquals(MainView.WALLET, settings.lastView.first())
        assertEquals(1, settings.monthStartDay.first())
        assertEquals(null, settings.selectedWalletId.first())
        assertEquals(false, settings.amountsHidden.first())

        settings.setLastView(MainView.TOTAL)
        settings.setMonthStartDay(27)
        settings.setSelectedWalletId(5)
        settings.setAmountsHidden(true)

        // Un'altra lettura, come a un nuovo avvio dell'app.
        val again = DataStoreSettings(ApplicationProvider.getApplicationContext())
        assertEquals(MainView.TOTAL, again.lastView.first())
        assertEquals(27, again.monthStartDay.first())
        assertEquals(5L, again.selectedWalletId.first())
        // RB-NAS-02: gli importi nascosti restano nascosti.
        assertEquals(true, again.amountsHidden.first())

        again.setLastView(MainView.WALLET)
        assertEquals(MainView.WALLET, settings.lastView.first())
    }

    // RB-NAV-03: la data si aggiorna quando viene riletta, e si sa quanto manca al prossimo cambio.
    @Test
    fun today_followsTheClock() {
        var now = LocalDateTime.of(2026, 11, 29, 23, 59, 30)
        val today = Today { now }
        assertEquals(LocalDate.of(2026, 11, 29), today.date.value)
        assertTrue(today.millisToNextDay() in 30_000L..31_000L)

        now = LocalDateTime.of(2026, 11, 30, 0, 0, 1)
        assertEquals(LocalDate.of(2026, 11, 29), today.date.value)
        today.refresh()
        assertEquals(LocalDate.of(2026, 11, 30), today.date.value)
    }
}
