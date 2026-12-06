package io.github.enokk.libromastro.movement

import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** RB-TRX-06 e l'elenco per mesi (DF §5.3): le parti che non toccano la base dati. */
class MonthsTest {

    private fun day(year: Int, month: Int, day: Int) = LocalDate.of(year, month, day)

    // RB-TRX-06, esempi con G = 27: il 26/11/2026 sta in "27 ott – 26 nov 2026"; il 27/11/2026 in "27 nov – 26 dic 2026".
    @Test
    fun month_withStartDay27_followsTheExamples() {
        assertEquals(day(2026, 10, 27), monthStart(day(2026, 11, 26), 27))
        assertEquals("27 ott – 26 nov 2026", monthTitle(monthStart(day(2026, 11, 26), 27)))
        assertEquals(day(2026, 11, 27), monthStart(day(2026, 11, 27), 27))
        assertEquals("27 nov – 26 dic 2026", monthTitle(monthStart(day(2026, 11, 27), 27)))
        assertEquals(day(2026, 11, 26), monthEnd(day(2026, 10, 27)))
    }

    // RB-TRX-06: con G = 1 il mese è quello di calendario e il nome è "novembre 2026".
    @Test
    fun month_withStartDay1_isTheCalendarMonth() {
        assertEquals(day(2026, 11, 1), monthStart(day(2026, 11, 1), 1))
        assertEquals(day(2026, 11, 1), monthStart(day(2026, 11, 30), 1))
        assertEquals(day(2026, 11, 30), monthEnd(day(2026, 11, 1)))
        assertEquals("novembre 2026", monthTitle(day(2026, 11, 1)))
        assertEquals("gennaio 2027", monthTitle(day(2027, 1, 1)))
    }

    // RB-TRX-06: a cavallo di due anni l'anno compare su entrambe le date.
    @Test
    fun monthTitle_acrossTwoYears_showsBothYears() {
        val start = monthStart(day(2027, 1, 10), 27)
        assertEquals(day(2026, 12, 27), start)
        assertEquals("27 dic 2026 – 26 gen 2027", monthTitle(start))
        assertEquals("2 gen – 1 feb 2027", monthTitle(monthStart(day(2027, 1, 2), 2)))
    }

    // RB-TRX-06: i giorni da 1 a 28 esistono in ogni mese, anche a febbraio.
    @Test
    fun month_withStartDay28_worksInFebruary() {
        assertEquals(day(2027, 1, 28), monthStart(day(2027, 2, 27), 28))
        assertEquals(day(2027, 2, 28), monthStart(day(2027, 2, 28), 28))
        assertEquals(day(2027, 2, 27), monthEnd(day(2027, 1, 28)))
        assertEquals(day(2027, 3, 27), monthEnd(day(2027, 2, 28)))
        assertTrue(isValidMonthStartDay(1))
        assertTrue(isValidMonthStartDay(28))
        assertFalse(isValidMonthStartDay(0))
        assertFalse(isValidMonthStartDay(29))
    }

    // Ogni giorno di due anni cade in un mese che lo contiene, e la chiave usata dalla base dati torna al suo inizio.
    @Test
    fun everyDay_belongsToItsMonth_forEveryStartDay() {
        for (startDay in 1..28) {
            var date = day(2026, 1, 1)
            while (date.year < 2028) {
                val start = monthStart(date, startDay)
                assertEquals(startDay, start.dayOfMonth)
                assertFalse(date.isBefore(start))
                assertFalse(date.isAfter(monthEnd(start)))
                assertEquals(start, monthStartFromKey(monthKey(start), startDay))
                // La base dati ricava il mese togliendo alla data (giorno d'inizio − 1) giorni.
                val shifted = date.minusDays(startDay - 1L)
                assertEquals(monthKey(start), "%04d-%02d".format(shifted.year, shifted.monthValue))
                date = date.plusDays(1)
            }
        }
    }

    // DF §5.3, "Ordine dei mesi": dal più recente; i mesi futuri sopra il corrente; il corrente c'è sempre.
    @Test
    fun sections_areOrderedFromTheMostRecent_andAlwaysIncludeTheCurrentMonth() {
        val today = day(2026, 11, 26)
        val summaries = listOf(
            MonthSummary(day(2026, 9, 1), -10_00),
            MonthSummary(day(2026, 12, 1), 0),
        )
        val sections = monthSections(summaries, emptyList(), setOf(day(2026, 11, 1)), today, 1)
        assertEquals(listOf("dicembre 2026", "novembre 2026", "settembre 2026"), sections.map { it.title })
        assertEquals(listOf(false, true, false), sections.map { it.current })
        assertEquals(listOf(false, true, false), sections.map { it.open })
        // Il mese corrente non ha movimenti: c'è lo stesso, vuoto e con netto zero.
        assertEquals(listOf(false, true, false), sections.map { it.empty })
        assertEquals(listOf(0L, 0L, -10_00L), sections.map { it.net })
    }

    // DF §5.3, "Aperti e chiusi": ogni vista ricorda i propri mesi; si riparte dal solo mese corrente,
    // in entrambe le viste, quando cambia il mese corrente o il giorno d'inizio del mese.
    @Test
    fun openMonths_areKeptPerView_andResetWhenTheCurrentMonthChanges() = runBlocking {
        val open = OpenMonths()
        val november = day(2026, 11, 1)
        val october = day(2026, 10, 1)
        open.sync(november)
        assertEquals(setOf(november), open.open(OpenMonths.WALLET_VIEW).first())
        assertEquals(setOf(november), open.open(OpenMonths.TOTAL_VIEW).first())

        // Apro ottobre nella vista Portafoglio: nella vista Totale resta chiuso.
        open.toggle(OpenMonths.WALLET_VIEW, october)
        assertEquals(setOf(november, october), open.open(OpenMonths.WALLET_VIEW).first())
        assertEquals(setOf(november), open.open(OpenMonths.TOTAL_VIEW).first())

        // Si può chiudere anche il mese corrente, e più mesi restano aperti insieme.
        open.toggle(OpenMonths.WALLET_VIEW, november)
        assertEquals(setOf(october), open.open(OpenMonths.WALLET_VIEW).first())
        open.ensureOpen(OpenMonths.WALLET_VIEW, november)
        open.ensureOpen(OpenMonths.WALLET_VIEW, november)
        assertEquals(setOf(october, november), open.open(OpenMonths.WALLET_VIEW).first())

        // Lo stesso mese corrente non cambia nulla; un mese corrente nuovo fa ripartire tutte le viste.
        open.sync(november)
        assertEquals(setOf(october, november), open.open(OpenMonths.WALLET_VIEW).first())
        val december = day(2026, 12, 1)
        open.toggle(OpenMonths.TOTAL_VIEW, october)
        open.sync(december)
        assertEquals(setOf(december), open.open(OpenMonths.WALLET_VIEW).first())
        assertEquals(setOf(december), open.open(OpenMonths.TOTAL_VIEW).first())
        // Cambio del giorno d'inizio: il mese corrente comincia in un altro giorno, quindi si riparte.
        open.toggle(OpenMonths.TOTAL_VIEW, november)
        open.sync(day(2026, 11, 27))
        assertEquals(setOf(day(2026, 11, 27)), open.open(OpenMonths.TOTAL_VIEW).first())
    }
}
