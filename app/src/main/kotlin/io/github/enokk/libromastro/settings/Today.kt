package io.github.enokk.libromastro.settings

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * RB-NAV-03: "oggi" per tutta l'app. Chi mostra saldi, netti, movimenti futuri o il mese corrente
 * lo osserva, e si aggiorna da solo quando la data cambia.
 */
class Today(private val now: () -> LocalDateTime = LocalDateTime::now) {
    private val current = MutableStateFlow(now().toLocalDate())
    val date: StateFlow<LocalDate> = current

    /** Da chiamare quando l'app torna in primo piano e allo scoccare della mezzanotte. */
    fun refresh() {
        current.value = now().toLocalDate()
    }

    /** Quanti millisecondi mancano al prossimo cambio di data. */
    fun millisToNextDay(): Long {
        val moment = now()
        val midnight = moment.toLocalDate().plusDays(1).atStartOfDay()
        return Duration.between(moment, midnight).toMillis().coerceAtLeast(0) + 500
    }
}
