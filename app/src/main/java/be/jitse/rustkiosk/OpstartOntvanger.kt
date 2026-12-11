/*
 * OpstartOntvanger.kt – opent het muurscherm na het opstarten van de tablet
 * en na een update van de app. Staat Rust Kiosk ingesteld als standaard-startscherm,
 * dan opent Android het sowieso vanzelf; dit is een extra vangnet.
 */
package be.jitse.rustkiosk

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class OpstartOntvanger : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            // Sommige Android-versies laten dit niet toe vanuit de achtergrond; dan zorgt het startscherm ervoor.
        }
    }
}
