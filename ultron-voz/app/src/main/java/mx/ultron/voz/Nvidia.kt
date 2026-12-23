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
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * NVIDIA (nvapi-…): solo código, sin descargar nada. Lo demás es de Groq → Gemini → Tavily, y al final el cerebro local.
 * Si NVIDIA falla, el código también sigue por ahí, sin avisar.
 * Sin internet no contesta ni inventa: la pregunta se queda en pausa y la contesta cuando regresa (si bajaste el cerebro local, contesta ese).
 * La key va cifrada en Llaves, solo viaja a NVIDIA y nunca se enseña completa.
 */
object Nvidia {
    const val ID = "nvidia"
    const val PAUSA = "Sin internet, en pausa. Guardé tu pregunta."
    private const val PRUEBA_DICHA = "prueba mis keys"
    private const val HORA = 60 * 60_000L
    const val PASOS = "1. Entra a build.nvidia.com\n2. Crea tu cuenta gratis\n3. Dale a Generate API Key y copia la que empieza con nvapi-"
    const val MALA = "❌ Key incorrecta, revisa que empiece con nvapi-"
    /** De la lista de NVIDIA, los que no platican */
    private val NO_CHAT = Regex("embed|guard|safety|detector|translate|nvclip|retriev|rerank|reward|decision|decider|gliner|starcoder|cosmos|ising|parse|ocr|asr|tts|pii")

    /** En orden de preferencia. Antes de usar uno se ve si sigue en /v1/models, porque los cambian y los retiran. */
    private val MODELOS = listOf("nvidia/nemotron-3.5-lightning-30b-a3b", "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning")
    private const val BASE = "https://integrate.api.nvidia.com/v1"
    private val FORMA = Regex("nvapi-[A-Za-z0-9_-]{20,200}")
    private const val SEGUNDOS = 150

    @Volatile private var keyMala = false
    @Volatile private var pausa = 0L            // hasta cuándo se deja descansar
    private class NoPudo(val dicho: String, val mala: Boolean = false, val red: Boolean = false) : Exception(dicho)

    private val hilo = Executors.newCachedThreadPool()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var turno = 0
    private var saltar = false                  // esta pregunta ya pasó por aquí: que siga Groq
    private var letreroVisto = ""

    private fun p() = Ajustes.ctx.getSharedPreferences("nvidia", Context.MODE_PRIVATE)
    var activo: Boolean
        get() = p().getBoolean("activo", true)
        set(v) = p().edit().putBoolean("activo", v).apply()
    val hay get() = Llaves.de(ID).isNotEmpty()
    private val listo get() = hay && activo
    /** Sin key de Groq, lo que no es código lo contestan Gemini y Tavily. Con la de Groq apagada no: apagada es que nada salga del cel. */
    private val cubren get() = GroqTurbo.key.isEmpty() && (Gemini.hay || Tavily.hay)
    private val hayPlatica get() = GroqTurbo.prendido || cubren
    val conKeyMala get() = listo && keyMala
    fun tapada(k: String) = k.take(6) + "****" + k.takeLast(4)

    /** Con key y prendida. Si acaba de fallar descansa un minuto, siempre que haya otro que conteste. */
    private fun puede(ctx: Context) = listo && hayInternet(ctx) && ((!keyMala && SystemClock.elapsedRealtime() >= pausa) || !(GroqTurbo.prendido || Gemini.hay || UltronBrainLocal.disponible(ctx)))
    private fun sinGroq(ctx: Context) = cubren && !UltronBrainLocal.disponible(ctx) && hayInternet(ctx)
    fun lista(ctx: Context) = puede(ctx) || sinGroq(ctx)
    val hayCodigo get() = listo || GroqTurbo.prendido || Gemini.hay

    // ================= La key =================
    /** null = guardada */
    fun guardar(texto: String): String? {
        val k = texto.filter { !it.isWhitespace() && it != '\u200B' && it != '\uFEFF' }
        if (k.isEmpty()) return "Pega tu key primero."
        if (!k.matches(FORMA)) return MALA
        Llaves.guardar(ID, k)?.let { return it }
        prender()
        return null
    }
    fun borrar() { Llaves.borrar(ID); callar() }

    private fun prender() {
        activo = true; keyMala = false; pausa = 0
        if (GroqTurbo.key.isNotEmpty()) Ajustes.groqActivo = true      // el que sigue si falla
        noTapar()
    }

    /** Con una key ya tiene con qué pensar: la pantalla de descarga no tapa el chat */
    private fun noTapar() { if (Keys.alguna && !UltronBrainLocal.disponible(Ajustes.ctx) && !DescargaCerebro.activa() && !Ajustes.sinCerebro) Ajustes.sinCerebro = true }

    // ================= Con la key no hace falta descargar =================
    /** Lo que decía "descárgalo": con una key puesta ya no se pide */
    @JvmStatic fun sinDescargar(t: String) = when {
        !Keys.alguna -> t
        hayPlatica -> "Intenta de nuevo en un momento."
        GroqTurbo.key.isNotEmpty() -> "Tu key de Groq está guardada. Di: usa Groq."
        else -> "Para eso falta tu key de Groq. Pégala en Ajustes, en Keys."
    }
    /** El botón "Descargar ULTRON CODE" ya no sale */
    @JvmStatic fun verDescarga(v: View, como: Int) { if (SinCode.fuera) SinCode.ocultar(v) else v.visibility = como }
    /** "DESCARGAR CEREBRO" en Ajustes. Si ya va bajando, sí se ve. */
    @JvmStatic fun ofreceDescarga() = ModeloCerebro.sePuede() && (!Keys.alguna || DescargaCerebro.activa())
    @JvmStatic fun manual(t: String) = if (!t.startsWith("Al terminar")) "Para código, pídelo en el chat: \"crea un archivo juego.py\". Luego di \"guárdalo como juego.py\" y queda en Descargas."
        else if (Keys.alguna) "Ya tienes tu key: no hay que descargar nada. NVIDIA hace el código. Groq contesta lo demás y, si no puede, sigue Gemini y luego Tavily. Sin internet, ULTRON guarda tu pregunta y la contesta cuando regrese.$DONDE" else t + DONDE
    private const val DONDE = "\n\nDónde se saca cada key:\nNVIDIA: build.nvidia.com\nGroq: console.groq.com\nGemini: aistudio.google.com\nTavily: app.tavily.com\nFish Audio (solo la voz): fish.audio\n\nCada servicio recibe lo que le preguntas. En la versión gratis de Gemini, Google puede usarlo para mejorar sus productos."
    /** En vez de "Primero descarga ULTRON CODE". null = lo de siempre */
    fun enVezDeCode(): String? = if (SinCode.fuera) SinCode.NO_ESTA else null
    /** "Crea un archivo juego.py": lo hace NVIDIA, y si no, Groq o Gemini */
    fun haceArchivo(ctx: Context, original: String) = hayCodigo && !Cerebro7B.instalado(ctx) && Archivos.pideAbrir(original) == null && Archivos.pideCrear(original)
    /** Para "guárdalo como juego.py": el último código de este chat */
    fun ultimoCodigo(ctx: Context): Pair<ChatMedia.Parte, String>? {
        if (Cerebro7B.instalado(ctx)) return null
        val l = Historial.todos()
        for (i in l.indices.reversed()) if (l[i].rol == "assistant" && l[i].media.isEmpty()) {
            val p = ChatMedia.partes(l[i].texto).filter { it.codigo }.maxByOrNull { it.texto.length } ?: continue
            return p to (l.take(i).lastOrNull { it.rol == "user" }?.texto ?: "")
        }
        return null
    }

    // ================= Sin internet: en pausa =================
    /** No hay internet ni un cerebro en el cel que conteste */
    private fun sinRed(ctx: Context) = (listo || hayPlatica) && !hayInternet(ctx) && !UltronBrainLocal.disponible(ctx) && !Cerebro7B.instalado(ctx)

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
    /** true = no hay internet y nadie pudo: se quedó guardada. La pregunta ya está en el chat. */
    fun quedaEnPausa(ctx: Context, t: String): Boolean {
        if (hayInternet(ctx) || !(listo || hayPlatica)) return false
        Historial.quitarUltimoSiEsUsuario(); pausar(t)
        return true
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
        if (t == PRUEBA_DICHA) { probarConVoz(porProbar(Keys.TODAS)); luego(3000); return }
        reanudada = t
        GroqTurbo.olvidarFallas(); pausa = 0      // fallaron por el internet: que no sigan descansando
        Historial.quitarPausa(t)      // vuelve a salir abajo, ya con su respuesta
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
    /** "Qué es…", "dime más", "dame más info de eso": no es código aunque lo mencione */
    private val DE_INFO = Regex("^(?:(?:oye|ultron|y|ok|ahora|mejor|por favor) )*(?:que (?:es|son|significa|opinas|paso|diferencia)|quien|cuando|dime mas|cuentame|(?:dame|quiero|necesito) (?:mas )?(?:info|informacion|ideas|detalles)|mas (?:info|informacion)|historia|noticias|traduce|traduceme|traduccion|resume|resumeme|ayudame a planear)\\b")
    /** Justo después de un código: "agrégale un botón", "no jala" */
    private val SIGUE_CODIGO = Regex("^(?:(?:oye|ultron|y|ok|ahora|pero|mejor|por favor|tambien) )*(?:agrega|agregale|ponle|quita|quitale|cambia|cambiale|arreglalo|corrigelo|mejoralo|hazlo|haz que|optimizalo|modificalo|completalo|termina el|no (?:jala|funciona|sirve|compila|corre)|(?:me )?(?:da|marca|sale) (?:un |este )?error)\\b")
    private val Y_EXPLICA = Regex("\\b(?:y|e|tambien|ademas|luego|despues)\\b.{0,25}?\\b(?:expli\\w+|como (?:funciona|jala|sirve)|para que sirve|(?:mas )?(?:info|informacion)|que (?:hace|es))\\b")
    private fun deCodigo(t: String, n: String) = Archivos.pideCrear(t) || PIDE_HACER.containsMatchIn(n) || DEPURA.containsMatchIn(n) ||
        (!DE_INFO.containsMatchIn(n) && ("```" in t || HABLA_DE_CODIGO.containsMatchIn(n) || (SIGUE_CODIGO.containsMatchIn(n) && Historial.todos().lastOrNull { it.rol == "assistant" }?.texto?.contains("```") == true)))

    /** ¿Le toca a NVIDIA? Público para las pruebas. */
    fun toca(t: String) = deCodigo(t, normalizar(t))
    /** "Hazme el código y explícame cómo funciona": el código es de NVIDIA y la explicación de Groq o Gemini */
    fun losDos(t: String) = normalizar(t).let { n -> (PIDE_HACER.containsMatchIn(n) || Archivos.pideCrear(t)) && Y_EXPLICA.containsMatchIn(n) }

    /** true = se encarga de aquí. false = que siga el camino de siempre: Groq → Gemini → Tavily → el cerebro local. */
    fun atender(ctx: Context, t: String): Boolean {
        if (saltar) { saltar = false; return false }
        // Pegaste tu key en el chat: se guarda y no se le manda a nadie
        FORMA.find(t)?.let { k ->
            Historial.agregar("user", t.replace(FORMA) { m -> tapada(m.value) }, local = true)
            Comandos.responder(guardar(k.value) ?: "Listo. Guardé tu key de NVIDIA para código.")
            return true
        }
        if (sinRed(ctx)) { pausar(t); return true }
        if (!toca(t) || !puede(ctx)) {
            if (!sinGroq(ctx)) return false
            Historial.agregar("user", t)
            Rescate.pasar(ctx, t, null, GroqTurbo.loUltimo())
            return true
        }
        val c = ctx.applicationContext
        val mio = ++turno
        val sigue = { mio == turno }
        val explica = (GroqTurbo.prendido || Gemini.hay) && losDos(t)
        val platica = GroqTurbo.loUltimo()
        Historial.agregar("user", t)
        Historial.pensando = true
        hilo.execute {
            var r: String? = null
            var falla: String? = null
            var mala = false
            try { r = pensar(if (explica) SOLO_CODIGO else CODIGO, platica, t.take(12000), sigue) }
            catch (e: NoPudo) {
                falla = e.dicho; mala = e.mala
                if (e.red) for (i in 1..4) if (hayInternet(c)) Thread.sleep(400)      // Android tarda tantito en darse cuenta de que se fue
            }
            catch (e: Exception) { Log.w("ULTRON", "NVIDIA: ${e.javaClass.simpleName}"); falla = "NVIDIA no respondió correctamente" }
            val dijo = r
            if (r != null && !explica && Rescate.juzgar(t, r) == Rescate.Que.NO_SABE) r = null
            if (r != null && explica) r = "Código, hecho por NVIDIA:\n${if ("```" in r) r else "```\n$r\n```"}\n\n" + explicar(t, r, sigue)
            main.post {
                if (!sigue()) return@post
                // Se fue a media respuesta: no se pierde
                if (r == null && sinRed(c)) { Historial.quitarUltimoSiEsUsuario(); pausar(t); return@post }
                if (falla != null) { keyMala = mala; pausa = SystemClock.elapsedRealtime() + 60_000 }
                Historial.pensando = false
                if (r != null) entregar(t, r!!) else seguir(c, t, dijo, falla)
            }
        }
        return true
    }

    /** La segunda mitad de "hazme el código y explícame": si nadie puede, el código no se pierde */
    private fun explicar(t: String, codigo: String, sigue: () -> Boolean): String {
        val pide = "El usuario pidió: \"${t.take(2000)}\". Otro ya hizo este código:\n\n${codigo.take(12000)}\n\nEscribe solo la explicación que pidió, clara y en orden. No repitas el código."
        val r = GroqTurbo.unaVez(EXPLICA, pide) ?: if (sigue() && Gemini.hay) try { Gemini.pensar(EXPLICA, emptyList(), pide, sigue).texto.ifEmpty { null } } catch (_: Gemini.NoPudo) { null } else null
        return if (r != null) "Explicación:\n" + Enlaces.limpiar(r) else "La explicación no salió. Di: explícamelo."
    }

    /** No pudo o no supo: la misma pregunta, con Groq y su cadena de siempre (o lo que haya en el cel) */
    private fun seguir(ctx: Context, t: String, dijo: String?, falla: String?) {
        if (GroqTurbo.prendido) {
            Historial.quitarUltimoSiEsUsuario()      // el que sigue la vuelve a poner
            saltar = true
            try { Cerebro.preguntar(ctx, t) } finally { saltar = false }
        }
        else if (Rescate.puede(ctx) || UltronBrainLocal.disponible(ctx)) Rescate.pasar(ctx, t, dijo, GroqTurbo.loUltimo())
        else Comandos.responder(if (dijo != null) "No encontré respuesta. Reformula la pregunta para intentar de nuevo." else "${falla!!.replaceFirstChar { it.uppercase() }}. " +
            if (keyMala) "Revisa tu key en Ajustes, en Keys." else "Intenta de nuevo en un momento.")
    }

    private fun entregar(t: String, r: String) {
        val codigo = "```" in r
        val limpio = if (codigo) r else Enlaces.limpiar(r)
        GroqTurbo.recordar(t, limpio)
        UltronBrainLocal.platicaNueva()
        Historial.agregar("assistant", limpio)
        Voz.decir(if (codigo) "El código está listo. Para guardarlo, di: guárdalo como archivo." else UltronBrainLocal.recortar(limpio, 700, corta = true))
    }

    private const val SOLO_CODIGO = "Eres ULTRON, un programador experto. Entrega el código completo y que funcione, en un solo bloque con ```. No lo expliques: la explicación va aparte."
    private const val CODIGO = "Eres ULTRON, un programador experto. Entrega el código completo y que funcione, en un solo bloque con ```, y una explicación corta en español de México. Tono profesional."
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
            throw NoPudo("no hubo conexión con NVIDIA", red = true)
        }
        if (l.codigo == 401) throw NoPudo("la key de NVIDIA no es válida", mala = true)
        if (l.ids.isEmpty()) { Log.w("ULTRON", "NVIDIA modelos: error ${l.codigo}"); return guardados }
        p().edit().putString("modelos_$ID", JSONArray(l.ids).toString()).putLong("hora_$ID", System.currentTimeMillis()).apply()
        return l.ids
    }

    /** Los preferidos que siguen vivos, y al final otro de chat que tenga. */
    private fun escoger(vivos: List<String>): List<String> {
        val ya = System.currentTimeMillis()
        fun vive(m: String) = ya - (muertos[m] ?: 0L) > HORA
        if (vivos.isEmpty()) return MODELOS.filter { vive(it) }
        val sirven = vivos.filter { vive(it) }
        val otro = sirven.firstOrNull { it !in MODELOS && !NO_CHAT.containsMatchIn(it.lowercase()) }
        return MODELOS.filter { it in sirven } + listOfNotNull(otro)
    }

    /** Fuera del hilo principal. Prueba los modelos en orden. */
    private fun pensar(sistema: String, platica: List<Pair<String, String>>, pregunta: String, sigue: () -> Boolean): String {
        val k = Llaves.de(ID)
        val msgs = JSONArray().put(mensaje("system", sistema))
        for ((yo, el) in platica) msgs.put(mensaje("user", yo)).put(mensaje("assistant", el))
        msgs.put(mensaje("user", pregunta))
        val fin = SystemClock.elapsedRealtime() + SEGUNDOS * 1000L
        var dicho = "NVIDIA no respondió correctamente"
        var negadas = 0
        val modelos = escoger(vivos(k))
        if (modelos.isEmpty()) throw NoPudo("NVIDIA no tiene modelos disponibles")
        for (m in modelos) {
            // Que piense menos y conteste rápido. Si el modelo no acepta esa opción (400 o 422), va otra vez sin ella.
            for (directo in listOf(true, false)) {
                if (!sigue()) throw NoPudo("lo cancelaste")
                val queda = fin - SystemClock.elapsedRealtime()
                if (queda < 3000) throw NoPudo("NVIDIA tardó demasiado")
                val j = JSONObject().put("model", m).put("messages", msgs).put("max_tokens", 6000).put("stream", false)
                j.put("temperature", 0.3)
                if (directo) j.put("chat_template_kwargs", JSONObject().put("enable_thinking", false).put("thinking", false))
                val r = try { Red.postRapido("$BASE/chat/completions", mapOf("Authorization" to "Bearer $k", "Accept" to "application/json"), j.toString(), minOf(queda, 80_000L).toInt()) }
                    catch (e: java.net.SocketTimeoutException) { Log.w("ULTRON", "NVIDIA $m tardó"); dicho = "NVIDIA tardó demasiado"; break }
                    catch (e: Exception) { Log.w("ULTRON", "NVIDIA sin conexión: ${e.javaClass.simpleName}"); throw NoPudo("no hubo conexión con NVIDIA", red = true) }      // sin el mensaje: podría traer la key
                if (r.codigo in 200..299) {
                    val t = try { JSONObject(r.cuerpo).getJSONArray("choices").getJSONObject(0).getJSONObject("message").let { if (it.isNull("content")) "" else it.optString("content") } } catch (_: Exception) { "" }
                        .replace(Regex("(?s)<think>.*?(</think>|$)"), "").trim()
                    if (t.isNotEmpty()) return t
                    Log.w("ULTRON", "NVIDIA $m contestó vacío")
                    break
                }
                Log.w("ULTRON", "NVIDIA $m error ${r.codigo}")
                if (directo && (r.codigo == 400 || r.codigo == 422)) continue
                if (r.codigo == 401 || (r.codigo == 403 && "Authorization failed" in r.cuerpo)) throw NoPudo("la key de NVIDIA no es válida", mala = true)
                if (r.codigo == 404 || r.codigo == 410) { muertos[m] = System.currentTimeMillis(); p().edit().putLong("hora_$ID", 0).apply() }
                if (r.codigo == 403) negadas++
                if (r.codigo == 402) throw NoPudo("tu cuenta de NVIDIA no tiene saldo")
                if (r.codigo == 429) dicho = "la cuota de NVIDIA se agotó por ahora"
                break
            }
        }
        if (negadas == modelos.size) throw NoPudo("la key de NVIDIA no es válida", mala = true)
        throw NoPudo(dicho)
    }

    private const val EN_PAUSA = "Sin conexión con NVIDIA, en pausa. Tu key sigue guardada."

    /**
     * [Probar mi key]. Fuera del hilo principal. Una sola llamada mínima al chat: /v1/models de NVIDIA da 200 hasta con una key falsa y no confirma nada.
     * Contesta 401 sin key y 403 con una mala (revisado el 23 dic 2026).
     */
    fun probar(): String {
        val k = Llaves.de(ID)
        var falla = "cambió sus modelos"
        for (m in MODELOS) {
            val j = JSONObject().put("model", m).put("messages", JSONArray().put(mensaje("user", "ping"))).put("max_tokens", 16)
            fun va() = Red.postRapido("$BASE/chat/completions", mapOf("Authorization" to "Bearer $k", "Accept" to "application/json"), j.toString(), 20_000)
            // 400 con la key ya aceptada: 16 fue muy poco para un modelo que siempre piensa. Va otra vez con más.
            val r = try { va().let { if (it.codigo == 400) { j.put("max_tokens", 300); va() } else it } }
                catch (e: Exception) { Log.w("ULTRON", "NVIDIA prueba: ${e.javaClass.simpleName}"); return EN_PAUSA }      // no es error de la key
            Log.i("ULTRON", "NVIDIA prueba $m ${r.codigo}")
            when (r.codigo) {
                in 200..299 -> { keyMala = false; pausa = 0; return "✅ NVIDIA conectada para código" }
                404, 410 -> muertos[m] = System.currentTimeMillis()      // ese modelo ya no existe: el que sigue
                401, 403 -> { keyMala = true; return MALA }
                402 -> return "Tu cuenta de NVIDIA no tiene saldo. Tu key sigue guardada."
                429 -> return "La cuota de NVIDIA se agotó por ahora. Tu key sigue guardada."
                else -> falla = "no respondió correctamente (error ${r.codigo})"      // no es la key: el que sigue
            }
        }
        return "NVIDIA $falla. Tu key sigue guardada."
    }

    /** Las que se pueden probar: todas menos Fish, que solo es la voz */
    private fun porProbar(l: List<Keys.Una>) = l.filter { it.probar != null && it.de().isNotEmpty() }
    private fun probarConVoz(l: List<Keys.Una>) {
        val r = arrayOfNulls<String>(l.size)
        l.forEachIndexed { i, u -> u.probar!!.invoke { x ->
            r[i] = when { x == MALA -> "Tu key de NVIDIA no es válida. Pégala de nuevo en Ajustes, en Keys."; u.nombre in x -> x.replace(Regex("[✅❌]"), "").trim().trimEnd('.') + "."; else -> "${u.nombre}: ${x.trimEnd('.')}." }
            if (r.all { it != null }) {
                if (!hayInternet()) encolar(PRUEBA_DICHA)      // se fue el internet: la prueba también espera
                Comandos.responder(r.joinToString(" "))
            }
        } }
    }

    // ================= Por voz =================
    private const val YO = "^(?:oye )?(?:ultron )?(?:por favor )?"
    // Así escribe el teléfono "NVIDIA" cuando lo dices
    const val ENV = "nvidia|n vidia|en vidia|envidia|nvidea|invidia"
    private const val CON = "(?:(?:a|al|el|la|con|de|en|cerebro|modo|inteligencia) )*"
    private const val NV = "$CON($ENV)"
    private val CUALES = "$CON(${Keys.TODAS.joinToString("|") { it.voz }})"
    private const val VERBO = "(?:usa|usar|activa|prende|enciende|cambia|cambiate|pasa|pasate|ponte|pon|piensa|habla|conecta|conectate|quiero usar)"
    private const val KEY = "(?:api )?(?:keys?|kei|claves?|llaves?)"
    private val USA = Regex("$YO$VERBO $NV(?: por favor)?$")
    private val NO_USES = Regex("$YO(?:apaga|quita|desactiva|desconecta|ya no uses|no uses|deja de usar) $NV(?: por favor)?$")
    private val LA_KEY = Regex("$YO(?:(?:pon|ponle|agrega|guarda|pega|cambia|donde|como|saco|sacar|consigo|quiero|necesito|tengo) )*(?:(?:una|la|mi|tu) )*$KEY $NV$|$YO(?:nvidia|nvapi|no quiero descargar nada)$")
    private val USA_OTRO = Regex("$YO$VERBO (?:(?:a|al|el|la|tu|de|con|en|cerebro|modo|turbo) )*(groq|grok|groc|grock|grog|croq|turbo|local|qwen)(?: (?:turbo|groq|grok|otra vez|por favor|ultron))*$")
    private val PRUEBA = Regex("$YO(?:prueba|probar|pruebame|checa|verifica) (?:(?:mi|mis|la|las|tu|tus) )?$KEY(?: $CUALES)?$")
    private val BORRA = Regex("$YO(?:borra|borrar|borrame|elimina|eliminar) (?:(?:mi|mis|la|las|tu|tus) )?$KEY(?: $CUALES)?$")
    private val CANCELA = Regex("$YO(?:cancela|borra|quita|olvida) (?:(?:la|las|mi|mis|lo) )?(?:preguntas? )?(?:que (?:esta|estan|quedo|quedaron) )?(?:en pausa|pendientes?)$")
    private val CUAL = Regex("$YO(?:y )?(?:dime )?(?:con )?(?:que|cual) cerebro (?:estas|andas|usas|traes|hablas|piensas|tienes)\\b.*$")

    private fun deCual(r: Regex, c: String) = r.find(c)?.groupValues?.get(1)?.takeIf { it.isNotEmpty() }?.let { x -> Keys.TODAS.first { x in it.voz.split("|") } }
    private fun quienes(ctx: Context) = listOfNotNull("NVIDIA para código".takeIf { puede(ctx) }, (if (GroqTurbo.activo(ctx)) "Groq para lo demás" else if (sinGroq(ctx)) "${if (Gemini.hay) "Gemini" else "Tavily"} para lo demás" else null)).joinToString(" y ")

    /** null = no era de esto */
    fun comando(ctx: Context, c: String): String? {
        USA_OTRO.find(c)?.let {
            // Pediste otro cerebro: NVIDIA se apaga y contesta el de siempre
            if (it.groupValues[1] in listOf("local", "qwen") || GroqTurbo.key.isNotEmpty()) { activo = false; callar() }
            return null
        }
        return when {
            c.matches(PRUEBA) -> {
                val u = deCual(PRUEBA, c); val l = porProbar(if (u != null) listOf(u) else Keys.TODAS)
                if (l.isEmpty()) if (u?.probar == null && u != null) "La key de ${u.nombre} es la voz. Pruébala en Ajustes, con PROBAR VOZ." else pideKey(ctx, u)
                else if (!hayInternet(ctx)) { encolar(PRUEBA_DICHA); PAUSA }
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
            c.matches(CUAL) && sinRed(ctx) -> "No hay internet. Lo que preguntes queda en pausa."
            c.matches(NO_USES) -> { activo = false; callar(); "NVIDIA desactivada." }
            c.matches(USA) -> if (!hay) pideKey(ctx, Keys.TODAS[0]) else { prender(); "NVIDIA activada para código." + if (hayInternet(ctx)) "" else " En este momento no hay internet." }
            c.matches(LA_KEY) -> if (hay) "Tu key de NVIDIA ya está guardada. Para cambiarla, ve a Ajustes, en Keys." else pideKey(ctx, Keys.TODAS[0])
            c.matches(CUAL) && lista(ctx) -> "Con ${quienes(ctx)}."
            else -> null
        }
    }

    private fun pideKey(ctx: Context, u: Keys.Una?): String {
        Sistema.abrir(ctx, Intent(ctx, AjustesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("ir", "groq"), "Ajustes", avisar = false)
        return when (u?.nombre) {
            null -> "No hay keys guardadas. Pégalas en Ajustes, en Keys."
            "NVIDIA" -> "No tienes que descargar nada, solo falta tu key.\n$PASOS\nDespués pégala en Ajustes, en Keys, donde dice NVIDIA."
            else -> "No hay key de ${u.nombre}. Pégala en Ajustes, en Keys."
        }
    }

    /** "usa ULTRON" sin key de Groq, con la de NVIDIA. null = lo de siempre */
    fun enVezDeGroq(): String? = if (!hay || GroqTurbo.key.isNotEmpty()) null else { prender(); "NVIDIA activada para código. " + if (Gemini.hay || Tavily.hay) "Lo demás lo contesta ${if (Gemini.hay) "Gemini" else "Tavily"}." else "Para lo demás, pega tu key de Groq en Ajustes, en Keys." }

    /** Para el código: con una key no hace falta descargar nada */
    fun oGroq(ctx: Context) = lista(ctx) || GroqTurbo.activo(ctx) || sinRed(ctx)

    // ================= El puntito de arriba del chat =================
    fun letrero() = if (sinRed(Ajustes.ctx)) "PAUSADO\nSIN INTERNET" else Ajustes.ctx.let { c -> listOfNotNull("NVIDIA".takeIf { puede(c) }, if (GroqTurbo.activo(c)) "GROQ" else if (sinGroq(c)) if (Gemini.hay) "GEMINI" else "TAVILY" else null) }.let { if (it == listOf("GROQ")) "TURBO GROQ" else it.joinToString(" + ").ifEmpty { "TURBO GROQ" } }
    fun color() = if (sinRed(Ajustes.ctx)) "#FFC107" else "#2ECC71"
    /** La pantalla principal pasa por aquí al abrir y cuando cambia la red: también sigue con lo que estaba en pausa */
    fun cambioLetrero(): Boolean {
        olvidarVieja()
        noTapar()
        if (cola().isNotEmpty()) { vigilar(); luego(1500) }
        val x = letrero(); return (x != letreroVisto).also { letreroVisto = x } }

    /** Las versiones 6.9.x guardaban aquí otra key, de un servicio que ya no se usa: se borra del cel, una vez */
    private fun olvidarVieja() {
        if (p().getBoolean("limpio", false)) return
        if (Llaves.de("meta").isNotEmpty()) Llaves.borrar("meta")
        p().edit().apply { p().all.keys.filter { it.endsWith("_meta") }.forEach { remove(it) } }.putBoolean("limpio", true).apply()
    }
}
