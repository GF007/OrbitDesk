package com.orbitdesk.app

import android.graphics.Bitmap
import com.orbitdesk.app.domain.InputTarget

class NativeRdp(
    private val frame: (Bitmap, Int, Int, Int, Int) -> Unit,
    private val certificate: (String, String, String) -> Boolean,
    private val connected: () -> Unit,
    private val monitors: (IntArray) -> Unit,
    private val displayReady: (Boolean) -> Unit
) : InputTarget {
    external fun run(host: String, port: Int, username: String, domain: String, password: ByteArray,
                     width: Int, height: Int, screens: Int, desktopScale: Int): Int
    external fun resize(width: Int, height: Int, screens: Int): Boolean
    external fun stop()
    external override fun pointer(flags: Int, horizontal: Int, vertical: Int)
    external override fun key(scanCode: Int, down: Boolean)
    external override fun unicode(unit: Int, down: Boolean)

    fun onFrame(bitmap: Bitmap, left: Int, top: Int, right: Int, bottom: Int) =
        frame(bitmap, left, top, right, bottom)
    fun onCertificate(subject: String, issuer: String, fingerprint: String) =
        certificate(subject, issuer, fingerprint)
    fun onConnected() = connected()
    fun onMonitors(rectangles: IntArray) = monitors(rectangles)
    fun onDisplayReady(ready: Boolean) = displayReady(ready)

    companion object {
        val available by lazy {
            try {
                System.loadLibrary("orbitrdp")
                true
            } catch (_: UnsatisfiedLinkError) {
                false
            }
        }
    }
}
