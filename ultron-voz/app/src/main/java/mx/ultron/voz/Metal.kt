package mx.ultron.voz

import android.app.Activity
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.RippleDrawable
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.Button
import android.widget.CompoundButton
import android.widget.TextView

/**
 * El metal de ULTRON: botones, tarjetas y barras con textura cepillada, brillo y sombra, no rojo plano.
 * Las texturas son las mismas del Modo Entrenador (assets/ritmo/fotos/metal-*.webp, hechas con graficos/texturas/metal.py).
 * Solo cambia cómo se ve: ningún botón cambia de lugar ni de función.
 */
object Metal {
    enum class Tipo(val archivo: String) { NEGRO("metal-negro"), ROJO("metal-rojo"), ACERO("metal-acero") }

    private val hechas = HashMap<Tipo, Bitmap?>()
    internal fun textura(a: AssetManager, t: Tipo): Bitmap? = hechas.getOrPut(t) { try { a.open("ritmo/fotos/${t.archivo}.webp").use { BitmapFactory.decodeStream(it) } } catch (_: Exception) { null } }

    private var puesto: android.app.Application? = null
    /** Cada pantalla de ULTRON que se abra, menos la de bloqueo, que tiene sus propias teclas */
    fun vestirTodo(c: android.content.Context) {
        val app = c.applicationContext as? android.app.Application ?: return
        if (puesto === app) return
        puesto = app
        app.registerActivityLifecycleCallbacks(object : android.app.Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: Activity) { if (a !is BloqueoActivity && a.window.decorView.getTag(R.id.vestida) == null) { a.window.decorView.setTag(R.id.vestida, true); vestir(a) } }
            override fun onActivityCreated(a: Activity, b: android.os.Bundle?) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: android.os.Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }

    /** Todos los botones de la pantalla. Se revisa solo: los que se agregan después (en el chat, en Ajustes) también. */
    fun vestir(a: Activity) {
        val raiz = a.window.decorView
        var ultima = 0L; var formado = false
        lateinit var pasa: Runnable
        pasa = Runnable { formado = false; ultima = SystemClock.uptimeMillis(); recorrer(raiz) }
        raiz.viewTreeObserver.addOnPreDrawListener(ViewTreeObserver.OnPreDrawListener {
            val falta = 150 - (SystemClock.uptimeMillis() - ultima)
            if (falta <= 0) pasa.run() else if (!formado) { formado = true; raiz.postDelayed(pasa, falta) }
            true
        })
    }

    private fun recorrer(v: View) {
        if (v is Button) { if (v !is CompoundButton) boton(v) }
        else if (v is ViewGroup) for (i in 0 until v.childCount) recorrer(v.getChildAt(i))
    }

    /** El color que traía dice de qué metal es */
    fun boton(b: Button) {
        val tinte = b.backgroundTintList?.defaultColor
        if (tinte == null && b.background !is RippleDrawable) return      // ya es de metal, o tiene su propio dibujo
        val c = tinte ?: Color.BLACK
        val r = Color.red(c); val g = Color.green(c); val z = Color.blue(c)
        val tipo = when { g > 70 && g > r -> Tipo.ACERO; r > 70 && r > g * 2 -> Tipo.ROJO; else -> Tipo.NEGRO }
        val i = b.paddingLeft; val u = b.paddingTop; val d = b.paddingRight; val f = b.paddingBottom
        b.backgroundTintList = null
        b.background = Placa(b.context.assets, tipo, b.resources.displayMetrics.density, tinte = if (tipo == Tipo.ACERO) c else 0, apagado = tipo == Tipo.ROJO && r < 120)
        b.setPadding(i, u, d, f)
        b.stateListAnimator = null
        b.setShadowLayer(3f, 0f, 2f, Color.BLACK)
    }

    /** Las barras de arriba y de abajo */
    fun barra(v: View, filoAbajo: Boolean) { v.background = Placa(v.context.assets, Tipo.NEGRO, v.resources.displayMetrics.density, barra = if (filoAbajo) 1 else 2).conPadding(v) }
    /** Donde se escribe: una ranura hundida */
    fun ranura(v: View) { val d = v.resources.displayMetrics.density; v.background = Placa(v.context.assets, Tipo.NEGRO, d, hundida = true); v.setPadding((14 * d).toInt(), (10 * d).toInt(), (14 * d).toInt(), (10 * d).toInt()) }
    private fun Placa.conPadding(v: View) = also { val i = v.paddingLeft; val u = v.paddingTop; val d = v.paddingRight; val f = v.paddingBottom; v.post { v.setPadding(i, u, d, f) } }

    /** Letras de acero rojo */
    fun letras(t: TextView) {
        fun pon() { val h = t.height.toFloat(); if (h > 0) { t.paint.shader = LinearGradient(0f, h * .2f, 0f, h * .8f, intArrayOf(Color.parseColor("#FFE0DC"), Color.parseColor("#FF4A40"), Color.parseColor("#B80A12"), Color.parseColor("#FF6A5E")), floatArrayOf(0f, .42f, .56f, 1f), Shader.TileMode.CLAMP); t.invalidate() } }
        t.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> pon() }
        pon()
        t.setShadowLayer(14f, 0f, 0f, Color.parseColor("#B0FF1F1F"))
    }
}

/** Una placa de metal cepillado con canto, brillo, sombra y, si es tarjeta, sus tornillos */
open class Placa(assets: AssetManager?, private var tipo: Metal.Tipo, private val dp: Float, private val tarjeta: Boolean = false, private val barra: Int = 0,
                 private val hundida: Boolean = false, tinte: Int = 0, private val apagado: Boolean = false) : Drawable() {
    protected var de: AssetManager? = assets
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val luz = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linea = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp }
    private val filtro = if (tinte != 0) PorterDuffColorFilter(tinte, PorterDuff.Mode.MULTIPLY) else null
    private val caja = RectF()
    private var picado = false
    private var prendido = true
    private var alfa = 255
    private var filo: LinearGradient? = null

    private val radio get() = when { barra > 0 -> 0f; tarjeta -> 10 * dp; else -> 8 * dp }

    override fun onBoundsChange(b: Rect) {
        if (barra > 0) caja.set(b) else if (tarjeta) caja.set(b.left + dp, b.top + dp, b.right - dp, b.bottom - 3 * dp)
        else caja.set(b.left + 2.5f * dp, b.top + 3 * dp, b.right - 2.5f * dp, b.bottom - 6 * dp)
        val m = de?.let { Metal.textura(it, tipo) }
        p.shader = m?.let { BitmapShader(it, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR).apply { setLocalMatrix(Matrix().apply { setScale(dp * .8f, dp * .8f); postTranslate(caja.left, caja.top) }) } }
        if (m == null) p.color = if (tipo == Metal.Tipo.ROJO) Color.parseColor("#A8121A") else Color.parseColor("#1B1A1E")
        val fuerte = !tarjeta && barra == 0 && !hundida
        luz.shader = when {
            hundida -> LinearGradient(0f, caja.top, 0f, caja.bottom, intArrayOf(0xE6000000.toInt(), 0xB0000000.toInt(), 0x90000000.toInt()), null, Shader.TileMode.CLAMP)
            fuerte -> LinearGradient(0f, caja.top, 0f, caja.bottom, intArrayOf(0x5CFFFFFF, 0x12FFFFFF, 0x14000000, 0x80000000.toInt()), floatArrayOf(0f, .36f, .6f, 1f), Shader.TileMode.CLAMP)
            else -> LinearGradient(0f, caja.top, 0f, caja.top + minOf(caja.height(), 160 * dp), intArrayOf(0x2CFFFFFF, 0x30000000, 0x88000000.toInt()), null, Shader.TileMode.CLAMP)
        }
        val alto = if (hundida) intArrayOf(0xFF000000.toInt(), 0xFF6E2A2E.toInt()) else if (tipo == Metal.Tipo.ROJO) intArrayOf(0xFFFFB3AA.toInt(), 0xFF5A060A.toInt()) else intArrayOf(0xFFA8A8B2.toInt(), 0xFF2A1416.toInt())
        filo = LinearGradient(0f, caja.top, 0f, caja.bottom, alto, null, Shader.TileMode.CLAMP)
    }

    override fun draw(c: Canvas) {
        val r = radio
        val baja = if (picado) 2 * dp else 0f
        c.save()
        if (barra == 0 && !hundida) {       // la sombra y el grueso de la placa
            luz.alpha = alfa
            val s = luz.shader; luz.shader = null
            luz.color = Color.argb(150 * alfa / 255, 0, 0, 0); c.drawRoundRect(caja.left - dp, caja.top + dp, caja.right + dp, caja.bottom + 5 * dp, r + dp, r + dp, luz)
            luz.color = if (tipo == Metal.Tipo.ROJO) Color.parseColor("#3A0508") else Color.parseColor("#0B0A0C"); c.drawRoundRect(caja.left, caja.top, caja.right, caja.bottom + 3 * dp, r, r, luz)
            luz.color = Color.BLACK; luz.shader = s
            c.translate(0f, baja)
        }
        p.colorFilter = filtro; p.alpha = alfa
        c.drawRoundRect(caja, r, r, p)
        luz.alpha = alfa
        c.drawRoundRect(caja, r, r, luz)
        if (picado || apagado || !prendido) { val s = luz.shader; luz.shader = null; luz.color = if (prendido) 0x55000000 else 0x99000000.toInt(); c.drawRoundRect(caja, r, r, luz); luz.color = Color.BLACK; luz.shader = s }
        linea.shader = filo; linea.alpha = alfa
        if (barra == 0) c.drawRoundRect(caja.left + dp / 2, caja.top + dp / 2, caja.right - dp / 2, caja.bottom - dp / 2, r, r, linea)
        else {      // el filo rojo
            val y = if (barra == 1) caja.bottom - dp else caja.top + dp
            linea.shader = null; linea.color = 0x55FF1F1F; linea.strokeWidth = 4 * dp; c.drawLine(caja.left, y, caja.right, y, linea)
            linea.color = Color.parseColor("#FF4238"); linea.strokeWidth = dp; c.drawLine(caja.left, y, caja.right, y, linea)
        }
        if (tarjeta) for (x in floatArrayOf(caja.left + 9 * dp, caja.right - 9 * dp)) for (y in floatArrayOf(caja.top + 9 * dp, caja.bottom - 9 * dp)) tornillo(c, x, y)
        c.restore()
    }

    private val tor = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun tornillo(c: Canvas, x: Float, y: Float) {
        tor.shader = RadialGradient(x - dp, y - dp, 4 * dp, intArrayOf(0xFFE2E2E8.toInt(), 0xFF6A6A72.toInt(), 0xFF141315.toInt()), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, 2.6f * dp, tor)
    }

    override fun isStateful() = barra == 0 && !tarjeta && !hundida
    override fun onStateChange(e: IntArray): Boolean {
        val a = android.R.attr.state_pressed in e; val b = !isStateful || android.R.attr.state_enabled in e
        if (a == picado && b == prendido) return false
        picado = a; prendido = b; invalidateSelf(); return true
    }
    override fun setAlpha(a: Int) { alfa = a; invalidateSelf() }
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** res/drawable/tarjeta.xml: el fondo de cada sección de Ajustes */
class PlacaTarjeta : Placa(null, Metal.Tipo.NEGRO, android.content.res.Resources.getSystem().displayMetrics.density, tarjeta = true) {
    override fun inflate(r: android.content.res.Resources, x: org.xmlpull.v1.XmlPullParser, a: android.util.AttributeSet, t: android.content.res.Resources.Theme?) { super.inflate(r, x, a, t); de = r.assets }
}
