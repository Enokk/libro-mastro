package io.github.enokk.libromastro.ui.catalog

import androidx.compose.ui.graphics.Color

/** Un colore della raccolta: [id] è ciò che si salva nei dati e non cambia mai. */
data class CatalogColor(val id: Int, val name: String, val color: Color)

/*
 * I 12 colori di portafogli e categorie (SCH-WAL-05), uguali in tema chiaro e scuro.
 * Su ognuno l'icona e le iniziali sono bianche. L'ordine è quello in cui l'app li propone (RB-WAL-09).
 */
object ColorCatalog {
    val colors: List<CatalogColor> = listOf(
        CatalogColor(0, "Rosso", Color(0xFFD64545)),
        CatalogColor(1, "Arancio", Color(0xFFE0752D)),
        CatalogColor(2, "Ocra", Color(0xFFB8860B)),
        CatalogColor(3, "Verde", Color(0xFF3E9B4F)),
        CatalogColor(4, "Verde acqua", Color(0xFF1F9A8A)),
        CatalogColor(5, "Azzurro", Color(0xFF2E8FD0)),
        CatalogColor(6, "Blu", Color(0xFF3B5FC4)),
        CatalogColor(7, "Indaco", Color(0xFF5B4FC9)),
        CatalogColor(8, "Viola", Color(0xFF8E4EC6)),
        CatalogColor(9, "Rosa", Color(0xFFD0457F)),
        CatalogColor(10, "Marrone", Color(0xFF8D6748)),
        CatalogColor(11, "Grigio", Color(0xFF68707D)),
    )

    val ids: List<Int> = colors.map { it.id }

    private val byId = colors.associateBy { it.id }

    /** Il colore salvato con [id]; se non esiste più, il primo. */
    fun find(id: Int): CatalogColor = byId[id] ?: colors.first()
}
