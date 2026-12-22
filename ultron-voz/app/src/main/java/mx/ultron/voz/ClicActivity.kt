package mx.ultron.voz

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent

/**
 * Toque en el widget despierto. Android solo avisa "lo picaron", no si fueron 2 veces: esta pantalla
 * transparente espera un momento. Un toque = abre ULTRON. Doble toque = lo manda a dormir.
 */
class ClicActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private var listo = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ajustes.init(this)
        if (Reactor.recienPicado()) { dormir(); return }   // el primer toque lo despertó: este es el segundo
        h.postDelayed({ abrir() }, Reactor.DOBLE_CLIC_MS)
    }

    // El segundo toque cae en esta pantalla, o en el widget si todavía no se abría
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) dormir()
        return true
    }
    override fun onNewIntent(i: Intent?) { super.onNewIntent(i); dormir() }

    private fun abrir() {
        if (listo) return
        listo = true
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    private fun dormir() {
        if (listo) return
        listo = true
        EscuchaService.dormir()
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }

    override fun onDestroy() { h.removeCallbacksAndMessages(null); super.onDestroy() }
}
