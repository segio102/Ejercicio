package mx.ultron.voz

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.SystemClock
import android.util.FloatProperty
import android.view.View
import java.util.Random
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * La entrada de ULTRON, dibujada con Canvas (sin video):
 *   0 a 1 s  anillos dorados que giran y se cierran
 *   1 a 2 s  una llamita que se abre en loto de fuego de 6 pétalos y explota
 *   2 a 3 s  sale ULTRON con el ojo encendido, su nombre, y un flash rojo
 *
 * Con [esperando] solo es el loto en llamas, abriendo y cerrando mientras se ve ("Generando tu video, jefe... 🔥").
 */
class EntradaView(ctx: Context, private val esperando: Boolean = false) : View(ctx) {
    companion object {
        const val DURA = 3f
        val SEGUNDO = object : FloatProperty<EntradaView>("segundo") {
            override fun get(v: EntradaView) = v.t
            override fun setValue(v: EntradaView, x: Float) { v.t = x; v.reloj = x; v.invalidate() }
        }
        private const val ORO = 0xFFFFD700.toInt()
        private const val NARANJA = 0xFFFFA500.toInt()
        /** Dónde está el ojo en ultron_entrada.webp */
        private val OJO = Ojo(0.56f, 0.438f, 0.16f, 30f, 0.42f)
    }

    private var t = 0f
    /** Lo que mueve las llamas y las chispas. En la entrada es igual a [t]; esperando, sigue corriendo. */
    private var reloj = 0f
    private var cx = 0f; private var cy = 0f; private var u = 0f
    private val suma = PorterDuffXfermode(PorterDuff.Mode.ADD)
    private val m = Matrix()
    private val caja = RectF()

    /** Qué tanto va de [a] a [b] segundos: 0 a 1 */
    private fun va(a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
    private fun suave(x: Float) = x * x * (3 - 2 * x)
    private fun frena(x: Float) = 1 - (1 - x).pow(3)
    private fun alfa(x: Float) = (x.coerceIn(0f, 1f) * 255).toInt()

    // ================= Pinceles =================
    private val pFondo = Paint()
    /** Una luz redonda que se apaga poco a poco, sin que se note dónde acaba */
    private fun luz(centro: Int, medio: Int, orilla: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        fun con(color: Int, a: Int) = (color and 0xFFFFFF) or (a shl 24)
        shader = RadialGradient(0f, 0f, 1f, intArrayOf(centro, con(medio, 215), con(medio, 105), con(orilla, 38), con(orilla, 0)),
            floatArrayOf(0f, 0.16f, 0.36f, 0.66f, 1f), Shader.TileMode.CLAMP)
        xfermode = suma
    }
    private val pBrasa = luz(0x90B84808.toInt(), 0x903405, 0x701000)
    private val pNucleo = luz(0xFFFFFFF0.toInt(), 0xFFD860, 0xFF6A08)
    private val pChispa = luz(0xFFFFFFE8.toInt(), 0xFFBC38, 0xFF6000)
    private val pBrasita = luz(0xFFFFE0C8.toInt(), 0xFF3818, 0xC01000)
    private fun linea() = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; xfermode = suma }

    private fun mancha(c: Canvas, p: Paint, x: Float, y: Float, r: Float, a: Float, alto: Float = 1f) {
        if (a <= 0.005f || r <= 0) return
        p.alpha = alfa(a)
        c.save(); c.translate(x, y); c.scale(r, r * alto)
        c.drawCircle(0f, 0f, 1f, p)
        c.restore()
    }

    // ================= 0 a 1 s: anillos =================
    /** Cada órbita: tamaño, qué tan aplastada, inclinación, sentido, velocidad */
    private class Anillo(val tam: Float, val plano: Float, val inclina: Float, val gira: Float, val vel: Float)
    private val anillos = arrayOf(
        Anillo(1.75f, 0.42f, -28f, 1f, 1.0f),
        Anillo(1.50f, 0.95f, 12f, -1f, 0.75f),
        Anillo(1.28f, 0.34f, 38f, -1f, 1.35f),
        Anillo(1.05f, 0.62f, 80f, 1f, 1.6f),
        Anillo(0.80f, 0.90f, -55f, -1f, 2.0f),
    )
    // Una cabeza que brilla y una cola que se apaga
    private val barrido = SweepGradient(0f, 0f,
        intArrayOf(0x30FFA500, 0x60FFA500, 0xCCFFB820.toInt(), ORO, 0xFFFFFBE0.toInt(), 0x30FFA500),
        floatArrayOf(0f, 0.4f, 0.72f, 0.9f, 0.985f, 1f))
    private val pAnillo = linea().apply { shader = barrido }

    private fun pintarAnillos(c: Canvas) {
        if (t >= 1.06f) return
        val entra = va(0f, 0.18f)
        for ((i, a) in anillos.withIndex()) {
            val k = va(0.02f * i, 0.92f + 0.03f * i)
            val rx = u * a.tam * (1 - k.pow(2.3f)) * (1.12f - 0.12f * entra)
            if (rx < 3) continue
            val ry = rx * a.plano
            // Cada vez más rápido
            val giro = a.gira * a.vel * (110 * t + 330 * t * t * t)
            c.save()
            c.translate(cx, cy)
            c.rotate(a.inclina + giro * 0.45f)
            val cabeza = if (a.gira > 0) giro else -giro
            if (a.gira < 0) c.scale(1f, -1f)
            m.setRotate(cabeza); barrido.setLocalMatrix(m); pAnillo.shader = barrido
            caja.set(-rx, -ry, rx, ry)
            pAnillo.alpha = alfa(entra * 0.22f); pAnillo.strokeWidth = u * 0.028f; c.drawOval(caja, pAnillo)
            pAnillo.alpha = alfa(entra); pAnillo.strokeWidth = u * 0.0065f; c.drawOval(caja, pAnillo)
            // El brillito en la cabeza
            val f = Math.toRadians(cabeza + 0.98 * 360)
            val co = cos(f).toFloat(); val se = sin(f).toFloat()
            val r = rx * ry / hypot(ry * co, rx * se)
            mancha(c, pChispa, r * co, r * se, u * (0.075f + 0.05f * k), entra)
            for (g in 0..1) { c.save(); c.translate(r * co, r * se); c.rotate(45f + 90 * g + giro); mancha(c, pChispa, 0f, 0f, u * 0.13f, entra * 0.8f, 0.05f); c.restore() }
            c.restore()
        }
    }

    // Arcos finos en remolino, como los del loto en llamas
    private val arco = Path().apply {
        val n = 46
        for (i in 0..n) {
            val k = i / n.toFloat()
            val r = 0.10f + 1.75f * k.pow(1.25f)
            val f = -0.2f + 2.75f * k.pow(0.72f)
            if (i == 0) moveTo(r * cos(f), r * sin(f)) else lineTo(r * cos(f), r * sin(f))
        }
    }
    private val pArco = linea().apply {
        shader = RadialGradient(0f, 0f, 1.85f, intArrayOf(0x00FFA500, 0xAAFFC040.toInt(), 0xFFFFE9A0.toInt(), 0x99E09020.toInt(), 0x00A05000),
            floatArrayOf(0.05f, 0.2f, 0.42f, 0.72f, 1f), Shader.TileMode.CLAMP)
    }
    private val arcos = floatArrayOf(0f, 14f, 71f, 128f, 141f, 199f, 251f, 262f, 316f)

    private fun pintarRemolino(c: Canvas) {
        val a = suave(va(0.25f, 0.95f)) * (1 - va(1.95f, 2.3f))
        if (a <= 0) return
        val s = u * (1.35f - 0.35f * frena(va(0.25f, 1.2f)) + 0.9f * va(1.9f, 2.3f))
        c.save()
        c.translate(cx, cy); c.rotate(if (esperando) -38 * reloj else -35 * t - 40 * t * t); c.scale(s, s)
        for ((i, g) in arcos.withIndex()) {
            c.save(); c.rotate(g)
            val k = 0.86f + 0.14f * (i % 3) / 2f
            c.scale(k, k)
            pArco.strokeWidth = (if (i % 2 == 0) 0.0085f else 0.005f)
            pArco.alpha = alfa(a * (if (i % 2 == 0) 0.8f else 0.5f))
            c.drawPath(arco, pArco)
            c.restore()
        }
        c.restore()
    }

    // ================= 1 a 2 s: loto en llamas =================
    /** Un pétalo de 1 de alto, parado en (0,0), con la punta doblada como lengua de fuego */
    private val hoja = Path().apply {
        moveTo(0f, 0f)
        cubicTo(0.30f, -0.06f, 0.60f, -0.34f, 0.47f, -0.62f)
        cubicTo(0.40f, -0.78f, 0.17f, -0.84f, 0.15f, -1f)
        cubicTo(0.02f, -0.92f, -0.30f, -0.86f, -0.44f, -0.62f)
        cubicTo(-0.60f, -0.34f, -0.30f, -0.06f, 0f, 0f)
        close()
    }
    private val nervio = Path().apply {
        moveTo(0f, -0.08f); quadTo(0.02f, -0.55f, 0.13f, -0.92f)
        moveTo(0.02f, -0.12f); quadTo(0.32f, -0.38f, 0.25f, -0.76f)
        moveTo(-0.02f, -0.12f); quadTo(-0.34f, -0.38f, -0.17f, -0.80f)
        moveTo(0.01f, -0.30f); quadTo(0.17f, -0.45f, 0.12f, -0.66f)
        moveTo(0f, -0.34f); quadTo(-0.18f, -0.50f, -0.10f, -0.70f)
    }
    /** Lengua de fuego: delgada y con la punta de lado */
    private val lengua = Path().apply {
        moveTo(0f, 0f)
        cubicTo(0.42f, -0.10f, 0.34f, -0.48f, 0.14f, -0.66f)
        cubicTo(0.06f, -0.76f, 0.14f, -0.90f, 0.20f, -1f)
        cubicTo(-0.04f, -0.92f, -0.12f, -0.74f, -0.16f, -0.62f)
        cubicTo(-0.36f, -0.44f, -0.40f, -0.10f, 0f, 0f)
        close()
    }
    private fun fuego(vararg colores: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, 0f, 0f, -1f, colores, null, Shader.TileMode.CLAMP)
    }
    private val pHoja = fuego(0xFFFFF2B0.toInt(), 0xF0FFB020.toInt(), 0xD8E85A06.toInt(), 0xC0A02404.toInt(), 0xD0E87010.toInt())
    private val pDentro = fuego(0xFFFFFFE0.toInt(), 0xCCFFD040.toInt(), 0x66FF8A10, 0x00FF5000).apply { xfermode = suma }
    private val pLlama = fuego(0xFFFFFFD8.toInt(), 0xEEFFC830.toInt(), 0xAAFF7A08.toInt(), 0x00E02000).apply { xfermode = suma }
    private val orilla = LinearGradient(0f, 0f, 0f, -1f, intArrayOf(0xFFFFFFE0.toInt(), 0xFFFFD850.toInt(), 0xFFFF9A20.toInt(), 0xFFFFD050.toInt()), null, Shader.TileMode.CLAMP)
    private val pOrilla = linea().apply { shader = orilla }
    private val trazo = Path()
    private val m2 = Matrix()

    private fun pintarPetalo(c: Canvas, giro: Float, largo: Float, ancho: Float, a: Float, i: Int) {
        val baila = sin(reloj * 17f + i * 1.9f) * 0.05f
        val lado = if (giro < 0) -1f else 1f             // la punta siempre se dobla hacia afuera
        c.save()
        c.translate(cx, cy + u * 0.16f); c.rotate(giro + baila * 40)
        m.setScale(ancho * lado, largo); m.postSkew(baila, 0f)
        c.save(); c.concat(m)
        pHoja.alpha = alfa(a); c.drawPath(hoja, pHoja)
        c.scale(0.60f, 0.84f); pDentro.alpha = alfa(a * 0.75f); c.drawPath(hoja, pDentro)
        c.restore()
        // Orilla y venas encendidas, parpadeando como brasa
        val arde = 0.75f + 0.25f * sin(reloj * 31f + i * 2.3f)
        m2.setScale(1f, largo); orilla.setLocalMatrix(m2); pOrilla.shader = orilla
        hoja.transform(m, trazo)
        pOrilla.alpha = alfa(a * 0.22f); pOrilla.strokeWidth = u * 0.034f; c.drawPath(trazo, pOrilla)
        pOrilla.alpha = alfa(a * arde); pOrilla.strokeWidth = u * 0.0065f; c.drawPath(trazo, pOrilla)
        nervio.transform(m, trazo)
        pOrilla.alpha = alfa(a * 0.16f); pOrilla.strokeWidth = u * 0.018f; c.drawPath(trazo, pOrilla)
        pOrilla.alpha = alfa(a * 0.55f * arde); pOrilla.strokeWidth = u * 0.004f; c.drawPath(trazo, pOrilla)
        c.restore()
    }

    private val abiertos = floatArrayOf(-86f, 86f, -53f, 53f, -18f, 18f)

    private fun pintarLoto(c: Canvas) {
        if (t < 0.98f || t > 2.3f) return
        val nace = frena(va(1f, 1.4f))
        val crece = suave(va(1.05f, 1.85f))
        val abre = suave(va(1.32f, 1.88f))
        val sale = 1 - va(1.96f, 2.18f)
        val explota = va(1.9f, 2.2f)
        val tiembla = 1 + 0.05f * sin(reloj * 41f)

        // Luz detrás
        mancha(c, pNucleo, cx, cy + u * 0.04f, u * (0.10f + 0.75f * crece) * tiembla, 0.55f * nace * sale)

        // Cerrada parece llamita; al abrirse, los 6 pétalos caen hacia los lados
        val largo = u * (0.12f + 0.22f * nace + 0.52f * crece + 0.7f * explota)
        val ancho = largo * (0.42f + 0.32f * abre)
        val seVe = nace * sale
        for ((i, g) in abiertos.withIndex())
            pintarPetalo(c, g * (0.10f + 0.90f * abre), largo * (if (i < 2) 0.94f else if (i < 4) 1f else 1.06f), ancho, seVe, i)

        // Las llamas: una en medio y lenguas que se escapan entre los pétalos
        c.save()
        c.translate(cx, cy + u * 0.18f)
        for (j in 0..8) {
            val orden = (j - 4) / 4f
            val vive = 0.5f + 0.5f * sin(reloj * (13f + j * 1.7f) + j * 2.4f)
            val h = largo * (1.10f - 0.42f * orden * orden) * (0.72f + 0.38f * vive)
            c.save()
            c.rotate(orden * (8f + 66f * abre) + 6f * sin(reloj * 15f + j * 2.4f))
            val lado = if (j % 2 == 0) 1f else -1f
            c.scale(h * lado * (0.34f - 0.10f * kotlin.math.abs(orden)), h)
            pLlama.alpha = alfa(seVe * (0.35f + 0.35f * vive) * (1f - 0.45f * kotlin.math.abs(orden))); c.drawPath(lengua, pLlama)
            c.restore()
        }
        c.restore()

        // El corazón: brillo fuerte
        mancha(c, pNucleo, cx, cy + u * 0.06f, u * (0.09f + 0.36f * abre) * tiembla, nace * sale)
    }

    // ================= Chispas =================
    private class Chispa(val nace: Float, val vive: Float, val x: Float, val vx: Float, val vy: Float, val r: Float, val fase: Float)
    private val chispas = Random(6).let { z ->
        Array(110) {
            Chispa(1.0f + 1.75f * z.nextFloat(), 0.55f + 0.7f * z.nextFloat(), z.nextGaussian().toFloat() * 0.20f,
                z.nextGaussian().toFloat() * 0.38f, 0.55f + 1.35f * z.nextFloat(), 0.012f + 0.030f * z.nextFloat().pow(2), z.nextFloat() * 6.28f)
        }
    }
    /** Pedazos que salen volando cuando explota */
    private class Pedazo(val giro: Float, val vel: Float, val tam: Float, val vuelta: Float)
    private val pedazos = Random(14).let { z -> Array(14) { Pedazo(it * 25.7f + z.nextFloat() * 18, 0.9f + 1.2f * z.nextFloat(), 0.07f + 0.09f * z.nextFloat(), 200 * z.nextFloat() - 100) } }

    private fun pintarChispas(c: Canvas) {
        for (s in chispas) {
            var v = reloj - s.nace
            if (esperando && v > 0) v %= s.vive + 0.9f          // vuelve a salir
            if (v < 0 || v > s.vive) continue
            val k = v / s.vive
            val x = cx + u * (s.x + s.vx * v + 0.05f * sin(v * 9 + s.fase))
            val y = cy + u * (0.12f - s.vy * v * (1 + 0.5f * k))
            mancha(c, if (s.nace > 2.05f && !esperando) pBrasita else pChispa, x, y, u * s.r * (1.2f - 0.7f * k), (1 - k) * minOf(1f, v * 14))
        }
        val e = va(1.93f, 2.6f)
        if (e <= 0f || e >= 1f) return
        for (p in pedazos) {
            c.save()
            c.translate(cx, cy); c.rotate(p.giro); c.translate(0f, -u * (0.25f + p.vel * frena(e))); c.rotate(p.vuelta * e)
            val r = u * p.tam * (1 - 0.4f * e)
            c.scale(r * 0.6f, r)
            pHoja.alpha = alfa((1 - e) * 1.2f); c.drawPath(hoja, pHoja)
            pDentro.alpha = alfa(1 - e); c.drawPath(hoja, pDentro)
            c.restore()
        }
    }

    // ================= La explosión de luz =================
    private val pOnda = linea()
    private fun pintarExplosion(c: Canvas) {
        val sube = va(1.84f, 2.02f); val baja = va(2.03f, 2.36f)
        val f = sube * sube * (1 - suave(baja))
        mancha(c, pNucleo, cx, cy, u * (0.5f + 2.3f * sube + 0.6f * baja), f)
        val o = va(1.98f, 2.42f)
        if (o > 0f && o < 1f) {
            pOnda.color = ORO
            for (k in 0..1) {
                val r = u * (0.25f + (2.2f - 0.5f * k) * frena(o))
                pOnda.alpha = alfa((1 - o) * 0.30f); pOnda.strokeWidth = u * 0.07f * (1 - o); c.drawCircle(cx, cy, r, pOnda)
                pOnda.alpha = alfa((1 - o) * 0.9f); pOnda.strokeWidth = u * 0.012f; c.drawCircle(cx, cy, r, pOnda)
            }
        }
    }

    // ================= 2 a 3 s: ULTRON =================
    private val ultron by lazy { BitmapFactory.decodeResource(resources, R.drawable.ultron_entrada) }
    // Se suma a la luz: el negro de la foto no tapa nada y no se ve su orilla
    private val pUltron = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { xfermode = suma }
    private val brillo = BrilloOjo()
    private var fotoW = 0f; private var fotoH = 0f; private var fotoY = 0f

    private fun pintarUltron(c: Canvas) {
        val a = suave(va(2f, 2.35f))
        if (a <= 0f) return
        val s = 0.5f + 0.5f * frena(va(2f, 2.6f))
        val w = fotoW * s; val h = fotoH * s
        caja.set(cx - w / 2, fotoY - h / 2, cx + w / 2, fotoY + h / 2)
        pUltron.alpha = alfa(a); c.drawBitmap(ultron, null, caja, pUltron)
        // El ojo prende fuerte de golpe y se queda ardiendo
        val f = va(2.12f, 2.34f) * (1 - 0.32f * va(2.4f, 2.7f)) + 0.12f * sin(reloj * 26f) * va(2.4f, 2.6f)
        brillo.pintar(c, caja.left + w * OJO.x, caja.top + h * OJO.y, w * OJO.largo, OJO.angulo, OJO.alto, f)
    }

    private val pNombre = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-black", Typeface.BOLD); textAlign = Paint.Align.CENTER; letterSpacing = 0.12f }
    private val pBorde = Paint(pNombre).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; color = 0xFFD50000.toInt() }
    private val pChico = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); textAlign = Paint.Align.CENTER; letterSpacing = 0.34f; color = 0xFFFFE7B0.toInt() }
    private var nombreY = 0f; private var chicoY = 0f

    private fun pintarNombre(c: Canvas) {
        val a = suave(va(2.3f, 2.55f))
        if (a <= 0f) return
        val baja = u * 0.10f * (1 - frena(va(2.3f, 2.65f)))
        c.save(); c.translate(cx + pNombre.textSize * pNombre.letterSpacing / 2, nombreY + baja)
        pBorde.alpha = alfa(a); c.drawText("ULTRON", 0f, 0f, pBorde)
        pNombre.alpha = alfa(a); c.drawText("ULTRON", 0f, 0f, pNombre)
        c.restore()
        pChico.alpha = alfa(suave(va(2.45f, 2.7f)))
        c.drawText("SERGIO SAID SYSTEM", cx + pChico.textSize * pChico.letterSpacing / 2, chicoY, pChico)
    }

    // ================= Todo junto =================
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        if (w == 0 || h == 0) return
        u = minOf(w / 2f, h * 0.30f)
        cx = w / 2f; cy = h * 0.42f
        if (esperando) {
            u = minOf(w / 2f, h * 0.52f); cy = h * 0.58f
            pFondo.shader = RadialGradient(cx, cy, w * 0.6f, 0xFF1A0000.toInt(), 0xFF000000.toInt(), Shader.TileMode.CLAMP)
            return
        }
        pFondo.shader = RadialGradient(cx, cy, maxOf(w, h) * 0.62f, 0xFF1A0000.toInt(), 0xFF000000.toInt(), Shader.TileMode.CLAMP)
        fotoH = minOf(h * 0.64f, w * 0.94f * ultron.height / ultron.width)
        fotoW = fotoH * ultron.width / ultron.height
        fotoY = cy
        // El nombre a lo ancho, pero sin pasarse de la pantalla
        pNombre.textSize = u * 0.40f
        nombreY = minOf(fotoY + fotoH * 0.47f + pNombre.textSize, h * 0.86f)
        pNombre.shader = LinearGradient(0f, -pNombre.textSize * 0.75f, 0f, 0f,
            intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFF0B0.toInt(), ORO, 0xFFE08A00.toInt()), floatArrayOf(0f, 0.4f, 0.65f, 1f), Shader.TileMode.CLAMP)
        pBorde.textSize = pNombre.textSize; pBorde.strokeWidth = pNombre.textSize * 0.11f
        pBorde.setShadowLayer(u * 0.06f, 0f, 0f, 0xCCFF1000.toInt())
        pChico.textSize = u * 0.072f
        chicoY = nombreY + u * 0.19f
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.BLACK)
        c.drawPaint(pFondo)
        if (u <= 0) return
        mancha(c, pBrasa, cx, cy, u * 2.1f, va(0.9f, 1.8f) * (1 - 0.75f * va(2.1f, 2.6f)))
        pintarRemolino(c)
        pintarAnillos(c)
        // Los anillos se juntan: nace la llamita
        mancha(c, pNucleo, cx, cy, u * 0.34f * va(0.8f, 1f), va(0.8f, 1f) * (1 - va(1.02f, 1.2f)))
        pintarLoto(c)
        pintarExplosion(c)
        pintarUltron(c)
        pintarChispas(c)
        pintarNombre(c)
        val rojo = va(2.8f, 2.92f)
        if (rojo > 0f) c.drawColor(Color.argb(alfa(0.32f * rojo), 230, 0, 0))
    }

    // ================= Esperando: el loto respira =================
    private var anim: ValueAnimator? = null
    private var desde = 0L

    private fun respirar(seg: Float) { reloj = 2f + seg; t = 1.66f - 0.20f * cos(seg * 2.2f); invalidate() }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (!esperando) return
        anim?.cancel(); anim = null
        if (!isVisible) return
        if (desde == 0L) desde = SystemClock.uptimeMillis()
        respirar(1.2f + (SystemClock.uptimeMillis() - desde) / 1000f)
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000; repeatCount = ValueAnimator.INFINITE
            addUpdateListener { respirar(1.2f + (SystemClock.uptimeMillis() - desde) / 1000f) }
            start()
        }
    }
}
