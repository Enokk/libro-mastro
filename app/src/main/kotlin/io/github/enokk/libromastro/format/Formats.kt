package io.github.enokk.libromastro.format

import java.time.LocalDate

/*
 * Formato italiano fisso di importi e date (D-GEN-06, RQ-07).
 * Gli importi sono numeri interi di centesimi (RB-GEN-01): qui non compare mai un numero con la virgola.
 * Niente Locale né formattatori di sistema: il risultato è identico su ogni telefono e nei test.
 */

private const val MINUS = '−' // "−", il segno meno tipografico usato nel documento funzionale
private const val NBSP = ' ' // spazio che non va a capo tra importo e simbolo dell'euro

private val SHORT_MONTHS = arrayOf(
    "gen", "feb", "mar", "apr", "mag", "giu", "lug", "ago", "set", "ott", "nov", "dic",
)

/** Importo in centesimi → "1.234,56 €". I negativi hanno il segno meno davanti: "−12,34 €". */
fun formatAmount(cents: Long): String {
    // I centesimi diventano testo senza passare dal valore assoluto, che per Long.MIN_VALUE non esiste.
    val digits = cents.toString().trimStart('-').padStart(3, '0')
    val euros = digits.dropLast(2)
    val decimals = digits.takeLast(2)

    val grouped = StringBuilder()
    for ((index, digit) in euros.withIndex()) {
        if (index > 0 && (euros.length - index) % 3 == 0) grouped.append('.')
        grouped.append(digit)
    }

    return buildString {
        if (cents < 0) append(MINUS)
        append(grouped).append(',').append(decimals).append(NBSP).append('€')
    }
}

/** Data completa: "25/11/2026". */
fun formatDate(date: LocalDate): String =
    "%02d/%02d/%04d".format(date.dayOfMonth, date.monthValue, date.year)

/** Data breve con l'anno, usata nelle righe della ricerca (RB-RIC-06): "26 nov 2026". */
fun formatShortDateWithYear(date: LocalDate): String = "${formatShortDate(date)} ${date.year}"

/** Data breve, usata nelle righe dei movimenti: "26 nov". */
fun formatShortDate(date: LocalDate): String =
    "${date.dayOfMonth} ${SHORT_MONTHS[date.monthValue - 1]}"
