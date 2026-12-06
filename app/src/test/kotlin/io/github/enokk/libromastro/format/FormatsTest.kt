package io.github.enokk.libromastro.format

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatsTest {

    // RB-GEN-01: 12,34 € = 1234 centesimi.
    @Test
    fun amount_centsBecomeEurosWithTwoDecimals() {
        assertEquals("12,34 €", formatAmount(1234))
    }

    // D-GEN-06: formato italiano, 1.234,56 €.
    @Test
    fun amount_thousandsAreSeparatedByDots() {
        assertEquals("1.234,56 €", formatAmount(123_456))
        assertEquals("999.999.999,99 €", formatAmount(99_999_999_999))
        assertEquals("1.000,00 €", formatAmount(100_000))
        assertEquals("999,99 €", formatAmount(99_999))
    }

    @Test
    fun amount_belowOneEuroKeepsLeadingZero() {
        assertEquals("0,00 €", formatAmount(0))
        assertEquals("0,01 €", formatAmount(1))
        assertEquals("0,50 €", formatAmount(50))
    }

    // RB-WAL-10: esempio "−12,34 €".
    @Test
    fun amount_negativeHasMinusSignInFront() {
        assertEquals("−12,34 €", formatAmount(-1234))
        assertEquals("−0,05 €", formatAmount(-5))
        assertEquals("−999.999.999,99 €", formatAmount(-99_999_999_999))
    }

    // Un totale può superare il massimo di un singolo importo: il formato deve reggere qualsiasi valore.
    @Test
    fun amount_extremeValuesDoNotBreak() {
        assertEquals("92.233.720.368.547.758,07 €", formatAmount(Long.MAX_VALUE))
        assertEquals("−92.233.720.368.547.758,08 €", formatAmount(Long.MIN_VALUE))
    }

    // D-GEN-06: 25/11/2026.
    @Test
    fun date_isDaySlashMonthSlashYear() {
        assertEquals("25/11/2026", formatDate(LocalDate.of(2026, 11, 25)))
        assertEquals("01/02/2027", formatDate(LocalDate.of(2027, 2, 1)))
    }

    // §5.3, riga della transazione: "26 nov".
    @Test
    fun shortDate_isDayAndItalianMonthAbbreviation() {
        assertEquals("26 nov", formatShortDate(LocalDate.of(2026, 11, 26)))
        assertEquals("1 gen", formatShortDate(LocalDate.of(2027, 1, 1)))
        assertEquals("31 dic", formatShortDate(LocalDate.of(2026, 12, 31)))
    }
}
