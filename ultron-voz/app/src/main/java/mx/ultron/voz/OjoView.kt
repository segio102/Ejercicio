package mx.ultron.voz

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.Keyframe
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.util.AttributeSet
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView

/**
 * El ojo de ULTRON (res/drawable-nodpi/ultron_ojo.webp) que late como corazón:
 * bum-bum... pausa... bum-bum... Late solo mientras se ve; si la pantalla se apaga o cambias de app, descansa.
 */
class OjoView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : FrameLayout(ctx, attrs) {
    companion object {
        const val APAGADO = 0.7f      // brillo del ojo en reposo
        const val PRENDIDO = 1f       // brillo en cada "bum"
        /** Vibración del PIN malo, al ritmo de los 3 latidos fuertes (espera, vibra, espera, vibra...) */
        val VIBRACION_ERROR = longArrayOf(0, 180, 140, 180, 140, 180)
    }

    /** Un punto del latido: a los [ms], qué tamaño, qué brillo y cuánto rojo fuerte */
    private class Punto(val ms: Long, val escala: Float, val brillo: Float, val fuerte: Float = 0f)

    // bum (150 ms arriba, 100 abajo) - bum (150 arriba, 100 abajo) - pausa de 800 ms
    private val LATIDO = listOf(
        Punto(0, 1f, APAGADO), Punto(150, 1.08f, PRENDIDO), Punto(250, 1f, APAGADO),
        Punto(400, 1.06f, PRENDIDO), Punto(500, 1f, APAGADO), Punto(1300, 1f, APAGADO))

    // PIN bueno: el mismo bum-bum al doble de rápido y casi sin pausa
    private val RAPIDO = listOf(
        Punto(0, 1f, APAGADO), Punto(75, 1.08f, PRENDIDO), Punto(125, 1f, APAGADO),
        Punto(200, 1.06f, PRENDIDO), Punto(250, 1f, APAGADO), Punto(350, 1f, APAGADO))

    // PIN malo: un golpe grande en rojo fuerte
    private val FUERTE = listOf(
        Punto(0, 1f, PRENDIDO), Punto(120, 1.18f, PRENDIDO, 1f), Punto(180, 1.18f, PRENDIDO, 1f), Punto(320, 1f, PRENDIDO))

    private val rojoFuerte: ImageView
    private var anim: AnimatorSet? = null
    private var seVe = false
    private var apagado = false

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        fun capa() = ImageView(ctx).apply { setImageResource(R.drawable.ultron_ojo); scaleType = ImageView.ScaleType.FIT_CENTER }
        addView(capa(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        // El mismo dibujo con el rojo a tope: solo se ve con el PIN malo
        rojoFuerte = capa().apply {
            alpha = 0f
            colorFilter = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
                2.0f, 1.0f, 1.0f, 0f, 30f,
                0f, 0.6f, 0f, 0f, 0f,
                0f, 0f, 0.6f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f)))
        }
        addView(rojoFuerte, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        alpha = APAGADO
    }

    // ================= Lo que puede hacer =================
    /** Latido normal en bucle infinito */
    fun latir() {
        apagado = false
        parar()
        if (seVe) tocar(LATIDO, ValueAnimator.INFINITE, null)
    }

    /** 2 latidos rápidos y sigue latiendo normal (PIN bueno, falta la voz) */
    fun acelerar() { if (seVe && !apagado) tocar(RAPIDO, 1) { latir() } }

    /** PIN malo: 3 latidos en rojo fuerte y sigue latiendo normal */
    fun error() { if (seVe && !apagado) tocar(FUERTE, 2) { latir() } }

    /** Desbloqueado: 2 latidos rápidos y se apaga. [alTerminar] se llama siempre una vez, salvo que se cancele. */
    fun apagar(alTerminar: () -> Unit) {
        apagado = true
        if (!seVe) { parar(); alpha = 0f; alTerminar(); return }
        tocar(RAPIDO, 1) {
            val a = AnimatorSet().apply {
                playTogether(
                    ObjectAnimator.ofFloat(this@OjoView, View.ALPHA, APAGADO, 0f),
                    ObjectAnimator.ofFloat(this@OjoView, View.SCALE_X, 1f, 0.9f),
                    ObjectAnimator.ofFloat(this@OjoView, View.SCALE_Y, 1f, 0.9f))
                duration = 300
            }
            arrancar(a, alTerminar)
        }
    }

    // ================= Motor =================
    /** [repetir] = cuántas veces MÁS se repite (como repeatCount) */
    private fun tocar(puntos: List<Punto>, repetir: Int, alTerminar: (() -> Unit)?) {
        val total = puntos.last().ms
        fun pista(quien: View, prop: android.util.Property<View, Float>, valor: (Punto) -> Float): ObjectAnimator {
            val kf = puntos.map { p ->
                Keyframe.ofFloat(p.ms / total.toFloat(), valor(p)).apply { interpolator = AccelerateDecelerateInterpolator() }
            }
            return ObjectAnimator.ofPropertyValuesHolder(quien, PropertyValuesHolder.ofKeyframe(prop, *kf.toTypedArray())).apply {
                duration = total
                interpolator = LinearInterpolator()   // los tiempos exactos los ponen los puntos
                repeatCount = repetir
            }
        }
        arrancar(AnimatorSet().apply {
            playTogether(
                pista(this@OjoView, View.SCALE_X) { it.escala },
                pista(this@OjoView, View.SCALE_Y) { it.escala },
                pista(this@OjoView, View.ALPHA) { it.brillo },
                pista(rojoFuerte, View.ALPHA) { it.fuerte })
        }, alTerminar)
    }

    private fun arrancar(a: AnimatorSet, alTerminar: (() -> Unit)?) {
        parar()
        anim = a
        a.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(x: Animator) {
                if (anim !== a) return   // la cancelamos nosotros: no sigue la cadena
                anim = null
                alTerminar?.invoke()
            }
        })
        a.start()
    }

    private fun parar() {
        val a = anim
        anim = null
        a?.cancel()
        scaleX = 1f; scaleY = 1f; rojoFuerte.alpha = 0f
        if (!apagado) alpha = APAGADO
    }

    // Solo late mientras se ve en pantalla (no gasta pila atrás)
    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible == seVe) return
        seVe = isVisible
        if (isVisible) { if (!apagado) latir() } else parar()
    }
}
