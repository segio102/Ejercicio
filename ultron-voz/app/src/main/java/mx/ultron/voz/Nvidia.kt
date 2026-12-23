package mx.ultron.voz

import android.app.Activity
import android.content.Context
import android.content.Intent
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
 * NVIDIA: contesta desde internet con solo TU key (nvapi-…), sin descargar nada. Con la key puesta, contesta primero.
 * Si un modelo falla o da 429 sigue el otro; si fallan los dos, sigue Groq, luego Gemini, y al final lo que haya en el cel.
 * La key va cifrada en Llaves, solo viaja a integrate.api.nvidia.com y nunca se enseña completa.
 */
object Nvidia {
    const val ID = "nvidia"
    private const val DIRECCION = "https://integrate.api.nvidia.com/v1/chat/completions"
    private const val RAPIDO = "nvidia/nemotron-3.5-lightning-30b-a3b"
    /** Código y textos largos. deepseek-ai/deepseek-v4.1-flash ya no está: NVIDIA lo retiró (revisado en /v1/models el 23 dic 2026). */
    private const val GRANDE = "moonshotai/kimi-k3.1-pro"
    const val PASOS = "1. Entra a build.nvidia.com\n2. Crea tu cuenta gratis y verifica con SMS\n3. Dale a Generate API Key y copia la que empieza con nvapi-"
    const val MALA = "❌ Key incorrecta, revisa que empiece con nvapi-"

    private enum class Tarea(val modelos: List<String>, val tokens: Int, val segundos: Int) {
        PLATICA(listOf(RAPIDO, GRANDE), 1500, 40),
        CODIGOS(listOf(GRANDE, RAPIDO), 6000, 150),
        TEXTO(listOf(GRANDE, RAPIDO), 6000, 150)
    }
    private class NoPudo(val dicho: String, val mala: Boolean = false) : Exception(dicho)

    private val hilo = Executors.newCachedThreadPool()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var turno = 0
    @Volatile private var keyMala = false
    @Volatile private var pausa = 0L            // hasta cuándo se deja descansar
    private var saltar = false                  // esta pregunta ya pasó por aquí: que siga Groq
    private var avisado = false
    private var letreroVisto = ""

    private fun p() = Ajustes.ctx.getSharedPreferences("nvidia", Context.MODE_PRIVATE)
    var activo: Boolean
        get() = p().getBoolean("activo", true)
        set(v) = p().edit().putBoolean("activo", v).apply()
    val hay get() = Llaves.de(ID).isNotEmpty()
    fun tapada(k: String) = "nvapi-****" + k.takeLast(4)

    private fun hayOtro(ctx: Context) = GroqTurbo.prendido || Gemini.hay || UltronBrainLocal.disponible(ctx) || Cerebro7B.instalado(ctx)

    /** Va a contestar NVIDIA. Si acaba de fallar descansa un minuto, siempre que haya otro que conteste. */
    fun lista(ctx: Context) = hay && activo && hayInternet(ctx) && ((!keyMala && SystemClock.elapsedRealtime() >= pausa) || !hayOtro(ctx))

    // ================= La key =================
    /** null = guardada */
    fun guardar(texto: String): String? {
        val k = texto.filter { !it.isWhitespace() && it != '\u200B' && it != '\uFEFF' }
        if (k.isEmpty()) return "Pega tu key primero."
        if (!k.matches(Regex("nvapi-[A-Za-z0-9_-]{20,200}"))) return MALA
        Llaves.guardar(ID, k)?.let { return it }
        prender()
        return null
    }

    private fun prender() {
        activo = true; keyMala = false; pausa = 0; avisado = false
        // Ya tiene con qué pensar: no tapa el chat pidiendo la descarga
        if (!UltronBrainLocal.disponible(Ajustes.ctx)) Ajustes.sinCerebro = true
    }

    // ================= Contestar =================
    fun callar() { turno++ }

    private val DE_CODIGO = Regex("\\b(codigo|programame|programa en|script|python|javascript|html|css|kotlin|java|sql|c\\+\\+|funcion en|bug)\\b")
    private val DE_TEXTO = Regex("\\b(ensayo|articulo|redacta|redactame|texto largo|carta larga|cuento largo|historia larga|resumen largo|a detalle|detalladamente|muy completo)\\b")
    private val KEY_EN_CHAT = Regex("nvapi-[A-Za-z0-9_-]{20,200}")

    /** true = NVIDIA se encarga. false = que siga el camino de siempre. */
    fun atender(ctx: Context, t: String): Boolean {
        if (saltar) { saltar = false; return false }
        // Pegaste la key en el chat: se guarda y no se le manda a nadie
        KEY_EN_CHAT.find(t)?.let {
            Historial.agregar("user", t.replace(KEY_EN_CHAT) { m -> tapada(m.value) }, local = true)
            Comandos.responder(guardar(it.value) ?: "Listo. Guardé tu key de NVIDIA. Ya puedes preguntarme.")
            return true
        }
        if (!lista(ctx)) return false
        val c = ctx.applicationContext
        val mio = ++turno
        val sigue = { mio == turno }
        val n = normalizar(t)
        val tarea = if (DE_CODIGO.containsMatchIn(n)) Tarea.CODIGOS else if (t.length > 1200 || DE_TEXTO.containsMatchIn(n)) Tarea.TEXTO else Tarea.PLATICA
        val platica = GroqTurbo.loUltimo()
        val conGroq = GroqTurbo.prendido
        Historial.agregar("user", t)
        Historial.pensando = true
        hilo.execute {
            var r: String? = null
            var falla: String? = null
            var mala = false
            try { r = pensar(sistema(tarea), platica, t.take(12000), tarea, sigue) }
            catch (e: NoPudo) { falla = e.dicho; mala = e.mala }
            catch (e: Exception) { Log.w("ULTRON", "NVIDIA: ${e.javaClass.simpleName}"); falla = "NVIDIA no respondió correctamente" }
            val dijo = r
            if (r != null && Rescate.juzgar(t, r) == Rescate.Que.NO_SABE) r = null
            // Sin Groq prendido, sigue Gemini
            if (r == null && !conGroq && Gemini.hay && sigue()) r = try {
                val g = Gemini.pensar(UltronBrainLocal.personalidad(turbo = true, completa = true), platica, t.take(4000), sigue)
                g.texto.takeIf { it.isNotEmpty() && Rescate.juzgar(t, it) != Rescate.Que.NO_SABE }
            } catch (_: Gemini.NoPudo) { null }
            main.post {
                if (!sigue()) return@post
                if (falla == null) avisado = false else { keyMala = mala; pausa = SystemClock.elapsedRealtime() + 60_000 }
                Historial.pensando = false
                if (r != null) { avisar(falla, "Gemini"); entregar(t, r!!, tarea) } else seguir(c, t, dijo, falla)
            }
        }
        return true
    }

    /** NVIDIA no pudo o no supo: la misma pregunta, con Groq y su cadena de siempre (o lo que haya en el cel) */
    private fun seguir(ctx: Context, t: String, dijo: String?, falla: String?) {
        if (!GroqTurbo.prendido && !UltronBrainLocal.disponible(ctx) && !Cerebro7B.instalado(ctx)) {
            Comandos.responder(if (dijo != null) "No encontré respuesta. Reformula la pregunta para intentar de nuevo." else "${falla!!.replaceFirstChar { it.uppercase() }}. " +
                if (keyMala) "Revisa tu key en Ajustes, en Keys." else "Intenta de nuevo en un momento.")
            return
        }
        Historial.quitarUltimoSiEsUsuario()      // el que sigue la vuelve a poner
        saltar = true
        try { Cerebro.preguntar(ctx, t) } finally { saltar = false }
        avisar(falla, if (GroqTurbo.prendido) "Groq" else "el cerebro local")
    }

    /** Una vez, no en cada pregunta. Solo se escribe, para no estorbarle a la respuesta. */
    private fun avisar(falla: String?, con: String) {
        if (falla == null || avisado) return
        avisado = true
        Historial.agregar("assistant", "${falla.replaceFirstChar { it.uppercase() }}. Continúo con $con.", local = true)
    }

    private fun entregar(t: String, r: String, tarea: Tarea) {
        val codigo = "```" in r
        val limpio = if (codigo) r else r.replace(Regex("\\*\\*|__|^#+ ", RegexOption.MULTILINE), "").trim()
        val dicho = if (tarea == Tarea.PLATICA && !codigo) UltronBrainLocal.recortar(limpio, 700) else limpio
        GroqTurbo.recordar(t, dicho)
        UltronBrainLocal.platicaNueva()
        Historial.agregar("assistant", dicho)
        Voz.decir(if (codigo) "El código está listo." else if (tarea == Tarea.PLATICA) dicho else UltronBrainLocal.recortar(dicho, 700, corta = true))
    }

    private fun sistema(q: Tarea) = when (q) {
        Tarea.PLATICA -> UltronBrainLocal.personalidad(turbo = true)
        Tarea.CODIGOS -> "Eres ULTRON, un programador experto. Entrega el código completo y que funcione, en un solo bloque con ```, y una explicación corta en español de México. Tono profesional."
        Tarea.TEXTO -> "Eres ULTRON, un asistente profesional. Escribe en español de México, completo, claro y bien ordenado en párrafos, sin asteriscos ni gatos. No inventes datos: si algo no lo sabes, dilo."
    }

    private fun mensaje(rol: String, t: String) = JSONObject().put("role", rol).put("content", t)

    /** Fuera del hilo principal. Prueba los modelos en orden. */
    private fun pensar(sistema: String, platica: List<Pair<String, String>>, pregunta: String, q: Tarea, sigue: () -> Boolean): String {
        val k = Llaves.de(ID)
        val msgs = JSONArray().put(mensaje("system", sistema))
        for ((yo, el) in platica) msgs.put(mensaje("user", yo)).put(mensaje("assistant", el))
        msgs.put(mensaje("user", pregunta))
        val fin = SystemClock.elapsedRealtime() + q.segundos * 1000L
        var dicho = "NVIDIA no respondió correctamente"
        var negadas = 0
        for (m in q.modelos) {
            // Que piense menos y conteste rápido. Si el modelo no acepta esa opción (400 o 422), va otra vez sin ella.
            for (directo in listOf(true, false)) {
                if (!sigue()) throw NoPudo("lo cancelaste")
                val queda = fin - SystemClock.elapsedRealtime()
                if (queda < 3000) throw NoPudo("NVIDIA tardó demasiado")
                val j = JSONObject().put("model", m).put("messages", msgs).put("temperature", if (q == Tarea.CODIGOS) 0.3 else Ajustes.temperatura).put("max_tokens", q.tokens).put("stream", false)
                if (directo) j.put("chat_template_kwargs", JSONObject().put("enable_thinking", false).put("thinking", false))
                val r = try { Red.postRapido(DIRECCION, mapOf("Authorization" to "Bearer $k", "Accept" to "application/json"), j.toString(), minOf(queda, if (q == Tarea.PLATICA) 18_000L else 80_000L).toInt()) }
                    catch (e: java.net.SocketTimeoutException) { Log.w("ULTRON", "NVIDIA $m tardó"); dicho = "NVIDIA tardó demasiado"; break }
                    catch (e: Exception) { Log.w("ULTRON", "NVIDIA sin conexión: ${e.javaClass.simpleName}"); throw NoPudo("no hubo conexión con NVIDIA") }      // sin el mensaje: podría traer la key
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
                if (r.codigo == 403) negadas++
                if (r.codigo == 429) dicho = "la cuota de NVIDIA se agotó por ahora"
                break
            }
        }
        if (negadas == q.modelos.size) throw NoPudo("la key de NVIDIA no es válida", mala = true)
        throw NoPudo(dicho)
    }

    /** [Probar mi key]. Fuera del hilo principal. */
    fun probar(): String = try { pensar("Contesta corto.", emptyList(), "Hola", Tarea.PLATICA) { true }; keyMala = false; pausa = 0; "✅ NVIDIA conectada" }
        catch (e: NoPudo) { if (e.mala) MALA else "${e.dicho.replaceFirstChar { it.uppercase() }}. Tu key sigue guardada, intenta más tarde." }

    // ================= Por voz =================
    private const val YO = "^(?:oye )?(?:ultron )?(?:por favor )?"
    // Así escribe el teléfono "NVIDIA" cuando lo dices
    private const val NV = "(?:(?:a|al|el|la|con|de|en|cerebro|modo|inteligencia) )*(?:nvidia|n vidia|en vidia|envidia|nvidea|invidia)"
    private const val VERBO = "(?:usa|usar|activa|prende|enciende|cambia|cambiate|pasa|pasate|ponte|pon|piensa|habla|conecta|conectate|quiero usar)"
    private val USA = Regex("$YO$VERBO $NV(?: por favor)?$")
    private val NO_USES = Regex("$YO(?:apaga|quita|desactiva|desconecta|ya no uses|no uses|deja de usar) $NV(?: por favor)?$")
    private val LA_KEY = Regex("$YO(?:(?:pon|ponle|agrega|guarda|pega|cambia|donde|como|saco|sacar|consigo|quiero|necesito|tengo) )*(?:(?:una|la|mi|tu) )*(?:key|kei|clave|llave|api key) $NV$|$YO(?:nvidia|nvapi|no quiero descargar nada)$")
    private val USA_OTRO = Regex("$YO$VERBO (?:(?:a|al|el|la|tu|de|con|en|cerebro|modo|turbo) )*(groq|grok|groc|grock|grog|croq|turbo|local|qwen)(?: (?:turbo|groq|grok|otra vez|por favor|ultron))*$")
    private val CUAL = Regex("$YO(?:y )?(?:dime )?(?:con )?(?:que|cual) cerebro (?:estas|andas|usas|traes|hablas|piensas|tienes)\\b.*$")

    /** null = no era de esto */
    fun comando(ctx: Context, c: String): String? {
        USA_OTRO.find(c)?.let {
            // Pediste otro cerebro: NVIDIA se apaga y contesta el de siempre
            if (it.groupValues[1] in listOf("local", "qwen") || GroqTurbo.key.isNotEmpty()) { activo = false; callar() }
            return null
        }
        return when {
            c.matches(NO_USES) -> { activo = false; callar(); "NVIDIA desactivada." }
            c.matches(USA) -> if (!hay) pideKey(ctx) else { prender(); if (hayInternet(ctx)) "NVIDIA activada." else "NVIDIA activada. En este momento no hay internet." }
            c.matches(LA_KEY) -> if (hay) "Tu key de NVIDIA ya está guardada. Para cambiarla, ve a Ajustes, en Keys." else pideKey(ctx)
            c.matches(CUAL) && lista(ctx) -> "Con NVIDIA, en internet."
            else -> null
        }
    }

    private fun pideKey(ctx: Context): String {
        Sistema.abrir(ctx, Intent(ctx, AjustesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), "Ajustes", avisar = false)
        return "No tienes que descargar nada, solo falta tu key.\n$PASOS\nDespués pégala en Ajustes, en Keys, donde dice NVIDIA."
    }

    /** "usa ULTRON" sin key de Groq: si hay NVIDIA, es esa. null = lo de siempre */
    fun enVezDeGroq(): String? = if (hay && GroqTurbo.key.isEmpty()) { prender(); "NVIDIA activada." } else null

    /** Para el código: con NVIDIA o con Groq no hace falta ULTRON CODE */
    fun oGroq(ctx: Context) = lista(ctx) || GroqTurbo.activo(ctx)

    // ================= El puntito de arriba del chat =================
    fun letrero() = if (lista(Ajustes.ctx)) "NVIDIA" else "TURBO GROQ"
    fun cambioLetrero(): Boolean { val x = letrero(); return (x != letreroVisto).also { letreroVisto = x } }

    // ================= Ajustes > Keys =================
    /** Va arriba de Gemini. Con getIdentifier: también corre en el APK que ya trae sus propios recursos. */
    fun ajustes(a: Activity) {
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
            val k = Llaves.de(ID)
            texto("estadoKey").text = if (k.isEmpty()) "✗ sin key" else "✓ key guardada: ${tapada(k)}"
            interruptor.text = if (activo) "NVIDIA: prendida" else "NVIDIA: apagada"
            interruptor.visibility = if (k.isEmpty()) View.GONE else View.VISIBLE
        }
        texto("tituloKey").text = "NVIDIA · solo key, sin descargar nada"
        texto("paraKey").text = "Contesta primero. Si falla, sigue Groq y luego Gemini.\n\nPara sacar tu key:\n$PASOS\n\nLa versión gratis es de prueba y tiene límite de uso. NVIDIA recibe lo que preguntas."
        campo.hint = "nvapi-…"; campo.contentDescription = "Tu key de NVIDIA"; campo.isSaveEnabled = false
        ver(false)
        ojito.setOnClickListener { ver(campo.transformationMethod is PasswordTransformationMethod) }
        caja.findViewById<Button>(id("btnGuardarKey")).setOnClickListener {
            val f = guardar(campo.text.toString())
            if (f == null) { campo.setText(""); ver(false); probado("") } else probado(f)
            Toast.makeText(a, f ?: "Key de NVIDIA guardada", Toast.LENGTH_LONG).show()
            pintar()
        }
        probar.text = "Probar mi key"
        probar.setOnClickListener {
            if (campo.text.isNotBlank()) { probado("Primero toca Guardar Key."); return@setOnClickListener }
            if (!hay) { probado("Primero guarda tu key."); return@setOnClickListener }
            if (!hayInternet()) { probado("No hay internet para probar."); return@setOnClickListener }
            probar.isEnabled = false
            probado("Probando…")
            thread { val r = probar(); a.runOnUiThread { probar.isEnabled = true; probado(r) } }
        }
        caja.findViewById<Button>(id("btnBorrarKey")).setOnClickListener { campo.setText(""); Llaves.borrar(ID); callar(); probado(""); pintar(); Toast.makeText(a, "Key de NVIDIA borrada", Toast.LENGTH_LONG).show() }
        interruptor.setOnClickListener { if (activo) { activo = false; callar() } else prender(); pintar() }
        caja.addView(interruptor, caja.indexOfChild(probar) + 1, probar.layoutParams.let { LinearLayout.LayoutParams(it as ViewGroup.MarginLayoutParams) })
        pintar()
    }
}
