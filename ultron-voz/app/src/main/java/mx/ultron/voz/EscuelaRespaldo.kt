package mx.ultron.voz

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.Callable
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * EL RESPALDO DE LAS LECCIONES: si Groq no puede, Gemini con tu key; sin internet, el cerebro del cel. El orden lo lleva EscuelaLecciones.
 * Todo bloquea (fuera del hilo principal), null = no pudo, y nunca lanza. No toca el chat, ni un resumen o unas fotos que vayan en camino.
 */
object EscuelaRespaldo {
    /** Si Gemini no acaba en esto, sigue el cel */
    private const val GEMINI_MS = 120_000L
    /** Lo que Gemini piensa también cuenta en su máximo: se le da aparte, para que no corte la lección */
    private const val PIENSA = 2500
    /** Son 4,096 tokens en total: lo demás es para las instrucciones */
    private const val LOCAL_TOKENS = 900
    /** Calculado, no medido: en gama media el 3B tarda unos 5 minutos y el 7B como el doble */
    private const val LOCAL_MS = 12 * 60_000L

    fun hayGemini(ctx: Context): Boolean = Gemini.hay && hayInternet(ctx)
    /** El Ligero (1.5B) no logró ni una lección en las pruebas: de Normal 3B para arriba. */
    fun hayLocal(ctx: Context): Boolean = try { (CerebroLocal.enUso(ctx)?.pide ?: 0L) > CerebroLocal.Modelo.LIGERO.pide } catch (e: Exception) { false }

    /** Si se cortó por largo, regresa el JSON cerrado en lo último que quedó entero */
    fun gemini(sistema: String, texto: String, maxTokens: Int, sigue: () -> Boolean): String? {
        if (enPrincipal() || !Gemini.hay) return null
        val corte = Red.Corte()
        val fin = SystemClock.elapsedRealtime() + GEMINI_MS
        val vivo = { !corte.cortado && SystemClock.elapsedRealtime() < fin && sigue() }
        var f: Future<String>? = null
        return try {
            val va = Skills.hilo.submit(Callable {
                Gemini.pensar(sistema, emptyList(), texto, sigue = { vivo() && Gemini.hay }, maximo = maxTokens + PIENSA, corte = corte, json = "json" in (sistema + texto).lowercase())
                    .let { if (it.negado) "" else EscuelaIA.completo(it.texto) }
            })
            f = va
            while (!va.isDone && vivo()) try { va.get(250, TimeUnit.MILLISECONDS) } catch (_: TimeoutException) { }
            if (va.isDone && sigue()) va.get().ifEmpty { null } else null
        } catch (e: Throwable) {
            Log.w("ULTRON", "Lección sin Gemini: ${(e.cause ?: e).let { (it as? Gemini.NoPudo)?.dicho ?: it.javaClass.simpleName }}"); null
        } finally { if (f?.isDone != true) corte.cortar() }
    }

    /** Si preguntas en el chat o pides un resumen, los deja pasar y vuelve a empezar. Si no le cabe, null. */
    @JvmOverloads
    fun local(ctx: Context, sistema: String, texto: String, sigue: () -> Boolean, maxTokens: Int = LOCAL_TOKENS): String? {
        if (enPrincipal() || !hayLocal(ctx)) return null
        return try { CerebroLocal.preguntarLeccion(ctx, sistema, texto, minOf(maxTokens, LOCAL_TOKENS), LOCAL_MS, sigue)?.let { EscuelaIA.completo(it) }?.ifEmpty { null } }
            catch (e: Throwable) { Log.w("ULTRON", "Lección sin el cerebro local: ${e.javaClass.simpleName}"); pararLocal(); null }
    }

    /** Cancela solo la lección: un resumen o el chat siguen */
    fun pararLocal() = CerebroLocal.callarLeccion()

    /** Aquí trabaría la pantalla: mejor que no pueda */
    private fun enPrincipal() = (Looper.myLooper() == Looper.getMainLooper()).also { if (it) Log.e("ULTRON", "EscuelaRespaldo va fuera del hilo principal") }
}
