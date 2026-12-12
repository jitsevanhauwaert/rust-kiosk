/*
 * MainActivity.kt – het muurscherm.
 *
 * - Toont het Rust-dashboard van Home Assistant schermvullend (geen balken), scherm blijft aan.
 * - Drie standen (komen uit HA, helper input_select.tablet_scherm):
 *     Aan   → dashboard zichtbaar
 *     Uit   → helemaal zwart (AMOLED-pixels staan dan echt uit); wakker bij aanraking of beweging
 *     Nacht → helemaal zwart; alleen wakker bij aanraking (geen camera)
 *   Zwart in plaats van het scherm echt uitschakelen: zo kan de camera blijven kijken
 *   en spaart het toch het scherm (geen inbranden) en de batterij.
 * - Instellingen: tik 5 keer snel in de linkerbovenhoek, of hou die hoek 3 seconden ingedrukt.
 * - Werkt ook als startscherm (HOME): kies "Rust Kiosk" als standaard-startscherm,
 *   dan opent de tablet er meteen in, ook na een herstart.
 */
package be.jitse.rustkiosk

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.net.http.SslError
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import android.app.Activity

class MainActivity : Activity() {

    private lateinit var instellingen: Instellingen
    private lateinit var web: WebView
    private lateinit var zwart: View
    private lateinit var melding: TextView
    private lateinit var ha: HaVerbinding
    private lateinit var beweging: Beweging
    private val hoofd = Handler(Looper.getMainLooper())

    private var stand = Scherm.AAN
    private var hoekTikken = 0
    private var eersteHoekTik = 0L
    private var laatsteBatterij = -1
    private var laatsteLaden: Boolean? = null
    private var geladenUrl = ""
    private var laatsteAanraking = SystemClock.elapsedRealtime()

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        instellingen = Instellingen(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val wortel = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#4A5C52")) }

        web = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#4A5C52"))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            webViewClient = object : WebViewClient() {
                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) {
                        toonMelding("Home Assistant niet bereikbaar – ik probeer het zo opnieuw")
                        hoofd.postDelayed({ laadDashboard(forceer = true) }, 15_000)
                    }
                }
                override fun onPageFinished(view: WebView, url: String) { verbergMelding() }
                @SuppressLint("WebViewClientOnReceivedSslError")
                override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                    handler.cancel() // nooit onveilige certificaten aanvaarden
                }
            }
        }
        wortel.addView(web, ViewGroup.LayoutParams(-1, -1))

        // Zwarte laag voor de standen Uit en Nacht. Een tik maakt het scherm wakker.
        zwart = View(this).apply {
            setBackgroundColor(Color.BLACK)
            visibility = View.GONE
            setOnTouchListener { _, e ->
                if (e.action == MotionEvent.ACTION_DOWN) zetStand(Scherm.AAN, vanHa = false)
                true
            }
        }
        wortel.addView(zwart, ViewGroup.LayoutParams(-1, -1))

        // Kleine melding onderaan (verbinding, fouten). Verdwijnt vanzelf.
        melding = TextView(this).apply {
            setTextColor(Color.parseColor("#F4F1EA"))
            setBackgroundColor(Color.parseColor("#CC1E2622"))
            textSize = 15f
            setPadding(36, 18, 36, 18)
            visibility = View.GONE
        }
        wortel.addView(melding, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = 40 })

        // Onzichtbare hoek linksboven om de instellingen te openen.
        val hoek = View(this).apply {
            setOnTouchListener { _, e ->
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        val nu = SystemClock.elapsedRealtime()
                        if (nu - eersteHoekTik > 3000) { hoekTikken = 0; eersteHoekTik = nu }
                        hoekTikken++
                        if (hoekTikken >= 5) { hoekTikken = 0; openInstellingen() }
                        hoofd.postDelayed(lang, 3000)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> hoofd.removeCallbacks(lang)
                }
                false // tik gaat ook gewoon door naar het dashboard
            }
        }
        val dp = resources.displayMetrics.density
        wortel.addView(hoek, FrameLayout.LayoutParams((56 * dp).toInt(), (56 * dp).toInt(), Gravity.TOP or Gravity.START))

        setContentView(wortel)
        verbergBalken()

        beweging = Beweging(this, { instellingen.gevoeligheid }) {
            hoofd.post {
                ha.meldBeweging(true)
                hoofd.postDelayed({ ha.meldBeweging(false) }, 30_000)
                if (stand == Scherm.UIT) zetStand(Scherm.AAN, vanHa = false)
            }
        }
        ha = HaVerbinding(instellingen, { s -> zetStand(s, vanHa = true) }, { tekst ->
            laatsteStatus = tekst
            hoofd.post { if (tekst.startsWith("Verbonden")) verbergMelding() else toonMelding(tekst) }
        })

        if (instellingen.beweging && !beweging.magCamera()) requestPermissions(arrayOf(Manifest.permission.CAMERA), 1)
        if (instellingen.token.isBlank()) toonMelding("Tik 5× linksboven om Home Assistant in te stellen")

        laadDashboard()
        ha.start()
        registerReceiver(batterijOntvanger, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        hoofd.postDelayed(batterijTik, 5 * 60_000L)
        hoofd.postDelayed(slaapTik, 30_000L)
    }

    /** Elke aanraking telt als "iemand gebruikt het scherm". */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        laatsteAanraking = SystemClock.elapsedRealtime()
        return super.dispatchTouchEvent(ev)
    }

    /** Scherm vanzelf op "Uit" na een tijd zonder aanraking (instelbaar, 0 = nooit). */
    private val slaapTik = object : Runnable {
        override fun run() {
            val minuten = instellingen.slaapMinuten
            if (stand == Scherm.AAN && minuten > 0 &&
                SystemClock.elapsedRealtime() - laatsteAanraking > minuten * 60_000L) {
                zetStand(Scherm.UIT, vanHa = false)
            }
            hoofd.postDelayed(this, 30_000L)
        }
    }

    private val lang = Runnable { hoekTikken = 0; openInstellingen() }

    private val batterijTik = object : Runnable {
        override fun run() {
            laatsteBatterij = -1 // forceer een nieuwe melding naar HA
            registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { verwerkBatterij(it) }
            hoofd.postDelayed(this, 5 * 60_000L)
        }
    }

    private val batterijOntvanger = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = verwerkBatterij(i)
    }

    private fun verwerkBatterij(i: Intent) {
        val niveau = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val schaal = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (niveau < 0 || schaal <= 0) return
        val procent = niveau * 100 / schaal
        val laadt = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        if (procent != laatsteBatterij || laadt != laatsteLaden) {
            laatsteBatterij = procent
            laatsteLaden = laadt
            ha.meldBatterij(procent, laadt)
        }
    }

    private fun laadDashboard(forceer: Boolean = false) {
        val url = instellingen.volledigeUrl
        if (forceer || url != geladenUrl) {
            geladenUrl = url
            web.loadUrl(url)
        }
    }

    /** Zet het scherm in een stand. [vanHa] = de opdracht kwam uit HA (dan niet terugmelden). */
    private fun zetStand(nieuw: Scherm, vanHa: Boolean) {
        val oud = stand
        stand = nieuw
        val lp = window.attributes
        if (nieuw == Scherm.AAN) {
            laatsteAanraking = SystemClock.elapsedRealtime() // na wakker worden opnieuw beginnen tellen
            zwart.visibility = View.GONE
            lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            if (oud != Scherm.AAN) web.reload() // vers beeld na het wakker worden
        } else {
            zwart.visibility = View.VISIBLE
            lp.screenBrightness = 0.01f
        }
        window.attributes = lp
        // Camera alleen in de stand Uit, en alleen als het is ingeschakeld.
        if (nieuw == Scherm.UIT && instellingen.beweging) beweging.start() else beweging.stop()
        if (!vanHa && nieuw != oud) ha.zetSchermStand(nieuw)
    }

    private fun openInstellingen() {
        startActivity(Intent(this, InstellingenActivity::class.java))
    }

    private fun toonMelding(tekst: String) {
        melding.text = tekst
        melding.visibility = View.VISIBLE
        hoofd.removeCallbacks(verberg)
        hoofd.postDelayed(verberg, 12_000)
    }
    private val verberg = Runnable { melding.visibility = View.GONE }
    private fun verbergMelding() { melding.visibility = View.GONE }

    private fun verbergBalken() {
        window.insetsController?.let {
            it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } ?: run {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
        }
    }

    override fun onResume() {
        super.onResume()
        verbergBalken()
        // Terug uit de instellingen: nieuwe instellingen toepassen.
        if (Instellingen(this).volledigeUrl != geladenUrl) laadDashboard()
        if (InstellingenActivity.gewijzigd) {
            InstellingenActivity.gewijzigd = false
            ha.herstart()
            if (instellingen.beweging && !beweging.magCamera()) requestPermissions(arrayOf(Manifest.permission.CAMERA), 1)
        }
        if (stand == Scherm.UIT && instellingen.beweging) beweging.start()
    }

    override fun onPause() {
        super.onPause()
        beweging.stop() // camera nooit op de achtergrond laten draaien
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) verbergBalken()
    }

    @Deprecated("Terugknop: binnen het dashboard terug, nooit de app sluiten")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack()
    }

    companion object {
        /** Laatste verbindingsstatus, getoond in de instellingen. */
        @Volatile var laatsteStatus = "Nog niet verbonden"
    }

    override fun onDestroy() {
        hoofd.removeCallbacksAndMessages(null)
        try { unregisterReceiver(batterijOntvanger) } catch (_: Exception) {}
        beweging.stop()
        ha.stop()
        web.destroy()
        super.onDestroy()
    }
}
