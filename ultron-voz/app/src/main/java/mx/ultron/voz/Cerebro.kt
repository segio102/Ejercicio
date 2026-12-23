package mx.ultron.voz

import android.content.Context

/**
 * UN SOLO ULTRON. Lee lo que pides, escoge la key solo y contesta. Nunca pregunta cuál usar ni avisa cuál usó: la autorizaste al pegarla en Ajustes.
 * CÓDIGO → NVIDIA → Groq → Gemini. BUSCAR → Tavily → Groq → Gemini. INFO (todo lo demás) → Groq → Gemini → Tavily.
 * Sin internet, sin keys o si todas fallaron: CerebroLocal, el que está dentro del cel, si ya lo descargaste.
 * Mientras se ve "Pensando…" y en el chat queda solo la respuesta final.
 */
object Cerebro {
    enum class Pide { CODIGO, BUSCAR, INFO }

    private const val HOY = "(?:hoy|ahorita|ahora|actual|actuales|actualmente|en este momento|esta semana|este mes)"
    private val BUSCAR = Regex("\\b(?:busca|buscame|buscar|investiga|investigame|googlea|checa|encuentra) .*\\b(?:internet|google|la red|la web|en linea)\\b|^(?:(?:oye|ultron|por favor|me) )*(?:busca|buscame|investiga|investigame|googlea) |" +
        "\\b(?:noticias?|ultima hora|que (?:hay|paso) (?:de nuevo )?(?:hoy|ayer))\\b|\\b(?:precios?|cuanto (?:cuesta|cuestan|vale|valen|esta)|a como esta|cotizacion|tipo de cambio|clima|pronostico|marcador|resultados?|quien gano)\\b.*\\b(?:$HOY|ayer|anoche|dolar|euro|bitcoin)\\b|" +
        "\\b$HOY\\b.*\\b(?:precio|cuesta|vale|dolar|clima|noticias)\\b|\\bprecio actual\\b|\\b(?:dolar|euro|bitcoin) hoy\\b")

    /** Qué tarea es. Solo para adentro: no se dice. */
    fun que(t: String, manda: String = t): Pide = when {
        manda != t -> Pide.CODIGO
        BUSCAR.containsMatchIn(normalizar(t)) && !Nvidia.haz(t) -> Pide.BUSCAR
        Nvidia.toca(t) -> Pide.CODIGO
        else -> Pide.INFO
    }

    /** El puntito de arriba del chat: el que está trabajando, o el último que trabajó */
    var quien = ""
        private set
    fun va(n: String) = Skills.main.post { if (quien != n) { quien = n; Historial.repintar() } }

    /** Deja de pensar */
    fun callar() { Nvidia.callar(); Rescate.callar(); GroqTurbo.callar(); CerebroLocal.callar(); Historial.pensando = false }

    private fun hayPara(q: Pide) = GroqTurbo.prendido || Gemini.hay || when (q) { Pide.CODIGO -> Nvidia.hay; else -> Tavily.hay }
    fun falta(u: String) = "Te falta pegar la key de $u en Ajustes."

    /** Lo que no fue comando: lo piensa y lo dice. [manda] = lo que lee el cerebro, si trae un archivo tuyo pegado. */
    fun preguntar(ctx: Context, t: String, manda: String = t) {
        callar()
        val q = que(t, manda)
        if (Nvidia.atender(ctx, t, manda, q)) return
        if (!hayPara(q)) {
            val ya = UltronComandos.sinKey(t)
            if (ya == null && local(ctx, t, manda, q) { Historial.agregar("assistant", falta(keyDe(q)), local = true); Rescate.decir(falta(keyDe(q))) }) return
            Historial.agregar("user", t, local = true)
            Comandos.responder(ya ?: falta(keyDe(q)))
            return
        }
        Historial.agregar("user", t)
        if (q == Pide.BUSCAR && Tavily.hay) Rescate.buscar(ctx, t, GroqTurbo.loUltimo()) else seguir(ctx, t, manda, q, null)
    }

    private fun keyDe(q: Pide) = when (q) { Pide.CODIGO -> "NVIDIA"; Pide.BUSCAR -> "Tavily"; Pide.INFO -> "Groq" }

    /** Lo contesta el cerebro que está dentro del cel. [siNo] = no supo o no pudo. false = no está, o hay que buscar en internet. */
    fun local(ctx: Context, t: String, manda: String, q: Pide, yaEsta: Boolean = false, siNo: () -> Unit): Boolean {
        if (q == Pide.BUSCAR || !CerebroLocal.puede(ctx)) return false
        if (!yaEsta) Historial.agregar("user", t)
        Historial.pensando = true
        va("LOCAL")
        CerebroLocal.preguntar(ctx, t, manda, q == Pide.CODIGO) { r ->
            if (r != null && Rescate.juzgar(t, r) != Rescate.Que.NO_SABE) entregar(ctx, t, r)
            else { Historial.pensando = false; siNo() }
        }
        return true
    }

    /** La pregunta ya está en el chat. [dijo] = lo que contestó el anterior si no supo. [busco] = Tavily ya lo intentó. */
    fun seguir(ctx: Context, t: String, manda: String, q: Pide, dijo: String?, busco: Boolean = false) {
        val platica = GroqTurbo.loUltimo()
        if (!GroqTurbo.activo(ctx)) { Rescate.pasar(ctx, t, manda, q, dijo, platica, busco); return }
        Historial.pensando = true
        va("GROQ")
        GroqTurbo.preguntar(t, manda.takeIf { q == Pide.CODIGO }) { r ->
            if (r != null && Rescate.juzgar(t, r) == Rescate.Que.BIEN) entregar(ctx, t, r)
            else Rescate.pasar(ctx, t, manda, q, r ?: dijo, platica, busco)
        }
    }

    /** La respuesta final, de quien sea: al chat y a la voz. Si pediste un archivo, se guarda y sale su link. */
    fun entregar(ctx: Context, t: String, r: String, fuentes: String = "") {
        Historial.pensando = false
        val limpio = Enlaces.limpiar(r.replace(Regex("(?s)<think>.*?(</think>|$)"), ""))
        GroqTurbo.recordar(t, limpio)          // para que entienda si sigues con "¿y por qué?" o "agrégale un botón"
        val conCodigo = "```" in limpio
        if (conCodigo && Entrega.pideArchivo(t)) { Entrega.alContestar(ctx, t, limpio); return }
        Historial.agregar("assistant", if (fuentes.isEmpty()) limpio else "$limpio\n\nFuentes: $fuentes")
        Rescate.decir(if (conCodigo) "El código está listo. Si lo quieres en archivo, di: dame el archivo." else Persona.recortar(limpio, 700, corta = true))
    }

    // ================= El cuestionario =================
    val puedeCuestionario get() = GroqTurbo.prendido || Gemini.hay

    /** Una tarea suelta: Groq y, si no puede, Gemini. null = nadie pudo. */
    fun simple(ctx: Context, sistema: String, texto: String, listo: (String?) -> Unit) {
        callar()         // la pregunta que estuviera pensando ya no cuenta
        fun gemini() {
            if (!Gemini.hay || !hayInternet(ctx)) { listo(null); return }
            Skills.hilo.execute {
                val r = try { Gemini.pensar(sistema, emptyList(), texto).texto.ifEmpty { null } } catch (_: Gemini.NoPudo) { null }
                Skills.main.post { listo(r) }
            }
        }
        if (GroqTurbo.activo(ctx)) GroqTurbo.simple(sistema, texto) { r -> if (r != null) listo(r) else gemini() } else gemini()
    }
}
