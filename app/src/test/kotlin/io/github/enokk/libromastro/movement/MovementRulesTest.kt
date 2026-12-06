package io.github.enokk.libromastro.movement

import io.github.enokk.libromastro.category.Category
import io.github.enokk.libromastro.data.db.CategoryType
import io.github.enokk.libromastro.format.parseAmountInput
import io.github.enokk.libromastro.format.sanitizeAmountInput
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MovementRulesTest {

    // RB-TRX-01: "12" → 12,00 €; "12,5" e "12.5" → 12,50 €; "0" → rifiutato.
    @Test
    fun amount_mustBeBetweenOneCentAndTheMaximum() {
        assertEquals(1200L, parseAmountInput(sanitizeAmountInput("12")))
        assertEquals(1250L, parseAmountInput(sanitizeAmountInput("12,5")))
        assertEquals(1250L, parseAmountInput(sanitizeAmountInput("12.5")))
        assertTrue(isValidAmount(1))
        assertTrue(isValidAmount(99_999_999_999L))
        assertFalse(isValidAmount(parseAmountInput(sanitizeAmountInput("0"))))
        assertFalse(isValidAmount(parseAmountInput(sanitizeAmountInput("0,00"))))
        assertFalse(isValidAmount(parseAmountInput(sanitizeAmountInput(""))))
        assertFalse(isValidAmount(-1))
        assertFalse(isValidAmount(100_000_000_000L))
    }

    // RB-TRX-01: digitando "12,345" resta "12,34"; digitando "1.234,5" resta "1,23".
    @Test
    fun amount_typingIgnoresWhatIsTooMuch() {
        assertEquals("12,34", sanitizeAmountInput("12,345"))
        assertEquals("1,23", sanitizeAmountInput("1.234,5"))
        assertEquals("999999999,99", sanitizeAmountInput("9999999999,999"))
    }

    // RB-TRX-13: " bolletta  luce " → "bolletta luce"; "ESSELUNGA" resta "ESSELUNGA".
    @Test
    fun description_isCleanedOfExtraSpacesOnly() {
        assertEquals("bolletta luce", cleanDescription(" bolletta  luce "))
        assertEquals("ESSELUNGA", cleanDescription("ESSELUNGA"))
        assertEquals("Caffè, bar!", cleanDescription("Caffè,    bar!"))
        assertEquals("", cleanDescription("    "))
    }

    // RB-TRX-12: gli esempi del documento.
    @Test
    fun proposedDate_changesAtFourInTheMorning() {
        assertEquals(LocalDate.of(2026, 11, 28), proposedDate(LocalDateTime.of(2026, 11, 28, 23, 50)))
        assertEquals(LocalDate.of(2026, 11, 28), proposedDate(LocalDateTime.of(2026, 11, 29, 1, 30)))
        assertEquals(LocalDate.of(2026, 11, 28), proposedDate(LocalDateTime.of(2026, 11, 29, 3, 59)))
        assertEquals(LocalDate.of(2026, 11, 29), proposedDate(LocalDateTime.of(2026, 11, 29, 4, 0)))
        assertEquals(LocalDate.of(2026, 11, 30), proposedDate(LocalDateTime.of(2026, 12, 1, 2, 0)))
    }

    // --- RB-TRX-09 ---

    private fun category(id: Long, name: String, parentId: Long? = null) = Category(
        id = id, name = name, type = CategoryType.EXPENSE, parentId = parentId, icon = null, colorId = 0,
        movementCount = 0, childCount = 0,
    )

    private val casa = category(1, "Casa")
    private val spesa = category(2, "Spesa", parentId = 1)
    private val bar = category(3, "Bar")
    private val salute = category(4, "Salute")
    private val categories = listOf(casa, spesa, bar, salute)

    /** Dalla più recente. */
    private val uses = listOf(
        DescriptionUse("Farmacia", salute.id),
        DescriptionUse("Affitto", casa.id),
        DescriptionUse("Esselunga", spesa.id),
        DescriptionUse("esselunga", spesa.id),
        DescriptionUse("Caffè", bar.id),
        DescriptionUse("Esselunga", bar.id),
    )

    private fun labels(typed: String, manual: Long? = null) =
        suggestions(typed, uses, categories, manual).map { listOfNotNull(it.description, it.categoryLabel).joinToString(" · ") }

    @Test
    fun suggestions_startFromTheSecondCharacter_afterCleaningSpaces() {
        assertEquals(emptyList<String>(), labels("e"))
        assertEquals(emptyList<String>(), labels(" e "))
        assertEquals(listOf("Affitto · Casa"), labels("fi"))
        assertEquals(listOf("Affitto · Casa", "Caffè · Bar"), labels(" af "))
    }

    // Senza categoria: coppie "descrizione · categoria"; la stessa descrizione con due categorie dà due
    // suggerimenti, e "Esselunga" ed "esselunga" restano distinti.
    @Test
    fun suggestions_withoutCategory_arePairs() {
        assertEquals(
            listOf("Esselunga · Casa › Spesa", "esselunga · Casa › Spesa", "Esselunga · Bar"),
            labels("ess"),
        )
    }

    @Test
    fun suggestions_searchIgnoresCaseAndAccents() {
        assertEquals(listOf("Caffè · Bar"), labels("CAFFE"))
        assertEquals(listOf("Farmacia · Salute"), labels("àRMa"))
        assertEquals(listOf("Farmacia · Salute"), labels("macia"))
    }

    // Scelta a mano una sottocategoria: solo le descrizioni usate lì, senza categoria.
    @Test
    fun suggestions_withSubcategoryChosenByHand_stayInside() {
        assertEquals(listOf("Esselunga", "esselunga"), labels("ess", manual = spesa.id))
        assertEquals(emptyList<String>(), labels("aff", manual = spesa.id))
    }

    // Con "Bar" scelta a mano "ess" dà solo ciò che è stato usato in "Bar"; "far" non dà nulla.
    @Test
    fun suggestions_withMainChosenByHand_neverLeaveIt() {
        assertEquals(listOf("Esselunga"), labels("ess", manual = bar.id))
        assertEquals(emptyList<String>(), labels("far", manual = bar.id))
    }

    // Con la principale "Casa" scelta a mano: "ess" → "Esselunga · Casa › Spesa"; "aff" → "Affitto".
    @Test
    fun suggestions_withMainChosenByHand_includeItsSubcategories() {
        val forEss = suggestions("ess", uses, categories, casa.id)
        assertEquals(listOf("Esselunga" to "Casa › Spesa", "esselunga" to "Casa › Spesa"), forEss.map { it.description to it.categoryLabel })
        assertEquals(listOf(spesa.id, spesa.id), forEss.map { it.categoryId })

        val forAff = suggestions("aff", uses, categories, casa.id)
        assertEquals(listOf(Suggestion("Affitto", casa.id, null)), forAff)
    }

    @Test
    fun suggestions_areAtMostFive_fromTheMostRecent() {
        val many = (1..8).map { DescriptionUse("Spesa $it", bar.id) }
        assertEquals((1..5).map { "Spesa $it · Bar" }, suggestions("spesa", many, categories, null).map { "${it.description} · ${it.categoryLabel}" })
    }

    // --- RB-TRF-11: gli esempi del documento ---

    private val conto = 1L
    private val contanti = 2L
    private val salvadanaio = 3L
    private val walletNames = mapOf(conto to "Conto BPM", contanti to "Contanti", salvadanaio to "Salvadanaio")

    /** Dal più recente. */
    private val transfers = listOf(
        TransferUse("Paghetta", conto, salvadanaio),
        TransferUse("Prelievo", conto, contanti),
        TransferUse("Bancomat", conto, contanti),
        TransferUse("Versamento banca", contanti, conto),
    )

    private fun transferLabels(typed: String, from: Long? = null, to: Long? = null) =
        transferSuggestions(typed, transfers, walletNames, from, to).map { "${it.description} · ${it.walletsLabel}" }

    // "Da" e "A" vuoti: "pre" → "Prelievo · Conto BPM → Contanti".
    @Test
    fun transferSuggestions_withoutWallets_showDescriptionAndWallets() {
        assertEquals(listOf("Prelievo · Conto BPM → Contanti"), transferLabels("pre"))
        assertEquals(emptyList<String>(), transferLabels("p"))
        assertEquals(listOf("Prelievo · Conto BPM → Contanti"), transferLabels("  PRÈ "))
    }

    // "Da" = Conto BPM: "pa" → "Paghetta · Conto BPM → Salvadanaio"; "Da" = Contanti: "pre" → nessuno.
    @Test
    fun transferSuggestions_areFilteredByTheOrigin() {
        assertEquals(listOf("Paghetta · Conto BPM → Salvadanaio"), transferLabels("pa", from = conto))
        assertEquals(emptyList<String>(), transferLabels("pre", from = contanti))
    }

    // "A" = Contanti: "pre" → "Prelievo · Conto BPM → Contanti".
    @Test
    fun transferSuggestions_areFilteredByTheDestination() {
        assertEquals(listOf("Prelievo · Conto BPM → Contanti"), transferLabels("pre", to = contanti))
        assertEquals(emptyList<String>(), transferLabels("pa", to = contanti))
    }

    // Entrambi impostati: solo i trasferimenti con la stessa coppia.
    @Test
    fun transferSuggestions_withBothWallets_keepOnlyTheSamePair() {
        assertEquals(listOf("Bancomat · Conto BPM → Contanti"), transferLabels("ban", from = conto, to = contanti))
        assertEquals(listOf("Versamento banca · Contanti → Conto BPM"), transferLabels("ban", from = contanti, to = conto))
        assertEquals(
            listOf("Bancomat · Conto BPM → Contanti", "Versamento banca · Contanti → Conto BPM"),
            transferLabels("ban"),
        )
    }
}
