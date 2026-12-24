package mx.ultron.voz

import android.content.Context
import android.os.SystemClock
import android.util.Log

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

    @Volatile private var turno = 0
    private var desde = 0L
    /** Deja de pensar */
    fun callar() { turno++; Nvidia.callar(); Rescate.callar(); GroqTurbo.callar(); CerebroLocal.callar(); Historial.pensando = false }

    private fun hayPara(q: Pide) = GroqTurbo.prendido || Gemini.hay || when (q) { Pide.CODIGO -> Nvidia.hay; else -> Tavily.hay }
    fun falta(u: String) = "Te falta pegar la key de $u en Ajustes."

    /** Lo que no fue comando: lo piensa y lo dice. [manda] = lo que lee el cerebro, si trae un archivo tuyo pegado. */
    fun preguntar(ctx: Context, t: String, manda: String = t) {
        callar()
        if (Nvidia.pegoKey(t)) return
        val q = que(t, manda)
        desde = SystemClock.elapsedRealtime()
        // GRATIS: el código y buscar en internet son de PRO. Sin preguntas, contesta el del cel si ya lo tienes.
        Plan.freno(q)?.let { Historial.agregar("user", t, local = true); Comandos.responder(it); return }
        if (Plan.sinPreguntas && hayInternet(ctx) && (hayPara(q) || Servidor.hay)) {
            val no = { Comandos.responder(Plan.yaNoHay()) }
            if (!local(ctx, t, manda, q, siNo = no)) { Historial.agregar("user", t, local = true); no() }
            return
        }
        if (Servidor.hay && hayInternet(ctx)) { Historial.agregar("user", t); alServidor(ctx, t, manda, q); return }
        seguirSolo(ctx, t, manda, q)
    }

    /** El servidor de tu plan. Si no contesta, siguen tus keys y el cerebro del cel, sin avisar. */
    private fun alServidor(ctx: Context, t: String, manda: String, q: Pide) {
        val mio = turno
        val platica = GroqTurbo.loUltimo()
        Historial.pensando = true
        va("EN LÍNEA")
        Skills.hilo.execute {
            var freno: String? = null
            val r = try { Servidor.preguntar(manda.take(Nvidia.LARGO), platica, q == Pide.CODIGO) } catch (e: Servidor.Freno) { freno = e.dicho; null } catch (e: Exception) { Log.w("ULTRON", "servidor: ${e.javaClass.simpleName}"); null }
            Skills.main.post {
                if (mio != turno) return@post
                if (r != null) entregar(ctx, t, r)
                else if (freno != null) { Historial.pensando = false; Comandos.responder(freno!!) }
                else {
                    Historial.pensando = false
                    // Los amigos entran sin key: no les pide una que no tienen
                    if (!hayPara(q) && !CerebroLocal.puede(ctx)) { Comandos.responder("No pude contestar. Intenta de nuevo en un rato."); return@post }
                    Historial.quitarUltimoSiEsUsuario(); seguirSolo(ctx, t, manda, q)
                }
            }
        }
    }

    private fun seguirSolo(ctx: Context, t: String, manda: String, q: Pide) {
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
            if (r != null && Rescate.juzgar(t, r) != Rescate.Que.NO_SABE) entregar(ctx, t, r, delCel = true)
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
    fun entregar(ctx: Context, t: String, r: String, fuentes: String = "", delCel: Boolean = false) {
        // GRATIS espera de 5 a 8 segundos aunque ya esté lista. El del cel ya tarda solo.
        val falta = if (Plan.pro || delCel) 0 else Plan.retraso - (SystemClock.elapsedRealtime() - desde)
        if (falta <= 0) { yaEntrega(ctx, t, r, fuentes, delCel); return }
        val mio = turno
        Historial.pensando = true
        Skills.main.postDelayed({ if (mio == turno) yaEntrega(ctx, t, r, fuentes, delCel) }, falta)
    }

    private fun yaEntrega(ctx: Context, t: String, r: String, fuentes: String, delCel: Boolean) {
        if (!delCel) Plan.contesto()      // hasta que sale: si la callaste antes, no te la cobra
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
        if (Plan.sinPreguntas) { listo(null); return }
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
