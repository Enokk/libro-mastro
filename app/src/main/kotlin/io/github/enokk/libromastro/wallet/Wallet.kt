package io.github.enokk.libromastro.wallet

import java.util.Locale

/** Portafoglio come lo vedono le schermate (DF §3.2), con il saldo già calcolato. */
data class Wallet(
    val id: Long,
    val name: String,
    val icon: String?,
    val colorId: Int,
    val initialBalance: Long,
    val countsInTotal: Boolean,
    val note: String,
    val archived: Boolean,
    val balance: Long,
    val hasMovements: Boolean,
)

/** I dati che si inseriscono nel modulo (SCH-WAL-03). */
data class WalletDraft(
    val name: String,
    val icon: String?,
    val colorId: Int,
    val initialBalance: Long,
    val countsInTotal: Boolean,
    val note: String,
)

const val WALLET_NAME_MAX = 40
const val WALLET_NOTE_MAX = 500

/** RB-WAL-07: il saldo iniziale sta tra −999.999.999,99 € e +999.999.999,99 €. */
const val AMOUNT_MAX_CENTS = 99_999_999_999L

/** RB-WAL-01: spazi iniziali e finali tolti. */
fun cleanName(raw: String): String = raw.trim()

/** RB-WAL-01: due nomi sono uguali senza distinguere maiuscole e minuscole. */
fun nameKey(raw: String): String = cleanName(raw).lowercase(Locale.ROOT)

/**
 * RB-WAL-03: iniziali in maiuscolo delle prime due parole se il nome ne ha almeno due,
 * altrimenti la prima lettera; "?" se il nome è ancora vuoto.
 */
fun initials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return "?"
    return words.take(2).joinToString("") { firstLetter(it) }.uppercase(Locale.ITALIAN)
}

private fun firstLetter(word: String): String =
    word.substring(0, word.offsetByCodePoints(0, 1))

/** RB-WAL-02: totale = somma dei saldi dei portafogli che contano nel totale, attivi e archiviati. */
fun total(wallets: List<Wallet>): Long = wallets.filter { it.countsInTotal }.sumOf { it.balance }

/** RB-WAL-09: il primo colore della raccolta non ancora usato; se sono tutti usati, il primo. */
fun proposeColor(allColorIds: List<Int>, usedColorIds: Collection<Int>): Int =
    allColorIds.firstOrNull { it !in usedColorIds } ?: allColorIds.first()

/** RB-WAL-04: gli attivi nell'ordine scelto; gli archiviati in ordine alfabetico. */
fun activeWallets(wallets: List<Wallet>): List<Wallet> = wallets.filter { !it.archived }

fun archivedWallets(wallets: List<Wallet>): List<Wallet> =
    wallets.filter { it.archived }.sortedWith(compareBy(ITALIAN_COLLATOR) { it.name })

private val ITALIAN_COLLATOR: java.text.Collator =
    java.text.Collator.getInstance(Locale.ITALIAN).apply { strength = java.text.Collator.PRIMARY }
