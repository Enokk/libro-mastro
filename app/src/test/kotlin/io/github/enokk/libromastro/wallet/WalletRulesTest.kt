package io.github.enokk.libromastro.wallet

import org.junit.Assert.assertEquals
import org.junit.Test

class WalletRulesTest {

    private fun wallet(name: String, balance: Long = 0, counts: Boolean = true, archived: Boolean = false) = Wallet(
        id = name.hashCode().toLong(), name = name, icon = null, colorId = 0, initialBalance = balance,
        countsInTotal = counts, note = "", archived = archived, balance = balance, hasMovements = archived,
    )

    // RB-WAL-01: esiste "Conto BPM"; " conto bpm " è lo stesso nome.
    @Test
    fun name_isTrimmedAndComparedIgnoringCase() {
        assertEquals("Conto BPM", cleanName("  Conto BPM "))
        assertEquals(nameKey("Conto BPM"), nameKey(" conto bpm "))
    }

    // RB-WAL-03: "Conto corrente" → CC; "Contanti" → C; nome ancora vuoto → "?".
    @Test
    fun initials_examplesFromTheDocument() {
        assertEquals("CC", initials("Conto corrente"))
        assertEquals("C", initials("Contanti"))
        assertEquals("?", initials(""))
        assertEquals("?", initials("   "))
    }

    @Test
    fun initials_useOnlyTheFirstTwoWords_inUpperCase() {
        assertEquals("CB", initials("conto bpm vecchio"))
        assertEquals("ÈO", initials("  è   ora "))
    }

    // RB-WAL-02: Conto 100,00 (conta), Salvadanaio 50,00 (non conta), Vecchio conto archiviato 20,00 (conta) → 120,00.
    @Test
    fun total_sumsWalletsThatCount_archivedIncluded() {
        val wallets = listOf(
            wallet("Conto", 10_000),
            wallet("Salvadanaio", 5_000, counts = false),
            wallet("Vecchio conto", 2_000, archived = true),
        )
        assertEquals(12_000L, total(wallets))
    }

    // RB-WAL-09: il primo colore non ancora usato; se sono tutti usati, il primo.
    @Test
    fun proposedColor_isFirstUnused_orFirst() {
        assertEquals(0, proposeColor(listOf(0, 1, 2), emptyList()))
        assertEquals(2, proposeColor(listOf(0, 1, 2), listOf(1, 0, 0)))
        assertEquals(0, proposeColor(listOf(0, 1, 2), listOf(2, 1, 0)))
    }

    // RB-WAL-04: gli archiviati stanno in ordine alfabetico.
    @Test
    fun archived_areSortedByName_ignoringCaseAndAccents() {
        val wallets = listOf(
            wallet("Zaino", archived = true), wallet("Attivo"), wallet("èlite", archived = true), wallet("banca", archived = true),
        )
        assertEquals(listOf("banca", "èlite", "Zaino"), archivedWallets(wallets).map { it.name })
        assertEquals(listOf("Attivo"), activeWallets(wallets).map { it.name })
    }
}
