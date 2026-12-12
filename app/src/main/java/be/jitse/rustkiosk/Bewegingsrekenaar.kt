/*
 * Bewegingsrekenaar.kt – de rekenregels van de bewegingsmelder, zonder Android.
 *
 * Een camerabeeld wordt verkleind tot een raster van grijswaarden (bv. 32 × 24 vakjes).
 * Twee opeenvolgende rasters worden vergeleken: verandert een groot genoeg deel van de vakjes
 * duidelijk van helderheid, dan is er beweging. Zo blijft er nooit een beeld bewaard:
 * de app onthoudt alleen het vorige raster met gemiddelden.
 */
package be.jitse.rustkiosk

import kotlin.math.abs

object Bewegingsrekenaar {
    /** Minimaal verschil in helderheid (0–255) voor een vakje om als "veranderd" te tellen. */
    const val VERSCHIL = 22

    /**
     * Welk deel van de vakjes moet veranderen, afhankelijk van de gevoeligheid (1–10).
     * 1 = 30 % van het beeld, 10 = 2 % van het beeld.
     */
    fun drempel(gevoeligheid: Int): Double {
        val g = gevoeligheid.coerceIn(1, 10)
        return 0.30 - (g - 1) * (0.28 / 9.0)
    }

    /**
     * Deel van de vakjes (0.0–1.0) dat duidelijk veranderd is.
     * Wordt het hele beeld even veel lichter of donkerder (camera past belichting aan,
     * het scherm gaat zwart, een lamp gaat aan), dan telt dat NIET als beweging:
     * die gemiddelde verschuiving wordt eerst van elk vakje afgetrokken.
     */
    fun veranderd(vorig: IntArray, nieuw: IntArray): Double {
        if (vorig.isEmpty() || vorig.size != nieuw.size) return 0.0
        val gemVorig = vorig.average()
        val gemNieuw = nieuw.average()
        // Verhouding gebruiken: donkerder beeld = alle vakjes evenredig donkerder.
        val factor = if (gemNieuw > 1.0) gemVorig / gemNieuw else 1.0
        var teller = 0
        for (i in vorig.indices) if (abs(vorig[i] - nieuw[i] * factor) > VERSCHIL) teller++
        return teller.toDouble() / vorig.size
    }

    fun isBeweging(vorig: IntArray, nieuw: IntArray, gevoeligheid: Int): Boolean =
        veranderd(vorig, nieuw) >= drempel(gevoeligheid)

    /**
     * Maakt een raster van gemiddelde helderheden uit het Y-vlak (grijswaarden) van een camerabeeld.
     * [rijStap] is het aantal bytes per rij in het geheugen (kan groter zijn dan de breedte).
     */
    fun raster(y: ByteArray, breedte: Int, hoogte: Int, rijStap: Int, kolommen: Int = 32, rijen: Int = 24): IntArray {
        val uit = IntArray(kolommen * rijen)
        val vakB = breedte / kolommen
        val vakH = hoogte / rijen
        if (vakB == 0 || vakH == 0) return uit
        // Per vakje een paar punten bemonsteren is genoeg en spaart rekenwerk.
        val stapX = maxOf(1, vakB / 4)
        val stapY = maxOf(1, vakH / 4)
        for (r in 0 until rijen) for (k in 0 until kolommen) {
            var som = 0
            var n = 0
            var yy = r * vakH
            while (yy < (r + 1) * vakH) {
                var xx = k * vakB
                val rij = yy * rijStap
                while (xx < (k + 1) * vakB) {
                    val idx = rij + xx
                    if (idx < y.size) { som += y[idx].toInt() and 0xFF; n++ }
                    xx += stapX
                }
                yy += stapY
            }
            uit[r * kolommen + k] = if (n == 0) 0 else som / n
        }
        return uit
    }
}
