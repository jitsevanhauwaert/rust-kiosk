package be.jitse.rustkiosk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BewegingsrekenaarTest {

    @Test fun zelfdeBeeldIsGeenBeweging() {
        val a = IntArray(768) { 100 }
        assertFalse(Bewegingsrekenaar.isBeweging(a, a.copyOf(), 10))
    }

    @Test fun ruisTeltNiet() {
        val a = IntArray(768) { 100 }
        val b = IntArray(768) { 100 + (it % 3) * 5 } // kleine schommelingen
        assertEquals(0.0, Bewegingsrekenaar.veranderd(a, b), 0.0001)
    }

    @Test fun grootVlakBeweegt() {
        val a = IntArray(768) { 100 }
        val b = a.copyOf().also { for (i in 0 until 200) it[i] = 200 } // ~26 % verandert
        assertTrue(Bewegingsrekenaar.isBeweging(a, b, 5))
        assertFalse(Bewegingsrekenaar.isBeweging(a, b, 1)) // weinig gevoelig: 30 % nodig
    }

    @Test fun heelBeeldDonkererIsGeenBeweging() {
        // Scherm gaat zwart of camera past belichting aan: alles evenredig donkerder.
        val a = IntArray(768) { 80 + (it % 7) * 20 }
        val b = IntArray(768) { (a[it] * 0.4).toInt() }
        assertFalse(Bewegingsrekenaar.isBeweging(a, b, 10))
        val c = IntArray(768) { (a[it] * 1.25).toInt() } // lichter, zonder te verzadigen
        assertFalse(Bewegingsrekenaar.isBeweging(a, c, 7))
    }

    @Test fun gevoeligheidLoopt() {
        assertEquals(0.30, Bewegingsrekenaar.drempel(1), 0.0001)
        assertEquals(0.02, Bewegingsrekenaar.drempel(10), 0.0001)
        assertTrue(Bewegingsrekenaar.drempel(3) > Bewegingsrekenaar.drempel(8))
    }

    @Test fun rasterGemiddelde() {
        val b = 64; val h = 48
        val y = ByteArray(b * h) { 50 }
        val r = Bewegingsrekenaar.raster(y, b, h, b, 32, 24)
        assertEquals(768, r.size)
        assertTrue(r.all { it == 50 })
    }

    @Test fun schermStanden() {
        assertEquals(Scherm.NACHT, Scherm.van("nacht"))
        assertEquals(Scherm.AAN, Scherm.van(" Aan "))
        assertEquals(null, Scherm.van("onbekend"))
    }
}
