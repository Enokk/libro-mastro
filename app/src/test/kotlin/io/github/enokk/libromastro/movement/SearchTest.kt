package io.github.enokk.libromastro.movement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Le regole della ricerca che non dipendono dalla base dati (DF §14). */
class SearchTest {

    // RB-RIC-03: spazi superflui tolti, almeno due caratteri, parole senza maiuscole e accenti.
    @Test
    fun words_needTwoCharacters_andIgnoreCaseAndAccents() {
        assertNull(searchWords(""))
        assertNull(searchWords("a"))
        assertNull(searchWords("  a   "))
        assertEquals(listOf("ab"), searchWords(" ab "))
        assertEquals(listOf("a", "b"), searchWords("a  b"))
        assertEquals(listOf("caffe", "perche"), searchWords("Caffè   PERCHÉ"))
    }

    // RB-RIC-04, con gli esempi del documento.
    @Test
    fun amount_matchesExactEuros_andTheWrittenDecimals() {
        assertTrue(amountMatches("54", 54_00))
        assertTrue(amountMatches("54", 54_30))
        assertFalse(amountMatches("54", 154_00))
        assertFalse(amountMatches("54", 540_00))
        assertTrue(amountMatches("54,3", 54_30))
        assertTrue(amountMatches("54,3", 54_35))
        assertFalse(amountMatches("54,3", 54_03))
        assertTrue(amountMatches("54,30", 54_30))
        assertFalse(amountMatches("54,30", 54_35))
        assertTrue(amountMatches("54.30", 54_30))
        assertTrue(amountMatches("1250", 1_250_00))
        assertTrue(amountMatches("1.250", 1_250_00))
        assertTrue(amountMatches("1.250,5", 1_250_50))
        assertFalse(amountMatches("1.250", 1_25))
        assertTrue(amountMatches("0,5", 50))
        assertFalse(amountMatches("rata54", 54_00))
        assertFalse(amountMatches("54,", 54_00))
        assertFalse(amountMatches("99999999999999999999", 54_00))
    }
}
