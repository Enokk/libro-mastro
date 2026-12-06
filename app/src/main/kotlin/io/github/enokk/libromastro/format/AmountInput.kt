package io.github.enokk.libromastro.format

/*
 * Digitazione di un importo (RB-TRX-01): virgola e punto valgono entrambi come separatore
 * dei decimali, il campo mostra sempre la virgola, non esistono separatori delle migliaia,
 * al massimo due decimali, e ogni carattere di troppo viene ignorato senza errori.
 */

private const val MAX_INTEGER_DIGITS = 9 // fino a 999.999.999,99 €
private const val MAX_DECIMALS = 2

/** Ripulisce ciò che è stato digitato: restituisce il testo che il campo deve mostrare. */
fun sanitizeAmountInput(raw: String): String {
    val out = StringBuilder()
    var integerDigits = 0
    var decimals = -1 // -1: separatore non ancora digitato
    for (ch in raw) {
        when {
            ch in '0'..'9' && decimals < 0 ->
                if (integerDigits < MAX_INTEGER_DIGITS) {
                    out.append(ch)
                    integerDigits++
                }
            ch in '0'..'9' ->
                if (decimals < MAX_DECIMALS) {
                    out.append(ch)
                    decimals++
                }
            (ch == ',' || ch == '.') && decimals < 0 -> {
                out.append(',')
                decimals = 0
            }
        }
    }
    return out.toString()
}

/** Testo già ripulito → centesimi; null se non contiene nemmeno una cifra. */
fun parseAmountInput(text: String): Long? {
    val integerPart = text.substringBefore(',')
    val decimalPart = text.substringAfter(',', "")
    if (integerPart.isEmpty() && decimalPart.isEmpty()) return null
    val euros = integerPart.ifEmpty { "0" }.toLong()
    val cents = decimalPart.padEnd(MAX_DECIMALS, '0').toLong()
    return euros * 100 + cents
}

/** Centesimi → testo da mettere nel campo quando si modifica un importo salvato ("150,00"). */
fun amountToInput(cents: Long): String {
    val digits = cents.toString().trimStart('-').padStart(3, '0')
    return digits.dropLast(2) + "," + digits.takeLast(2)
}
