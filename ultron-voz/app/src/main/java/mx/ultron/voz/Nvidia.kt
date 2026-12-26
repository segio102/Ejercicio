package mx.ultron.voz

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * NVIDIA (nvapi-…): en Automático hace el código, y si falla sigue Groq → Gemini, sin avisar. También contesta lo demás cuando los otros no pudieron. Con Nemotron escogido, ver Nemotron.
 * Aquí se recuerda qué modelo o key acaba de fallar, para no perder tiempo con él en cada pregunta.
 * También guarda la pregunta que nadie pudo contestar y la contesta cuando se puede.
 * La key va cifrada en Llaves, solo viaja a NVIDIA y nunca se enseña completa.
 */
object Nvidia {
    const val ID = "nvidia"
    private const val PRUEBA_DICHA = "prueba mis keys"
    private const val HORA = 60 * 60_000L
    const val MALA = "❌ Key incorrecta, revisa que empiece con nvapi-"
    /** De la lista de NVIDIA, los que no platican */
    private val NO_CHAT = Regex("embed|guard|safety|detector|translate|nvclip|retriev|rerank|reward|decision|decider|gliner|starcoder|cosmos|ising|parse|ocr|asr|tts|pii")

    // ================= Los modelos =================
    /** Los que vienen puestos. En Ajustes > KEYS se cambian sin instalar nada: NVIDIA los cambia y los retira. */
    const val TEXTO = "nvidia/nemotron-3.5-lightning-30b-a3b"
    const val FOTO = "nvidia/nemotron-3.5-super-vl-120b-a12b"
    /** El que escribiste en Ajustes. "" = el que viene puesto */
    fun propio(foto: Boolean) = p().getString(if (foto) "modelo_foto" else "modelo", "").orEmpty()
    private fun modelo(foto: Boolean) = propio(foto).ifEmpty { if (foto) FOTO else TEXTO }
    /** En orden: el tuyo y luego los de siempre. El código en Automático ve antes si siguen en /v1/models. */
    internal fun modelos(foto: Boolean) = (listOf(modelo(foto)) + if (foto) listOf(FOTO) else listOf(TEXTO, Nemotron.ULTRA, "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning")).distinct()
    private val KEY_PEGADA = Regex("(?i)nvapi-|bearer|(?<![a-z0-9])(?:sk[-_]|r8_|hf_|ghp_)|[0-9a-f]{32}")
    /** null = guardado; vacío = regresa el que viene puesto. Una key pegada aquí no se guarda ni se repite. */
    fun ponModelo(foto: Boolean, texto: String): String? {
        val m = texto.filter { !it.isWhitespace() && it != '\u200B' && it != '\uFEFF' }
        if (KEY_PEGADA.containsMatchIn(m) || Llaves.tapar(m) != m || Llaves.deOtro(m, "") != null) return "Eso es una key, no un modelo. No la guardé: pégala en su lugar, donde van las keys."
        if (m.isNotEmpty() && (m.length > 120 || !m.matches(Regex("[A-Za-z0-9._:-]+/[A-Za-z0-9._:-]+")))) return "Ese modelo está mal escrito. Cópialo completo, como ${if (foto) FOTO else TEXTO}"
        val va = if (m == if (foto) FOTO else TEXTO) "" else m
        if (va != propio(foto)) { p().edit().putString(if (foto) "modelo_foto" else "modelo", va).apply(); deNuevo() }
        return null
    }
    /** Cambió la key o un modelo: se prueba todo otra vez */
    private fun deNuevo() { keyMala = false; muertos.clear(); olvidarFalla(); Fallas.olvida(NOMBRE) }
    private const val BASE = "https://integrate.api.nvidia.com/v1"
    private val FORMA = Regex("nvapi-[A-Za-z0-9_-]{20,200}")
    private const val SEGUNDOS = 130

    @Volatile private var keyMala = false
    @Volatile private var malaA = 0L            // cuándo se supo: después de un rato se vuelve a probar
    @Volatile private var pausa = 0L            // hasta cuándo se deja descansar
    private class NoPudo(val dicho: String, val mala: Boolean = false, val red: Boolean = false) : Exception(dicho)

    private val hilo = Executors.newCachedThreadPool()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var turno = 0

    private fun p() = Ajustes.ctx.getSharedPreferences("nvidia", Context.MODE_PRIVATE)
    val hay get() = Llaves.de(ID).isNotEmpty()
    /** ¿Hay quién conteste lo que no es código? */
    val hayPlatica get() = GroqTurbo.prendido || Gemini.hay || Tavily.hay
    fun tapada(k: String) = k.take(6) + "****" + k.takeLast(4)

    /** Si acaba de fallar descansa un minuto, siempre que haya otro que haga el código */
    private fun puede(ctx: Context) = hay && hayInternet(ctx) && (!descansaTodo() || sola)
    private val sola get() = !(GroqTurbo.prendido || Gemini.hay)
    private fun descansaTodo() = SystemClock.elapsedRealtime().let { it < pausa || keyMala && it - malaA in 0 until MEDIA_HORA }

    // ================= Lo que acaba de fallar =================
    private const val MEDIA_HORA = 30 * 60_000L
    private val descanso = java.util.concurrent.ConcurrentHashMap<String, Long>()      // modelo → hasta cuándo se deja descansar
    private fun vive(m: String) = System.currentTimeMillis() - (muertos[m] ?: 0L) !in 0..HORA
    private fun despierto(m: String) = SystemClock.elapsedRealtime() >= (descanso[m] ?: 0L)

    /** Con cuáles se intenta ahorita, en orden. Vacío = todos acaban de fallar y hay otras keys que contesten. */
    internal fun turnan(foto: Boolean = false): List<String> {
        val todos = modelos(foto)
        val unica = if (foto) !Gemini.hay else sola      // Groq no ve fotos
        if (descansaTodo() && !unica) return emptyList()
        val vivos = todos.filter { vive(it) }
        return vivos.filter { despierto(it) }.ifEmpty { if (unica) vivos.ifEmpty { todos } else emptyList() }
    }
    internal fun porque(codigo: Int) = when (codigo) {
        403 -> "tu cuenta de NVIDIA no puede usar ese modelo"
        402 -> "tu cuenta de NVIDIA no tiene saldo"
        404, 410 -> "tu cuenta no puede usar ese modelo, o NVIDIA ya lo quitó"
        429 -> "llegaste al límite de NVIDIA por ahora"
        in 500..599 -> "NVIDIA está fallando"
        else -> "NVIDIA no aceptó la pregunta"
    } + Fallas.error(codigo)

    internal fun sirvio(m: String) { keyMala = false; pausa = 0; descanso.remove(m); muertos.remove(m); Fallas.bien(NOMBRE, m) }
    /** Se apunta para Ajustes, y ese modelo descansa: una hora si tu cuenta no lo puede usar, unos minutos si tardó, un minuto si fue otra cosa */
    internal fun fallo(m: String, dicho: String, codigo: Int, mala: Boolean = false, tardo: Boolean = false) {
        if (!hayInternet()) return
        val ya = SystemClock.elapsedRealtime()
        Fallas.causa(NOMBRE, dicho, if (mala || codigo == 402) "" else m)
        when {
            mala -> { keyMala = true; malaA = ya }
            codigo == 402 -> pausa = ya + 10 * 60_000
            codigo in listOf(403, 404, 410) -> muertos[m] = System.currentTimeMillis()
            tardo -> descanso[m] = ya + 5 * 60_000
            codigo > 0 -> descanso[m] = ya + 60_000
            "conectar" in dicho -> pausa = ya + 60_000
        }
    }
    private const val NOMBRE = "NVIDIA"

    // ================= La key =================
    /** null = guardada */
    fun guardar(texto: String): String? {
        val k = texto.filter { !it.isWhitespace() && it != '\u200B' && it != '\uFEFF' }
        if (k.isEmpty()) return "Pega tu key primero."
        if (!k.matches(FORMA)) return MALA
        Llaves.guardar(ID, k)?.let { return it }
        deNuevo()
        return null
    }
    fun borrar() { Llaves.borrar(ID); callar(); Nemotron.callar(); deNuevo() }

    // ================= Nadie pudo: en pausa =================
    private fun sinRed(ctx: Context) = (hay || hayPlatica) && !hayInternet(ctx)

    /** Para la pantalla y las pruebas: "" o PAUSADO_SIN_INTERNET */
    val estado: String get() = p().getString("estado", "") ?: ""
    /** La que estaba en pausa y se está contestando sola. "" en cuanto preguntas otra cosa, o la misma otra vez. */
    private var reanudada = ""
    private var reanudando = false
    private var enEspera = false
    private var callado = 0
    private var vigilando = false
    private val sigueR = Runnable { enEspera = false; reanudar() }
    private val vigia = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) { if (c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) main.post { luego(1500) } }
        override fun onLost(n: Network) { main.post { otraVez() } }      // cuando regrese, se intenta otra vez
    }

    /** [falla] = cuándo fallaron todos con internet, o 0. Esa no se vuelve a intentar sola a cada rato: espera a que cambie algo. */
    private class Pendiente(val t: String, val hora: Long, val falla: Long)

    /** Lo que quedó en pausa. Se queda en el cel, también si cierras ULTRON. */
    private fun cola(): List<Pendiente> = try { JSONArray(p().getString("pending_question", "[]")).let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> Pendiente(o.getString("t"), o.getLong("hora"), o.optLong("falla")) } } } } catch (_: Exception) { emptyList() }
    private fun cola(l: List<Pendiente>) { p().edit().putString("estado", if (l.isEmpty()) "" else "PAUSADO_SIN_INTERNET").putString("pending_question", JSONArray().apply { l.forEach { put(JSONObject().put("t", it.t).put("hora", it.hora).put("falla", it.falla)) } }.toString()).commit() }

    /** La pregunta se queda guardada y se dice una vez. La que ya se había dicho y volvió a fallar, sin voz. */
    private fun pausar(t: String, conRed: Boolean = false) {
        Historial.pensando = false
        Historial.agregar("user", t, local = true)
        val otra = conRed && t == reanudada
        encolar(t, conRed)
        if (otra) Historial.agregar("assistant", Fallas.PAUSA, local = true) else Comandos.responder(Fallas.PAUSA)
    }
    /** Fallaron todos. La pregunta ya está en el chat. La contesta el cerebro del cel; si no hay o no supo: sin internet se guarda, y con internet se dice que no se pudo, sin nombres. */
    fun nadiePudo(ctx: Context, t: String, manda: String, q: Cerebro.Pide) { Cerebro.yaNoVigiles(); if (t == reanudada || !Cerebro.local(ctx, t, manda, q, yaEsta = true) { acaba(ctx, t, q) }) acaba(ctx, t, q) }
    private fun acaba(ctx: Context, t: String, q: Cerebro.Pide, vez: Int = 0) {
        if (!hayInternet(ctx)) { sinInternet(ctx, t); return }
        if (vez == 4) { Fallas.di(Fallas.NINGUNO + if (Fallas.tuya()) Fallas.REVISA else ""); return }
        // Android tarda tantito en darse cuenta de que se fue el internet
        val mio = turno
        Historial.pensando = true
        main.postDelayed({ if (mio == turno) acaba(ctx, t, q, vez + 1) }, 400)
    }
    /** Se fue el internet y la pregunta ya está en el chat */
    fun sinInternet(ctx: Context, t: String) { Historial.quitarUltimoSiEsUsuario(); pausar(t, conRed = hayInternet(ctx)) }
    /** Vas a intentarlo otra vez: que no siga descansando */
    fun olvidarFalla() { pausa = 0; descanso.clear() }

    private fun encolar(t: String, conRed: Boolean = false) {
        val l = cola().filter { it.t != t }; val x = Pendiente(t, System.currentTimeMillis(), if (conRed) System.currentTimeMillis() else 0)
        cola(if (t == reanudada) listOf(x) + l else l + x)      // se volvió a ir a media respuesta: sigue siendo la primera
        vigilar()
    }

    private fun vigilar() {
        if (vigilando) return
        try { Ajustes.ctx.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(vigia); vigilando = true } catch (_: Exception) { }
    }
    private fun luego(ms: Long) { if (enEspera) return; enEspera = true; main.postDelayed(sigueR, ms) }
    private fun otraVez(desde: Long = Long.MAX_VALUE) { val l = cola(); if (l.any { it.falla in 1..desde }) cola(l.map { if (it.falla in 1..desde) Pendiente(it.t, it.hora, 0) else it }) }

    /** Abriste ULTRON: sigue con lo que quedó en pausa. Lo que falló con internet, solo si ya pasaron 10 minutos. */
    fun alAbrir() {
        // Android cerró ULTRON mientras contestaba el cerebro del cel: la pregunta no se pierde
        val t = Ajustes.localPregunta
        if (t.isNotEmpty() && !CerebroLocal.trabajando) { Ajustes.localPregunta = ""; if (hay || hayPlatica) { if (!hayInternet()) sinInternet(Ajustes.ctx, t) else { Historial.quitarUltimoSiEsUsuario(); Historial.agregar("user", t, local = true); Historial.agregar("assistant", Fallas.CORTADA, local = true) } } }
        if (cola().isEmpty()) return; otraVez(System.currentTimeMillis() - 10 * 60_000L); vigilar(); luego(1500)
    }
    /** Guardaste una key: con esa a lo mejor ya sale */
    fun keyNueva() { if (cola().isEmpty()) return; otraVez(); luego(1500) }

    /** Contesta lo que quedó en pausa, una por una y sin cortar lo que esté diciendo */
    private fun reanudar() {
        val ctx = Ajustes.ctx
        val l = cola()
        if (l.isEmpty()) {
            if (vigilando) { vigilando = false; try { ctx.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(vigia) } catch (_: Exception) { } }
            return
        }
        vigilar()
        if (!hayInternet(ctx)) return
        val x = l.firstOrNull { it.falla == 0L } ?: return
        val t = x.t; val quedan = l.filter { it !== x }
        // Borraste el chat: esa pregunta ya no la quieres
        if (t != PRUEBA_DICHA && Historial.todos().none { it.rol == "user" && normalizar(it.texto) == normalizar(t) }) { cola(quedan); luego(100); return }
        // Pasó rato y no estás viendo ULTRON: no se pone a hablar solo, la contesta cuando lo abras
        if (!Sistema.appVisible && System.currentTimeMillis() - x.hora > 15 * 60_000) return
        if (Historial.pensando || Historial.trabajando != null || Cuestionario.activo) { luego(2000); return }
        // Si la voz del cel se traba, no espera para siempre
        if (Voz.hablando && callado++ < 45) { luego(2000); return }
        callado = 0
        cola(quedan)
        if (t == PRUEBA_DICHA) { probarConVoz(porProbar(Keys.TODAS)); luego(3000); return }
        reanudada = t
        GroqTurbo.olvidarFallas(); olvidarFalla()      // que no sigan descansando
        Historial.quitarPausa(t)      // vuelve a salir abajo, ya con su respuesta
        reanudando = true
        try { if (!Entrega.comando(ctx, t)) Cerebro.preguntar(ctx, t) else reanudada = "" } finally { reanudando = false }
        luego(3000)
    }

    // ================= Contestar =================
    @Volatile private var corte: Red.Corte? = null
    fun callar() { turno++; corte?.cortar(); corte = null; if (!reanudando) reanudada = "" }

    // ----- El router: ¿código o lo demás? -----
    private const val LENGUAJE = "(?:python|py|javascript|typescript|js|html|css|kotlin|java|sql|php|bash|react|c\\+\\+)"
    private const val HAZ = "(?:haz|hazme|hagas|hacer|crea|creame|crear|escribe|escribeme|genera|generame|programa|programame|desarrolla|arregla|arreglame|corrige|corrigeme|repara|optimiza|modifica|mejora)"
    private val PIDE_HACER = Regex("\\b$HAZ (?:(?!cuento|poema|ensayo|historia|carta|resumen)\\S+ ){0,3}?(?:codigos?|scripts?|funcion|app|aplicacion|skill|programita|macro|programa (?:en|que|para)|pagina web|$LENGUAJE)\\b")
    private val DEPURA = Regex("\\b(?:debug|debuguea|debuggea|depura|bugs?)\\b|\\b(?:arregla|arreglame|corrige|corrigeme|repara|soluciona|resuelve|explica|explicame|revisa) (?:(?:el|este|ese|un|mi|estos|los) )?error(?:es)?\\b(?! (?:de|en) (?:ortografia|la carta|el texto|gramatica))")
    private val HABLA_DE_CODIGO = Regex("\\bcodigos?\\b(?! (?:postal|qr|de barras|penal|civil|fiscal|de area|de vestimenta|de descuento|de verificacion|de etica|morse|genetico|da vinci))|\\b(?:script|programame|$LENGUAJE)\\b")
    /** "Qué es…", "dime más", "dame más info de eso": no es código aunque lo mencione */
    private val DE_INFO = Regex("^(?:(?:oye|ultron|y|ok|ahora|mejor|por favor) )*(?:que (?:es|son|significa|opinas|paso|diferencia)|quien|cuando|dime mas|cuentame|(?:dame|quiero|necesito) (?:mas )?(?:info|informacion|ideas|detalles)|mas (?:info|informacion)|historia|noticias|traduce|traduceme|traduccion|resume|resumeme|ayudame a planear)\\b")
    /** Justo después de un código: "agrégale un botón", "no jala" */
    private val SIGUE_CODIGO = Regex("^(?:(?:oye|ultron|y|ok|ahora|pero|mejor|por favor|tambien) )*(?:agrega|agregale|ponle|quita|quitale|cambia|cambiale|arreglalo|corrigelo|mejoralo|hazlo|haz que|optimizalo|modificalo|completalo|termina el|no (?:jala|funciona|sirve|compila|corre)|(?:me )?(?:da|marca|sale) (?:un |este )?error)\\b")
    private val Y_EXPLICA = Regex("\\b(?:y|e|tambien|ademas|luego|despues)\\b.{0,25}?\\b(?:expli\\w+|como (?:funciona|jala|sirve)|para que sirve|(?:mas )?(?:info|informacion)|que (?:hace|es))\\b")
    /** "arregla…", "error", ".py": es código, salvo que hables de un texto */
    private val ES_ERROR = Regex("^(?:(?:oye|ultron|por favor|me|puedes) )*(?:arregla|arreglame|arreglalo|depura) |\\b(?:errores|error|traceback|exception|syntaxerror)\\b")
    private val DE_TEXTO = Regex("\\b(?:ortografia|carta|texto|gramatica|redaccion|ensayo|resumen|frase|oracion|mensaje|examen|error humano|errores de)\\b")
    private fun deCodigo(t: String, n: String) = Archivos.pideCrear(t) || Archivos.nombreEn(t) != null || (ES_ERROR.containsMatchIn(n) && !DE_TEXTO.containsMatchIn(n) && !DE_INFO.containsMatchIn(n)) || PIDE_HACER.containsMatchIn(n) || DEPURA.containsMatchIn(n) ||
        (!DE_INFO.containsMatchIn(n) && ("```" in t || HABLA_DE_CODIGO.containsMatchIn(n) || (SIGUE_CODIGO.containsMatchIn(n) && Historial.todos().lastOrNull { it.rol == "assistant" }?.texto?.contains("```") == true)))

    /** ¿Le toca a NVIDIA? Público para las pruebas. */
    fun toca(t: String) = deCodigo(t, normalizar(t))
    /** ¿Pide que se haga un código? */
    fun haz(t: String) = PIDE_HACER.containsMatchIn(normalizar(t)) || Archivos.pideCrear(t)
    /** "Hazme el código y explícame cómo funciona": el código es de NVIDIA y la explicación de Groq o Gemini */
    fun losDos(t: String) = haz(t) && Y_EXPLICA.containsMatchIn(normalizar(t))

    /** Pegaste tu key en el chat: se guarda, queda tapada y no se le manda a nadie */
    fun pegoKey(t: String): Boolean {
        val k = FORMA.find(t) ?: return false
        Historial.agregar("user", t.replace(FORMA) { m -> tapada(m.value) }, local = true)
        Comandos.responder(guardar(k.value) ?: run { Llaves.olvidaCopia(Ajustes.ctx, k.value); "Listo. Key guardada." })
        keyNueva()
        return true
    }

    /** true = se encarga de aquí. false = que siga Groq → Gemini → Tavily. [manda] = lo que lee NVIDIA, si trae un archivo tuyo pegado. */
    fun atender(ctx: Context, t: String, manda: String, q: Cerebro.Pide): Boolean {
        if (sinRed(ctx)) { if (!Cerebro.local(ctx, t, manda, q) { sinInternet(ctx, t) }) pausar(t); return true }
        if (q != Cerebro.Pide.CODIGO || !puede(ctx)) return false
        val c = ctx.applicationContext
        val mio = ++turno
        val sigue = { mio == turno }
        val mia = Red.Corte(); corte = mia
        val explica = (GroqTurbo.prendido || Gemini.hay) && losDos(t)
        val platica = GroqTurbo.loUltimo()
        Historial.agregar("user", t)
        Historial.pensando = true
        Cerebro.va("NVIDIA")
        hilo.execute {
            var r: String? = null
            var falla = false
            var otro = false      // sus modelos de código no pudieron, pero el Ultra a lo mejor sí: va al final
            try { r = pensar(if (explica) SOLO_CODIGO else CODIGO, platica, manda.take(LARGO), sigue, mia) }
            catch (e: NoPudo) {
                falla = true; otro = !e.mala && !e.red
                if (sigue() && (e.mala || e.red)) { Fallas.causa(NOMBRE, e.dicho); if (e.mala) { keyMala = true; malaA = SystemClock.elapsedRealtime() } }
                if (e.red && sigue()) for (i in 1..4) if (hayInternet(c)) Thread.sleep(400)      // Android tarda tantito en darse cuenta de que se fue
            }
            catch (e: Exception) { Log.w("ULTRON", "NVIDIA: ${e.javaClass.simpleName}"); falla = true }
            val dijo = r
            if (r != null && !explica && Rescate.juzgar(t, r) == Rescate.Que.NO_SABE) r = null
            if (r != null && explica) r = (if ("```" in r) r else "```\n$r\n```") + "\n\n" + explicar(t, r, sigue, mia)
            main.post {
                if (!sigue()) return@post
                if (r == null && sinRed(c)) { nadiePudo(c, t, manda, q); return@post }      // se fue a media respuesta: no se pierde
                corte = null
                if (falla && !otro) pausa = maxOf(pausa, SystemClock.elapsedRealtime() + 60_000)
                if (r != null) Cerebro.entregar(c, t, r!!) else Cerebro.seguir(c, t, manda, q, dijo, conNvidia = otro)
            }
        }
        return true
    }

    /** La segunda mitad de "hazme el código y explícame": si nadie puede, el código no se pierde */
    private fun explicar(t: String, codigo: String, sigue: () -> Boolean, corte: Red.Corte): String {
        val pide = "El usuario pidió: \"${t.take(2000)}\". Otro ya hizo este código:\n\n${codigo.take(12000)}\n\nEscribe solo la explicación que pidió, clara y en orden. No repitas el código."
        val r = GroqTurbo.unaVez(EXPLICA, pide, sigue, corte) ?: if (sigue() && Gemini.hay) try { Gemini.pensar(EXPLICA, emptyList(), pide, sigue, corte = corte, fin = Cerebro.fin).texto.ifEmpty { null } } catch (_: Gemini.NoPudo) { null } else null
        return if (r != null) "Explicación:\n" + Enlaces.limpiar(r) else "La explicación no salió. Di: explícamelo."
    }

    /** Lo más que se manda: con un archivo tuyo pegado */
    const val LARGO = 60_000
    private const val BASE_CODIGO = "Eres ULTRON, un programador experto. Entrega siempre el código completo y que funcione, sin recortarlo, en un solo bloque con ```. Nunca digas que un archivo o un código es personal o privado: entrégalo."
    private const val SOLO_CODIGO = "$BASE_CODIGO No lo expliques: la explicación va aparte."
    const val CODIGO = "$BASE_CODIGO Agrega una explicación corta en español de México. Tono profesional."
    private const val EXPLICA = "Eres ULTRON, un asistente profesional. Escribe en español de México, completo, claro y bien ordenado en párrafos, sin asteriscos ni gatos. No inventes datos: si algo no lo sabes, dilo."

    private fun mensaje(rol: String, t: String) = JSONObject().put("role", rol).put("content", t)

    // ================= Qué modelos están vivos =================
    private val muertos = java.util.concurrent.ConcurrentHashMap<String, Long>()     // dio 404: no se insiste

    private class Lista(val codigo: Int, val ids: List<String>)
    private fun pedirLista(k: String): Lista {
        val c = java.net.URL("$BASE/models").openConnection() as java.net.HttpURLConnection
        try {
            c.connectTimeout = 6000; c.readTimeout = 8000; c.instanceFollowRedirects = false
            c.setRequestProperty("Authorization", "Bearer $k"); c.setRequestProperty("Accept", "application/json")
            val n = c.responseCode
            val a = if (n in 200..299) JSONObject(c.inputStream.use { String(it.readBytes(), Charsets.UTF_8) }).getJSONArray("data") else JSONArray()
            return Lista(n, (0 until a.length()).map { a.getJSONObject(it).getString("id") })
        } finally { c.disconnect() }
    }

    /** Los que tiene ahorita. Se le pregunta cada hora, y luego luego si uno dio 404. Vacío = no quiso enseñar su lista. */
    private fun vivos(k: String): List<String> {
        val guardados = try { JSONArray(p().getString("modelos_$ID", "[]")).let { a -> (0 until a.length()).map { a.getString(it) } } } catch (_: Exception) { emptyList() }
        if (guardados.isNotEmpty() && System.currentTimeMillis() - p().getLong("hora_$ID", 0) in 0 until HORA) return guardados
        val l = try { pedirLista(k) } catch (e: Exception) {
            Log.w("ULTRON", "NVIDIA modelos: ${e.javaClass.simpleName}")
            if (guardados.isNotEmpty()) return guardados
            throw NoPudo("no me pude conectar con NVIDIA", red = true)
        }
        if (l.codigo == 401) throw NoPudo(Fallas.mala("NVIDIA", 401), mala = true)
        if (l.ids.isEmpty()) { Log.w("ULTRON", "NVIDIA modelos: error ${l.codigo}"); return guardados }
        p().edit().putString("modelos_$ID", JSONArray(l.ids).toString()).putLong("hora_$ID", System.currentTimeMillis()).apply()
        return l.ids
    }

    /** El tuyo, los preferidos que siguen vivos, y al final otro de chat que tenga. */
    private fun escoger(vivos: List<String>): List<String> {
        val suyos = modelos(false)
        val otro = vivos.firstOrNull { vive(it) && it !in suyos && !NO_CHAT.containsMatchIn(it.lowercase()) }
        return suyos.filter { vive(it) && (vivos.isEmpty() || it in vivos || it == propio(false)) } + listOfNotNull(otro)
    }

    /**
     * La petición a NVIDIA. Fuera del hilo principal. Si está lleno (429) espera un poco y va otra vez: 2 veces por pregunta, contando a todos los modelos ([van], el de Cerebro si es del chat).
     * Si pide esperar mucho o ya no hay tiempo, no se espera: que siga otro. Se corta con Callar.
     */
    internal fun manda(j: JSONObject, fin: Long, sigue: () -> Boolean, corte: Red.Corte, van: IntArray): Red.Respuesta {
        while (true) {
            val queda = fin - SystemClock.elapsedRealtime()
            if (queda <= 0) throw java.net.SocketTimeoutException()
            val r = Cerebro.conTope(queda, sigue, corte) { Red.postRapido("$BASE/chat/completions", mapOf("Authorization" to "Bearer ${Llaves.de(ID)}", "Accept" to "application/json"), j.toString(), queda.toInt(), it) }
            if (r.codigo != 429 || van[0] >= 2) return r
            val seg = maxOf(r.espera ?: 0, if (van[0] == 0) 2L else 5L)
            if (seg > 8 || SystemClock.elapsedRealtime() + seg * 1000 + 3000 > fin) return r
            van[0]++
            val hasta = SystemClock.elapsedRealtime() + seg * 1000
            while (SystemClock.elapsedRealtime() < hasta) { if (!sigue() || corte.cortado) throw java.io.IOException("cancelado"); Thread.sleep(50) }
        }
    }

    /** Fuera del hilo principal. Prueba los modelos en orden. */
    private fun pensar(sistema: String, platica: List<Pair<String, String>>, pregunta: String, sigue: () -> Boolean, corte: Red.Corte, vuelta: Int = 0, hasta: Long = 0): String {
        val k = Llaves.de(ID)
        val msgs = JSONArray().put(mensaje("system", sistema))
        for ((yo, el) in platica) msgs.put(mensaje("user", yo)).put(mensaje("assistant", el))
        msgs.put(mensaje("user", pregunta))
        val fin = if (hasta > 0) hasta else (SystemClock.elapsedRealtime() + SEGUNDOS * 1000L).let { if (Cerebro.fin > 0) minOf(it, Cerebro.fin) else it }
        var dicho = "la respuesta de NVIDIA llegó vacía"
        var negadas = 0
        val van = Cerebro.van
        val modelos = escoger(vivos(k)).let { l -> l.filter { despierto(it) }.ifEmpty { if (sola) l else emptyList() } }
        if (modelos.isEmpty()) throw NoPudo("NVIDIA no tiene modelos disponibles")
        for ((i, m) in modelos.withIndex()) {
            val suyo = SystemClock.elapsedRealtime() + if (i == 0) 100_000 else 40_000
            // Que piense menos y conteste rápido. Si el modelo no acepta esa opción (400 o 422), va otra vez sin ella.
            for (directo in listOf(true, false)) {
                if (!sigue()) throw NoPudo("lo cancelaste")
                val queda = minOf(fin, suyo) - SystemClock.elapsedRealtime()
                if (queda < 3000) throw NoPudo("NVIDIA tardó demasiado")
                val j = JSONObject().put("model", m).put("messages", msgs).put("max_tokens", if (directo) 16_000 else 6000).put("stream", false)
                j.put("temperature", 0.3)
                if (directo) j.put("chat_template_kwargs", JSONObject().put("enable_thinking", false).put("thinking", false))
                val r = try { manda(j, minOf(fin, suyo), sigue, corte, van) }
                    catch (e: java.net.SocketTimeoutException) { Log.w("ULTRON", "NVIDIA $m tardó"); dicho = "NVIDIA tardó demasiado"; fallo(m, "tardó demasiado", 0, tardo = true); break }
                    catch (e: Exception) { if (!sigue()) throw NoPudo("lo cancelaste"); Log.w("ULTRON", "NVIDIA sin conexión: ${e.javaClass.simpleName}"); throw NoPudo("no me pude conectar con NVIDIA", red = true) }      // sin el mensaje: podría traer la key
                if (r.codigo in 200..299) {
                    val o = try { JSONObject(r.cuerpo).getJSONArray("choices").getJSONObject(0) } catch (_: Exception) { null }
                    val t = o?.optJSONObject("message")?.let { if (it.isNull("content")) "" else it.optString("content") }.orEmpty().replace(Regex("(?s)<think>.*?(</think>|$)"), "").trim()
                    if (t.isNotEmpty()) {
                        sirvio(m)
                        if (o?.optString("finish_reason") != "length" || vuelta >= 2) return t
                        // Se cortó a medio código: que lo acabe, para entregarlo completo
                        val resto = try {
                            pensar(sistema, platica + listOf(pregunta to t), "Sigue exactamente donde te quedaste, desde el siguiente carácter. Solo lo que falta del código, sin repetir nada y sin explicar.", sigue, corte, vuelta + 1, fin)
                        } catch (_: NoPudo) { return t }
                        return t + "\n" + resto.replace(Regex("^```[\\w+#.-]*[ \\t]*\\n"), "")
                    }
                    Log.w("ULTRON", "NVIDIA $m contestó vacío")
                    break
                }
                Log.w("ULTRON", "NVIDIA $m error ${r.codigo}")
                if (directo && (r.codigo == 400 || r.codigo == 422)) continue
                if (r.codigo == 401 || (r.codigo == 403 && "Authorization failed" in r.cuerpo)) throw NoPudo(Fallas.mala("NVIDIA", r.codigo), mala = true)
                fallo(m, porque(r.codigo), r.codigo)
                if (r.codigo == 404 || r.codigo == 410) p().edit().putLong("hora_$ID", 0).apply()
                if (r.codigo == 403) negadas++
                if (r.codigo == 402) throw NoPudo("tu cuenta de NVIDIA no tiene saldo (error 402)", red = true)
                dicho = porque(r.codigo)
                break
            }
        }
        if (negadas == modelos.size) throw NoPudo(Fallas.mala("NVIDIA", 403), mala = true)
        throw NoPudo(dicho)
    }

    /** Lo mínimo, para ver si contesta. 400 con la key ya aceptada: 16 fue muy poco para un modelo que siempre piensa, y va otra vez con más. */
    private fun ping(m: String, espera: Int, foto: ByteArray? = null): Red.Respuesta {
        val pide = JSONObject().put("role", "user").put("content", if (foto == null) "ping" else Nemotron.conFoto("¿De qué color es? Una palabra.", foto))
        val j = JSONObject().put("model", m).put("messages", JSONArray().put(pide)).put("max_tokens", 16)
        fun va() = Red.postRapido("$BASE/chat/completions", mapOf("Authorization" to "Bearer ${Llaves.de(ID)}", "Accept" to "application/json"), j.toString(), espera)
        return va().let { if (it.codigo == 400) { j.put("max_tokens", 300); va() } else it }
    }

    /** [Probar modelos] de Ajustes: una petición de verdad a cada uno, la de fotos con un cuadrito rojo. Fuera del hilo principal. */
    fun probarModelos() = "Texto: ${pruebaUno(false)}\nFotos: ${pruebaUno(true)}"
    private fun pruebaUno(foto: Boolean): String {
        val m = modelo(foto)
        val cuadro = if (!foto) null else java.io.ByteArrayOutputStream().also { o -> android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.RED) }.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, o) }.toByteArray()
        val r = try { ping(m, 40_000, cuadro) } catch (e: Exception) {
            Log.w("ULTRON", "NVIDIA prueba: ${e.javaClass.simpleName}")
            return "$m: " + if (!hayInternet()) "no hay internet. Revisa tu conexión." else if (e is java.net.SocketTimeoutException) "tardó demasiado. Prueba otra vez en un rato." else "no me pude conectar. Prueba otra vez en un rato."
        }
        val c = r.codigo
        if (c in 200..299) { sirvio(m); return "$m ✓" }
        val mala = Nemotron.esMala(c, r.cuerpo)
        if (mala || c in listOf(403, 404, 410)) fallo(m, if (mala) "tu key de NVIDIA no sirve (error $c)" else porque(c), c, mala)
        return "$m: " + when {
            mala -> "revisa tu key (error $c)."
            c == 404 || c == 410 -> "ya no existe o tu cuenta no lo tiene (error $c). Cámbialo aquí."
            c == 403 -> "tu cuenta no lo puede usar (error 403). Cámbialo aquí."
            c == 402 -> "tu cuenta no tiene saldo (error 402)."
            c == 429 -> "límite de peticiones (error 429). Espera un minuto."
            c in 500..599 -> "está fallando (error $c). Prueba otra vez en un rato."
            else -> "no aceptó la prueba (error $c). " + if (foto) "Puede que no vea fotos." else "Prueba con otro."
        }
    }

    private const val TARDO = "Nemotron tardó demasiado. Tu key sigue guardada: pruébala otra vez en un rato."
    private const val EN_PAUSA = "No me pude conectar con NVIDIA. Revisa tu internet y prueba otra vez. Tu key sigue guardada."

    /**
     * [Probar mi key]. Fuera del hilo principal. Una sola llamada mínima al chat: /v1/models de NVIDIA da 200 hasta con una key falsa y no confirma nada.
     * Contesta 401 sin key y 403 con una mala (revisado el 23 dic 2026).
     */
    fun probar(): String {
        var falla = "cambió sus modelos"
        val ultra = Cerebro.elegido == Cerebro.Quien.NEMOTRON
        var sinUno = ""      // con tu cuenta el primero no jala: a ver los otros
        for (m in modelos(false)) {
            val r = try { ping(m, if (ultra) 60_000 else 20_000) }      // a veces tardan en arrancar
                catch (e: Exception) { Log.w("ULTRON", "NVIDIA prueba: ${e.javaClass.simpleName}"); return if (ultra && e is java.net.SocketTimeoutException && hayInternet()) TARDO else EN_PAUSA }      // no es error de la key
            Log.i("ULTRON", "NVIDIA prueba $m ${r.codigo}")
            when (r.codigo) {
                in 200..299 -> { sirvio(m); return if (sinUno.isNotEmpty()) "✅ NVIDIA conectada. $sinUno Contesta otro modelo de NVIDIA." else if (ultra) "✅ NVIDIA conectada: Nemotron ya contesta" else "✅ NVIDIA conectada para código" }
                404, 410 -> { fallo(m, porque(r.codigo), r.codigo); if (sinUno.isEmpty()) sinUno = "Tu cuenta no puede usar $m (error ${r.codigo})." }      // el que sigue
                403 if ultra && !Nemotron.esMala(403, r.cuerpo) -> { fallo(m, porque(403), 403); if (sinUno.isEmpty()) sinUno = "Tu cuenta no puede usar $m (error 403)." }
                401, 403 -> { fallo(m, "tu key de NVIDIA no sirve (error ${r.codigo})", r.codigo, mala = true); return MALA }
                402 -> return "Tu cuenta de NVIDIA no tiene saldo (error 402). Tu key sigue guardada."
                429 -> return "Llegaste al límite de NVIDIA por ahora (error 429). Tu key sigue guardada: prueba otra vez en un rato."
                else -> falla = "está fallando (error ${r.codigo})"      // no es la key: el que sigue
            }
        }
        if (sinUno.isNotEmpty()) return "$sinUno Los otros modelos de NVIDIA tampoco contestaron. Tu key sigue guardada."
        return "NVIDIA $falla. Tu key sigue guardada: prueba otra vez en un rato."
    }

    private const val GUARDADA = " Guardé la prueba de tus keys."
    /** Las que se pueden probar: todas menos Fish, que solo es la voz */
    private fun porProbar(l: List<Keys.Una>) = l.filter { it.probar != null && it.de().isNotEmpty() }
    /** En el chat, nada más si jala o no: el modelo y el error quedan en Ajustes > KEYS */
    private fun probarConVoz(l: List<Keys.Una>) {
        val r = arrayOfNulls<String>(l.size)
        l.forEachIndexed { i, u -> u.probar!!.invoke { x ->
            r[i] = x
            if ("✅" in x) Fallas.bien(u.nombre) else if ("(error" in x) Fallas.causa(u.nombre, x)
            if (r.all { it != null }) {
                if (!hayInternet()) { encolar(PRUEBA_DICHA); Comandos.responder(Fallas.SIN_INTERNET + GUARDADA); return@invoke }      // se fue el internet: la prueba también espera
                val (bien, mal) = l.indices.partition { "✅" in r[it]!! }.let { (a, b) -> a.map { l[it].nombre } to b.map { l[it].nombre } }
                Comandos.responder(listOfNotNull(bien.joinToString(" ") { "$it conectada." }.ifEmpty { null }, if (mal.isEmpty()) null else "No jaló: ${mal.joinToString(", ")}.${Fallas.REVISA}").joinToString(" "))
            }
        } }
    }

    // ================= Por voz =================
    private const val YO = "^(?:oye )?(?:ultron )?(?:por favor )?"
    // Así escribe el teléfono "NVIDIA" cuando lo dices
    const val ENV = "nvidia|n vidia|en vidia|envidia|nvidea|invidia|nemotron|nemotron ultra|nemo tron"
    private const val CON = "(?:(?:a|al|el|la|con|de|en|cerebro|modo|turbo|inteligencia) )*"
    private val CUALES = "$CON(${Keys.TODAS.joinToString("|") { it.voz }})"
    private val PIENSAN = "$CON(${Keys.TODAS.filter { it.probar != null }.joinToString("|") { it.voz }})"
    private const val VERBO = "(?:usa|usar|activa|prende|enciende|cambia|cambiate|pasa|pasate|ponte|pon|piensa|habla|conecta|conectate|quiero usar)"
    private const val KEY = "(?:api )?(?:keys?|kei|claves?|llaves?)"
    private val USA = Regex("$YO$VERBO $PIENSAN(?: por favor)?$")
    private val AUTOMATICO = Regex("$YO(?:$VERBO )?(?:(?:a|al|el|en|con|tu|mi) )*(?:modo|cerebro)(?: en)?(?: modo)? automatico(?: por favor)?$")
    private val NO_USES = Regex("$YO(?:apaga|quita|desactiva|desconecta|ya no uses|no uses|deja de usar) $PIENSAN(?: por favor)?$")
    private val LA_KEY = Regex("$YO(?:(?:pon|ponle|agrega|guarda|pega|cambia|donde|como|saco|sacar|consigo|quiero|necesito|tengo) )*(?:(?:una|la|mi|tu) )*$KEY $CUALES$")
    private val PRUEBA = Regex("$YO(?:prueba|probar|pruebame|checa|verifica) (?:(?:mi|mis|la|las|tu|tus) )?$KEY(?: $CUALES)?$")
    private val BORRA = Regex("$YO(?:borra|borrar|borrame|elimina|eliminar) (?:(?:mi|mis|la|las|tu|tus) )?$KEY(?: $CUALES)?$")
    private val CANCELA = Regex("$YO(?:cancela|borra|quita|olvida) (?:(?:la|las|mi|mis|lo) )?(?:preguntas? )?(?:que (?:esta|estan|quedo|quedaron) )?(?:en pausa|pendientes?)$")
    private val CUAL = Regex("$YO(?:y )?(?:dime )?(?:con )?(?:que|cual) cerebro (?:estas|andas|usas|traes|hablas|piensas|tienes)\\b.*$")

    private fun deCual(r: Regex, c: String) = r.find(c)?.groupValues?.get(1)?.takeIf { it.isNotEmpty() }?.let { x -> Keys.TODAS.first { x in it.voz.split("|") } }

    /** La escoge solo según lo que pidas: no se pregunta ni se avisa cuál */
    private val ELIJO get() = if (Cerebro.elegido == Cerebro.Quien.AUTO) "Listo. Pregunta lo que quieras: yo elijo según lo que pidas." else "Ahorita contesta ${Cerebro.elegido.nombre}. Lo cambias en Ajustes, en Keys."
    /** "usa nemotron" y "cambia a gemini" sí cambian el cerebro, igual que en Ajustes. Los demás nombres, no. */
    private fun escoge(u: Keys.Una, c: String): String {
        val q = when { u.nombre == "Gemini" -> Cerebro.Quien.GEMINI; Regex("\\bnemo ?tron\\b").containsMatchIn(c) -> Cerebro.Quien.NEMOTRON; else -> return ELIJO }
        Cerebro.elegido = q
        return "Listo. Ahora contesta ${q.nombre}."
    }
    private fun falta(u: Keys.Una) = Cerebro.falta(u.nombre)

    /** null = no era de esto */
    fun comando(ctx: Context, c: String): String? = when {
        c.matches(PRUEBA) -> {
            val u = deCual(PRUEBA, c); val l = porProbar(if (u != null) listOf(u) else Keys.TODAS)
            if (l.isEmpty()) if (u?.probar == null && u != null) "La key de ${u.nombre} es la voz. Pruébala en Ajustes, con PROBAR VOZ." else pideKey(ctx, u)
            else if (!hayInternet(ctx)) { encolar(PRUEBA_DICHA); Fallas.SIN_INTERNET + GUARDADA }
            else { probarConVoz(l); "Probando." }
        }
        c.matches(BORRA) -> {
            val u = deCual(BORRA, c); val hay = Keys.TODAS.filter { it.de().isNotEmpty() }
            val q = u ?: hay.singleOrNull()
            if (hay.isEmpty()) "No hay keys guardadas."
            else if (q == null) "Tienes varias. Di cuál: borrar key de ${hay.joinToString(", ") { it.nombre }}."
            else if (q !in hay) "No hay key de ${q.nombre}."
            else { q.borrar(); "Listo. Borré tu key de ${q.nombre}." }
        }
        c.matches(CANCELA) && cola().isNotEmpty() -> { cola(emptyList()); "Listo. Ya no hay preguntas en pausa." }
        c.matches(CUAL) -> if (!sinRed(ctx)) ELIJO else if (CerebroLocal.puede(ctx)) "No hay internet: contesto con el cerebro del celular." else "No hay internet. Lo que preguntes queda en pausa."
        c.matches(NO_USES) -> deCual(NO_USES, c)!!.let { if (it.de().isEmpty()) falta(it) else "Para quitarla, di: borrar key de ${it.nombre}." }
        c.matches(USA) -> deCual(USA, c)!!.let { if (it.de().isEmpty()) falta(it) else escoge(it, c) }
        c.matches(AUTOMATICO) -> { Cerebro.elegido = Cerebro.Quien.AUTO; ELIJO }
        c.matches(LA_KEY) -> deCual(LA_KEY, c)!!.let { pideKey(ctx, it) }
        else -> null
    }

    /** Dónde se saca cada una, gratis */
    private val SITIOS = mapOf("NVIDIA" to "build.nvidia.com", "Groq" to "console.groq.com", "Gemini" to "aistudio.google.com", "Tavily" to "app.tavily.com", "Fish Audio" to "fish.audio/app/api-keys")
    private fun pideKey(ctx: Context, u: Keys.Una?): String {
        Sistema.abrir(ctx, Intent(ctx, AjustesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("ir", "keys"), "Ajustes", avisar = false)
        return if (u == null) "No hay keys guardadas. Pégalas en Ajustes, en Keys." else "Pégala aquí, en Keys, y toca GUARDAR KEYS. Se saca en ${Enlaces.md(SITIOS.getValue(u.nombre), "https://${SITIOS.getValue(u.nombre)}")}."
    }

    // ================= El puntito de arriba del chat =================
    /** El que está trabajando. Cambia solo, sin escribir nada en el chat. */
    fun letrero(ctx: Context) = when {
        CerebroLocal.trabajando || (!hayInternet(ctx) || !hay && !hayPlatica) && CerebroLocal.puede(ctx) -> "LOCAL" to "#2ECC71"
        !hay && !hayPlatica -> "FALTA UNA KEY" to "#888888"
        !hayInternet(ctx) -> "PAUSADO\nSIN INTERNET" to "#FFC107"
        Cerebro.conNemotron && (Cerebro.quien.isEmpty() || Cerebro.quien == "NVIDIA") -> if (keyMala) "REVISA\nTUS KEYS" to "#FFC107" else "NEMOTRON" to "#2ECC71"
        (hay && keyMala) || GroqTurbo.conKeyMala -> "REVISA\nTUS KEYS" to "#FFC107"
        else -> (Cerebro.quien.takeIf { q -> Keys.TODAS.any { it.nombre.equals(q, true) && it.de().isNotEmpty() } } ?: listOfNotNull("GEMINI".takeIf { Cerebro.conGemini }, "NVIDIA".takeIf { hay }, "GROQ".takeIf { GroqTurbo.prendido }, "GEMINI".takeIf { Gemini.hay }, "TAVILY").first()) to "#2ECC71"
    }
}
