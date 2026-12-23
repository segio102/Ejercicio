package mx.ultron.voz

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.PowerManager
import android.os.SystemClock
import android.util.AttributeSet
import android.widget.FrameLayout
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * El fondo del chat: circuitos rojos con pulsos de energía que los recorren, luces que parpadean, anillos que giran, código que cae y una línea de escaneo.
 * Es el contenedor de la pantalla, no una vista más: Hogar busca sus lugares por posición.
 * No se aplasta ni brinca cuando sale el teclado: se mide con la pantalla. Solo se mueve mientras se ve, y se queda quieto con el ahorro de batería.
 */
class FondoVivo @JvmOverloads constructor(c: Context, at: AttributeSet? = null) : FrameLayout(c, at) {
    private class Pulso(var ruta: Int, var sale: Long, var alReves: Boolean)

    private val img: Bitmap? by lazy { BitmapFactory.decodeResource(resources, R.drawable.fondo_chat) }
    private val rutas = ArrayList<PathMeasure>()
    private var luces = FloatArray(0)
    private var anillos = FloatArray(0)
    private val pulsos = ArrayList<Pulso>()
    private val azar = Random(7)

    private val foto = Paint(Paint.FILTER_BITMAP_FLAG)
    private val linea = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val punto = Paint(Paint.ANTI_ALIAS_FLAG)
    private val letra = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 15f; typeface = Typeface.MONOSPACE }
    private val barrido = Paint().apply { shader = LinearGradient(0f, 0f, 0f, FRANJA, intArrayOf(0x00FF1A1A, 0x2EFF1A1A, 0x8CFF5A4A.toInt()), floatArrayOf(0f, 0.93f, 1f), Shader.TileMode.CLAMP) }
    private val tramo = Path()
    private val caja = RectF()
    private val cola = FloatArray(2)
    private var alto = 0
    private var vivo = false

    init {
        setWillNotDraw(false)
        fun pares(l: String) = l.drop(2).split(' ').map { x -> x.split(',').map { it.toFloat() } }
        for (l in resources.openRawResource(R.raw.circuitos).bufferedReader().readLines()) when (l.firstOrNull()) {
            'p' -> PathMeasure(Path().apply { pares(l).forEachIndexed { i, q -> if (i == 0) moveTo(q[0], q[1]) else lineTo(q[0], q[1]) } }, false).let { if (it.length > 90) rutas.add(it) }
            'l' -> luces = pares(l).flatten().toFloatArray()
            'a' -> anillos = pares(l).flatten().toFloatArray()
        }
        if (rutas.isNotEmpty()) repeat(PULSOS) { pulsos.add(Pulso(azar.nextInt(rutas.size), -azar.nextLong(2500), azar.nextBoolean())) }
    }

    private fun revisar() {
        val ahorro = context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
        vivo = isAttachedToWindow && windowVisibility == VISIBLE && !ahorro && ValueAnimator.areAnimatorsEnabled()
        invalidate()
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); revisar() }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); vivo = false }
    override fun onWindowVisibilityChanged(v: Int) { super.onWindowVisibilityChanged(v); revisar() }

    override fun onDraw(c: Canvas) {
        val b = img ?: return c.drawColor(Color.BLACK)
        alto = max(alto, height)      // con el teclado abierto sigue contando la pantalla completa
        val e = max(width / b.width.toFloat(), alto / b.height.toFloat())
        c.save()
        c.translate((width - b.width * e) / 2, 0f); c.scale(e, e)
        c.drawBitmap(b, 0f, 0f, foto)
        if (vivo) {
            val t = SystemClock.uptimeMillis()
            verLuces(c, t); verCodigo(c, t); verAnillos(c, t); verPulsos(c, t)
            // Línea de escaneo
            val y = (t % 6500) / 6500f * (b.height + 2 * FRANJA) - FRANJA
            c.translate(0f, y); c.drawRect(0f, 0f, b.width.toFloat(), FRANJA, barrido)
            postInvalidateDelayed(CADA)
        }
        c.restore()
    }

    /** Un cometa de luz que corre por el circuito y, al llegar, prende el nodo */
    private fun verPulsos(c: Canvas, t: Long) {
        for (q in pulsos) {
            if (q.sale <= 0) q.sale += t
            val m = rutas[q.ruta]; val va = (t - q.sale) * VELOCIDAD
            if (va < 0) continue
            if (va < m.length + COLA) {
                for (k in 0..3) {
                    val fin = min(va, m.length); val ini = max(0f, va - COLA * (4 - k) / 4f)
                    if (fin <= ini) continue
                    tramo.rewind()
                    if (q.alReves) m.getSegment(m.length - fin, m.length - ini, tramo, true) else m.getSegment(ini, fin, tramo, true)
                    linea.color = BRILLO[k]; linea.strokeWidth = GRUESO[k]
                    c.drawPath(tramo, linea)
                }
            }
            val pasado = va - m.length
            if (pasado > 0) {
                val f = pasado / DESTELLO
                if (f >= 1) { q.ruta = azar.nextInt(rutas.size); q.sale = t + azar.nextLong(900); q.alReves = azar.nextBoolean(); continue }
                m.getPosTan(if (q.alReves) 0f else m.length, cola, null)
                linea.color = Color.argb(((1 - f) * 230).toInt(), 255, 90, 70); linea.strokeWidth = 2.5f
                c.drawCircle(cola[0], cola[1], 5 + 24 * f, linea)
                punto.color = Color.argb(((1 - f) * 255).toInt(), 255, 225, 215)
                c.drawCircle(cola[0], cola[1], 5.5f, punto)
            }
        }
    }

    private fun verLuces(c: Canvas, t: Long) {
        for (i in 0 until luces.size / 2) {
            val z = revuelve(i, (t + i * 53L) / 260)
            if (z % 4 != 0) continue
            punto.color = if (z % 8 == 0) 0xFFFFE6DE.toInt() else 0xFF2A0004.toInt()
            c.drawCircle(luces[2 * i], luces[2 * i + 1], 4.6f, punto)
        }
    }

    private fun verAnillos(c: Canvas, t: Long) {
        for (i in 0 until anillos.size / 3) {
            val x = anillos[3 * i]; val y = anillos[3 * i + 1]; val r = anillos[3 * i + 2]
            val g = (t % 14400) * 0.025f * if (i % 2 == 0) 1 else -1
            linea.strokeWidth = 4f; linea.color = 0xFFFF2A20.toInt()
            caja.set(x - r * .82f, y - r * .82f, x + r * .82f, y + r * .82f)
            for (k in 0..2) c.drawArc(caja, g + k * 120, 62f, false, linea)
            linea.strokeWidth = 2f; linea.color = 0xFFFF9A88.toInt()
            caja.set(x - r * .48f, y - r * .48f, x + r * .48f, y + r * .48f)
            for (k in 0..1) c.drawArc(caja, -g * 2 + k * 180, 95f, false, linea)
            val late = 0.5f + 0.5f * sin(t / 420f + i)
            punto.color = Color.argb((90 + 165 * late).toInt(), 255, 60, 45)
            c.drawCircle(x, y, 5 + 3 * late, punto)
        }
    }

    /** Ceros y unos que caen */
    private fun verCodigo(c: Canvas, t: Long) {
        for ((i, x) in COLUMNAS.withIndex()) {
            val cabeza = ((t * (0.055f + i * 0.009f) + i * 613) % 2100f) / RENGLON
            val n = cabeza.toInt()
            for (k in 0 until LARGO) {
                val y = (n - k) * RENGLON
                if (y < 0) break
                letra.color = if (k == 0) 0xFFFFE0D8.toInt() else Color.argb(210 - k * 200 / LARGO, 255, 50, 40)
                c.drawText(if (revuelve(n - k, i + if (k < 3) t / 140 else 0L) % 2 == 0) "0" else "1", x, y, letra)
            }
        }
    }

    private fun revuelve(a: Int, b: Long): Int { var z = a * 73856093L xor b * 19349663L; z = z xor (z shr 13); return ((z * 1274126177L) ushr 16 and 0x7FFFFFFF).toInt() }

    private companion object {
        const val CADA = 33L           // unas 30 veces por segundo
        const val PULSOS = 11
        const val VELOCIDAD = 0.30f
        const val COLA = 130f
        const val DESTELLO = 170f
        const val FRANJA = 150f
        const val RENGLON = 19f
        const val LARGO = 14
        val COLUMNAS = floatArrayOf(66f, 272f, 420f, 574f, 684f)
        /** De la cola a la punta */
        val BRILLO = intArrayOf(0x50FF2010, 0x80FF3A28.toInt(), 0xC0FF8A78.toInt(), 0xFFFFF4F0.toInt())
        val GRUESO = floatArrayOf(11f, 9f, 6f, 4f)
    }
}

/**
 * El globo del chat: negro, con orilla de neón rojo. El pico va a la izquierda en lo tuyo y a la derecha en lo de ULTRON.
 * Va por capas, de afuera para adentro. Sin desenfoque: así se ve igual en cualquier cel y no traba el chat.
 */
class Globo(private val mio: Boolean, private val dp: Float) : Drawable() {
    private class Capa(val e: Float, val color: Int)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND }
    private val pico = Path()
    private val r = RectF()

    /** Lo que ocupa la orilla a cada lado, y el pico del suyo */
    override fun getPadding(q: Rect): Boolean {
        val lado = ((ORILLA + 16) * dp).toInt(); val alto = ((ORILLA + 9) * dp).toInt(); val conPico = lado + (PICO * dp).toInt()
        q.set(if (mio) conPico else lado, alto, if (mio) lado else conPico, alto)
        return true
    }

    override fun draw(c: Canvas) {
        val b = bounds
        val izq = b.left + (ORILLA + if (mio) PICO else 0f) * dp; val der = b.right - (ORILLA + if (mio) 0f else PICO) * dp
        val arr = b.top + ORILLA * dp; val aba = b.bottom - ORILLA * dp
        val radio = min((aba - arr) / 2, 30 * dp)
        // El pico sale de la parte recta, tirando para abajo como en el dibujo
        val y = min(arr + (aba - arr) * 0.58f, aba - radio * 0.75f); val medio = min(8 * dp, (aba - arr) * 0.17f)
        for (k in CAPAS) {
            val e = k.e * dp
            p.color = k.color
            r.set(izq - e, arr - e, der + e, aba + e)
            c.drawRoundRect(r, max(0f, radio + e), max(0f, radio + e), p)
            punta(c, if (mio) izq else der, if (mio) -1 else 1, y, medio, e)
        }
    }

    /** El pico, más grande o más chico según la capa. Hacia adentro la punta se encoge más que los lados. */
    private fun punta(c: Canvas, x: Float, lado: Int, y: Float, medio: Float, e: Float) {
        val largo = PICO * dp + (if (e < 0) e * 2.2f else 0f); val m = medio + min(0f, e)
        if (largo <= 0 || m <= 0) return
        val dentro = 14 * dp      // empieza dentro del globo, para que no se vea la unión
        pico.rewind()
        pico.moveTo(x - lado * dentro, y - m * (1 + dentro / (PICO * dp)))
        pico.lineTo(x + lado * largo, y + medio * 0.6f)
        pico.lineTo(x - lado * dentro, y + m * (1 + dentro / (PICO * dp)))
        pico.close()
        if (e > 0) { p.style = Paint.Style.FILL_AND_STROKE; p.strokeWidth = 2 * e }
        c.drawPath(pico, p)
        p.style = Paint.Style.FILL
    }

    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Android ya no lo usa") override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object {
        const val ORILLA = 6f
        const val PICO = 18f
        /** Negro, rojo, la línea blanca, rojo otra vez, y de ahí se va apagando hasta el negro */
        val CAPAS = listOf(5.5f to "#000000", 2.6f to "#C00000", 1.8f to "#FF0000", 0.6f to "#FFFFFF", -0.7f to "#FF0000", -1.6f to "#D60000", -2.4f to "#A80000", -3.2f to "#7E0000",
            -4f to "#560000", -4.8f to "#340000", -5.6f to "#180000", -6.5f to "#000000").map { Capa(it.first, Color.parseColor(it.second)) }
    }
}
