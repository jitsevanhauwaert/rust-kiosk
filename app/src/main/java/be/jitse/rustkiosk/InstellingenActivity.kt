/*
 * InstellingenActivity.kt – eenvoudig instellingenscherm op de tablet zelf.
 *
 * Openen: tik 5 keer snel linksboven op het muurscherm (of hou die hoek 3 s ingedrukt).
 * Hier vul je in: het adres van Home Assistant, welke pagina het toont, je token,
 * en of de camera het scherm mag wekken.
 */
package be.jitse.rustkiosk

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

class InstellingenActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val inst = Instellingen(this)
        val creme = Color.parseColor("#F4F1EA")
        val gedempt = Color.parseColor("#DCD6C9")

        val lijst = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(64, 48, 64, 64)
            setBackgroundColor(Color.parseColor("#4A5C52"))
        }
        fun titel(t: String) = TextView(this).apply { text = t; textSize = 26f; setTextColor(creme); setPadding(0, 0, 0, 24) }
        fun label(t: String) = TextView(this).apply { text = t; textSize = 15f; setTextColor(gedempt); setPadding(0, 28, 0, 6) }
        fun veld(waarde: String, geheim: Boolean = false) = EditText(this).apply {
            setText(waarde); setTextColor(creme); textSize = 17f; setSingleLine()
            inputType = if (geheim) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                        else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }

        lijst.addView(titel("Rust Kiosk"))
        lijst.addView(TextView(this).apply {
            text = "Verbinding: " + MainActivity.laatsteStatus
            setTextColor(Color.parseColor("#E8B86D")); textSize = 15f
        })
        lijst.addView(label("Adres van Home Assistant (thuis)"))
        val adres = veld(inst.haAdres).also { lijst.addView(it) }
        lijst.addView(label("Pagina"))
        val pagina = veld(inst.dashboard).also { lijst.addView(it) }
        lijst.addView(label("Langlevende token (HA → je profiel → Beveiliging)"))
        val token = veld(inst.token, geheim = true).also { lijst.addView(it) }
        lijst.addView(label("Helper voor de schermstand"))
        val entiteit = veld(inst.schermEntiteit).also { lijst.addView(it) }

        val bew = Switch(this).apply {
            text = "Scherm wekken bij beweging (voorcamera)"
            setTextColor(creme); textSize = 17f; isChecked = inst.beweging
            setPadding(0, 32, 0, 8)
        }
        lijst.addView(bew)
        val gevLabel = label("Gevoeligheid: ${inst.gevoeligheid}").also { lijst.addView(it) }
        val gev = SeekBar(this).apply {
            max = 9; progress = inst.gevoeligheid - 1
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, f: Boolean) { gevLabel.text = "Gevoeligheid: ${p + 1}" }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        lijst.addView(gev)

        lijst.addView(label("Scherm uit na … minuten zonder aanraking (0 = nooit)"))
        val slaap = EditText(this).apply {
            setText(inst.slaapMinuten.toString()); setTextColor(creme); textSize = 17f; setSingleLine()
            inputType = InputType.TYPE_CLASS_NUMBER
        }.also { lijst.addView(it) }

        val bewaar = Button(this).apply {
            text = "Bewaren"
            setOnClickListener {
                inst.haAdres = adres.text.toString()
                inst.dashboard = pagina.text.toString()
                inst.token = token.text.toString()
                inst.schermEntiteit = entiteit.text.toString()
                inst.beweging = bew.isChecked
                inst.gevoeligheid = gev.progress + 1
                inst.slaapMinuten = slaap.text.toString().toIntOrNull() ?: 10
                gewijzigd = true
                finish()
            }
        }
        lijst.addView(bewaar, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 48 })

        // Uitwegen: nooit vastzitten in de kiosk.
        lijst.addView(Button(this).apply {
            text = "Android-instellingen openen"
            setOnClickListener { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 16 })
        lijst.addView(Button(this).apply {
            text = "Ander startscherm kiezen"
            setOnClickListener { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 16 })

        lijst.addView(TextView(this).apply {
            text = "Versie: " + packageManager.getPackageInfo(packageName, 0).versionName
            setTextColor(gedempt); textSize = 13f; setPadding(0, 32, 0, 0)
        })

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#4A5C52"))
            addView(lijst, ViewGroup.LayoutParams(-1, -2))
        })
    }

    companion object {
        /** Zet op true na bewaren, zodat het muurscherm de verbinding herstart. */
        @Volatile var gewijzigd = false
    }
}
