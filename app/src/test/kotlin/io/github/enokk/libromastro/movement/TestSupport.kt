package io.github.enokk.libromastro.movement

import java.time.LocalDate
import kotlinx.coroutines.flow.first

/** Tutte le righe di una vista, di tutti i mesi, nell'ordine dell'elenco: comodo nei test. */
suspend fun MovementRepository.allMovements(view: MovementView, today: LocalDate, startDay: Int = 1): List<MovementItem> {
    val months = monthSummaries(view, today, startDay).first().map { it.start }.toSet()
    return monthMovements(view, today, startDay, months).first()
}

/** Il netto di un mese in una vista; zero se il mese non ha movimenti. */
suspend fun MovementRepository.net(view: MovementView, month: LocalDate, today: LocalDate, startDay: Int = 1): Long =
    monthSummaries(view, today, startDay).first().find { it.start == month }?.net ?: 0
