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
                CatalogIcon("wallet", "Portafoglio 2", R.drawable.sym_wallet),
                CatalogIcon("credit_card", "Carta", R.drawable.sym_credit_card),
                CatalogIcon("payments", "Contanti", R.drawable.sym_payments),
                CatalogIcon("savings", "Salvadanaio", R.drawable.sym_savings),
                CatalogIcon("euro", "Euro", R.drawable.sym_euro),
                CatalogIcon("paid", "Moneta", R.drawable.sym_paid),
                CatalogIcon("money_bag", "Sacco", R.drawable.sym_money_bag),
                CatalogIcon("universal_currency_alt", "Banconota", R.drawable.sym_universal_currency_alt),
            ),
        ),
        IconGroup(
            "Lavoro ed entrate",
            listOf(
                CatalogIcon("work", "Lavoro", R.drawable.sym_work),
                CatalogIcon("badge", "Stipendio", R.drawable.sym_badge),
                CatalogIcon("business_center", "Ufficio", R.drawable.sym_business_center),
                CatalogIcon("storefront", "Negozio", R.drawable.sym_storefront),
                CatalogIcon("trending_up", "Investimenti", R.drawable.sym_trending_up),
                CatalogIcon("bar_chart", "Rendimenti", R.drawable.sym_bar_chart),
                CatalogIcon("pie_chart", "Quote", R.drawable.sym_pie_chart),
            ),
        ),
        IconGroup(
            "Casa",
            listOf(
                CatalogIcon("home", "Casa", R.drawable.sym_home),
                CatalogIcon("apartment", "Condominio", R.drawable.sym_apartment),
                CatalogIcon("key", "Affitto", R.drawable.sym_key),
                CatalogIcon("home_repair_service", "Manutenzione", R.drawable.sym_home_repair_service),
                CatalogIcon("build", "Riparazioni", R.drawable.sym_build),
                CatalogIcon("construction", "Lavori", R.drawable.sym_construction),
                CatalogIcon("bed", "Camera", R.drawable.sym_bed),
                CatalogIcon("kitchen", "Elettrodomestici", R.drawable.sym_kitchen),
            ),
        ),
        IconGroup(
            "Bollette e utenze",
            listOf(
                CatalogIcon("bolt", "Luce", R.drawable.sym_bolt),
                CatalogIcon("water_drop", "Acqua", R.drawable.sym_water_drop),
                CatalogIcon("local_fire_department", "Gas", R.drawable.sym_local_fire_department),
                CatalogIcon("wifi", "Internet", R.drawable.sym_wifi),
                CatalogIcon("call", "Telefono fisso", R.drawable.sym_call),
                CatalogIcon("receipt_long", "Bolletta", R.drawable.sym_receipt_long),
                CatalogIcon("receipt", "Ricevuta", R.drawable.sym_receipt),
            ),
        ),
        IconGroup(
            "Spesa e cibo",
            listOf(
                CatalogIcon("shopping_cart", "Spesa", R.drawable.sym_shopping_cart),
                CatalogIcon("shopping_basket", "Cestino", R.drawable.sym_shopping_basket),
                CatalogIcon("grocery", "Alimentari", R.drawable.sym_grocery),
                CatalogIcon("restaurant", "Ristorante", R.drawable.sym_restaurant),
                CatalogIcon("coffee", "Caffè", R.drawable.sym_coffee),
                CatalogIcon("local_bar", "Aperitivo", R.drawable.sym_local_bar),
                CatalogIcon("wine_bar", "Vino", R.drawable.sym_wine_bar),
                CatalogIcon("sports_bar", "Birra", R.drawable.sym_sports_bar),
                CatalogIcon("local_pizza", "Pizza", R.drawable.sym_local_pizza),
                CatalogIcon("lunch_dining", "Pranzo", R.drawable.sym_lunch_dining),
                CatalogIcon("ramen_dining", "Asiatico", R.drawable.sym_ramen_dining),
                CatalogIcon("bakery_dining", "Forno", R.drawable.sym_bakery_dining),
                CatalogIcon("icecream", "Gelato", R.drawable.sym_icecream),
            ),
        ),
        IconGroup(
            "Acquisti",
            listOf(
                CatalogIcon("shopping_bag", "Acquisti", R.drawable.sym_shopping_bag),
                CatalogIcon("local_mall", "Centro commerciale", R.drawable.sym_local_mall),
                CatalogIcon("checkroom", "Abbigliamento", R.drawable.sym_checkroom),
                CatalogIcon("apparel", "Maglietta", R.drawable.sym_apparel),
                CatalogIcon("styler", "Accessori", R.drawable.sym_styler),
                CatalogIcon("package_2", "Pacco", R.drawable.sym_package_2),
            ),
        ),
        IconGroup(
            "Trasporti",
            listOf(
                CatalogIcon("directions_bus", "Autobus", R.drawable.sym_directions_bus),
                CatalogIcon("train", "Treno", R.drawable.sym_train),
                CatalogIcon("tram", "Tram", R.drawable.sym_tram),
                CatalogIcon("subway", "Metro", R.drawable.sym_subway),
                CatalogIcon("flight", "Aereo", R.drawable.sym_flight),
                CatalogIcon("directions_boat", "Traghetto", R.drawable.sym_directions_boat),
                CatalogIcon("confirmation_number", "Biglietto", R.drawable.sym_confirmation_number),
            ),
        ),
        IconGroup(
            "Auto e moto",
            listOf(
                CatalogIcon("directions_car", "Auto", R.drawable.sym_directions_car),
                CatalogIcon("local_gas_station", "Benzina", R.drawable.sym_local_gas_station),
                CatalogIcon("local_parking", "Parcheggio", R.drawable.sym_local_parking),
                CatalogIcon("traffic", "Multe", R.drawable.sym_traffic),
            ),
        ),
        IconGroup(
            "Salute",
            listOf(
                CatalogIcon("medical_services", "Medico", R.drawable.sym_medical_services),
                CatalogIcon("pill", "Medicine", R.drawable.sym_pill),
                CatalogIcon("local_hospital", "Ospedale", R.drawable.sym_local_hospital),
                CatalogIcon("stethoscope", "Visita", R.drawable.sym_stethoscope),
                CatalogIcon("healing", "Cure", R.drawable.sym_healing),
            ),
        ),
        IconGroup(
            "Cura della persona",
            listOf(
                CatalogIcon("content_cut", "Parrucchiere", R.drawable.sym_content_cut),
                CatalogIcon("fitness_center", "Palestra", R.drawable.sym_fitness_center),
            ),
        ),
        IconGroup(
            "Famiglia e bambini",
            listOf(
                CatalogIcon("group", "Amici", R.drawable.sym_group),
                CatalogIcon("person", "Persona", R.drawable.sym_person),
                CatalogIcon("diversity_3", "Gruppo", R.drawable.sym_diversity_3),
            ),
        ),
        IconGroup(
            "Tempo libero",
            listOf(
                CatalogIcon("theaters", "Sala", R.drawable.sym_theaters),
                CatalogIcon("live_tv", "Streaming", R.drawable.sym_live_tv),
                CatalogIcon("headphones", "Cuffie", R.drawable.sym_headphones),
                CatalogIcon("sports_esports", "Videogiochi", R.drawable.sym_sports_esports),
                CatalogIcon("casino", "Giochi", R.drawable.sym_casino),
                CatalogIcon("menu_book", "Libri", R.drawable.sym_menu_book),
                CatalogIcon("palette", "Arte", R.drawable.sym_palette),
                CatalogIcon("celebration", "Feste", R.drawable.sym_celebration),
                CatalogIcon("park", "Parco", R.drawable.sym_park),
                CatalogIcon("local_activity", "Eventi", R.drawable.sym_local_activity),
                CatalogIcon("extension", "Passatempi", R.drawable.sym_extension),
            ),
        ),
        IconGroup(
            "Sport",
            listOf(
                CatalogIcon("sports_soccer", "Calcio", R.drawable.sym_sports_soccer),
                CatalogIcon("sports_basketball", "Basket", R.drawable.sym_sports_basketball),
                CatalogIcon("sports_volleyball", "Pallavolo", R.drawable.sym_sports_volleyball),
                CatalogIcon("pool", "Piscina", R.drawable.sym_pool),
                CatalogIcon("directions_run", "Corsa", R.drawable.sym_directions_run),
                CatalogIcon("hiking", "Escursioni", R.drawable.sym_hiking),
            ),
        ),
        IconGroup(
            "Viaggi",
            listOf(
                CatalogIcon("beach_access", "Vacanze", R.drawable.sym_beach_access),
                CatalogIcon("luggage", "Valigia", R.drawable.sym_luggage),
                CatalogIcon("map", "Mappa", R.drawable.sym_map),
                CatalogIcon("public", "Estero", R.drawable.sym_public),
                CatalogIcon("landscape", "Montagna", R.drawable.sym_landscape),
                CatalogIcon("tour", "Gita", R.drawable.sym_tour),
            ),
        ),
        IconGroup(
            "Istruzione",
            listOf(
                CatalogIcon("school", "Scuola", R.drawable.sym_school),
                CatalogIcon("science", "Laboratorio", R.drawable.sym_science),
                CatalogIcon("calculate", "Calcoli", R.drawable.sym_calculate),
                CatalogIcon("translate", "Lingue", R.drawable.sym_translate),
                CatalogIcon("auto_stories", "Corsi", R.drawable.sym_auto_stories),
                CatalogIcon("draw", "Disegno", R.drawable.sym_draw),
            ),
        ),
        IconGroup(
            "Regali e donazioni",
            listOf(
                CatalogIcon("featured_seasonal_and_gifts", "Regali", R.drawable.sym_featured_seasonal_and_gifts),
                CatalogIcon("volunteer_activism", "Donazioni", R.drawable.sym_volunteer_activism),
            ),
        ),
        IconGroup(
            "Tasse, banca e assicurazioni",
            listOf(
                CatalogIcon("request_quote", "Tasse", R.drawable.sym_request_quote),
                CatalogIcon("description", "Documenti", R.drawable.sym_description),
                CatalogIcon("balance", "Commercialista", R.drawable.sym_balance),
            ),
        ),
        IconGroup(
            "Altro",
            listOf(
                CatalogIcon("category", "Varie", R.drawable.sym_category),
                CatalogIcon("star", "Importante", R.drawable.sym_star),
                CatalogIcon("flag", "Obiettivo", R.drawable.sym_flag),
                CatalogIcon("bookmark", "Segnalibro", R.drawable.sym_bookmark),
                CatalogIcon("label", "Etichetta", R.drawable.sym_label),
                CatalogIcon("push_pin", "Promemoria", R.drawable.sym_push_pin),
                CatalogIcon("emergency", "Imprevisti", R.drawable.sym_emergency),
                CatalogIcon("recycling", "Usato", R.drawable.sym_recycling),
                CatalogIcon("handyman", "Fai da te", R.drawable.sym_handyman),
            ),
        ),
    )

    /** Icone tolte in una versione successiva → icona che le rimpiazza. */
    private val REPLACEMENTS: Map<String, String> = mapOf(
        // Tolte con la raccolta definitiva della versione 0.2.1.
        "account_balance_wallet" to "wallet",
        "local_cafe" to "coffee",
        "medication" to "pill",
        "movie" to "theaters",
        "phone_iphone" to "call",
        "redeem" to "featured_seasonal_and_gifts",
        "subscriptions" to "live_tv",
    )

    private val byKey: Map<String, CatalogIcon> = groups.flatMap { it.icons }.associateBy { it.key }

    /** L'icona salvata con [key], il suo rimpiazzo, oppure null (si mostrano le iniziali). */
    fun find(key: String?): CatalogIcon? = key?.let { byKey[it] ?: byKey[REPLACEMENTS[it]] }
}
