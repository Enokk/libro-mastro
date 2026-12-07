package io.github.enokk.libromastro.movement

/** Quanti caratteri servono perché la ricerca parta (RB-RIC-03). */
const val SEARCH_MIN_LENGTH = 2

/**
 * Un movimento come lo vede la ricerca (DF §14): la riga da mostrare e i testi in cui si cerca,
 * già senza maiuscole e accenti (RB-RIC-02).
 */
class SearchEntry(val item: MovementItem, val texts: List<String>)

/**
 * RB-RIC-02: i testi di un movimento in cui si cerca. La categoria è solo la sua, senza la madre;
 * i nomi dei portafogli si guardano solo per un trasferimento.
 */
fun searchEntry(item: MovementItem, note: String): SearchEntry {
    val texts = buildList {
        add(item.description)
        add(note)
        if (item.isTransfer) {
            add(item.walletName)
            add(item.toWalletName.orEmpty())
        } else {
            add(item.categoryOwnName)
        }
    }
    return SearchEntry(item, texts.filter { it.isNotEmpty() }.map(::searchKey))
}

/**
 * RB-RIC-03: le parole da cercare, senza maiuscole e accenti; null se, tolti gli spazi superflui,
 * il testo ha meno di due caratteri e la ricerca non parte.
 */
fun searchWords(query: String): List<String>? {
    val clean = cleanDescription(query)
    if (clean.length < SEARCH_MIN_LENGTH) return null
    return clean.split(' ').map(::searchKey)
}

/** RB-RIC-03: ogni parola deve essere in almeno uno dei testi del movimento, oppure essere il suo importo (RB-RIC-04). */
fun SearchEntry.matches(words: List<String>): Boolean =
    words.all { word -> texts.any { it.contains(word) } || amountMatches(word, item.amount) }

private val AMOUNT_WORD = Regex("""^(\d{1,3}(?:\.\d{3})+|\d+)(?:[.,](\d{1,2}))?$""")

/**
 * RB-RIC-04: una parola di sole cifre (con eventuali punti delle migliaia e uno o due decimali)
 * trova gli importi con quegli euro esatti; i decimali scritti devono essere l'inizio dei centesimi.
 */
fun amountMatches(word: String, cents: Long): Boolean {
    val match = AMOUNT_WORD.matchEntire(word) ?: return false
    val euros = match.groupValues[1].replace(".", "").toLongOrNull() ?: return false
    if (cents / 100 != euros) return false
    val decimals = match.groupValues[2]
    val centsPart = (cents % 100).toInt()
    return when (decimals.length) {
        0 -> true
        1 -> centsPart / 10 == decimals.toInt()
        else -> centsPart == decimals.toInt()
    }
}
