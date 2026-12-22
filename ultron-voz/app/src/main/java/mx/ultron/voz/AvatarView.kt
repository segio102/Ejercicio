package mx.ultron.voz

import android.animation.Keyframe
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.util.FloatProperty
import android.view.View
import android.view.animation.LinearInterpolator

/**
 * El avatar de ULTRON: su foto, redonda. La foto no se mueve ni cambia; lo que brilla es el ojo:
 * un latido suave siempre y un parpadeo fuerte mientras habla. Solo se anima mientras se ve.
 */
class AvatarView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    private val dp = resources.displayMetrics.density
    private val pFoto = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pAro = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val luz = BrilloOjo()
    private val circulo = Path()
    private var foto: FotoUltron.Foto? = null
    private var version = -1
    private var anim: ObjectAnimator? = null
    private var seVe = false

    /** Cuánto brilla el ojo ahorita, 0 a 1 */
    var brillo = 0f
        private set(v) { field = v; invalidate() }
    private val BRILLO = object : FloatProperty<AvatarView>("brillo") {
        override fun get(v: AvatarView) = v.brillo
        override fun setValue(v: AvatarView, x: Float) { v.brillo = x }
    }

    private companion object {
        // milisegundos y brillo
        val REPOSO = arrayOf(0 to 0f, 150 to 0.24f, 250 to 0.05f, 400 to 0.18f, 550 to 0f, 1500 to 0f)
        val HABLA = arrayOf(0 to 0.35f, 110 to 0.9f, 210 to 0.5f, 340 to 1f, 450 to 0.55f, 600 to 0.85f, 720 to 0.4f, 900 to 0.35f)
        val RAPIDO = arrayOf(0 to 0f, 75 to 1f, 150 to 0.2f, 225 to 0.9f, 350 to 0f)
    }

    private val alHablar: (Boolean) -> Unit = { animar() }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES; contentDescription = "Foto de ULTRON" }

    /** 2 destellos rápidos (el cerebro acaba de despertar) y sigue normal */
    fun acelerar() { if (seVe && !Voz.hablando) tocar(RAPIDO, 0) { animar() } }

    /** Vuelve a leer la foto si la cambiaste */
    fun refrescar() {
        if (version == FotoUltron.version && foto != null) return
        version = FotoUltron.version
        foto = FotoUltron.foto(context)
        acomodar()
        invalidate()
    }

    private fun animar() { if (seVe) tocar(if (Voz.hablando) HABLA else REPOSO, ValueAnimator.INFINITE, null) }

    private fun tocar(puntos: Array<Pair<Int, Float>>, repetir: Int, alTerminar: (() -> Unit)?) {
        parar()
        val total = puntos.last().first
        val kf = puntos.map { (ms, v) -> Keyframe.ofFloat(ms / total.toFloat(), v) }.toTypedArray()
        val a = ObjectAnimator.ofPropertyValuesHolder(this, PropertyValuesHolder.ofKeyframe(BRILLO, *kf)).apply {
            duration = total.toLong(); interpolator = LinearInterpolator(); repeatCount = repetir
        }
        anim = a
        if (alTerminar != null) a.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(x: android.animation.Animator) { if (anim === a) { anim = null; alTerminar() } }
        })
        a.start()
    }

    private fun parar() { val a = anim; anim = null; a?.cancel(); brillo = 0f }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible == seVe) return
        seVe = isVisible
        if (isVisible) { refrescar(); Voz.oyente(alHablar); animar() } else { Voz.quitarOyente(alHablar); parar() }
    }

    // ================= Dibujo =================
    private var cx = 0f; private var cy = 0f; private var r = 0f

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { acomodar() }

    private fun acomodar() {
        cx = width / 2f; cy = height / 2f
        r = minOf(cx, cy) - 7 * dp
        val f = foto?.imagen ?: return
        if (r <= 0) return
        circulo.reset(); circulo.addCircle(cx, cy, r, Path.Direction.CW)
        pFoto.shader = BitmapShader(f, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(2 * r / f.width, 2 * r / f.height); postTranslate(cx - r, cy - r) })
        }
    }

    override fun onDraw(c: Canvas) {
        val f = foto ?: return
        if (r <= 0) return
        c.drawCircle(cx, cy, r, pFoto)
        f.ojo?.let { o ->
            c.save()
            c.clipPath(circulo)
            luz.pintar(c, cx - r + 2 * r * o.x, cy - r + 2 * r * o.y, 2 * r * o.largo, o.angulo, o.alto, brillo)
            c.restore()
        }
        // El aro acompaña al ojo (y si tu foto no tiene ojo rojo, es lo que brilla)
        val fuerte = if (f.ojo == null) brillo else brillo * 0.6f
        pAro.color = Color.argb((70 * fuerte).toInt(), 255, 30, 20)
        pAro.strokeWidth = 11 * dp
        c.drawCircle(cx, cy, r, pAro)
        pAro.color = Color.rgb((130 + 125 * fuerte).toInt(), (12 + 40 * fuerte).toInt(), (12 + 30 * fuerte).toInt())
        pAro.strokeWidth = 2 * dp
        c.drawCircle(cx, cy, r, pAro)
    }
}
