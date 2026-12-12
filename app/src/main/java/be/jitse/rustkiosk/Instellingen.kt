/*
 * Instellingen.kt – alle instellingen van Rust Kiosk, bewaard op de tablet zelf.
 *
 * Je past ze aan op de tablet: tik 5 keer snel in de linkerbovenhoek van het scherm
 * (of hou die hoek 3 seconden ingedrukt). Er staat niets geheims in de code:
 * de sleutel (token) van Home Assistant typ je zelf in op de tablet.
 */
package be.jitse.rustkiosk

import android.content.Context

class Instellingen(context: Context) {
    private val prefs = context.getSharedPreferences("rust_kiosk", Context.MODE_PRIVATE)

    /** Adres van Home Assistant, zonder schuine streep op het einde. */
    var haAdres: String
        get() = prefs.getString("ha_adres", STANDAARD_ADRES)!!.trimEnd('/')
        set(v) = prefs.edit().putString("ha_adres", v.trim().trimEnd('/')).apply()

    /** Welke pagina het muurscherm toont. */
    var dashboard: String
        get() = prefs.getString("dashboard", STANDAARD_DASHBOARD)!!
        set(v) = prefs.edit().putString("dashboard", v.trim().let { if (it.startsWith("/")) it else "/$it" }).apply()

    /** Langlevende toegangssleutel uit je HA-profiel (Beveiliging → Langlevende toegangstokens). */
    var token: String
        get() = prefs.getString("token", "")!!
        set(v) = prefs.edit().putString("token", v.trim()).apply()

    /** Helper in HA die zegt of het scherm aan, uit of in nachtstand staat. */
    var schermEntiteit: String
        get() = prefs.getString("scherm_entiteit", "input_select.tablet_scherm")!!
        set(v) = prefs.edit().putString("scherm_entiteit", v.trim()).apply()

    /** Scherm wakker maken als de voorcamera beweging ziet (alleen als het scherm "Uit" staat). */
    var beweging: Boolean
        get() = prefs.getBoolean("beweging", true)
        set(v) = prefs.edit().putBoolean("beweging", v).apply()

    /** Gevoeligheid van de bewegingsmelder: 1 = weinig, 10 = heel gevoelig. */
    var gevoeligheid: Int
        get() = prefs.getInt("gevoeligheid", 5)
        set(v) = prefs.edit().putInt("gevoeligheid", v.coerceIn(1, 10)).apply()

    /** Na zoveel minuten zonder aanraking gaat het scherm vanzelf op "Uit". 0 = nooit. */
    var slaapMinuten: Int
        get() = prefs.getInt("slaap_minuten", 10)
        set(v) = prefs.edit().putInt("slaap_minuten", v.coerceIn(0, 240)).apply()

    val volledigeUrl: String get() = haAdres + dashboard

    companion object {
        const val STANDAARD_ADRES = "http://192.168.0.22:8123"
        const val STANDAARD_DASHBOARD = "/dashboard-rust/thuis?wp_enabled=true"
    }
}

/** De drie standen van het scherm, met dezelfde namen als de opties van de helper in HA. */
enum class Scherm(val optie: String) {
    AAN("Aan"),   // dashboard zichtbaar
    UIT("Uit"),   // zwart; wordt wakker bij aanraking of beweging
    NACHT("Nacht"); // zwart; alleen wakker bij aanraking

    companion object {
        fun van(tekst: String?): Scherm? = entries.firstOrNull { it.optie.equals(tekst?.trim(), ignoreCase = true) }
    }
}
