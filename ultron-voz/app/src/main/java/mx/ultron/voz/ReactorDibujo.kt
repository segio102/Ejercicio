package mx.ultron.voz

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader

/** Un instante de la animación. glow: 1 = 100%, 1.2 = 120%. particulas: cuántas hay prendidas (0 a 12). */
class Cuadro(
    val palido: Float = 0f, val encendido: Float = 0f,
    val brillo: Float = 1f, val brilloPalido: Float = 1f,
    val escala: Float = 1f, val glow: Float = 0f,
    /** Anillo de luz que se expande con el latido (0..1). Negativo = no hay */
    val anillo: Float = -1f,
    val particulas: Float = 0f, val humo: Float = 0f, val chispa: Float = 0f, val ondas: Boolean = false)

/** Las 3 capas del widget: glow (atrás), reactor (en medio) y partículas (adelante). */
object ReactorDibujo {
    private const val LADO = 360
    private const val LADO_GLOW = 128     // chico a propósito: al estirarse queda borroso, que es lo que se quiere
    private const val LADO_PART = 256
    private const val BASE = 0.92f        // aire para que el latido (x1.08) no recorte los rayos
    private const val DISCO = 0.71f * BASE   // radio del disco, donde 1 es la orilla
    private val ROJO = Color.rgb(255, 24, 12)

    private var imgApagado: Bitmap? = null
    private var imgPalido: Bitmap? = null
    private var imgEncendido: Bitmap? = null
    private var bReactor: Bitmap? = null
    private var bGlow: Bitmap? = null
    private var bPart: Bitmap? = null

    private val foto = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val relleno = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linea = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }

    private fun imagen(c: Context, id: Int) = BitmapFactory.decodeResource(c.resources, id, BitmapFactory.Options().apply { inScaled = false })
    private fun nuevo(lado: Int) = Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888)
    private fun rojo(alfa: Float) = Color.argb((alfa.coerceIn(0f, 1f) * 255).toInt(), Color.red(ROJO), Color.green(ROJO), Color.blue(ROJO))

    // ================= Reactor =================
    fun reactor(c: Context, q: Cuadro): Bitmap {
        val a = imgApagado ?: imagen(c, R.drawable.reactor_apagado).also { imgApagado = it }
        val p = imgPalido ?: imagen(c, R.drawable.reactor_palido).also { imgPalido = it }
        val e = imgEncendido ?: imagen(c, R.drawable.reactor_encendido).also { imgEncendido = it }
        val b = bReactor ?: nuevo(LADO).also { bReactor = it }
        b.eraseColor(Color.TRANSPARENT)
        val cv = Canvas(b)
        val m = LADO / 2f
        val r = m * BASE * q.escala
        val donde = RectF(m - r, m - r, m + r, m + r)
        if (q.palido < 1f) pintar(cv, a, 1f, 1f, donde)
        // El pálido viene muy oscuro para un widget chiquito: se sube para que se note
        if (q.encendido < 1f) pintar(cv, p, q.palido, 1.9f * q.brilloPalido, donde)
        pintar(cv, e, q.encendido, q.brillo, donde)
        return b
    }

    private fun pintar(cv: Canvas, b: Bitmap, alfa: Float, brillo: Float, donde: RectF) {
        if (alfa <= 0.01f) return
        foto.alpha = (alfa * 255).toInt().coerceIn(0, 255)
        foto.colorFilter = if (brillo == 1f) null else ColorMatrixColorFilter(ColorMatrix().apply { setScale(brillo, brillo, brillo, 1f) })
        cv.drawBitmap(b, null as Rect?, donde, foto)
    }

    // ================= Glow, humo, reflejo en el piso y anillo =================
    fun glow(q: Cuadro, t: Long): Bitmap {
        val b = bGlow ?: nuevo(LADO_GLOW).also { bGlow = it }
        b.eraseColor(Color.TRANSPARENT)
        if (q.glow <= 0.005f && q.humo <= 0.005f) return b
        val cv = Canvas(b)
        val m = LADO_GLOW / 2f
        // Humo rojo tenue: 5 nubes que dan vueltas despacio (alpha 0.3)
        if (q.humo > 0f) for (k in 0 until 5) {
            val g = k * 1.257 + t / 5200.0 * (if (k % 2 == 0) 1 else -1)
            val x = m + (m * 0.62f * Math.cos(g)).toFloat()
            val y = m + (m * 0.55f * Math.sin(g * 1.1 + k)).toFloat()
            mancha(cv, x, y, m * (0.36f + 0.05f * Math.sin(t / 900.0 + k).toFloat()), 0.3f * q.humo, Color.rgb(170, 10, 8))
        }
        if (q.glow > 0f) {
            // Halo que sale por la orilla del disco
            val radio = m * (0.84f + 0.13f * q.glow.coerceAtMost(1.2f))
            val orilla = (m * DISCO * 0.9f / radio).coerceIn(0.1f, 0.9f)
            relleno.shader = RadialGradient(m, m, radio, intArrayOf(rojo(0.8f * q.glow), rojo(0.8f * q.glow), rojo(0.28f * q.glow), rojo(0f)),
                floatArrayOf(0f, orilla, orilla + (1 - orilla) * 0.45f, 1f), Shader.TileMode.CLAMP)
            relleno.alpha = 255
            cv.drawCircle(m, m, radio, relleno)
            // Reflejo rojo en el piso
            cv.save()
            cv.translate(m, m * 1.86f); cv.scale(1f, 0.16f)
            mancha(cv, 0f, 0f, m * 0.72f, 0.75f * q.glow, ROJO)
            cv.restore()
        }
        if (q.anillo >= 0f) {
            linea.color = rojo(0.75f * (1 - q.anillo) * q.glow.coerceAtMost(1f))
            linea.strokeWidth = 4f - 2.5f * q.anillo
            cv.drawCircle(m, m, m * (DISCO + (0.95f - DISCO) * q.anillo), linea)
        }
        return b
    }

    private fun mancha(cv: Canvas, x: Float, y: Float, r: Float, alfa: Float, color: Int) {
        val c0 = Color.argb((alfa.coerceIn(0f, 1f) * 255).toInt(), Color.red(color), Color.green(color), Color.blue(color))
        relleno.shader = RadialGradient(x, y, r, c0, c0 and 0x00FFFFFF, Shader.TileMode.CLAMP)
        relleno.alpha = 255
        cv.drawCircle(x, y, r, relleno)
    }

    // ================= Partículas, chispazo y ondas de voz =================
    fun particulas(q: Cuadro, t: Long): Bitmap {
        val b = bPart ?: nuevo(LADO_PART).also { bPart = it }
        b.eraseColor(Color.TRANSPARENT)
        val cv = Canvas(b)
        val m = LADO_PART / 2f
        relleno.shader = null
        for (k in 0 until 12) {
            val prendida = (q.particulas - k).coerceIn(0f, 1f)   // la última se va desvaneciendo
            if (prendida <= 0f) continue
            val s = (k * 0.618f) % 1f                             // cada una con su lugar, tamaño y velocidad
            val av = ((t / (4200f + 2600f * s)) + s) % 1f         // sube despacio
            val x = m + m * (0.88f * (2 * ((k * 0.381f + 0.13f) % 1f) - 1)) + 6f * Math.sin(t / 700.0 + k).toFloat()
            val y = LADO_PART * (0.96f - 0.9f * av)
            val alfa = prendida * Math.sin(Math.PI * av).toFloat() * (0.6f + 0.4f * Math.sin(t / 160.0 + k * 2).toFloat().coerceAtLeast(0f))
            val r = 1.6f + 1.8f * s
            relleno.color = rojo(0.35f * alfa); cv.drawCircle(x, y, r * 2.6f, relleno)
            relleno.color = Color.argb((alfa * 255).toInt().coerceIn(0, 255), 255, 110, 80); cv.drawCircle(x, y, r, relleno)
        }
        // Chispazo al encender: rayitos que salen disparados
        if (q.chispa > 0f) for (k in 0 until 16) {
            val g = k * 2 * Math.PI / 16 + (k % 3) * 0.12
            val r1 = m * (0.8f + 0.18f * (1 - q.chispa)); val r2 = (r1 - m * 0.13f * q.chispa * (1f + (k % 4) * 0.4f)).coerceAtLeast(m * DISCO * 1.04f)
            linea.color = Color.argb((q.chispa * 255).toInt(), 255, 150, 120)
            linea.strokeWidth = 1.2f + 1.8f * q.chispa
            cv.drawLine(m + (r2 * Math.cos(g)).toFloat(), m + (r2 * Math.sin(g)).toFloat(), m + (r1 * Math.cos(g)).toFloat(), m + (r1 * Math.sin(g)).toFloat(), linea)
        }
        // ULTRON habla: 3 círculos que salen del reactor, se expanden y se borran
        if (q.ondas) for (k in 0 until 3) {
            val av = (t / 1100f + k / 3f) % 1f
            linea.color = Color.argb((235 * (1 - av)).toInt(), 255, 70, 50)
            linea.strokeWidth = 4f - 2.5f * av
            cv.drawCircle(m, m, m * (0.3f + 0.67f * av), linea)
        }
        return b
    }
}
