package mx.ultron.voz

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.internal.CommonComponentRegistrar
import com.google.mlkit.common.sdkinternal.MlKitContext
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.common.internal.VisionCommonRegistrar
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.internal.TextRegistrar
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** Lo que se sacó de una foto. seLee = false: mejor "tómala con más luz" que darle basura al cerebro. */
class Leido(val texto: String, val seLee: Boolean)

/**
 * Lee el texto de una foto DENTRO del cel, sin internet (ML Kit con el modelo en el APK).
 * Los registros van a mano: sin su ContentProvider y sin declarar en el manifest su envío de estadísticas,
 * así ML Kit no tiene a quién mandarle nada (ver build-local.sh). NO agregues esos servicios al manifest.
 */
object Ocr {
    /** Solo para pruebas: si no es null se usa este en vez de ML Kit */
    @JvmField var motor: ((Context, File) -> Leido)? = null
    /** Números de la última lectura (nunca el texto), para calibrar */
    @JvmField @Volatile var medida = ""

    private const val TOPE = 45_000L
    // Umbrales de "sí se lee": prudentes a propósito
    private const val CONF = 0.55f        // confianza media, pesada por letras
    private const val CONF_RENGLON = 0.35f // un renglón peor que esto no se pasa al cerebro
    private const val UTILES = 30         // letras y números de menos que esto = casi nada de texto
    private const val BUENAS = 0.70f      // palabras que parecen palabras
    private const val RAROS = 0.10f       // signos raros

    private val NO = Leido("", false)

    /** En 32 bits no viene el motor (tampoco hay cerebro local ahí) */
    fun sePuede() = Process.is64Bit()

    /** Bloquea: nunca en el hilo principal. Nunca truena. */
    fun leer(ctx: Context, foto: File): Leido = try {
        val m = motor
        when { m != null -> m(ctx, foto); !sePuede() -> NO; else -> lee(ctx, foto) }
    } catch (e: InterruptedException) { Thread.currentThread().interrupt(); NO
    } catch (e: Throwable) { Log.w("ULTRON", "OCR: ${e.javaClass.simpleName}"); medida = "falla=${e.javaClass.simpleName}"; NO }

    private fun lee(ctx: Context, foto: File): Leido {
        val fin = SystemClock.elapsedRealtime() + TOPE
        MlKitContext.initializeIfNeeded(ctx.applicationContext, listOf(CommonComponentRegistrar(), VisionCommonRegistrar(), TextRegistrar()))
        // Sin recycle(): si se acaba el tiempo, ML Kit todavía puede estar usando la foto
        val b = BitmapFactory.decodeFile(foto.path) ?: return NO
        // Se abre y se cierra en cada página, para dejarle la memoria al cerebro local
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).use { ocr ->
            // Derecha y, si no se lee, de lado o de cabeza: con el cel plano sobre el cuaderno la cámara se equivoca
            for (giro in intArrayOf(0, 90, 270, 180)) {
                val resta = fin - SystemClock.elapsedRealtime()
                if (resta < 500) break
                val l = if (giro == 0 && b.height > b.width * 6) larga(ocr, b, fin) else renglones(Tasks.await(ocr.process(InputImage.fromBitmap(b, giro)), resta, TimeUnit.MILLISECONDS))
                if (seLee(l, giro)) return Leido(ordena(l.filter { it.conf <= 0f || it.conf >= CONF_RENGLON }), true)
                if (l.size >= 3) break      // sí vio renglones: ML Kit ya los lee de lado y de cabeza, girarla daría lo mismo
            }
        }
        return NO
    }

    /** Una captura larguísima: ML Kit no le ve nada entera. Se lee por pedazos encimados; de lo encimado, cada pedazo pone su mitad. */
    private fun larga(ocr: com.google.mlkit.vision.text.TextRecognizer, b: Bitmap, fin: Long): List<Renglon> {
        val alto = b.width * 3; val encima = b.width / 3
        val sale = ArrayList<Renglon>()
        for ((y, hasta) in pedazos(b.height, alto, encima)) {
            val resta = fin - SystemClock.elapsedRealtime()
            if (resta < 500) throw java.util.concurrent.TimeoutException()
            val p = Bitmap.createBitmap(b, 0, y, b.width, hasta - y)
            val desde = if (y == 0) 0 else y + encima / 2; val fin2 = if (hasta == b.height) hasta else hasta - encima / 2
            sale += renglones(Tasks.await(ocr.process(InputImage.fromBitmap(p, 0)), resta, TimeUnit.MILLISECONDS)).map { Renglon(it.texto, it.conf, it.izq, it.medio + y, it.ancho, it.alto) }.filter { it.medio >= desde && it.medio < fin2 }
        }
        return sale
    }
    internal fun pedazos(total: Int, alto: Int, encima: Int): List<Pair<Int, Int>> {
        val l = ArrayList<Pair<Int, Int>>(); var y = 0
        while (true) { val h = min(y + alto, total); l += y to h; if (h == total) return l; y = h - encima }
    }

    /** Un renglón ya enderezado: lo chueco de la foto se quita con las esquinas que da ML Kit */
    internal class Renglon(val texto: String, val conf: Float, val izq: Float, val medio: Float, val ancho: Float, val alto: Float) { val der get() = izq + ancho }

    private fun renglones(t: Text): List<Renglon> {
        val l = t.textBlocks.flatMap { it.lines }.filter { it.text.isNotBlank() && it.boundingBox != null }
        if (l.isEmpty()) return emptyList()
        val a = l.mapNotNull { r -> r.cornerPoints?.takeIf { it.size == 4 }?.let { atan2((it[1].y - it[0].y).toFloat(), (it[1].x - it[0].x).toFloat()) } }.sorted().let { if (it.isEmpty()) 0f else it[it.size / 2] }
        val c = cos(a); val s = sin(a)
        return l.map {
            val r = it.boundingBox!!; val p = it.cornerPoints
            val ancho = if (p != null && p.size == 4) hypot((p[1].x - p[0].x).toFloat(), (p[1].y - p[0].y).toFloat()) else r.width().toFloat()
            val alto = if (p != null && p.size == 4) hypot((p[3].x - p[0].x).toFloat(), (p[3].y - p[0].y).toFloat()) else r.height().toFloat()
            val x = r.exactCenterX(); val y = r.exactCenterY()
            Renglon(it.text.trim(), it.confidence, x * c + y * s - ancho / 2, y * c - x * s, ancho, maxOf(alto, 1f))
        }
    }

    // ===== ¿Se lee? =====
    private const val SIGNOS = ".,;:¿?¡!()[]{}\"'«»“”‘’´`-–—_/\\+=*×÷·•%°ºª<>≤≥≠≈±√π∞^|#$&@…→←~"

    /** Con vocal, sin 5 consonantes pegadas ni 4 letras iguales: "célula" sí, "xkrtlm" no */
    private fun parecePalabra(p: String): Boolean {
        var cons = 0; var igual = 0; var vocal = false; var antes = ' '
        for (ch in p.lowercase()) {
            if (ch in "aeiouáéíóúüy") { vocal = true; cons = 0 } else if (++cons >= 5) return false
            igual = if (ch == antes) igual + 1 else 1; antes = ch
            if (igual >= 4) return false
        }
        return vocal
    }

    internal fun seLee(l: List<Renglon>, giro: Int = 0): Boolean {
        val todo = l.joinToString("\n") { it.texto }
        val cifras = todo.count { it.isDigit() }; val utiles = todo.count { it.isLetter() } + cifras
        val signos = todo.count { !it.isWhitespace() }
        val raros = todo.count { !it.isLetterOrDigit() && !it.isWhitespace() && it !in SIGNOS } / maxOf(signos, 1).toFloat()
        // Hay modelos que no dan confianza (0): entonces deciden las palabras
        val con = l.filter { it.conf > 0f }; val peso = con.sumOf { it.texto.length }
        val conf = if (peso == 0) -1f else con.sumOf { (it.conf * it.texto.length).toDouble() }.toFloat() / peso
        val pal = todo.split(Regex("[^\\p{L}]+")).filter { it.length >= 3 }
        val buenas = if (pal.isEmpty()) 0f else pal.count { parecePalabra(it) } / pal.size.toFloat()
        // Un apunte cortito cuenta si se lee clarísimo
        val corta = utiles >= UTILES / 2 && conf >= 0.8f && pal.size >= 2 && buenas >= 0.95f
        val ok = raros <= RAROS && (corta || utiles >= UTILES && (conf < 0f || conf >= CONF) &&
            // Página de puros números (cuentas): casi no trae palabras, se pide más confianza
            (if (pal.size >= 5) buenas >= BUENAS else cifras >= UTILES / 2 && conf >= 0.7f))
        medida = String.format(java.util.Locale.US, "giro=%d renglones=%d utiles=%d conf=%.2f palabras=%d buenas=%.2f raros=%.2f seLee=%b", giro, l.size, utiles, conf, pal.size, buenas, raros, ok)
        Log.i("ULTRON", "OCR: $medida")
        return ok
    }

    // ===== Orden de lectura =====
    internal fun ordena(l: List<Renglon>): String {
        val x = corte(l) ?: return columna(l)
        // Lo que cruza de lado a lado (título) parte la hoja en franjas; en cada franja, izquierda y luego derecha
        val sale = ArrayList<String>(); val franja = ArrayList<Renglon>()
        fun suelta() { sale += columna(franja.filter { it.izq + it.ancho / 2 < x }); sale += columna(franja.filter { it.izq + it.ancho / 2 >= x }); franja.clear() }
        for (r in l.sortedBy { it.medio }) if (cruza(r, x, l)) { suelta(); sale += r.texto } else franja += r
        suelta()
        return sale.filter { it.isNotEmpty() }.joinToString("\n\n")
    }

    private fun holgura(l: List<Renglon>) = (l.maxOf { it.der } - l.minOf { it.izq }) * 0.02f
    private fun cruza(r: Renglon, x: Float, l: List<Renglon>) = holgura(l).let { r.izq < x - it && r.der > x + it }

    /** Dónde se parte la hoja en 2 columnas claras; null si es una sola */
    private fun corte(l: List<Renglon>): Float? {
        if (l.size < 8) return null
        val total = l.maxOf { it.der } - l.minOf { it.izq }
        fun ancho(c: List<Renglon>) = c.map { it.ancho }.sorted()[c.size / 2]
        return l.map { it.izq }.distinct().mapNotNull { x ->
            val (cruzan, no) = l.partition { cruza(it, x, l) }
            val (i, d) = no.partition { it.izq + it.ancho / 2 < x }
            if (i.size < 4 || d.size < 4 || cruzan.size > l.size / 5) return@mapNotNull null
            // Viñetas y números de lista no son columna
            if (ancho(i) < total * 0.15f || ancho(d) < total * 0.15f) return@mapNotNull null
            val junto = min(i.maxOf { it.medio }, d.maxOf { it.medio }) - maxOf(i.minOf { it.medio }, d.minOf { it.medio })
            val chica = min(i.maxOf { it.medio } - i.minOf { it.medio }, d.maxOf { it.medio } - d.minOf { it.medio })
            if (junto < chica * 0.5f) null else x to cruzan.size
        }.minByOrNull { it.second }?.first
    }

    /** De arriba a abajo; los pedazos del mismo renglón se juntan de izquierda a derecha */
    private fun columna(l: List<Renglon>): String {
        val filas = ArrayList<ArrayList<Renglon>>()
        for (r in l.sortedBy { it.medio }) {
            val f = filas.lastOrNull()
            if (f != null && f.all { abs(it.medio - r.medio) < 0.5f * min(it.alto, r.alto) && (it.der <= r.izq + r.alto || r.der <= it.izq + it.alto) }) f += r else filas += arrayListOf(r)
        }
        val s = StringBuilder(); var antes: Renglon? = null
        for (f in filas) {
            antes?.let { s.append(if (f[0].medio - it.medio > 2.2f * min(f[0].alto, it.alto)) "\n\n" else "\n") }
            s.append(f.sortedBy { it.izq }.joinToString(" ") { it.texto }); antes = f[0]
        }
        return s.toString()
    }
}
