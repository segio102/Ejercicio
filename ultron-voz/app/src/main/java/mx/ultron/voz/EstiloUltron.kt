package mx.ultron.voz

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import java.io.File
import java.util.Random
import kotlin.math.abs
import kotlin.math.pow

/** "Hazla estilo ULTRON" sin internet: tu foto en negro y rojo metálico, con las orillas encendidas y brasas. No sale del cel. */
object EstiloUltron {
    fun hacer(foto: File, semilla: Int): File {
        val o = BitmapFactory.Options().apply { inMutable = true; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val b = BitmapFactory.decodeFile(foto.path, o) ?: throw java.io.IOException("no es foto")
        val w = b.width; val h = b.height
        val p = IntArray(w * h)
        b.getPixels(p, 0, w, 0, 0, w, h)
        val luz = FloatArray(w * h) { i -> val c = p[i]; ((c shr 16 and 255) * 0.35f + (c shr 8 and 255) * 0.5f + (c and 255) * 0.15f) / 255f }
        // Contraste parejo: lo más oscuro de la foto es negro y lo más claro es blanco
        val orden = FloatArray(minOf(4000, luz.size)) { luz[(it.toLong() * luz.size / minOf(4000, luz.size)).toInt()] }.apply { sort() }
        val bajo = orden[(orden.size * 0.04).toInt()]; val alto = maxOf(orden[(orden.size * 0.97).toInt()], bajo + 0.05f)
        for (i in luz.indices) luz[i] = ((luz[i] - bajo) / (alto - bajo)).coerceIn(0f, 1f)

        val z = Random(semilla.toLong())
        val fuerza = 1.5f + 0.9f * z.nextFloat()         // "otra vez" sale distinta
        val paso = maxOf(1, w / 720)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val l = luz[i]
            // Orillas (Sobel a la mitad): son las que se encienden
            val x1 = maxOf(0, x - paso); val x2 = minOf(w - 1, x + paso); val y1 = maxOf(0, y - paso); val y2 = minOf(h - 1, y + paso)
            val dx = luz[y * w + x2] - luz[y * w + x1] + 0.5f * (luz[y2 * w + x2] - luz[y1 * w + x1])
            val dy = luz[y2 * w + x] - luz[y1 * w + x] + 0.5f * (luz[y2 * w + x1] - luz[y1 * w + x2])
            val orilla = ((abs(dx) + abs(dy)) * fuerza - 0.16f).coerceIn(0f, 1f)
            // Metal: casi negro en lo oscuro, rojo a la mitad y blanco caliente en lo más claro
            val metal = l.pow(1.7f)
            val rojo = 18f + 205f * metal + 30f * l
            val blanco = ((l - 0.82f) / 0.18f).coerceIn(0f, 1f)
            val otro = 6f + 30f * metal
            val linea = if (y / (2 * paso) % 2 == 0) 1f else 0.90f          // rayitas de pantalla
            val r = (rojo * linea + 235f * orilla).coerceIn(0f, 255f).toInt()
            val g = ((otro + 105f * blanco) * linea + 70f * orilla * orilla).coerceIn(0f, 255f).toInt()
            val a = ((otro + 72f * blanco) * linea + 45f * orilla * orilla).coerceIn(0f, 255f).toInt()
            p[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or a
        }
        val s = if (b.isMutable) b else b.copy(Bitmap.Config.ARGB_8888, true)
        s.setPixels(p, 0, w, 0, 0, w, h)
        val c = Canvas(s)
        val fw = w.toFloat(); val fh = h.toFloat()
        // Orillas a negro
        c.drawPaint(Paint().apply { shader = RadialGradient(fw / 2, fh * 0.46f, maxOf(fw, fh) * 0.72f, intArrayOf(0, 0, 0xF0000000.toInt()), floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP) })
        c.drawPaint(Paint().apply { shader = LinearGradient(0f, fh * 0.72f, 0f, fh, 0x00FF1000, 0x40FF1000, Shader.TileMode.CLAMP) })
        // Brasas
        val brillo = BrilloOjo()
        repeat(46) {
            val y = fh * (1 - z.nextFloat().pow(1.6f))
            brillo.pintar(c, fw * z.nextFloat(), y, minOf(fw, fh) * (0.004f + 0.012f * z.nextFloat().pow(2)), 0f, 1f, 0.45f + 0.55f * z.nextFloat())
        }
        val f = Skills.nuevo("imagen", "jpg")
        f.outputStream().use { s.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        return f
    }
}
