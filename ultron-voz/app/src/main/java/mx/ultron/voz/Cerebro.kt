package mx.ultron.voz

import android.content.Context

/**
 * CEREBRO HÍBRIDO: escoge con qué piensa ULTRON.
 * LOCAL es el de siempre (en el cel, sin key ni internet). GROQ TURBO solo si lo prendiste, hay key y hay internet.
 * Si el turbo falla, sigue solo con el local y contesta la misma pregunta.
 */
object Cerebro {
    enum class Cual { TURBO, LOCAL, NINGUNO }

    /** TURBO = en internet, con NVIDIA o con Groq */
    fun cual(ctx: Context) = when {
        Nvidia.oGroq(ctx) -> Cual.TURBO
        UltronBrainLocal.disponible(ctx) -> Cual.LOCAL
        else -> Cual.NINGUNO
    }

    /** "Se me acabó el turbo" se dice una vez, no en cada pregunta. Cuando Groq vuelve a contestar, se olvida. */
    private fun yo() = Ajustes.miNombre.ifEmpty { "Sergio" }

    /** Deja de pensar, con el cerebro que sea */
    fun callar() { Nvidia.callar(); Rescate.callar(); GroqTurbo.callar(); UltronBrainLocal.callar(); Historial.pensando = false }

    /** Lo que no fue comando: lo piensa y lo dice */
    fun preguntar(ctx: Context, t: String) {
        callar()
        if (Nvidia.atender(ctx, t)) return      // NVIDIA → Groq → Gemini → Tavily → ULTRON CODE
        if (!GroqTurbo.prendido) { conLocal(ctx, t); return }
        if (!GroqTurbo.activo(ctx)) {
            if (Rescate.puede(ctx)) { Historial.agregar("user", t); Rescate.pasar(ctx, t, null, GroqTurbo.loUltimo()) } else Rescate.sinGroq(ctx, t, yaEsta = false)
            return
        }
        Historial.agregar("user", t)
        Historial.pensando = true
        GroqTurbo.preguntar(t) { r ->
            Historial.pensando = false
            val supo = r != null && Rescate.juzgar(t, r) == Rescate.Que.BIEN
            if (!supo && Rescate.puede(ctx)) { Rescate.pasar(ctx, t, r, GroqTurbo.loUltimo()); return@preguntar }      // Groq → Gemini → Tavily → ULTRON CODE
            if (r == null) { Rescate.sinGroq(ctx, t, yaEsta = true); return@preguntar }
            if (!supo) {
                // No hay a quién pasársela: que por lo menos sepas qué ponerle
                val x = if (Rescate.juzgar(t, r) == Rescate.Que.NO_QUIERE) r else "No encontré respuesta, ${yo()}. Agrega tu key de Gemini o de Tavily en Ajustes, en Keys, para ampliar la búsqueda."
                Historial.agregar("assistant", x, local = true); Voz.decir(x)
                return@preguntar
            }
            UltronBrainLocal.platicaNueva()      // el local no oyó esto: que empiece de lo último del chat
            Historial.agregar("assistant", r)
            Voz.decir(r)
        }
    }

    private fun conLocal(ctx: Context, t: String, yaEsta: Boolean = false) {
        if (!UltronBrainLocal.disponible(ctx)) {
            if (!yaEsta) Historial.agregar("user", t, local = true)
            Comandos.responder(if (ChatLocal.preguntar(ctx, t)) "Procesando tu pregunta." else UltronComandos.sinCerebro(t))
            return
        }
        if (Cerebro7B.trabajando) {      // los dos cerebros juntos no caben en la RAM
            if (!yaEsta) Historial.agregar("user", t, local = true)
            Comandos.responder("Un momento, ${yo()}. ULTRON CODE está respondiendo.")
            return
        }
        if (!UltronBrainLocal.estaListo()) Voz.decir("El cerebro local está iniciando, ${yo()}. Un momento.")
        UltronBrainLocal.preguntar(ctx, t, yaEsta) { r ->
            if (r != null) Voz.decir(r)
            else {
                val x = if (Ajustes.cargasMuertas >= 2) UltronBrainLocal.NO_ALCANZA else "Ocurrió un error, ${yo()}. Repite la pregunta."
                Historial.agregar("assistant", x, local = true)
                Voz.decir(x)
            }
        }
    }

    // ================= El cuestionario =================
    /** El cerebro LIGERO no sirve para esto: inventa las respuestas */
    private fun localListo(ctx: Context) = UltronBrainLocal.disponible(ctx) && ModeloCerebro.instalado(ctx) == ModeloCerebro.LISTO
    fun puedeCuestionario(ctx: Context) = GroqTurbo.activo(ctx) || localListo(ctx)

    fun simple(ctx: Context, sistema: String, texto: String, listo: (String?) -> Unit) {
        callar()         // la pregunta que estuviera pensando ya no cuenta
        fun local() = if (localListo(ctx) && !Cerebro7B.trabajando) UltronBrainLocal.simple(ctx, sistema, texto, listo) else listo(null)
        if (GroqTurbo.activo(ctx)) GroqTurbo.simple(sistema, texto) { r -> if (r != null) listo(r) else local() } else local()
    }

    // ================= "usa Groq", "usa cerebro local", "¿con qué cerebro estás hablando?" =================
    private const val YO = "^(?:oye )?(?:ultron )?(?:por favor )?"
    // Así escribe el teléfono "Groq" cuando lo dices
    private const val GROQ = "(?:groq|grok|groc|grock|grog|croq|turbo)"
    private const val RELLENO = "(?:(?:a|al|el|la|tu|de|con|en|cerebro|modo|turbo) )*"
    private const val FIN = "(?: (?:turbo|groq|grok|otra vez|por favor|ultron))*$"
    private val USA_GROQ = Regex("$YO(?:usa|usar|activa|prende|enciende|cambia|cambiate|pasa|pasate|ponte|pon|piensa|habla|conecta|conectate) $RELLENO$GROQ$FIN")
    private val USA_GROQ2 = Regex("$YO(?:usa|usar) (?:el |a )?(?:rock|crock|croc|roc|grop|gro)$")
    private val USA_LOCAL = Regex("$YO(?:usa|usar|activa|prende|cambia|cambiate|pasa|pasate|ponte|pon|piensa|habla|regresa|regresate|vuelve) " +
        "$RELLENO(?:local|qwen|cerebro del (?:cel|celular|telefono)|cerebro sin internet)$FIN")
    private val NO_GROQ = Regex("$YO(?:apaga|quita|desactiva|desconecta|ya no uses|no uses|deja de usar) $RELLENO$GROQ$FIN")
    private val CUAL = Regex("$YO(?:y )?(?:dime )?(?:con )?(?:que|cual) cerebro (?:estas|andas|usas|traes|hablas|piensas|tienes)\\b.*$")
    private val CUAL2 = Regex("$YO(?:estas|andas) (?:usando|en|con|hablando con|pensando con) (?:el |tu )?(?:cerebro )?(?:$GROQ|local)$FIN")

    /** null = no era de esto. Si no, lo hace y regresa lo que se dice. */
    fun comando(ctx: Context, c: String): String? = Nvidia.comando(ctx, c) ?: when {
        c.matches(USA_GROQ) || c.matches(USA_GROQ2) -> usarGroq(ctx)
        c.matches(USA_LOCAL) || c.matches(NO_GROQ) -> usarLocal(ctx)
        c.matches(CUAL) || c.matches(CUAL2) -> decirCual(ctx)
        else -> null
    }

    fun usarGroq(ctx: Context): String {
        Nvidia.enVezDeGroq()?.let { return it }
        if (GroqTurbo.key.isEmpty()) return "${yo()}, falta tu key de Groq. Pégala en Ajustes, en Cerebro Turbo Groq."
        Ajustes.groqActivo = true
        if (!UltronBrainLocal.disponible(ctx)) Ajustes.sinCerebro = true      // ya tiene con qué pensar: no tapa el chat pidiendo la descarga
        GroqTurbo.olvidarFallas()
        return if (hayInternet(ctx)) "Turbo de Groq activado." else "Turbo de Groq activado. En este momento no hay internet. ${mientras(ctx)}"
    }

    fun usarLocal(ctx: Context): String {
        Ajustes.groqActivo = false
        callar(); GroqTurbo.olvidarPlatica()
        return if (UltronBrainLocal.disponible(ctx)) "Cerebro local activado." else "Turbo de Groq desactivado. ${mientras(ctx)}"
    }

    private fun mientras(ctx: Context) = when {
        UltronBrainLocal.disponible(ctx) -> "Mientras tanto uso el cerebro local."
        Cerebro7B.instalado(ctx) -> "Mientras tanto respondo con ULTRON CODE."
        ModeloCerebro.sePuede() -> Nvidia.sinDescargar("Falta el cerebro local: descárgalo en Ajustes, en Cerebro.")
        else -> "Este celular no puede ejecutar el cerebro local."
    }

    private fun decirCual(ctx: Context): String = when (cual(ctx)) {
        Cual.TURBO -> "Con Groq, en internet."
        Cual.LOCAL -> "Con el cerebro local, dentro de tu celular." + if (GroqTurbo.prendido) " El turbo está en pausa: ${GroqTurbo.porQueNo(ctx)}." else ""
        Cual.NINGUNO -> Cerebro7B.activo(ctx)?.let { "Con el cerebro ${it.apodo}, Qwen ${it.corto}. Funciona dentro de tu celular." } ?: "Con ninguno, solo con comandos. ${mientras(ctx)}"
    }
}
