package mx.ultron.voz

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Huella de voz simple y 100% local: tono (pitch) + timbre (energía por bandas de frecuencia).
 * No usa modelos ni internet. Solo se guardan 13 números en el cel, nunca el audio.
 * No es tan segura como la de un banco: distingue bien voces distintas (hombre/mujer/niño, tono),
 * pero alguien con voz muy parecida podría pasar.
 */
object MiVoz {
    const val RATE = 16000
    const val UMBRAL = 0.75
    private const val FRAME = 512
    private const val HOP = 256
    private const val BANDAS = 12

    class Huella(val f0: Double, val bandas: DoubleArray) {
        fun json() = JSONObject().put("f0", f0).put("b", JSONArray(bandas.toList()))
        companion object {
            fun de(j: JSONObject) = Huella(j.getDouble("f0"), DoubleArray(BANDAS) { j.getJSONArray("b").getDouble(it) })
        }
    }

    // ================= Lo guardado =================
    fun entrenada() = Ajustes.huellaVoz.isNotEmpty()

    private fun guardada(): Pair<Huella, Double>? = try {
        val j = JSONObject(Ajustes.huellaVoz)
        Huella.de(j.getJSONObject("ref")) to j.getDouble("propio")
    } catch (_: Exception) { null }

    fun borrar() { Ajustes.huellaVoz = "" }

    /** Con las 3 tomas de "Oye ULTRON": guarda el promedio. Devuelve qué tanto te pareces a ti mismo (0..1). */
    fun guardar(tomas: List<Huella>): Double {
        val f0 = exp(tomas.map { ln(it.f0) }.average())
        val b = DoubleArray(BANDAS) { i -> tomas.map { it.bandas[i] }.average() }
        val ref = Huella(f0, b)
        val propio = tomas.map { crudo(it, ref) }.average().coerceIn(0.35, 0.9)   // tope 90%: deja margen para cuando hablas distinto
        Ajustes.huellaVoz = JSONObject().put("ref", ref.json()).put("propio", propio).toString()
        return propio
    }

    /** 0..1: qué tanto se parece esta voz a la del dueño (1 = igual que cuando entrenaste) */
    fun parecido(h: Huella): Double {
        val (ref, propio) = guardada() ?: return 0.0
        return (crudo(h, ref) / propio).coerceIn(0.0, 1.0)
    }

    /** Tono y timbre pesan igual */
    private fun crudo(a: Huella, b: Huella): Double {
        val d = abs(ln(a.f0 / b.f0))
        val tono = exp(-(d / 0.28) * (d / 0.28))
        var s = 0.0
        for (i in 0 until BANDAS) { val x = a.bandas[i] - b.bandas[i]; s += x * x }
        val rmse = sqrt(s / BANDAS)
        val timbre = exp(-(rmse / 0.35) * (rmse / 0.35))
        return 0.5 * tono + 0.5 * timbre
    }

    // ================= Sacar la huella de un audio =================
    /** PCM 16 kHz mono. null si casi no hubo voz (muy corto o puro ruido). */
    fun huella(pcm: ShortArray, n: Int): Huella? {
        if (n < FRAME * 4) return null
        val frames = (n - FRAME) / HOP + 1
        val rms = DoubleArray(frames) { f ->
            var s = 0.0
            for (i in 0 until FRAME) { val v = pcm[f * HOP + i].toDouble(); s += v * v }
            sqrt(s / FRAME)
        }
        val piso = rms.sorted()[frames / 5].coerceAtLeast(30.0)
        val umbral = maxOf(piso * 2.5, 250.0)
        val f0s = ArrayList<Double>()
        val suma = DoubleArray(BANDAS)
        var cuantos = 0
        val re = DoubleArray(FRAME); val im = DoubleArray(FRAME)
        val hann = DoubleArray(FRAME) { 0.5 - 0.5 * kotlin.math.cos(2 * Math.PI * it / (FRAME - 1)) }
        // Bandas logarítmicas de 100 Hz a 5 kHz
        val bordes = IntArray(BANDAS + 1) { i -> (100.0 * Math.pow(50.0, i / BANDAS.toDouble()) * FRAME / RATE).toInt().coerceAtLeast(1) }
        for (f in 0 until frames) {
            if (rms[f] < umbral) continue
            val o = f * HOP
            pitch(pcm, o, n)?.let { f0s.add(it) }
            for (i in 0 until FRAME) { re[i] = pcm[o + i] * hann[i]; im[i] = 0.0 }
            fft(re, im)
            for (b in 0 until BANDAS) {
                var e = 1e-3
                for (k in bordes[b] until maxOf(bordes[b + 1], bordes[b] + 1)) e += re[k] * re[k] + im[k] * im[k]
                suma[b] += log10(e)
            }
            cuantos++
        }
        if (cuantos < 12 || f0s.size < 8) return null
        val prom = DoubleArray(BANDAS) { suma[it] / cuantos }
        val media = prom.average()
        f0s.sort()
        return Huella(f0s[f0s.size / 2], DoubleArray(BANDAS) { prom[it] - media })
    }

    /** Tono por autocorrelación normalizada (ventana 40 ms, 70 a 400 Hz). null si ese pedazo no tiene tono. */
    private fun pitch(pcm: ShortArray, o: Int, n: Int): Double? {
        val minLag = RATE / 400; val maxLag = RATE / 70; val w = 640
        if (o + w + maxLag > n) return null
        val r = DoubleArray(maxLag + 1)
        var e0 = 0.0
        for (i in 0 until w) { val v = pcm[o + i].toDouble(); e0 += v * v }
        if (e0 <= 0) return null
        var max = 0.0
        for (l in minLag..maxLag) {
            var s = 0.0; var e1 = 0.0
            for (i in 0 until w) { val a = pcm[o + i].toDouble(); val b = pcm[o + i + l].toDouble(); s += a * b; e1 += b * b }
            r[l] = s / sqrt(e0 * e1 + 1e-9)
            if (r[l] > max) max = r[l]
        }
        if (max < 0.6) return null
        // El primer pico casi tan alto como el mayor (evita irse a la octava de abajo)
        for (l in minLag + 1 until maxLag) if (r[l] >= 0.9 * max && r[l] >= r[l - 1] && r[l] >= r[l + 1]) {
            val d = (r[l - 1] - r[l + 1]) / (2 * (r[l - 1] - 2 * r[l] + r[l + 1]) - 1e-12)
            return RATE / (l + d.coerceIn(-0.5, 0.5))
        }
        return null
    }

    private fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * Math.PI / len
            for (i in 0 until n step len) for (k in 0 until len / 2) {
                val c = kotlin.math.cos(ang * k); val s = kotlin.math.sin(ang * k)
                val a = i + k; val b = i + k + len / 2
                val tr = re[b] * c - im[b] * s; val ti = re[b] * s + im[b] * c
                re[b] = re[a] - tr; im[b] = im[a] - ti; re[a] += tr; im[a] += ti
            }
            len = len shl 1
        }
    }

    // ================= Grabar una toma para entrenar (solo en memoria) =================
    /** Graba hasta [ms] milisegundos y devuelve el audio. Llamar desde un hilo de fondo. */
    @SuppressLint("MissingPermission")
    fun grabar(ms: Int): Pair<ShortArray, Int> {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val ar = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(min, FRAME * 8))
        val total = RATE * ms / 1000
        val buf = ShortArray(total)
        var n = 0
        try {
            ar.startRecording()
            while (n < total) { val r = ar.read(buf, n, minOf(1024, total - n)); if (r <= 0) break; n += r }
        } finally { try { ar.stop() } catch (_: Exception) { }; ar.release() }
        return buf to n
    }
}
