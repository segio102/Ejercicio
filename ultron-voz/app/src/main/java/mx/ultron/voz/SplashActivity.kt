package mx.ultron.voz

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.animation.LinearInterpolator

/**
 * La entrada: 3 segundos de anillos dorados, loto de fuego y ULTRON (la dibuja EntradaView). Un toque y se salta al chat.
 * Solo sale al abrir la app: si ULTRON ya estaba abierto y nada más regresas, no se repite.
 */
class SplashActivity : Activity() {
    private var anim: ObjectAnimator? = null
    private var yaPaso = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // ULTRON ya estaba abierto (lo abriste del widget o de un aviso): se queda como estaba
        if (!isTaskRoot) { yaPaso = true; finish(); return }
        Ajustes.init(this)
        // Bloqueado por Anti-Robo, o con las animaciones del cel apagadas: directo
        if (savedInstanceState != null || Ajustes.bloqueado || !ValueAnimator.areAnimatorsEnabled()) { alChat(); return }
        val v = EntradaView(this)
        v.contentDescription = "Entrada de ULTRON. Toca para saltarla."
        v.setOnClickListener { alChat() }
        setContentView(v)
        anim = ObjectAnimator.ofFloat(v, EntradaView.SEGUNDO, 0f, EntradaView.DURA).apply {
            duration = (EntradaView.DURA * 1000).toLong()
            interpolator = LinearInterpolator()
            addListener(object : AnimatorListenerAdapter() { override fun onAnimationEnd(a: Animator) { alChat() } })
            start()
        }
    }

    private fun alChat() {
        if (yaPaso) return
        yaPaso = true
        anim?.cancel()
        startActivity(Intent(this, MainActivity::class.java))
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }

    // Te saliste a media entrada: se detiene. Al regresar, directo al chat.
    override fun onStop() {
        super.onStop()
        val a = anim ?: return
        a.removeAllListeners(); a.cancel()
    }
    override fun onRestart() { super.onRestart(); alChat() }
}
