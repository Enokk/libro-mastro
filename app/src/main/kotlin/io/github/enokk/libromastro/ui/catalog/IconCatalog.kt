package io.github.enokk.libromastro.ui.catalog

import androidx.annotation.DrawableRes
import io.github.enokk.libromastro.R

/** Un'icona della raccolta: [key] è il nome Material Symbols ed è ciò che si salva nei dati. */
data class CatalogIcon(val key: String, val label: String, @DrawableRes val drawable: Int)

data class IconGroup(val title: String, val icons: List<CatalogIcon>)

/*
 * Raccolta delle icone di portafogli e categorie (SCH-WAL-05), da Material Symbols (Apache 2.0).
 * Nell'app entrano solo le icone elencate qui.
 * Se una versione toglie un'icona, va aggiunta a REPLACEMENTS l'icona che la rimpiazza:
 * senza rimpiazzo chi la usava mostra le iniziali.
 */
object IconCatalog {
    val groups: List<IconGroup> = listOf(
        IconGroup(
            "Conti e pagamenti",
            listOf(
                CatalogIcon("account_balance", "Banca", R.drawable.sym_account_balance),
                CatalogIcon("account_balance_wallet", "Portafoglio", R.drawable.sym_account_balance_wallet),
                CatalogIcon("credit_card", "Carta", R.drawable.sym_credit_card),
                CatalogIcon("payments", "Contanti", R.drawable.sym_payments),
                CatalogIcon("savings", "Salvadanaio", R.drawable.sym_savings),
                CatalogIcon("euro", "Euro", R.drawable.sym_euro),
                CatalogIcon("receipt_long", "Scontrino", R.drawable.sym_receipt_long),
                CatalogIcon("work", "Lavoro", R.drawable.sym_work),
            ),
        ),
        IconGroup(
            "Casa",
            listOf(
                CatalogIcon("home", "Casa", R.drawable.sym_home),
                CatalogIcon("bolt", "Luce", R.drawable.sym_bolt),
                CatalogIcon("water_drop", "Acqua", R.drawable.sym_water_drop),
                CatalogIcon("local_fire_department", "Gas", R.drawable.sym_local_fire_department),
                CatalogIcon("wifi", "Internet", R.drawable.sym_wifi),
                CatalogIcon("phone_iphone", "Telefono", R.drawable.sym_phone_iphone),
                CatalogIcon("build", "Riparazioni", R.drawable.sym_build),
            ),
        ),
        IconGroup(
            "Spesa e cibo",
            listOf(
                CatalogIcon("shopping_cart", "Spesa", R.drawable.sym_shopping_cart),
                CatalogIcon("restaurant", "Ristorante", R.drawable.sym_restaurant),
                CatalogIcon("local_cafe", "Bar", R.drawable.sym_local_cafe),
                CatalogIcon("local_bar", "Aperitivo", R.drawable.sym_local_bar),
                CatalogIcon("local_pizza", "Pizza", R.drawable.sym_local_pizza),
            ),
        ),
        IconGroup(
            "Trasporti",
            listOf(
                CatalogIcon("directions_car", "Auto", R.drawable.sym_directions_car),
                CatalogIcon("local_gas_station", "Benzina", R.drawable.sym_local_gas_station),
                CatalogIcon("local_parking", "Parcheggio", R.drawable.sym_local_parking),
                CatalogIcon("directions_bus", "Autobus", R.drawable.sym_directions_bus),
                CatalogIcon("train", "Treno", R.drawable.sym_train),
                CatalogIcon("flight", "Aereo", R.drawable.sym_flight),
            ),
        ),
        IconGroup(
            "Salute e persona",
            listOf(
                CatalogIcon("medical_services", "Medico", R.drawable.sym_medical_services),
                CatalogIcon("medication", "Farmacia", R.drawable.sym_medication),
                CatalogIcon("fitness_center", "Palestra", R.drawable.sym_fitness_center),
                CatalogIcon("content_cut", "Parrucchiere", R.drawable.sym_content_cut),
                CatalogIcon("checkroom", "Abbigliamento", R.drawable.sym_checkroom),
            ),
        ),
        IconGroup(
            "Tempo libero",
            listOf(
                CatalogIcon("movie", "Cinema", R.drawable.sym_movie),
                CatalogIcon("sports_esports", "Giochi", R.drawable.sym_sports_esports),
                CatalogIcon("menu_book", "Libri", R.drawable.sym_menu_book),
                CatalogIcon("beach_access", "Vacanze", R.drawable.sym_beach_access),
                CatalogIcon("celebration", "Feste", R.drawable.sym_celebration),
            ),
        ),
        IconGroup(
            "Altro",
            listOf(
                CatalogIcon("school", "Scuola", R.drawable.sym_school),
                CatalogIcon("redeem", "Regali", R.drawable.sym_redeem),
                CatalogIcon("subscriptions", "Abbonamenti", R.drawable.sym_subscriptions),
                CatalogIcon("category", "Varie", R.drawable.sym_category),
            ),
        ),
    )

    /** Icone tolte in una versione successiva → icona che le rimpiazza. */
    private val REPLACEMENTS: Map<String, String> = emptyMap()

    private val byKey: Map<String, CatalogIcon> = groups.flatMap { it.icons }.associateBy { it.key }

    /** L'icona salvata con [key], il suo rimpiazzo, oppure null (si mostrano le iniziali). */
    fun find(key: String?): CatalogIcon? = key?.let { byKey[it] ?: byKey[REPLACEMENTS[it]] }
}
