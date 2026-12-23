package mx.ultron.voz

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.method.PasswordTransformationMethod
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * Las 2 keys de ULTRON, sin descargar nada: NVIDIA (nvapi-…) solo para código y META (LLM_…) para todo lo demás.
 * Si el que toca falla, sigue Groq, luego Gemini, y al final lo que haya en el cel. Uno nunca hace el trabajo del otro.
 * Sin internet no contesta ni inventa: la pregunta se queda en pausa y la contesta cuando regresa (si bajaste un cerebro local, contesta ese).
 * Cada key va cifrada en Llaves, solo viaja a su servicio y nunca se enseña completa.
 */
object Nvidia {
    const val ID = "nvidia"
    const val PAUSA = "Sin internet, en pausa. Guardé tu pregunta, en cuanto regrese sigo donde me quedé."
    private const val PRUEBA_DICHA = "prueba mis keys"
    private const val HORA = 60 * 60_000L
    const val PASOS = "1. Entra a build.nvidia.com\n2. Crea tu cuenta gratis\n3. Dale a Generate API Key y copia la que empieza con nvapi-"
    const val MALA = "❌ Key incorrecta, revisa que empiece con nvapi-"
    /** De la lista de NVIDIA, los que no platican */
    private val NO_CHAT = Regex("embed|guard|safety|detector|translate|nvclip|retriev|rerank|reward|decision|decider|gliner|starcoder|cosmos|ising|parse|ocr|asr|tts|pii")

    /** Los modelos van en orden de preferencia. Antes de usar uno se ve si sigue en /v1/models, porque los cambian y los retiran. */
    enum class Quien(val id: String, val nombre: String, val base: String, val modelos: List<String>, val forma: Regex, val mala: String, val pasos: String, val sirve: String) {
        NVIDIA(ID, "NVIDIA", "https://integrate.api.nvidia.com/v1", listOf("nvidia/nemotron-3.5-lightning-30b-a3b", "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning"),
            Regex("nvapi-[A-Za-z0-9_-]{20,200}"), MALA, PASOS, "código"),
        META("meta", "META", "https://api.meta.ai/v1", listOf("muse-spark-1.3", "muse-wonder-1.0", "muse-ember-1.1"),
            Regex("LLM[_|][A-Za-z0-9_|.=-]{16,390}"), "❌ Key incorrecta, revisa que empiece con LLM_", "1. Entra a dev.meta.ai\n2. Crea tu cuenta\n3. Crea una API Key y copia la que empieza con LLM_", "info");

        @Volatile internal var keyMala = false
        @Volatile internal var pausa = 0L            // hasta cuándo se deja descansar
        internal var avisado = false
        val hay get() = Llaves.de(id).isNotEmpty()
        private val llave get() = if (this == NVIDIA) "activo" else "activo_$id"
        var activo: Boolean
            get() = p().getBoolean(llave, true)
            set(v) = p().edit().putBoolean(llave, v).apply()
        val listo get() = hay && activo
    }

    private enum class Tarea(val quien: Quien, val tokens: Int, val segundos: Int) {
        PLATICA(Quien.META, 3000, 40),
        TEXTO(Quien.META, 6000, 150),
        CODIGOS(Quien.NVIDIA, 6000, 150)
    }
    private class NoPudo(val dicho: String, val mala: Boolean = false, val red: Boolean = false) : Exception(dicho)

    private val hilo = Executors.newCachedThreadPool()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var turno = 0
    private var saltar = false                  // esta pregunta ya pasó por aquí: que siga Groq
    private var letreroVisto = ""

    private fun p() = Ajustes.ctx.getSharedPreferences("nvidia", Context.MODE_PRIVATE)
    var activo: Boolean
        get() = Quien.NVIDIA.activo
        set(v) { Quien.NVIDIA.activo = v }
    val hay get() = Quien.NVIDIA.hay
    /** Hay una de las 2 keys: ya no se ofrece descargar nada */
    private val alguna get() = Quien.values().any { it.hay }
    private val algunaLista get() = Quien.values().any { it.listo }
    fun tapada(k: String) = k.take(if (k.startsWith("nvapi-")) 6 else 4) + "****" + k.takeLast(4)

    private fun hayOtro(ctx: Context) = GroqTurbo.prendido || Gemini.hay || UltronBrainLocal.disponible(ctx) || Cerebro7B.instalado(ctx)

    /** Le toca y puede. Si acaba de fallar descansa un minuto, siempre que haya otro que conteste. */
    private fun puede(q: Quien, ctx: Context) = q.listo && hayInternet(ctx) && ((!q.keyMala && SystemClock.elapsedRealtime() >= q.pausa) || !hayOtro(ctx))
    fun lista(ctx: Context) = Quien.values().any { puede(it, ctx) }

    // ================= La key =================
    /** null = guardada */
    fun guardar(texto: String, q: Quien = Quien.NVIDIA): String? {
        val k = texto.filter { !it.isWhitespace() && it != '\u200B' && it != '\uFEFF' }
        if (k.isEmpty()) return "Pega tu key primero."
        Quien.values().firstOrNull { it != q && k.matches(it.forma) }?.let { return "Esa es la key de ${it.nombre}, no la de ${q.nombre}." }
        if (!k.matches(q.forma)) return q.mala
        Llaves.guardar(q.id, k)?.let { return it }
        repintarDescarga()
        prender(q)
        return null
    }

    private fun prender(q: Quien) {
        q.activo = true; q.keyMala = false; q.pausa = 0; q.avisado = false
        if (GroqTurbo.key.isNotEmpty()) Ajustes.groqActivo = true      // el que sigue si falla
        noTapar()
    }

    /** Con la key ya tiene con qué pensar: la pantalla de descarga no tapa el chat */
    private fun noTapar() { if (alguna && !UltronBrainLocal.disponible(Ajustes.ctx) && !DescargaCerebro.activa() && !Ajustes.sinCerebro) Ajustes.sinCerebro = true }

    // ================= Con la key no hace falta descargar =================
    /** Lo que decía "descárgalo": con la key puesta ya no se pide */
    @JvmStatic fun sinDescargar(t: String) = if (!alguna) t else if (algunaLista) "Intenta de nuevo en un momento." else "Tus keys están guardadas. Di: usa META, o usa NVIDIA."
    /** El botón "Descargar ULTRON CODE" ni se ve: con la key, solo se baja si lo pides con la voz */
    @JvmStatic fun verDescarga(v: View, como: Int) { descarga = java.lang.ref.WeakReference(v) to como; v.visibility = if (alguna) View.GONE else como }
    private var descarga: Pair<java.lang.ref.WeakReference<View>, Int>? = null
    /** Pusiste o borraste una key con la pantalla abierta: el botón cambia ahí mismo, sin salir y volver a entrar */
    private fun repintarDescarga() { main.post { descarga?.let { (v, como) -> v.get()?.let { verDescarga(it, como) } } } }
    /** Lo mismo con "DESCARGAR CEREBRO" en Ajustes. Si ya va bajando, sí se ve. */
    @JvmStatic fun ofreceDescarga() = ModeloCerebro.sePuede() && (!alguna || DescargaCerebro.activa())
    @JvmStatic fun manual(t: String) = if (!alguna) t else if (t.startsWith("Al terminar")) "Ya tienes tu key: no hay que descargar nada. ULTRON piensa por internet: META para información y NVIDIA para código. Si falla, sigue con Groq y Gemini. Sin internet, guarda tu pregunta y la contesta cuando regrese. La Key de Fish Audio, para hablar con la voz de Gojo, es opcional."
        else "Para código, pídelo en el chat: \"crea un archivo juego.py\". Luego di \"guárdalo como juego.py\" y queda en Descargas."
    /** En vez de "Primero descarga ULTRON CODE". null = lo de siempre */
    fun enVezDeCode(): String? = if (!alguna) null else if (!hay) "No necesitas descargar ULTRON CODE. Para código, pon tu key de NVIDIA en Ajustes, en Keys" else (if (activo) "" else "Di: usa NVIDIA. ") + "No necesitas descargar ULTRON CODE. Con tu key de NVIDIA, pídeme el código aquí mismo"
    /** Para no decir "falta ULTRON CODE" */
    fun oInstalado(ctx: Context) = alguna || Cerebro7B.instalado(ctx)
    /** "Crea un archivo juego.py" sin ULTRON CODE: lo hace NVIDIA */
    fun haceArchivo(ctx: Context, original: String) = hay && activo && !Cerebro7B.instalado(ctx) && Archivos.pideAbrir(original) == null && Archivos.pideCrear(original)
    /** Para "guárdalo como juego.py": el último código de este chat, si no hay ULTRON CODE */
    fun ultimoCodigo(ctx: Context): Pair<ChatMedia.Parte, String>? {
        if (!alguna || Cerebro7B.instalado(ctx)) return null
        val l = Historial.todos()
        for (i in l.indices.reversed()) if (l[i].rol == "assistant" && l[i].media.isEmpty()) {
            val p = ChatMedia.partes(l[i].texto).filter { it.codigo }.maxByOrNull { it.texto.length } ?: continue
            return p to (l.take(i).lastOrNull { it.rol == "user" }?.texto ?: "")
        }
        return null
    }

    // ================= Sin internet: en pausa =================
    /** No hay internet ni un cerebro en el cel que conteste */
    private fun sinRed(ctx: Context) = alguna && (algunaLista || GroqTurbo.prendido) && !hayInternet(ctx) && !UltronBrainLocal.disponible(ctx) && !Cerebro7B.instalado(ctx)

    /** Para la pantalla y las pruebas: "" o PAUSADO_SIN_INTERNET */
    val estado: String get() = p().getString("estado", "") ?: ""
    private var reanudada = ""
    private var enEspera = false
    private var callado = 0
    private var vigilando = false
    private val sigueR = Runnable { enEspera = false; reanudar() }
    private val vigia = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) { if (c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) main.post { luego(1500) } }
    }

    /** Lo que preguntaste sin internet y cuándo. Se queda en el cel, también si cierras ULTRON. */
    private fun cola(): List<Pair<String, Long>> = try { JSONArray(p().getString("pending_question", "[]")).let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> o.getString("t") to o.getLong("hora") } } } } catch (_: Exception) { emptyList() }
    private fun cola(l: List<Pair<String, Long>>) { p().edit().putString("estado", if (l.isEmpty()) "" else "PAUSADO_SIN_INTERNET").putString("pending_question", JSONArray().apply { l.forEach { put(JSONObject().put("t", it.first).put("hora", it.second)) } }.toString()).commit() }

    private fun pausar(t: String) {
        Historial.pensando = false
        Historial.agregar("user", t, local = true)
        encolar(t)
        Comandos.responder(PAUSA)
    }
    private fun encolar(t: String) {
        val l = cola().filter { it.first != t }; val x = t to System.currentTimeMillis()
        cola(if (t == reanudada) listOf(x) + l else l + x)      // se volvió a ir a media respuesta: sigue siendo la primera
        vigilar()
    }

    private fun vigilar() {
        if (vigilando) return
        try { Ajustes.ctx.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(vigia); vigilando = true } catch (_: Exception) { }
    }
    private fun luego(ms: Long) { if (enEspera) return; enEspera = true; main.postDelayed(sigueR, ms) }

    /** Regresó el internet: contesta lo que quedó en pausa, una por una y sin cortar lo que esté diciendo */
    private fun reanudar() {
        val ctx = Ajustes.ctx
        val l = cola()
        if (l.isEmpty()) {
            if (vigilando) { vigilando = false; try { ctx.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(vigia) } catch (_: Exception) { } }
            return
        }
        vigilar()
        if (!hayInternet(ctx)) return
        val (t, hora) = l.first()
        // Borraste el chat: esa pregunta ya no la quieres
        if (t != PRUEBA_DICHA && Historial.todos().none { it.rol == "user" && normalizar(it.texto) == normalizar(t) }) { cola(l.drop(1)); luego(100); return }
        // Pasó rato y no estás viendo ULTRON: no se pone a hablar solo, la contesta cuando lo abras
        if (!Sistema.appVisible && System.currentTimeMillis() - hora > 15 * 60_000) return
        if (Historial.pensando || Historial.trabajando != null || Cuestionario.activo) { luego(2000); return }
        // Si la voz del cel se traba, no espera para siempre
        if (Voz.hablando && callado++ < 45) { luego(2000); return }
        callado = 0
        cola(l.drop(1))
        if (t == PRUEBA_DICHA) { probarConVoz(Quien.values().filter { it.hay }); luego(3000); return }
        reanudada = t
        Historial.agregar("assistant", "Regresó el internet. Continúo con tu pregunta.", local = true)
        Cerebro.preguntar(ctx, t)
        luego(3000)
    }

    // ================= Contestar =================
    fun callar() { turno++ }

    // ----- El router: ¿código o lo demás? -----
    private const val LENGUAJE = "(?:python|javascript|typescript|js|html|css|kotlin|java|sql|php|bash|react|c\\+\\+)"
    private const val HAZ = "(?:haz|hazme|hagas|hacer|crea|creame|crear|escribe|escribeme|genera|generame|programa|programame|desarrolla|arregla|arreglame|corrige|corrigeme|repara|optimiza|modifica|mejora)"
    private val PIDE_HACER = Regex("\\b$HAZ (?:(?!cuento|poema|ensayo|historia|carta|resumen)\\S+ ){0,3}?(?:codigos?|scripts?|funcion|app|aplicacion|skill|programita|macro|programa (?:en|que|para)|pagina web|$LENGUAJE)\\b")
    private val DEPURA = Regex("\\b(?:debug|debuguea|debuggea|depura|bugs?)\\b|\\b(?:arregla|arreglame|corrige|corrigeme|repara|soluciona|resuelve|explica|explicame|revisa) (?:(?:el|este|ese|un|mi|estos|los) )?error(?:es)?\\b(?! (?:de|en) (?:ortografia|la carta|el texto|gramatica))")
    private val HABLA_DE_CODIGO = Regex("\\bcodigos?\\b(?! (?:postal|qr|de barras|penal|civil|fiscal|de area|de vestimenta|de descuento|de verificacion|de etica|morse|genetico|da vinci))|\\b(?:script|programame|$LENGUAJE)\\b")
    /** "Qué es…", "dime más", "dame más info de eso": va a META aunque mencione código */
    private val DE_INFO = Regex("^(?:(?:oye|ultron|y|ok|ahora|mejor|por favor) )*(?:que (?:es|son|significa|opinas|paso|diferencia)|quien|cuando|dime mas|cuentame|(?:dame|quiero|necesito) (?:mas )?(?:info|informacion|ideas|detalles)|mas (?:info|informacion)|historia|noticias|traduce|traduceme|traduccion|resume|resumeme|ayudame a planear)\\b")
    /** Justo después de un código: "agrégale un botón", "no jala" */
    private val SIGUE_CODIGO = Regex("^(?:(?:oye|ultron|y|ok|ahora|pero|mejor|por favor|tambien) )*(?:agrega|agregale|ponle|quita|quitale|cambia|cambiale|arreglalo|corrigelo|mejoralo|hazlo|haz que|optimizalo|modificalo|completalo|termina el|no (?:jala|funciona|sirve|compila|corre)|(?:me )?(?:da|marca|sale) (?:un |este )?error)\\b")
    private val Y_EXPLICA = Regex("\\b(?:y|e|tambien|ademas|luego|despues)\\b.{0,25}?\\b(?:expli\\w+|como (?:funciona|jala|sirve)|para que sirve|(?:mas )?(?:info|informacion)|que (?:hace|es))\\b")
    private val DE_TEXTO = Regex("\\b(ensayo|articulo|redacta|redactame|texto largo|carta larga|cuento largo|historia larga|resumen largo|a detalle|detalladamente|muy completo)\\b")

    private fun deCodigo(t: String, n: String) = Archivos.pideCrear(t) || PIDE_HACER.containsMatchIn(n) || DEPURA.containsMatchIn(n) ||
        (!DE_INFO.containsMatchIn(n) && ("```" in t || HABLA_DE_CODIGO.containsMatchIn(n) || (SIGUE_CODIGO.containsMatchIn(n) && Historial.todos().lastOrNull { it.rol == "assistant" }?.texto?.contains("```") == true)))

    /** A quién le toca: código = NVIDIA, lo demás = META. Público para las pruebas. */
    fun toca(t: String) = tareaDe(t).quien
    private fun tareaDe(t: String): Tarea { val n = normalizar(t); return if (deCodigo(t, n)) Tarea.CODIGOS else if (t.length > 1200 || DE_TEXTO.containsMatchIn(n)) Tarea.TEXTO else Tarea.PLATICA }
    /** "Hazme el código y explícame cómo funciona": el código es de NVIDIA y la explicación de META */
    fun losDos(t: String) = normalizar(t).let { n -> (PIDE_HACER.containsMatchIn(n) || Archivos.pideCrear(t)) && Y_EXPLICA.containsMatchIn(n) }

    /** true = se encarga NVIDIA o META. false = que siga el camino de siempre. */
    fun atender(ctx: Context, t: String): Boolean {
        if (saltar) { saltar = false; return false }
        // Pegaste una key en el chat: se guarda y no se le manda a nadie
        val pegadas = Quien.values().mapNotNull { q -> q.forma.find(t)?.let { q to it.value } }
        if (pegadas.isNotEmpty()) {
            Historial.agregar("user", pegadas.fold(t) { x, (q, _) -> x.replace(q.forma) { m -> tapada(m.value) } }, local = true)
            Comandos.responder(pegadas.joinToString(" ") { (q, k) -> guardar(k, q) ?: "Listo. Guardé tu key de ${q.nombre} para ${q.sirve}." })
            return true
        }
        if (sinRed(ctx)) { pausar(t); return true }
        if (!algunaLista || !hayInternet(ctx)) return false
        val tarea = tareaDe(t)
        val q = tarea.quien
        val va = puede(q, ctx)
        // No le toca al otro: sigue Groq con su cadena, o el cerebro del cel
        if (!va && (GroqTurbo.prendido || UltronBrainLocal.disponible(ctx) || Cerebro7B.instalado(ctx))) return false
        val c = ctx.applicationContext
        val mio = ++turno
        val sigue = { mio == turno }
        val explica = va && tarea == Tarea.CODIGOS && Quien.META.listo && losDos(t)
        val platica = GroqTurbo.loUltimo()
        val conGroq = GroqTurbo.prendido
        Historial.agregar("user", t)
        Historial.pensando = true
        hilo.execute {
            var r: String? = null
            var falla: String? = null
            var mala = false
            if (!va) falla = if (q.hay && !q.activo) "${q.nombre} está apagada" else if (q.hay) "${q.nombre} no respondió correctamente" else "Para ${if (q == Quien.NVIDIA) "código" else "eso"} falta tu key de ${q.nombre}"
            else try { r = pensar(if (explica) SOLO_CODIGO else sistema(tarea), platica, t.take(12000), tarea, sigue) }
            catch (e: NoPudo) {
                falla = e.dicho; mala = e.mala
                if (e.red) for (i in 1..4) if (hayInternet(c)) Thread.sleep(400)      // Android tarda tantito en darse cuenta de que se fue
            }
            catch (e: Exception) { Log.w("ULTRON", "${q.nombre}: ${e.javaClass.simpleName}"); falla = "${q.nombre} no respondió correctamente" }
            val dijo = r
            if (r != null && !explica && Rescate.juzgar(t, r) == Rescate.Que.NO_SABE) r = null
            if (r != null && explica) r = "Código, hecho por NVIDIA:\n${if ("```" in r) r else "```\n$r\n```"}\n\n" + explicar(t, r, sigue)
            // Sin Groq prendido, sigue Gemini
            if (r == null && !conGroq && Gemini.hay && sigue()) r = try {
                val g = Gemini.pensar(UltronBrainLocal.personalidad(turbo = true, completa = true), platica, t.take(4000), sigue)
                g.texto.takeIf { it.isNotEmpty() && Rescate.juzgar(t, it) != Rescate.Que.NO_SABE }
            } catch (_: Gemini.NoPudo) { null }
            main.post {
                if (!sigue()) return@post
                // Se fue a media respuesta: no se pierde
                if (r == null && sinRed(c)) { Historial.quitarUltimoSiEsUsuario(); pausar(t); return@post }
                if (va) { if (falla == null) q.avisado = false else { q.keyMala = mala; q.pausa = SystemClock.elapsedRealtime() + 60_000 } }
                Historial.pensando = false
                if (r != null) { avisar(q, falla, "Gemini"); entregar(t, r!!, tarea) } else seguir(c, t, dijo, falla, q)
            }
        }
        return true
    }

    /** La segunda mitad de "hazme el código y explícame": si META no puede, el código no se pierde */
    private fun explicar(t: String, codigo: String, sigue: () -> Boolean): String {
        val pide = "El usuario pidió: \"${t.take(2000)}\". Otro ya hizo este código:\n\n${codigo.take(12000)}\n\nEscribe solo la explicación que pidió, clara y en orden. No repitas el código."
        val falla = try { return "Explicación, hecha por META:\n" + pensar(sistema(Tarea.TEXTO), emptyList(), pide, Tarea.TEXTO, sigue).replace(Regex("\\*\\*|__|^#+ ", RegexOption.MULTILINE), "") }
            catch (e: NoPudo) { if (e.mala) Quien.META.keyMala = true; e.dicho } catch (_: Exception) { "META no respondió correctamente" }
        return "Falta la explicación: $falla. Di: explícamelo."
    }

    /** No pudo o no supo: la misma pregunta, con Groq y su cadena de siempre (o lo que haya en el cel) */
    private fun seguir(ctx: Context, t: String, dijo: String?, falla: String?, q: Quien) {
        if (!GroqTurbo.prendido && !UltronBrainLocal.disponible(ctx) && !Cerebro7B.instalado(ctx)) {
            Comandos.responder(if (dijo != null) "No encontré respuesta. Reformula la pregunta para intentar de nuevo." else "${falla!!.replaceFirstChar { it.uppercase() }}. " +
                if (!q.hay) "Pégala en Ajustes, en Keys." else if (!q.activo) "Di: usa ${q.nombre}." else if (q.keyMala) "Revisa tu key en Ajustes, en Keys." else "Intenta de nuevo en un momento.")
            return
        }
        Historial.quitarUltimoSiEsUsuario()      // el que sigue la vuelve a poner
        saltar = true
        try { Cerebro.preguntar(ctx, t) } finally { saltar = false }
        avisar(q, falla, if (GroqTurbo.prendido) "Groq" else "el cerebro local")
    }

    /** Una vez, no en cada pregunta. Solo se escribe, para no estorbarle a la respuesta. */
    private fun avisar(q: Quien, falla: String?, con: String) {
        if (falla == null || q.avisado) return
        q.avisado = true
        Historial.agregar("assistant", "${falla.replaceFirstChar { it.uppercase() }}. Continúo con $con.", local = true)
    }

    private fun entregar(t: String, r: String, tarea: Tarea) {
        val codigo = "```" in r
        val limpio = if (codigo) r else r.replace(Regex("\\*\\*|__|^#+ ", RegexOption.MULTILINE), "").trim()
        val dicho = if (tarea == Tarea.PLATICA && !codigo) UltronBrainLocal.recortar(limpio, 700) else limpio
        GroqTurbo.recordar(t, dicho)
        UltronBrainLocal.platicaNueva()
        Historial.agregar("assistant", dicho)
        Voz.decir(if (codigo) "El código está listo. Para guardarlo, di: guárdalo como archivo." else if (tarea == Tarea.PLATICA) dicho else UltronBrainLocal.recortar(dicho, 700, corta = true))
    }

    private const val SOLO_CODIGO = "Eres ULTRON, un programador experto. Entrega el código completo y que funcione, en un solo bloque con ```. No lo expliques: la explicación va aparte."
    private fun sistema(q: Tarea) = when (q) {
        Tarea.PLATICA -> UltronBrainLocal.personalidad(turbo = true)
        Tarea.CODIGOS -> "Eres ULTRON, un programador experto. Entrega el código completo y que funcione, en un solo bloque con ```, y una explicación corta en español de México. Tono profesional."
        Tarea.TEXTO -> "Eres ULTRON, un asistente profesional. Escribe en español de México, completo, claro y bien ordenado en párrafos, sin asteriscos ni gatos. No inventes datos: si algo no lo sabes, dilo."
    }

    private fun mensaje(rol: String, t: String) = JSONObject().put("role", rol).put("content", t)

    // ================= Qué modelos están vivos =================
    private val muertos = java.util.concurrent.ConcurrentHashMap<String, Long>()     // dio 404: no se insiste

    private class Lista(val codigo: Int, val ids: List<String>)
    private fun pedirLista(q: Quien, k: String): Lista {
        val c = java.net.URL("${q.base}/models").openConnection() as java.net.HttpURLConnection
        try {
            c.connectTimeout = 6000; c.readTimeout = 8000; c.instanceFollowRedirects = false
            c.setRequestProperty("Authorization", "Bearer $k"); c.setRequestProperty("Accept", "application/json")
            val n = c.responseCode
            val a = if (n in 200..299) JSONObject(c.inputStream.use { String(it.readBytes(), Charsets.UTF_8) }).getJSONArray("data") else JSONArray()
            return Lista(n, (0 until a.length()).map { a.getJSONObject(it).getString("id") })
        } finally { c.disconnect() }
    }

    /** Los que tiene ahorita. Se le pregunta cada hora, y luego luego si uno dio 404. Vacío = no quiso enseñar su lista. */
    private fun vivos(q: Quien, k: String): List<String> {
        val guardados = try { JSONArray(p().getString("modelos_${q.id}", "[]")).let { a -> (0 until a.length()).map { a.getString(it) } } } catch (_: Exception) { emptyList() }
        if (guardados.isNotEmpty() && System.currentTimeMillis() - p().getLong("hora_${q.id}", 0) in 0 until HORA) return guardados
        val l = try { pedirLista(q, k) } catch (e: Exception) {
            Log.w("ULTRON", "${q.nombre} modelos: ${e.javaClass.simpleName}")
            if (guardados.isNotEmpty()) return guardados
            throw NoPudo("no hubo conexión con ${q.nombre}", red = true)
        }
        if (l.codigo == 401) throw NoPudo("la key de ${q.nombre} no es válida", mala = true)
        if (l.ids.isEmpty()) { Log.w("ULTRON", "${q.nombre} modelos: error ${l.codigo}"); return guardados }
        p().edit().putString("modelos_${q.id}", JSONArray(l.ids).toString()).putLong("hora_${q.id}", System.currentTimeMillis()).apply()
        return l.ids
    }

    /** Los preferidos que siguen vivos, y al final otro de chat que tenga. De META, nunca los "contributor": esos entrenan con lo que preguntas. */
    private fun escoger(q: Quien, vivos: List<String>): List<String> {
        val ya = System.currentTimeMillis()
        fun vive(m: String) = ya - (muertos[m] ?: 0L) > HORA
        if (vivos.isEmpty()) return q.modelos.filter { vive(it) }
        val sirven = vivos.filter { vive(it) }
        val otro = if (q == Quien.META) sirven.filter { it !in q.modelos && it.matches(Regex("muse-spark-\\d+(?:\\.\\d+)*")) }.maxOrNull()
            else sirven.firstOrNull { it !in q.modelos && !NO_CHAT.containsMatchIn(it.lowercase()) }
        return q.modelos.filter { it in sirven } + listOfNotNull(otro)
    }

    /** Fuera del hilo principal. Prueba los modelos en orden. */
    private fun pensar(sistema: String, platica: List<Pair<String, String>>, pregunta: String, q: Tarea, sigue: () -> Boolean): String {
        val quien = q.quien; val suNombre = quien.nombre
        val k = Llaves.de(quien.id)
        val msgs = JSONArray().put(mensaje("system", sistema))
        for ((yo, el) in platica) msgs.put(mensaje("user", yo)).put(mensaje("assistant", el))
        msgs.put(mensaje("user", pregunta))
        val fin = SystemClock.elapsedRealtime() + q.segundos * 1000L
        var dicho = "$suNombre no respondió correctamente"
        var negadas = 0
        val modelos = escoger(quien, vivos(quien, k))
        if (modelos.isEmpty()) throw NoPudo("$suNombre no tiene modelos disponibles")
        for (m in modelos) {
            // Que piense menos y conteste rápido. Si el modelo no acepta esa opción (400 o 422), va otra vez sin ella.
            for (directo in listOf(true, false)) {
                if (!sigue()) throw NoPudo("lo cancelaste")
                val queda = fin - SystemClock.elapsedRealtime()
                if (queda < 3000) throw NoPudo("$suNombre tardó demasiado")
                val j = JSONObject().put("model", m).put("messages", msgs).put("max_tokens", q.tokens).put("stream", false)
                if (directo || quien == Quien.NVIDIA) j.put("temperature", if (q == Tarea.CODIGOS) 0.3 else Ajustes.temperatura)
                if (directo) if (quien == Quien.NVIDIA) j.put("chat_template_kwargs", JSONObject().put("enable_thinking", false).put("thinking", false)) else if (q == Tarea.PLATICA) j.put("reasoning_effort", "low")
                val r = try { Red.postRapido("${quien.base}/chat/completions", mapOf("Authorization" to "Bearer $k", "Accept" to "application/json"), j.toString(), minOf(queda, if (q == Tarea.PLATICA) 18_000L else 80_000L).toInt()) }
                    catch (e: java.net.SocketTimeoutException) { Log.w("ULTRON", "$suNombre $m tardó"); dicho = "$suNombre tardó demasiado"; break }
                    catch (e: Exception) { Log.w("ULTRON", "$suNombre sin conexión: ${e.javaClass.simpleName}"); throw NoPudo("no hubo conexión con $suNombre", red = true) }      // sin el mensaje: podría traer la key
                if (r.codigo in 200..299) {
                    val t = try { JSONObject(r.cuerpo).getJSONArray("choices").getJSONObject(0).getJSONObject("message").let { if (it.isNull("content")) "" else it.optString("content") } } catch (_: Exception) { "" }
                        .replace(Regex("(?s)<think>.*?(</think>|$)"), "").trim()
                    if (t.isNotEmpty()) return t
                    Log.w("ULTRON", "$suNombre $m contestó vacío")
                    break
                }
                Log.w("ULTRON", "$suNombre $m error ${r.codigo}")
                if (directo && (r.codigo == 400 || r.codigo == 422)) continue
                if (r.codigo == 401 || (r.codigo == 403 && "Authorization failed" in r.cuerpo)) throw NoPudo("la key de $suNombre no es válida", mala = true)
                if (r.codigo == 404 || r.codigo == 410) { muertos[m] = System.currentTimeMillis(); p().edit().putLong("hora_${quien.id}", 0).apply() }
                if (r.codigo == 403) { negadas++; if (quien == Quien.META) throw NoPudo(META_403, mala = true) }
                if (r.codigo == 402) throw NoPudo("tu cuenta de $suNombre no tiene saldo")
                if (r.codigo == 429) dicho = "la cuota de $suNombre se agotó por ahora"
                break
            }
        }
        if (negadas == modelos.size) throw NoPudo("la key de $suNombre no es válida", mala = true)
        throw NoPudo(dicho)
    }

    private const val META_403 = "META rechazó la conexión: la key no sirve o META no da servicio en tu país"
    private fun enPausa(q: Quien) = "Sin conexión con ${q.nombre}, en pausa. Tu key sigue guardada."

    /**
     * [Probar mi key]. Fuera del hilo principal. Una sola llamada mínima al chat: /v1/models de NVIDIA da 200 hasta con una key falsa y no confirma nada.
     * NVIDIA contesta 401 sin key y 403 con una mala. META, 401 en los dos casos, también en su /v1/models (revisado el 23 dic 2026).
     */
    fun probar(q: Quien = Quien.NVIDIA): String {
        val k = Llaves.de(q.id)
        var falla = "cambió sus modelos"
        for (m in q.modelos) {
            val j = JSONObject().put("model", m).put("messages", JSONArray().put(mensaje("user", "ping"))).put("max_tokens", 16)
            fun va() = Red.postRapido("${q.base}/chat/completions", mapOf("Authorization" to "Bearer $k", "Accept" to "application/json"), j.toString(), 20_000)
            // 400 con la key ya aceptada: 16 fue muy poco para un modelo que siempre piensa. Va otra vez con más.
            val r = try { va().let { if (it.codigo == 400) { j.put("max_tokens", 300); va() } else it } }
                catch (e: Exception) { Log.w("ULTRON", "${q.nombre} prueba: ${e.javaClass.simpleName}"); return enPausa(q) }      // no es error de la key
            Log.i("ULTRON", "${q.nombre} prueba $m ${r.codigo}")
            when (r.codigo) {
                in 200..299 -> { q.keyMala = false; q.pausa = 0; return "✅ ${q.nombre} conectada para ${q.sirve}" }
                404, 410 -> muertos[m] = System.currentTimeMillis()      // ese modelo ya no existe: el que sigue
                401 -> { q.keyMala = true; return q.mala }
                403 -> { q.keyMala = true; return if (q == Quien.META) "❌ $META_403." else q.mala }
                402 -> return "Tu cuenta de ${q.nombre} no tiene saldo. Tu key sigue guardada."
                429 -> return "La cuota de ${q.nombre} se agotó por ahora. Tu key sigue guardada."
                else -> falla = "no respondió correctamente (error ${r.codigo})"      // no es la key: el que sigue
            }
        }
        return "${q.nombre} $falla. Tu key sigue guardada."
    }

    private fun probarConVoz(l: List<Quien>) = hilo.execute {
        val r = l.map { it to probar(it) }
        main.post {
            if (!hayInternet() && r.any { (q, x) -> x == enPausa(q) }) encolar(PRUEBA_DICHA)      // se fue el internet: la prueba también espera
            Comandos.responder(r.joinToString(" ") { (q, x) -> if (x == q.mala) "Tu key de ${q.nombre} no es válida. Pégala de nuevo en Ajustes, en Keys." else x.removePrefix("✅ ").removePrefix("❌ ").trimEnd('.') + "." })
        }
    }

    // ================= Por voz =================
    private const val YO = "^(?:oye )?(?:ultron )?(?:por favor )?"
    // Así escribe el teléfono "NVIDIA" cuando lo dices
    private const val ENV = "nvidia|n vidia|en vidia|envidia|nvidea|invidia"
    private const val CON = "(?:(?:a|al|el|la|con|de|en|cerebro|modo|inteligencia) )*"
    // "La meta" es la de ahorro del Modo Negocio, no META
    private const val NV = "$CON($ENV|(?<!\\bla )(?:meta ai|meta))"
    private const val VERBO = "(?:usa|usar|activa|prende|enciende|cambia|cambiate|pasa|pasate|ponte|pon|piensa|habla|conecta|conectate|quiero usar)"
    private const val KEY = "(?:api )?(?:keys?|kei|claves?|llaves?)"
    private val USA = Regex("$YO$VERBO $NV(?: por favor)?$")
    private val NO_USES = Regex("$YO(?:apaga|quita|desactiva|desconecta|ya no uses|no uses|deja de usar) $NV(?: por favor)?$")
    private val LA_KEY = Regex("$YO(?:(?:pon|ponle|agrega|guarda|pega|cambia|donde|como|saco|sacar|consigo|quiero|necesito|tengo) )*(?:(?:una|la|mi|tu) )*$KEY $NV$|$YO(?:nvidia|nvapi|no quiero descargar nada)$")
    private val USA_OTRO = Regex("$YO$VERBO (?:(?:a|al|el|la|tu|de|con|en|cerebro|modo|turbo) )*(groq|grok|groc|grock|grog|croq|turbo|local|qwen)(?: (?:turbo|groq|grok|otra vez|por favor|ultron))*$")
    private val PRUEBA = Regex("$YO(?:prueba|probar|pruebame|checa|verifica) (?:(?:mi|mis|la|las|tu|tus) )?$KEY(?: $NV)?$")
    private val BORRA = Regex("$YO(?:borra|borrar|borrame|elimina|eliminar) (?:(?:mi|mis|la|las|tu|tus) )?$KEY(?: $NV)?$")
    private val CANCELA = Regex("$YO(?:cancela|borra|quita|olvida) (?:(?:la|las|mi|mis|lo) )?(?:preguntas? )?(?:que (?:esta|estan|quedo|quedaron) )?(?:en pausa|pendientes?)$")
    private val CUAL = Regex("$YO(?:y )?(?:dime )?(?:con )?(?:que|cual) cerebro (?:estas|andas|usas|traes|hablas|piensas|tienes)\\b.*$")

    /** De cuál hablas. null = no dijiste */
    private fun cual(r: Regex, c: String): Quien? = r.find(c)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.let { if (it.startsWith("meta")) Quien.META else Quien.NVIDIA }
    private fun nombres(l: List<Quien>) = l.joinToString(" y ") { "${it.nombre} para ${it.sirve}" }

    /** null = no era de esto */
    fun comando(ctx: Context, c: String): String? {
        USA_OTRO.find(c)?.let {
            // Pediste otro cerebro: se apagan los dos y contesta el de siempre
            if (it.groupValues[1] in listOf("local", "qwen") || GroqTurbo.key.isNotEmpty()) { Quien.values().forEach { q -> q.activo = false }; callar() }
            return null
        }
        val conKey = Quien.values().filter { it.hay }
        return when {
            c.matches(PRUEBA) -> {
                val l = cual(PRUEBA, c)?.let { listOf(it) } ?: conKey
                if (l.isEmpty() || !l[0].hay) pideKey(ctx, l.firstOrNull())
                else if (!hayInternet(ctx)) { encolar(PRUEBA_DICHA); PAUSA }
                else { probarConVoz(l); "Probando." }
            }
            c.matches(BORRA) && conKey.isNotEmpty() -> {
                val q = cual(BORRA, c) ?: conKey.singleOrNull()
                if (q == null) "Tienes dos. Di: borrar key de NVIDIA, o borrar key de META."
                else if (!q.hay) "No hay key de ${q.nombre}."
                else { Llaves.borrar(q.id); callar(); repintarDescarga(); "Listo. Borré tu key de ${q.nombre}." }
            }
            c.matches(CANCELA) && cola().isNotEmpty() -> { cola(emptyList()); "Listo. Ya no hay preguntas en pausa." }
            c.matches(CUAL) && sinRed(ctx) -> "No hay internet. Lo que preguntes queda en pausa."
            c.matches(NO_USES) -> cual(NO_USES, c)!!.let { it.activo = false; callar(); "${it.nombre} desactivada." }
            c.matches(USA) -> cual(USA, c)!!.let { if (!it.hay) pideKey(ctx, it) else { prender(it); "${it.nombre} activada para ${it.sirve}." + if (hayInternet(ctx)) "" else " En este momento no hay internet." } }
            c.matches(LA_KEY) -> (cual(LA_KEY, c) ?: Quien.NVIDIA).let { if (it.hay) "Tu key de ${it.nombre} ya está guardada. Para cambiarla, ve a Ajustes, en Keys." else pideKey(ctx, it) }
            c.matches(CUAL) && lista(ctx) -> "Con ${nombres(Quien.values().filter { puede(it, ctx) })}."
            else -> null
        }
    }

    private fun pideKey(ctx: Context, q: Quien?): String {
        Sistema.abrir(ctx, Intent(ctx, AjustesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), "Ajustes", avisar = false)
        if (q == null) return "No hay keys guardadas. Pégalas en Ajustes, en Keys: NVIDIA para código y META para lo demás."
        return "No tienes que descargar nada, solo falta tu key.\n${q.pasos}\nDespués pégala en Ajustes, en Keys, donde dice ${q.nombre}."
    }

    /** "usa ULTRON" sin key de Groq: si hay NVIDIA o META, son esas. null = lo de siempre */
    fun enVezDeGroq(): String? = Quien.values().filter { it.hay }.takeIf { it.isNotEmpty() && GroqTurbo.key.isEmpty() }?.let { l -> l.forEach { prender(it) }; "Listo: ${nombres(l)}." }

    /** Para el código: con NVIDIA o con Groq no hace falta ULTRON CODE */
    fun oGroq(ctx: Context) = lista(ctx) || GroqTurbo.activo(ctx) || sinRed(ctx)

    // ================= El puntito de arriba del chat =================
    fun letrero() = if (sinRed(Ajustes.ctx)) "PAUSADO\nSIN INTERNET" else Quien.values().filter { puede(it, Ajustes.ctx) }.joinToString(" + ") { it.nombre }.ifEmpty { "TURBO GROQ" }
    fun color() = if (sinRed(Ajustes.ctx)) "#FFC107" else "#2ECC71"
    /** La pantalla principal pasa por aquí al abrir y cuando cambia la red: también sigue con lo que estaba en pausa */
    fun cambioLetrero(): Boolean {
        noTapar()
        if (cola().isNotEmpty()) { vigilar(); luego(1500) }
        val x = letrero(); return (x != letreroVisto).also { letreroVisto = x } }

    // ================= Ajustes > Keys =================
    /** Va arriba de Gemini. Con getIdentifier: también corre en el APK que ya trae sus propios recursos. */
    fun ajustes(a: Activity) = Quien.values().forEach { tarjeta(a, it) }

    private fun tarjeta(a: Activity, q: Quien) {
        fun id(n: String, tipo: String = "id") = a.resources.getIdentifier(n, tipo, a.packageName)
        val gemini = a.findViewById<View>(id("cajaGemini")) ?: return
        val padre = gemini.parent as? LinearLayout ?: return
        val dp = a.resources.displayMetrics.density
        val caja = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        a.layoutInflater.inflate(id("bloque_key", "layout"), caja, true)
        padre.addView(caja, padre.indexOfChild(gemini), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (24 * dp).toInt() })
        fun texto(n: String) = caja.findViewById<TextView>(id(n))
        val campo = caja.findViewById<EditText>(id("campoKey"))
        val ojito = caja.findViewById<Button>(id("btnVerKey"))
        val probar = caja.findViewById<Button>(id("btnProbarKey"))
        val interruptor = Button(a).apply { background = probar.background.constantState?.newDrawable()?.mutate() ?: background; backgroundTintList = probar.backgroundTintList; setTextColor(probar.textColors) }
        fun ver(si: Boolean) {
            campo.transformationMethod = if (si) null else PasswordTransformationMethod.getInstance()
            campo.setSelection(campo.text.length)
            ojito.text = if (si) "🙈" else "👁"; ojito.contentDescription = if (si) "Ocultar key" else "Ver key"
        }
        fun probado(t: String) { texto("pruebaKey").text = t; texto("pruebaKey").visibility = if (t.isEmpty()) View.GONE else View.VISIBLE }
        fun pintar() {
            val k = Llaves.de(q.id)
            texto("estadoKey").text = if (k.isEmpty()) "✗ sin key" else "✓ key guardada: ${tapada(k)}"
            interruptor.text = if (q.activo) "${q.nombre}: prendida" else "${q.nombre}: apagada"
            interruptor.visibility = if (k.isEmpty()) View.GONE else View.VISIBLE
            // Recién puesta la key: el botón de descargar se quita ya, sin salir de Ajustes
            a.findViewById<ViewGroup>(id("cajaCerebro"))?.let { v -> for (i in 0 until v.childCount) (v.getChildAt(i) as? Button)?.let { if (it.text == "DESCARGAR CEREBRO") it.visibility = if (alguna) View.GONE else View.VISIBLE } }
        }
        texto("tituloKey").text = if (q == Quien.META) "META · para información y todo lo demás" else "NVIDIA · solo para código"
        texto("paraKey").text = if (q == Quien.META) "Contesta todo lo que no es código. Si falla, sigue Groq y luego Gemini.\n\nPara sacar tu key:\n${q.pasos}\n\nMETA puede cobrar por uso: revisa los precios en su página. META recibe lo que preguntas."
            else "Hace y arregla código, sin descargar ULTRON CODE. Si falla, sigue Groq y luego Gemini.\n\nPara sacar tu key:\n${q.pasos}\n\nLa versión gratis es de prueba y tiene límite de uso. NVIDIA recibe lo que preguntas."
        campo.hint = if (q == Quien.META) "LLM_…" else "nvapi-…"; campo.contentDescription = "Tu key de ${q.nombre}"; campo.isSaveEnabled = false
        ver(false)
        ojito.setOnClickListener { ver(campo.transformationMethod is PasswordTransformationMethod) }
        caja.findViewById<Button>(id("btnGuardarKey")).setOnClickListener {
            val f = guardar(campo.text.toString(), q)
            if (f == null) { campo.setText(""); ver(false); probado("") } else probado(f)
            Toast.makeText(a, f ?: "Key de ${q.nombre} guardada", Toast.LENGTH_LONG).show()
            pintar()
        }
        probar.text = "Probar ${q.nombre}"
        probar.setOnClickListener {
            if (campo.text.isNotBlank()) { probado("Primero toca Guardar Key."); return@setOnClickListener }
            if (!q.hay) { probado("Primero guarda tu key."); return@setOnClickListener }
            if (!hayInternet()) { probado(enPausa(q)); return@setOnClickListener }
            probar.isEnabled = false
            probado("Probando…")
            thread { val r = probar(q); a.runOnUiThread { probar.isEnabled = true; probado(r) } }
        }
        caja.findViewById<Button>(id("btnBorrarKey")).setOnClickListener { campo.setText(""); Llaves.borrar(q.id); callar(); repintarDescarga(); probado(""); pintar(); Toast.makeText(a, "Key de ${q.nombre} borrada", Toast.LENGTH_LONG).show() }
        interruptor.setOnClickListener { if (q.activo) { q.activo = false; callar() } else prender(q); pintar() }
        caja.addView(interruptor, caja.indexOfChild(probar) + 1, probar.layoutParams.let { LinearLayout.LayoutParams(it as ViewGroup.MarginLayoutParams) })
        pintar()
    }
}
