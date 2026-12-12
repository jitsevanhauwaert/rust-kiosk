/*
 * HaVerbinding.kt – de band tussen de tablet en Home Assistant.
 *
 * - Luistert via de websocket van HA naar de helper "input_select.tablet_scherm"
 *   (Aan / Uit / Nacht). Verandert die in HA, dan volgt het scherm meteen.
 * - Meldt aan HA via de webhook "rust_kiosk_tablet": batterij, of de tablet laadt en of er
 *   beweging is. Een automatisering in HA zet dat in helpers. Zo is geen beheerderstoken nodig:
 *   de token van de gewone gebruiker "Muurscherm" volstaat.
 * - Als iemand het scherm wakker tikt, zet de app de helper in HA ook op "Aan".
 *
 * Valt de verbinding weg (wifi, HA herstart), dan probeert de app het vanzelf opnieuw.
 */
package be.jitse.rustkiosk

import android.os.Handler
import android.os.Looper
import android.util.Log
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class HaVerbinding(
    private val instellingen: Instellingen,
    private val bijSchermStand: (Scherm) -> Unit,
    private val bijStatus: (String) -> Unit,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .pingInterval(30, TimeUnit.SECONDS)
        .build()
    private val hoofd = Handler(Looper.getMainLooper())
    private val json = "application/json".toMediaType()
    private var socket: WebSocket? = null
    private var gestopt = true
    private var wacht = 5_000L
    private var volgnummer = 10

    fun start() {
        gestopt = false
        verbind()
    }

    fun stop() {
        gestopt = true
        hoofd.removeCallbacksAndMessages(null)
        socket?.close(1000, "stop")
        socket = null
    }

    fun herstart() { stop(); start() }

    private fun verbind() {
        if (gestopt) return
        if (instellingen.token.isBlank()) {
            bijStatus("Geen token ingesteld")
            return
        }
        val wsUrl = instellingen.haAdres.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") + "/api/websocket"
        val verzoek = try { Request.Builder().url(wsUrl).build() } catch (e: Exception) {
            bijStatus("Ongeldig HA-adres"); return
        }
        socket = client.newWebSocket(verzoek, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) = verwerk(webSocket, text)
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.w(TAG, "websocket", t)
                bijStatus("Geen verbinding met HA")
                opnieuw()
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { opnieuw() }
        })
    }

    private fun opnieuw() {
        if (gestopt) return
        socket = null
        hoofd.removeCallbacksAndMessages(null)
        hoofd.postDelayed({ verbind() }, wacht)
        wacht = (wacht * 2).coerceAtMost(60_000L)
    }

    private fun verwerk(ws: WebSocket, tekst: String) {
        val bericht = try { JSONObject(tekst) } catch (e: Exception) { return }
        when (bericht.optString("type")) {
            "auth_required" -> ws.send(JSONObject().put("type", "auth").put("access_token", instellingen.token).toString())
            "auth_invalid" -> { bijStatus("Token geweigerd door HA"); gestopt = true; ws.close(1000, "token") }
            "auth_ok" -> {
                wacht = 5_000L
                bijStatus("Verbonden met HA")
                // subscribe_entities werkt ook voor gewone gebruikers (zoals "Muurscherm"), zonder beheerdersrechten.
                // Eerst komt de huidige stand ("a"), daarna elke wijziging ("c").
                val lijst = org.json.JSONArray().put(instellingen.schermEntiteit)
                ws.send(JSONObject().put("id", 1).put("type", "subscribe_entities").put("entity_ids", lijst).toString())
            }
            "result" -> {
                if (bericht.optInt("id") == 1 && !bericht.optBoolean("success", true)) {
                    bijStatus("HA weigert: " + (bericht.optJSONObject("error")?.optString("message") ?: "onbekend"))
                }
            }
            "event" -> {
                val ev = bericht.optJSONObject("event") ?: return
                val e = instellingen.schermEntiteit
                val stand = ev.optJSONObject("a")?.optJSONObject(e)?.optString("s")
                    ?: ev.optJSONObject("c")?.optJSONObject(e)?.optJSONObject("+")?.optString("s")
                Scherm.van(stand)?.let { s -> hoofd.post { bijSchermStand(s) } }
            }
        }
    }

    /** Zet de helper in HA (bv. nadat iemand het scherm wakker tikte). */
    fun zetSchermStand(stand: Scherm) {
        val lijf = JSONObject().put("entity_id", instellingen.schermEntiteit).put("option", stand.optie)
        rest("POST", "/api/services/input_select/select_option", lijf)
    }

    /*
     * Batterij en beweging gaan naar een webhook in HA (rust_kiosk_tablet).
     * Een webhook heeft geen beheerdersrechten nodig; een automatisering in HA
     * zet de waarden in de helpers (batterij, laden, beweging).
     */
    fun meldBatterij(procent: Int, laadt: Boolean) {
        webhook(JSONObject().put("batterij", procent).put("laadt", laadt))
    }

    fun meldBeweging(aan: Boolean) {
        webhook(JSONObject().put("beweging", aan))
    }

    private fun webhook(lijf: JSONObject) {
        val bouwer = try { Request.Builder().url(instellingen.haAdres + "/api/webhook/" + WEBHOOK) } catch (e: Exception) { return }
        client.newCall(bouwer.post(lijf.toString().toRequestBody(json)).build()).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { Log.w(TAG, "webhook", e) }
            override fun onResponse(call: Call, response: Response) { response.close() }
        })
    }

    private fun rest(methode: String, pad: String, lijf: JSONObject?, klaar: ((String) -> Unit)? = null) {
        if (instellingen.token.isBlank()) return
        val bouwer = try { Request.Builder().url(instellingen.haAdres + pad) } catch (e: Exception) { return }
        bouwer.header("Authorization", "Bearer ${instellingen.token}")
        if (methode == "POST") bouwer.post((lijf?.toString() ?: "{}").toRequestBody(json)) else bouwer.get()
        client.newCall(bouwer.build()).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { Log.w(TAG, "rest $pad", e) }
            override fun onResponse(call: Call, response: Response) {
                response.use { if (it.isSuccessful) klaar?.invoke(it.body?.string().orEmpty()) }
            }
        })
    }

    companion object {
        private const val TAG = "RustKiosk"
        const val WEBHOOK = "rust_kiosk_tablet"
    }
}
