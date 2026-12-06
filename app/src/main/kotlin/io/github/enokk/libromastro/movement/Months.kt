package io.github.enokk.libromastro.movement

import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** RB-TRX-06: il giorno d'inizio del mese va da 1 a 28; all'inizio è 1. */
const val MONTH_START_DAY_DEFAULT = 1
const val MONTH_START_DAY_MAX = 28

fun isValidMonthStartDay(day: Int): Boolean = day in MONTH_START_DAY_DEFAULT..MONTH_START_DAY_MAX

/**
 * RB-TRX-06: il primo giorno del mese che contiene [date], con giorno d'inizio [startDay].
 * Il mese comincia il giorno [startDay] del mese di [date] se il giorno di [date] è almeno
 * [startDay], altrimenti il giorno [startDay] del mese precedente.
 */
fun monthStart(date: LocalDate, startDay: Int): LocalDate {
    val sameMonth = date.withDayOfMonth(startDay)
    return if (date.dayOfMonth >= startDay) sameMonth else sameMonth.minusMonths(1)
}

/** RB-TRX-06: il mese finisce il giorno prima dell'inizio del successivo. */
fun monthEnd(start: LocalDate): LocalDate = start.plusMonths(1).minusDays(1)

private val MONTH_NAMES = arrayOf(
    "gennaio", "febbraio", "marzo", "aprile", "maggio", "giugno",
    "luglio", "agosto", "settembre", "ottobre", "novembre", "dicembre",
)

private val SHORT_MONTH_NAMES = arrayOf(
    "gen", "feb", "mar", "apr", "mag", "giu", "lug", "ago", "set", "ott", "nov", "dic",
)

/**
 * RB-TRX-06: il nome nell'intestazione. Con inizio il giorno 1 "novembre 2026"; altrimenti
 * l'intervallo "27 ott – 26 nov 2026", con l'anno su entrambe le date se è a cavallo di due anni.
 */
fun monthTitle(start: LocalDate): String {
    if (start.dayOfMonth == 1) return "${MONTH_NAMES[start.monthValue - 1]} ${start.year}"
    val end = monthEnd(start)
    val from = "${start.dayOfMonth} ${SHORT_MONTH_NAMES[start.monthValue - 1]}"
    val to = "${end.dayOfMonth} ${SHORT_MONTH_NAMES[end.monthValue - 1]} ${end.year}"
    return if (start.year == end.year) "$from – $to" else "$from ${start.year} – $to"
}

/**
 * Come la base dati indica un mese: anno e mese di calendario del suo primo giorno ("2026-10").
 * Togliendo a una data (giorno d'inizio − 1) giorni si cade sempre nel mese di calendario
 * in cui il suo mese comincia.
 */
fun monthKey(start: LocalDate): String = "%04d-%02d".format(start.year, start.monthValue)

fun monthStartFromKey(key: String, startDay: Int): LocalDate =
    LocalDate.of(key.substring(0, 4).toInt(), key.substring(5, 7).toInt(), startDay)

/** Il mese di un elenco con il suo netto (RB-TRX-07). */
data class MonthSummary(
    val start: LocalDate,
    /** Movimenti non futuri del mese, con il loro segno nella vista. */
    val net: Long,
)

/** Un mese dell'elenco per mesi (DF §5.3). */
data class MonthSection(
    val start: LocalDate,
    val title: String,
    val net: Long,
    /** Il mese che contiene oggi: c'è sempre, anche senza movimenti. */
    val current: Boolean,
    val open: Boolean,
    /** Il mese non ha movimenti (può succedere solo a quello corrente). */
    val empty: Boolean,
    /** Le righe, lette solo se il mese è aperto. */
    val movements: List<MovementItem>,
)

/**
 * DF §5.3, "Ordine dei mesi": dal più recente al più vecchio, solo i mesi con movimenti più
 * quello corrente, che c'è sempre.
 */
fun monthSections(
    summaries: List<MonthSummary>,
    movements: List<MovementItem>,
    openMonths: Set<LocalDate>,
    today: LocalDate,
    startDay: Int,
): List<MonthSection> {
    val current = monthStart(today, startDay)
    val nets = summaries.associate { it.start to it.net }
    val rows = movements.groupBy { it.month }
    return (nets.keys + current).sortedDescending().map { start ->
        val open = start in openMonths
        MonthSection(
            start = start,
            title = monthTitle(start),
            net = nets[start] ?: 0,
            current = start == current,
            open = open,
            empty = start !in nets,
            movements = if (open) rows[start].orEmpty() else emptyList(),
        )
    }
}

/**
 * Quali mesi sono aperti nelle due viste principali (DF §5.3, "Aperti e chiusi"): ogni vista
 * ricorda i propri finché l'app resta aperta; si riparte dal solo mese corrente, in entrambe,
 * quando cambia il mese corrente (RB-NAV-03) o il giorno d'inizio del mese (RB-TRX-06).
 */
class OpenMonths {
    private var currentMonth: LocalDate? = null
    private val sets = mutableMapOf<String, MutableStateFlow<Set<LocalDate>>>()

    private fun set(view: String) = sets.getOrPut(view) {
        MutableStateFlow(setOfNotNull(currentMonth))
    }

    /** Da chiamare con il mese corrente ogni volta che oggi o il giorno d'inizio cambiano. */
    @Synchronized
    fun sync(current: LocalDate) {
        if (current == currentMonth) return
        currentMonth = current
        sets.values.forEach { it.value = setOf(current) }
    }

    @Synchronized
    fun open(view: String): StateFlow<Set<LocalDate>> = set(view)

    @Synchronized
    fun toggle(view: String, month: LocalDate) {
        val flow = set(view)
        flow.value = if (month in flow.value) flow.value - month else flow.value + month
    }

    /** Al ritorno dal modulo il mese del movimento salvato deve essere aperto (SCH-TRX-03, "Salva"). */
    @Synchronized
    fun ensureOpen(view: String, month: LocalDate) {
        val flow = set(view)
        if (month !in flow.value) flow.value = flow.value + month
    }

    companion object {
        const val WALLET_VIEW = "portafoglio"
        const val TOTAL_VIEW = "totale"
        const val ARCHIVED_VIEW = "archiviato"
    }
}
