/*
 * Beweging.kt – bewegingsmelder met de voorcamera.
 *
 * Draait alleen als het scherm in de stand "Uit" staat. De camera geeft heel kleine beelden
 * (± 2 per seconde); daarvan wordt enkel een raster met gemiddelde helderheden gemaakt
 * (zie Bewegingsrekenaar.kt). Er wordt niets opgeslagen of verstuurd: alleen "er is beweging".
 */
package be.jitse.rustkiosk

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.util.Range
import android.util.Size

class Beweging(
    private val context: Context,
    private val gevoeligheid: () -> Int,
    private val bijBeweging: () -> Unit,
) {
    private var draad: HandlerThread? = null
    private var handler: Handler? = null
    private var camera: CameraDevice? = null
    private var sessie: CameraCaptureSession? = null
    private var lezer: ImageReader? = null
    private var vorig: IntArray = IntArray(0)
    private var laatsteBeeld = 0L
    private var laatsteMelding = 0L
    private var gestart = 0L
    private var treffers = 0
    @Volatile private var actief = false

    fun magCamera(): Boolean =
        context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start() {
        if (actief || !magCamera()) return
        val beheer = context.getSystemService(CameraManager::class.java) ?: return
        val id = try {
            beheer.cameraIdList.firstOrNull {
                beheer.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
            } ?: beheer.cameraIdList.firstOrNull()
        } catch (e: Exception) { null } ?: return

        val kenmerken = beheer.getCameraCharacteristics(id)
        val kaart = kenmerken.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return
        // Kleinste beeldformaat dat nog minstens 160 pixels breed is: genoeg voor beweging, weinig werk.
        val maten = kaart.getOutputSizes(ImageFormat.YUV_420_888)?.toList().orEmpty()
        val maat: Size = maten.filter { it.width >= 160 }.minByOrNull { it.width * it.height }
            ?: maten.minByOrNull { it.width * it.height } ?: return
        // Laagste beeldsnelheid die de camera kent (spaart energie).
        val fps: Range<Int>? = kenmerken.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.minByOrNull { it.upper }

        actief = true
        vorig = IntArray(0)
        gestart = SystemClock.elapsedRealtime()
        treffers = 0
        val t = HandlerThread("beweging").also { it.start() }
        draad = t
        val h = Handler(t.looper)
        handler = h

        val r = ImageReader.newInstance(maat.width, maat.height, ImageFormat.YUV_420_888, 2)
        lezer = r
        r.setOnImageAvailableListener({ lr ->
            val beeld = try { lr.acquireLatestImage() } catch (e: Exception) { null } ?: return@setOnImageAvailableListener
            try {
                val nu = SystemClock.elapsedRealtime()
                if (nu - laatsteBeeld < 450) return@setOnImageAvailableListener // ± 2 beelden per seconde
                laatsteBeeld = nu
                val vlak = beeld.planes[0]
                val buffer = vlak.buffer
                val bytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
                val nieuw = Bewegingsrekenaar.raster(bytes, beeld.width, beeld.height, vlak.rowStride)
                // De eerste seconden na het starten regelt de camera zijn belichting bij
                // en wordt het scherm net zwart: dan alleen kijken, nog niets melden.
                if (nu - gestart < OPWARMEN_MS) {
                    vorig = nieuw
                    treffers = 0
                    return@setOnImageAvailableListener
                }
                if (vorig.isNotEmpty() && Bewegingsrekenaar.isBeweging(vorig, nieuw, gevoeligheid())) {
                    treffers++
                    // Pas melden bij twee keer na elkaar beweging (± 1 seconde): geen valse meldingen door één flikkering.
                    if (treffers >= 2 && nu - laatsteMelding > 3000) {
                        laatsteMelding = nu
                        treffers = 0
                        bijBeweging()
                    }
                } else {
                    treffers = 0
                }
                vorig = nieuw
            } finally {
                beeld.close()
            }
        }, h)

        try {
            beheer.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(c: CameraDevice) {
                    if (!actief) { c.close(); return }
                    camera = c
                    try {
                        @Suppress("DEPRECATION")
                        c.createCaptureSession(listOf(r.surface), object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(s: CameraCaptureSession) {
                                if (!actief) { s.close(); return }
                                sessie = s
                                val verzoek = c.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                    addTarget(r.surface)
                                    if (fps != null) set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fps)
                                }
                                try { s.setRepeatingRequest(verzoek.build(), null, h) } catch (e: Exception) { Log.w(TAG, "camera", e) }
                            }
                            override fun onConfigureFailed(s: CameraCaptureSession) { Log.w(TAG, "sessie mislukt") }
                        }, h)
                    } catch (e: Exception) { Log.w(TAG, "sessie", e) }
                }
                override fun onDisconnected(c: CameraDevice) { c.close(); camera = null }
                override fun onError(c: CameraDevice, fout: Int) { c.close(); camera = null; Log.w(TAG, "camerafout $fout") }
            }, h)
        } catch (e: Exception) {
            Log.w(TAG, "camera openen", e)
            stop()
        }
    }

    fun stop() {
        actief = false
        try { sessie?.close() } catch (_: Exception) {}
        try { camera?.close() } catch (_: Exception) {}
        try { lezer?.close() } catch (_: Exception) {}
        sessie = null; camera = null; lezer = null
        draad?.quitSafely()
        draad = null; handler = null
        vorig = IntArray(0)
    }

    companion object {
        private const val TAG = "RustKiosk"
        /** Zolang na het starten wordt er niets gemeld (belichting en zwart scherm stabiliseren). */
        const val OPWARMEN_MS = 6000L
    }
}
