package io.github.enokk.libromastro.movement

import io.github.enokk.libromastro.category.Category
import io.github.enokk.libromastro.category.fullName
import io.github.enokk.libromastro.data.db.MovementType
import java.text.Normalizer
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

/** "+", "−" oppure nessun segno: un trasferimento tra due portafogli che contano, nella vista Totale. */
enum class AmountSign { PLUS, MINUS, NONE }

/** Quali movimenti mostra un elenco (RB-TRX-05, RB-TRF-05). */
sealed interface MovementView {
    /** Vista Portafoglio e movimenti di un portafoglio archiviato (SCH-TRX-01, SCH-WAL-06). */
    data class OfWallet(val walletId: Long) : MovementView

    /** Vista Totale (SCH-TRX-05): i portafogli che contano nel totale, attivi e archiviati. */
    data object Total : MovementView
}

/** Una riga dell'elenco dei movimenti (DF §5.3, "Riga della transazione"). */
data class MovementItem(
    val id: Long,
    val type: MovementType,
    /** In centesimi, sempre positivo (RB-GEN-02). */
    val amount: Long,
    val description: String,
    val date: LocalDate,
    /** Nome completo della categoria (RB-CAT-09). */
    val categoryName: String,
    /** Il nome della sola categoria, senza la madre: da questo si ricavano le iniziali (RB-WAL-03, RB-CAT-07). */
    val categoryOwnName: String,
    val categoryIcon: String?,
    val categoryColorId: Int,
    /** RB-TRF-06: per un trasferimento nella vista Portafoglio, l'altro portafoglio ("A …" se questo è l'origine, "Da …" se è la destinazione). */
    val otherWalletName: String?,
    /** Il segno dell'importo nella vista (RB-GEN-02, RB-TRF-06). */
    val sign: AmountSign,
    /** Il primo giorno del mese dell'elenco in cui sta la riga (RB-TRX-06, RB-RMB-01). */
    val month: LocalDate,
    /** Il portafoglio del movimento (per un trasferimento, l'origine): nella vista Totale lo indica il cerchietto (DF §5.3). */
    val walletName: String,
    val walletIcon: String?,
    val walletColorId: Int,
    /** Per un trasferimento, la destinazione: nella vista Totale il titolo è "origine → destinazione" (RB-TRF-06). */
    val toWalletName: String?,
    /** RB-TRX-04: la data è successiva a oggi. */
    val future: Boolean,
    /** RB-WAL-05, RB-TRF-10: è di un portafoglio archiviato, quindi in sola lettura; la riga lo segnala con un lucchetto. */
    val archived: Boolean,
) {
    val isTransfer: Boolean get() = type == MovementType.TRANSFER

    /** I soldi entrano: importo con "+". */
    val incoming: Boolean get() = sign == AmountSign.PLUS
    val isRefund: Boolean get() = type == MovementType.REFUND
}

/** Una transazione salvata, come la legge il modulo (SCH-TRX-03). */
data class Movement(
    val id: Long,
    val type: MovementType,
    val amount: Long,
    val description: String,
    val categoryId: Long?,
    val walletId: Long,
    /** Destinazione, solo per i trasferimenti ([walletId] è l'origine). */
    val toWalletId: Long?,
    val date: LocalDate,
    /** Competenza, solo per i rimborsi (RB-RMB-03). */
    val accrualDate: LocalDate?,
    val note: String,
    /** RB-WAL-05, RB-TRF-10: un portafoglio del movimento è archiviato, si può solo leggere. */
    val readOnly: Boolean,
)

/** I dati che si inseriscono nel modulo (DF §5.2). */
data class MovementDraft(
    val type: MovementType,
    val amount: Long?,
    val description: String,
    val categoryId: Long?,
    val walletId: Long?,
    /** Destinazione, solo per i trasferimenti ([walletId] è l'origine). */
    val toWalletId: Long? = null,
    val date: LocalDate,
    val note: String,
    /** Competenza, solo per i rimborsi (RB-RMB-03); se manca vale la data. */
    val accrualDate: LocalDate? = null,
)

const val MOVEMENT_DESCRIPTION_MAX = 100
const val MOVEMENT_NOTE_MAX = 500

/** RB-TRX-01: da 0,01 € a 999.999.999,99 €. */
const val MOVEMENT_AMOUNT_MAX_CENTS = 99_999_999_999L

fun isValidAmount(cents: Long?): Boolean = cents != null && cents in 1..MOVEMENT_AMOUNT_MAX_CENTS

private val SPACES = Regex(" {2,}")

/**
 * RB-TRX-13: via gli spazi all'inizio e alla fine, e ogni serie di spazi interni diventa uno solo.
 * Nient'altro cambia.
 */
fun cleanDescription(raw: String): String = raw.trim(' ').replace(SPACES, " ")

/** RB-TRX-12: la giornata in corso cambia alle 04:00, non a mezzanotte. */
fun proposedDate(now: LocalDateTime): LocalDate =
    if (now.hour < 4) now.toLocalDate().minusDays(1) else now.toLocalDate()

private val MARKS = Regex("\\p{Mn}+")

/** RB-TRX-09: la ricerca non distingue maiuscole, minuscole e accenti. */
fun searchKey(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase(Locale.ITALIAN)

/** Una descrizione già usata con una categoria; l'elenco arriva dal più recente per inserimento. */
data class DescriptionUse(val description: String, val categoryId: Long)

/**
 * Un suggerimento sotto il campo Descrizione. [categoryLabel] è la categoria scritta accanto
 * alla descrizione, oppure null quando il suggerimento mostra solo la descrizione.
 * Toccandolo, la categoria del modulo diventa sempre [categoryId].
 */
data class Suggestion(val description: String, val categoryId: Long, val categoryLabel: String?)

const val SUGGESTIONS_MAX = 5
private const val SUGGESTIONS_MIN_CHARS = 2

/**
 * RB-TRX-09. [uses] sono le coppie descrizione · categoria delle altre transazioni dello stesso
 * verso, senza ripetizioni e dalla più recente; [manualCategoryId] è la categoria scelta a mano
 * dal campo Categoria, se c'è.
 */
fun suggestions(
    typed: String,
    uses: List<DescriptionUse>,
    categories: List<Category>,
    manualCategoryId: Long?,
): List<Suggestion> {
    val text = cleanDescription(typed)
    if (text.length < SUGGESTIONS_MIN_CHARS) return emptyList()
    val key = searchKey(text)
    val byId = categories.associateBy { it.id }
    val manual = manualCategoryId?.let { byId[it] }

    return uses.asSequence()
        .filter { searchKey(it.description).contains(key) }
        .mapNotNull { use ->
            val category = byId[use.categoryId] ?: return@mapNotNull null
            when {
                // Nessuna scelta a mano: coppia "descrizione · categoria".
                manual == null -> Suggestion(use.description, category.id, fullName(category, categories))
                // Usata proprio nella categoria scelta: solo la descrizione.
                category.id == manual.id -> Suggestion(use.description, category.id, null)
                // Scelta una principale: valgono anche le sue sottocategorie, scritte per intero.
                manual.isMain && category.parentId == manual.id ->
                    Suggestion(use.description, category.id, fullName(category, categories))
                else -> null
            }
        }
        .take(SUGGESTIONS_MAX)
        .toList()
}

/** Una descrizione già usata in un trasferimento con una coppia di portafogli; dal più recente. */
data class TransferUse(val description: String, val fromWalletId: Long, val toWalletId: Long)

/** Un suggerimento per un trasferimento: "Prelievo · Conto BPM → Contanti". */
data class TransferSuggestion(
    val description: String,
    val fromWalletId: Long,
    val toWalletId: Long,
    val walletsLabel: String,
)

/**
 * RB-TRF-11. [uses] vengono dagli altri trasferimenti, senza ripetizioni e dal più recente;
 * [fromSetId] e [toSetId] sono i portafogli "già impostati" (non quelli riempiti da un
 * suggerimento), che fanno da filtro; [walletNames] dà il nome di ogni portafoglio.
 */
fun transferSuggestions(
    typed: String,
    uses: List<TransferUse>,
    walletNames: Map<Long, String>,
    fromSetId: Long?,
    toSetId: Long?,
): List<TransferSuggestion> {
    val text = cleanDescription(typed)
    if (text.length < SUGGESTIONS_MIN_CHARS) return emptyList()
    val key = searchKey(text)
    return uses.asSequence()
        .filter { fromSetId == null || it.fromWalletId == fromSetId }
        .filter { toSetId == null || it.toWalletId == toSetId }
        .filter { searchKey(it.description).contains(key) }
        .mapNotNull { use ->
            val from = walletNames[use.fromWalletId] ?: return@mapNotNull null
            val to = walletNames[use.toWalletId] ?: return@mapNotNull null
            TransferSuggestion(use.description, use.fromWalletId, use.toWalletId, "$from → $to")
        }
        .take(SUGGESTIONS_MAX)
        .toList()
}
