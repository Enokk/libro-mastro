package io.github.enokk.libromastro.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** RB-TRX-01, digitazione dell'importo: gli esempi del documento, uno per uno. */
class AmountInputTest {

    private fun typed(raw: String): Long? = parseAmountInput(sanitizeAmountInput(raw))

    @Test
    fun wholeEuros() {
        assertEquals("12", sanitizeAmountInput("12"))
        assertEquals(1200L, typed("12"))
    }

    @Test
    fun commaAndDotAreBothDecimalSeparators_fieldAlwaysShowsComma() {
        assertEquals("12,5", sanitizeAmountInput("12,5"))
        assertEquals("12,5", sanitizeAmountInput("12.5"))
        assertEquals(1250L, typed("12,5"))
        assertEquals(1250L, typed("12.5"))
    }

    @Test
    fun digitsAfterSecondDecimalAreIgnored() {
        assertEquals("12,34", sanitizeAmountInput("12,345"))
        assertEquals(1234L, typed("12,345"))
    }

    @Test
    fun thereAreNoThousandsSeparators_secondSeparatorIsIgnored() {
        assertEquals("1,23", sanitizeAmountInput("1.234,5"))
        assertEquals(123L, typed("1.234,5"))
    }

    @Test
    fun digitsBeyondTheMaximumAreIgnored() {
        assertEquals("999999999,99", sanitizeAmountInput("9999999999,999"))
        assertEquals(99_999_999_999L, typed("9999999999,999"))
    }

    @Test
    fun anythingElseIsIgnored() {
        assertEquals("12,3", sanitizeAmountInput(" -1a2,3€"))
    }

    @Test
    fun zeroIsParsedAsZero_emptyAsNothing() {
        assertEquals(0L, typed("0"))
        assertEquals(50L, typed(",5"))
        assertNull(typed(""))
        assertNull(typed(","))
    }

    @Test
    fun savedAmountGoesBackIntoTheField() {
        assertEquals("150,00", amountToInput(15_000))
        assertEquals("150,00", amountToInput(-15_000))
        assertEquals("0,05", amountToInput(5))
        assertEquals(15_000L, typed(amountToInput(15_000)))
    }
}
