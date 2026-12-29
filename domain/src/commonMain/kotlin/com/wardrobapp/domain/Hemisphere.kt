package com.wardrobapp.domain

/**
 * Which half of the world the wardrobe is in, for the one thing that turns on
 * it: December is winter in one and high summer in the other.
 *
 * The app assumed the northern one everywhere, so a wardrobe in Buenos Aires or
 * Sydney was offered coats and scarves all through January and told in July
 * that a sundress suited the season.
 */
enum class Hemisphere { NORTHERN, SOUTHERN }

/**
 * The hemisphere a time zone is in, from its tz database id
 * ("America/Santiago").
 *
 * The time zone because it is the only thing a phone and a Home Assistant
 * machine both already know that says where they are, without a permission to
 * ask for or a question to put to somebody. The language does not: Spanish is
 * spoken on both sides of the equator. Nor does a daylight-saving rule, which
 * would have been neater than a list -- clocks that go forward in October are
 * southern -- but most of the southern half of the world, Argentina, Brazil and
 * South Africa included, does not change its clocks at all.
 *
 * So a list, taken from the tz database's own coordinates (`zone.tab`): every
 * zone whose city is south of the equator, and every older name that still
 * points at one, since a phone may answer with either. Close to the equator the
 * answer matters little either way, because the seasons there are not these
 * four; it is given by the same rule rather than by a judgement per country.
 *
 * An id that is not in it -- "UTC", "GMT-03:00", a zone made next year -- is
 * northern, which is what everybody was before this.
 */
fun hemisphereOfTimeZone(id: String): Hemisphere {
    val region = id.substringBefore('/')
    val southern = region in SOUTHERN_REGIONS ||
        id.startsWith("America/Argentina/") ||
        SOUTHERN_CITIES[region]?.contains(id.substringAfter('/')) == true
    return if (southern) Hemisphere.SOUTHERN else Hemisphere.NORTHERN
}

/** The regions with nothing north of the equator in them, New Zealand's two short names among them. */
private val SOUTHERN_REGIONS = setOf("Antarctica", "Australia", "Brazil", "Chile", "NZ", "NZ-CHAT")

/** The rest, by region; HemisphereTest holds this to the tz database wherever there is one to read. */
private val SOUTHERN_CITIES: Map<String, Set<String>> = mapOf(
    "Africa" to """
        Blantyre Brazzaville Bujumbura Dar_es_Salaam Gaborone Harare Johannesburg Kigali
        Kinshasa Luanda Lubumbashi Lusaka Maputo Maseru Mbabane Nairobi Windhoek
    """,
    "America" to """
        Araguaina Asuncion Bahia Belem Buenos_Aires Campo_Grande Catamarca Cordoba Coyhaique
        Cuiaba Eirunepe Fortaleza Guayaquil Jujuy La_Paz Lima Maceio Manaus Mendoza Montevideo
        Noronha Porto_Acre Porto_Velho Punta_Arenas Recife Rio_Branco Rosario Santarem Santiago
        Sao_Paulo
    """,
    "Asia" to """
        Dili Jakarta Jayapura Makassar Pontianak Ujung_Pandang
    """,
    "Atlantic" to """
        South_Georgia St_Helena Stanley
    """,
    "Indian" to """
        Antananarivo Chagos Christmas Cocos Comoro Kerguelen Mahe Mauritius Mayotte Reunion
    """,
    "Pacific" to """
        Apia Auckland Bougainville Chatham Easter Efate Enderbury Fakaofo Fiji Funafuti
        Galapagos Gambier Guadalcanal Kanton Marquesas Nauru Niue Norfolk Noumea Pago_Pago
        Pitcairn Port_Moresby Rarotonga Samoa Tahiti Tongatapu Wallis
    """,
    "US" to """
        Samoa
    """,
).mapValues { (_, cities) -> cities.trim().split(Regex("\\s+")).toSet() }
