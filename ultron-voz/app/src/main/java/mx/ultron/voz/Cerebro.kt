package mx.ultron.voz

import android.content.Context
import android.os.SystemClock
import android.util.Log

/**
 * UN SOLO ULTRON. Lee lo que pides, escoge la key solo y contesta. Nunca pregunta cuál usar ni avisa cuál usó: la autorizaste al pegarla en Ajustes.
 * En Ajustes escoges el cerebro. Viene Nemotron; sin su key contesta como Automático. En Automático: CÓDIGO → NVIDIA → Groq → Gemini. BUSCAR → Tavily → Groq → Gemini. INFO (todo lo demás) → Groq → Gemini → Tavily.
 * Con Gemini, él primero y luego lo de siempre. Con Nemotron, él y los otros de NVIDIA, y luego lo de siempre. BUSCAR no cambia. NVIDIA contesta cualquier cosa si los demás no pudieron.
 * Si falla un modelo o una key, sigue el otro en silencio: ni avisos ni nombres. La causa solo se ve en Ajustes > KEYS (Fallas.ultima). Toda la cadena tiene un tiempo máximo ([fin]).
 * Sin internet, sin keys o si todas fallaron: CerebroLocal, el que está dentro del cel, si ya lo descargaste.
 * Mientras se ve "Pensando…" y en el chat queda solo la respuesta final.
 */
object Cerebro {
    enum class Pide { CODIGO, BUSCAR, INFO }
    /** El cerebro que escogiste en Ajustes. [key] = la que ocupa. */
    enum class Quien(val id: String, val nombre: String, val key: String) { NEMOTRON("nemotron", "Nemotron", "NVIDIA"), GEMINI("gemini", "Gemini", "Gemini"), AUTO("", "Automático", "") }

    /** El que está marcado en Ajustes */
    val escogido: Quien get() = Ajustes.cerebroNube.let { x -> Quien.values().firstOrNull { it.id == x } } ?: Quien.NEMOTRON
    /** Nemotron viene puesto, pero todavía no hay key de NVIDIA: mientras, contestan las otras que haya */
    val esperaNemotron get() = escogido == Quien.NEMOTRON && !Ajustes.cerebroAMano && !Nvidia.hay
    /** El que contesta de verdad. Ponerlo = lo escogiste tú. */
    var elegido: Quien
        get() = if (esperaNemotron) Quien.AUTO else escogido
        set(v) { callar(); Ajustes.escogeCerebro(v.id); quien = ""; Historial.repintar() }
    val conNemotron get() = elegido == Quien.NEMOTRON && Nvidia.hay
    val conGemini get() = elegido == Quien.GEMINI && Gemini.hay
    /** "" = ya tiene su key */
    fun faltaDe(q: Quien) = if (q == Quien.NEMOTRON && !Nvidia.hay || q == Quien.GEMINI && !Gemini.hay) falta(q.key) else ""

    /** En esta pregunta Gemini ya lo intentó: false = no pudo, true = no supo */
    internal var yaGemini: Boolean? = null
        private set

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
    fun callar() { yaNoVigiles(); turno++; Nvidia.callar(); Nemotron.callar(); Rescate.callar(); GroqTurbo.callar(); CerebroLocal.callar(); Historial.pensando = false }

    // ================= El tiempo =================
    private const val PLATICA_MS = 70_000L
    private const val CODIGO_MS = 175_000L
    /** La hora (elapsedRealtime) en que se acaba el tiempo de esta pregunta, contando a todos. El cerebro del cel va aparte: ese se ve escribir. */
    @Volatile internal var fin = 0L
        private set
    /** Las veces que esta pregunta ya esperó porque NVIDIA está lleno (429): 2 en total, conteste quien conteste */
    @Volatile internal var van = IntArray(1)
        private set
    private var vigia: Runnable? = null
    internal fun yaNoVigiles() { vigia?.let { Skills.main.removeCallbacks(it) }; vigia = null }
    /** Empieza a contar. Si una conexión no se deja cortar, de todos modos no se queda en "Pensando…". */
    private fun aContar(ctx: Context, t: String, manda: String, q: Pide) {
        yaNoVigiles()
        val dura = if (q == Pide.CODIGO) CODIGO_MS else PLATICA_MS
        fin = SystemClock.elapsedRealtime() + dura
        van = IntArray(1)
        val mio = turno
        vigia = Runnable {
            vigia = null
            if (mio != turno || !Historial.pensando || CerebroLocal.trabajando) return@Runnable
            val mudo = Rescate.mudo
            Nvidia.callar(); Nemotron.callar(); Rescate.callar(); GroqTurbo.callar()
            Rescate.mudo = mudo
            Nvidia.nadiePudo(ctx.applicationContext, t, manda, q)
        }.also { Skills.main.postDelayed(it, dura + 4000) }
    }

    /** Una petición que se corta al pasar [ms], o si [corte] o [sigue] dicen que ya no. Si se pasó de tiempo lanza SocketTimeoutException, también cuando llega a gotas. Fuera del hilo principal. */
    internal fun <T> conTope(ms: Long, sigue: () -> Boolean, corte: Red.Corte?, pide: (Red.Corte) -> T): T {
        val suyo = Red.Corte()
        val hasta = SystemClock.elapsedRealtime() + ms
        val ve = object : Runnable {
            @Volatile var acabo = false
            @Volatile var vencio = false
            override fun run() {
                if (acabo) return
                vencio = SystemClock.elapsedRealtime() >= hasta
                if (vencio || corte?.cortado == true || !sigue()) suyo.cortar() else Skills.main.postDelayed(this, 250)
            }
        }
        Skills.main.postDelayed(ve, 250)
        try { return pide(suyo) } catch (e: java.io.IOException) { throw if (ve.vencio) java.net.SocketTimeoutException() else e }
        finally { ve.acabo = true; Skills.main.removeCallbacks(ve) }
    }

    private fun hayPara(q: Pide) = GroqTurbo.prendido || Gemini.hay || if (q == Pide.BUSCAR) Tavily.hay else Nvidia.hay || q == Pide.INFO && Tavily.hay
    private val sinKeys get() = !GroqTurbo.prendido && !Gemini.hay && !Nvidia.hay && !Tavily.hay && !Servidor.hay
    fun falta(u: String) = Fallas.falta(u)

    /** Lo que no fue comando: lo piensa y lo dice. [manda] = lo que lee el cerebro, si trae un archivo tuyo pegado. */
    fun preguntar(ctx: Context, t: String, manda: String = t) {
        callar()
        if (Nvidia.pegoKey(t)) return
        val q = que(t, manda)
        yaGemini = null
        desde = SystemClock.elapsedRealtime()
        aContar(ctx, t, manda, q)
        // GRATIS: el código y buscar en internet son de PRO. Sin preguntas, contesta el del cel si ya lo tienes.
        // Sin ninguna key ni con PRO jalaría: primero se dice eso, con su botón.
        Plan.freno(q)?.let { Historial.agregar("user", t, local = true); Comandos.responder(if (!sinKeys) it else if (Plan.pro) Fallas.SIN_KEYS else Fallas.SIN_KEYS_PRO); return }
        if (Plan.sinPreguntas && hayInternet(ctx) && (hayPara(q) || Servidor.hay)) {
            val no = { Comandos.responder(Plan.yaNoHay()) }
            if (!local(ctx, t, manda, q, siNo = no)) { Historial.agregar("user", t, local = true); no() }
            return
        }
        if (Servidor.hay && elegido == Quien.AUTO && hayInternet(ctx)) { Historial.agregar("user", t); alServidor(ctx, t, manda, q); return }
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
                    aContar(ctx, t, manda, q)      // lo que tardó el servidor no se les quita a tus keys
                    if (!hayPara(q) && !CerebroLocal.puede(ctx)) { if (hayInternet(ctx)) Fallas.di(Fallas.NINGUNO) else Nvidia.sinInternet(ctx, t); return@post }
                    Historial.quitarUltimoSiEsUsuario(); seguirSolo(ctx, t, manda, q)
                }
            }
        }
    }

    private fun seguirSolo(ctx: Context, t: String, manda: String, q: Pide) {
        if (q != Pide.BUSCAR && hayInternet(ctx)) {
            if (conNemotron) { Nemotron.preguntar(ctx, t, manda, q); return }
            if (conGemini && yaGemini == null) {
                Historial.agregar("user", t)
                Rescate.gemini(ctx, t, manda, q == Pide.CODIGO, GroqTurbo.loUltimo()) { noSupo ->
                    yaGemini = noSupo
                    Historial.pensando = false; Historial.quitarUltimoSiEsUsuario(); seguirSolo(ctx, t, manda, q)
                }
                return
            }
        }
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

    private fun keyDe(q: Pide) = if (q != Pide.BUSCAR && escogido != Quien.AUTO) escogido.key else when (q) { Pide.CODIGO -> "NVIDIA"; Pide.BUSCAR -> "Tavily"; Pide.INFO -> "Groq" }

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

    /** La pregunta ya está en el chat. [dijo] = lo que contestó el anterior si no supo. [busco] = Tavily ya lo intentó. [conNvidia] = todavía no se le pregunta a NVIDIA: va al final. */
    fun seguir(ctx: Context, t: String, manda: String, q: Pide, dijo: String?, busco: Boolean = false, conNvidia: Boolean = true) {
        val platica = GroqTurbo.loUltimo()
        if (GroqTurbo.prendido && !GroqTurbo.activo(ctx) && !Gemini.hay && !(conNvidia && Nvidia.hay)) GroqTurbo.olvidarFallas()      // es el único que queda: aunque acabe de fallar, se intenta
        if (!GroqTurbo.activo(ctx) || fin - SystemClock.elapsedRealtime() < 3000) { Rescate.pasar(ctx, t, manda, q, dijo, platica, busco, conNvidia); return }
        Historial.pensando = true
        va("GROQ")
        GroqTurbo.preguntar(t, manda.takeIf { q == Pide.CODIGO }, fin) { r ->
            if (r != null && Rescate.juzgar(t, r) == Rescate.Que.BIEN) entregar(ctx, t, r)
            else Rescate.pasar(ctx, t, manda, q, r ?: dijo, platica, busco, conNvidia)
        }
    }

    /** La respuesta final, de quien sea: al chat y a la voz. Si pediste un archivo, se guarda y sale su link. */
    fun entregar(ctx: Context, t: String, r: String, fuentes: String = "", delCel: Boolean = false) {
        // GRATIS espera de 5 a 8 segundos aunque ya esté lista. El del cel ya tarda solo.
        yaNoVigiles()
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
        Rescate.decir(if (Platica.activa) Hablado.corto(limpio) else if (conCodigo) "El código está listo. Si lo quieres en archivo, di: dame el archivo." else Persona.recortar(limpio, 700, corta = true))
    }

    // ================= El cuestionario =================
    val puedeCuestionario get() = GroqTurbo.prendido || Gemini.hay || Nvidia.hay

    /** Una tarea suelta: Groq y, si no puede, Gemini, y luego NVIDIA. null = nadie pudo. */
    fun simple(ctx: Context, sistema: String, texto: String, listo: (String?) -> Unit) {
        callar()         // la pregunta que estuviera pensando ya no cuenta
        if (Plan.sinPreguntas) { listo(null); return }
        val hasta = SystemClock.elapsedRealtime() + PLATICA_MS
        fun gemini() {
            if (!Gemini.hay && !Nvidia.hay || !hayInternet(ctx)) { listo(null); return }
            Skills.hilo.execute {
                val r = (if (Gemini.hay) try { Gemini.pensar(sistema, emptyList(), texto, fin = hasta).texto.ifEmpty { null } } catch (_: Gemini.NoPudo) { null } else null)
                    ?: try { Nemotron.pensar(sistema, emptyList(), texto, false, { true }, hasta = hasta) } catch (_: Nemotron.NoPudo) { null }
                Skills.main.post { listo(r) }
            }
        }
        if (GroqTurbo.activo(ctx)) GroqTurbo.simple(sistema, texto) { r -> if (r != null) listo(r) else gemini() } else gemini()
    }
}
