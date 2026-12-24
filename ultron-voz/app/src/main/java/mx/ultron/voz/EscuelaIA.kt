package mx.ultron.voz

import android.content.Context
import android.os.Looper
import android.util.Log

/**
 * QUIÉN AYUDA EN MODO ESCUELA (PRO): con internet, Gemini con la key que ya tienes; sin internet o si Gemini falla, el cerebro del cel. Nadie más.
 * Sin ninguno de los dos contesta ("", "") y la lección sigue igual. No sale en el chat ni toca lo que el chat está pensando.
 */
object EscuelaIA {
    const val GEMINI = "Gemini"
    const val LOCAL = "Cerebro local"
    private const val ARCHIVO_MAX = 8 * 1024 * 1024
    private val TIPOS = setOf("image/jpeg", "image/png", "image/webp", "image/heic", "image/heif", "application/pdf")
    private const val SIN_ARCHIVO = "\nOjo: el archivo adjunto NO lo puedes ver. Usa solo el texto de arriba y no inventes lo que decía el archivo."

    @Volatile private var turno = 0
    /** A quién se le debe respuesta. Solo desde el hilo principal. */
    private var espera: ((String, String) -> Unit)? = null

    /** Quién contestaría ahorita. "" = nadie. */
    fun quien(ctx: Context): String = when {
        !Plan.pro -> ""
        Gemini.hay && hayInternet(ctx) -> GEMINI
        CerebroLocal.enUso(ctx) != null -> LOCAL
        else -> ""
    }

    /** De una en una: la nueva cancela la anterior, y a la cancelada se le contesta ("", ""). Contesta siempre, una vez, en el hilo principal. */
    fun pedir(ctx: Context, sistema: String, pregunta: String, archivo: ByteArray?, mime: String, listo: (quien: String, texto: String) -> Unit) = enPrincipal {
        val c = ctx.applicationContext
        soltar()
        if (!Plan.pro || pregunta.isBlank()) listo("", "")
        else {
            val mio = turno
            espera = listo
            val s = sistema.take(4000)
            val p = CerebroLocal.sinMedio(pregunta, 24_000)
            val tipo = mime.substringBefore(';').trim().lowercase()
            val trae = archivo != null && archivo.isNotEmpty()
            val va = archivo?.takeIf { trae && it.size <= ARCHIVO_MAX && tipo in TIPOS }
            if (Gemini.hay && hayInternet(c)) Skills.hilo.execute {
                val r = try {
                    Gemini.pensar(s, emptyList(), if (trae && va == null) p + SIN_ARCHIVO else p, sigue = { mio == turno }, foto = va, tipoFoto = if (va != null) tipo else "image/jpeg").let { if (it.negado) "" else completo(it.texto) }
                } catch (e: Throwable) { Log.w("ULTRON", "Escuela sin Gemini: ${e.javaClass.simpleName}"); "" }
                Skills.main.post { if (mio == turno) { if (r.isNotEmpty()) acabar(GEMINI, r) else alLocal(c, s, p, trae, mio) } }
            } else alLocal(c, s, p, trae, mio)
        }
    }

    /** El del cel no lee fotos ni PDF: se le manda solo el texto */
    private fun alLocal(c: Context, s: String, p: String, trae: Boolean, mio: Int) {
        if (CerebroLocal.enUso(c) == null) { acabar("", ""); return }
        CerebroLocal.preguntarAparte(c, s, CerebroLocal.sinMedio(p, 6000) + if (trae) SIN_ARCHIVO else "") { r ->
            if (mio == turno) { val t = completo(r.orEmpty()); acabar(if (t.isEmpty()) "" else LOCAL, t) }
        }
    }

    /** Ya no la quieres, o saliste de Escuela. A la que estaba pendiente se le contesta ("", ""). */
    fun callar() = enPrincipal { soltar() }

    private fun soltar() { turno++; CerebroLocal.callarAparte(); acabar("", "") }
    private fun acabar(quien: String, texto: String) { val f = espera; espera = null; f?.invoke(quien, texto) }
    /** La página llama desde otro hilo */
    private fun enPrincipal(hacer: () -> Unit) { if (Looper.myLooper() == Looper.getMainLooper()) hacer() else Skills.main.post(hacer) }

    /** Si el JSON se cortó por largo, lo cierra en lo último que sí quedó entero. "" = no se salvó nada. */
    internal fun completo(t: String): String {
        val a = t.indexOf('{')
        if (a < 0) return t.trim()
        var falta = ""; var comillas = false; var escapa = false
        var corte = -1; var cola = ""
        for (i in a until t.length) {
            val x = t[i]
            when {
                escapa -> escapa = false
                comillas -> if (x == '\\') escapa = true else if (x == '"') comillas = false
                x == '"' -> comillas = true
                x == '{' -> falta = "}$falta"
                x == '[' -> falta = "]$falta"
                x == '}' || x == ']' -> { falta = falta.drop(1); if (falta.isEmpty()) return t.trim(); corte = i + 1; cola = falta }
                x == ',' -> { corte = i; cola = falta }
            }
        }
        return if (corte < 0) "" else t.substring(a, corte) + cola
    }
}
