package mx.ultron.voz

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Un servicio que hace videos con TU key. Se le pide, contesta un número de trabajo, y se le pregunta cómo va. */
abstract class ServicioVideo(val id: String, val nombre: String, /** No cobra: si falla, se le pide al siguiente sin miedo a pagar doble */ val gratis: Boolean = false) {

    class Pedido(val que: String, val segundos: Int, val horizontal: Boolean, val foto: File?)
    /** El servicio dijo que no. [otro] = no cobró nada, se puede intentar con el siguiente */
    class Falla(val dicho: String, val otro: Boolean = true) : Exception(dicho)
    /** listo = dirección del video */
    class Estado(val listo: String? = null, val falla: String? = null)

    abstract fun crear(key: String, p: Pedido): String
    abstract fun revisar(key: String, trabajo: String): Estado
    /** Lo que se manda para bajar el video. Casi todos dan un link que ya no ocupa key. */
    open fun paraBajar(key: String): Map<String, String> = emptyMap()

    protected fun dataUri(f: File) = "data:image/jpeg;base64," + Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)

    protected fun json(r: Red.Respuesta): JSONObject {
        if (r.codigo in 200..299) return try { JSONObject(r.cuerpo) } catch (e: Exception) { throw Falla("lo que mandó $nombre llegó mal") }
        Log.w("ULTRON", "$nombre dijo ${r.codigo}")
        val b = r.cuerpo.lowercase()
        throw Falla(when {
            r.codigo == 401 || r.codigo == 403 -> "la key de $nombre no sirve (error ${r.codigo}): ponla otra vez en Ajustes, en Skills"
            r.codigo == 402 || "credit" in b || "balance" in b || "billing" in b -> "se acabó tu saldo de $nombre (error ${r.codigo})"
            r.codigo == 429 -> "$nombre está saturado (error 429), espera un minuto"
            r.codigo in 400..499 -> "$nombre no aceptó ese video"
            else -> "$nombre está fallando (error ${r.codigo}), inténtalo en un rato"
        }, otro = r.codigo < 500)      // si tronó de su lado, tal vez sí lo empezó
    }
    protected fun post(url: String, h: Map<String, String>, j: JSONObject) = json(Red.postSkill(url, h, j.toString().toByteArray()))
    /** Al preguntar cómo va: un tropiezo de ellos no es que haya fallado el video */
    protected fun ver(url: String, h: Map<String, String>): JSONObject {
        val r = Red.getSkill(url, h)
        if (r.codigo == 429 || r.codigo >= 500) throw IOException("espera")
        return json(r)
    }
    protected fun trabajo(o: JSONObject, vararg campos: String): String {
        for (c in campos) o.optString(c).let { if (it.isNotEmpty() && it.matches(Regex("[A-Za-z0-9_.:-]{3,200}"))) return it }
        throw Falla("lo que mandó $nombre llegó mal", otro = false)
    }
}

/** Zhipu (BigModel): su CogVideoX-Flash es gratis, con o sin foto */
private object Zhipu : ServicioVideo("zhipu", "Zhipu", gratis = true) {
    private const val Z = "https://open.bigmodel.cn/api/paas/v4"
    private fun h(k: String) = mapOf("Authorization" to "Bearer $k")
    override fun crear(key: String, p: Pedido): String {
        val j = JSONObject().put("model", "cogvideox-flash").put("prompt", p.que.ifEmpty { "画面自然流畅地动起来" }.take(500))
        if (p.foto != null) j.put("image_url", dataUri(p.foto))
        val completo = JSONObject(j.toString()).put("quality", "speed").put("duration", p.segundos)
        if (p.foto == null) completo.put("size", if (p.horizontal) "1920x1080" else "1080x1920")
        // Si el modelo gratis no acepta duración o tamaño, se le pide sencillo
        val r = Red.postSkill("$Z/videos/generations", h(key), completo.toString().toByteArray())
        return trabajo(if (r.codigo == 400) post("$Z/videos/generations", h(key), j) else json(r), "id")
    }
    override fun revisar(key: String, trabajo: String): Estado {
        val o = ver("$Z/async-result/$trabajo", h(key))
        return when (o.optString("task_status")) {
            "SUCCESS" -> Estado(listo = o.optJSONArray("video_result")?.optJSONObject(0)?.optString("url") ?: "")
            "FAIL" -> Estado(falla = "Zhipu no pudo hacerlo")
            else -> Estado()
        }
    }
}

private object Pollinations : ServicioVideo("pollinations", "Pollinations") {
    private const val G = "https://gen.pollinations.ai"
    private fun h(k: String) = mapOf("Authorization" to "Bearer $k")
    override fun crear(key: String, p: Pedido): String {
        var url = "$G/video/${Uri.encode(p.que.ifEmpty { "smooth natural motion" }.take(900))}?model=alibaba/wan-2.6&duration=${p.segundos}&aspectRatio=${if (p.horizontal) "16:9" else "9:16"}"
        if (p.foto != null) {
            val s = Red.postSkill("https://media.pollinations.ai/upload?safe=privacy", h(key), p.foto.readBytes(), "image/jpeg")
            url += "&image=" + Uri.encode(json(s).getString("url"))
        }
        val r = Red.getSkill(url, h(key) + ("Prefer" to "respond-async"))
        if (r.codigo == 200 && !r.cuerpo.trimStart().startsWith("{")) return url      // ya lo tenía hecho: ese es el video
        return trabajo(json(r), "id")
    }
    override fun revisar(key: String, trabajo: String): Estado = if (trabajo.startsWith("https")) Estado(listo = trabajo) else when (ver("$G/v1/jobs/$trabajo", h(key)).optString("status")) {
        "succeeded" -> Estado(listo = "$G/v1/jobs/$trabajo/result")
        "failed" -> Estado(falla = "Pollinations no pudo hacerlo")
        else -> Estado()
    }
    override fun paraBajar(key: String) = h(key)
}

private object Runway : ServicioVideo("runway", "Runway") {
    private const val R = "https://api.dev.runwayml.com/v1"
    private fun h(k: String) = mapOf("Authorization" to "Bearer $k", "X-Runway-Version" to "2024-11-06")
    override fun crear(key: String, p: Pedido): String {
        val j = JSONObject().put("model", "gen4.5").put("promptText", p.que.ifEmpty { "Smooth, natural motion" }.take(1000))
            .put("ratio", if (p.horizontal) "1280:720" else "720:1280").put("duration", p.segundos)
        if (p.foto != null) j.put("promptImage", dataUri(p.foto))
        return trabajo(post("$R/${if (p.foto != null) "image_to_video" else "text_to_video"}", h(key), j), "id")
    }
    override fun revisar(key: String, trabajo: String): Estado {
        val o = ver("$R/tasks/$trabajo", h(key))
        return when (o.optString("status")) {
            "SUCCEEDED" -> Estado(listo = o.optJSONArray("output")?.optString(0) ?: "")
            "FAILED" -> Estado(falla = if (o.optString("failureCode").startsWith("SAFETY")) "Runway rechazó la solicitud; descríbela de otra forma" else "Runway no pudo hacerlo")
            "CANCELLED" -> Estado(falla = "Runway lo canceló")
            else -> Estado()
        }
    }
}

private object Replicate : ServicioVideo("replicate", "Replicate") {
    private const val R = "https://api.replicate.com/v1"
    private const val MODELO = "kwaivgi/kling-v2.5-turbo-pro"      // de 5 o 10 segundos, con o sin foto
    private fun h(k: String) = mapOf("Authorization" to "Bearer $k")
    override fun crear(key: String, p: Pedido): String {
        val i = JSONObject().put("prompt", p.que.ifEmpty { "Smooth, natural motion" }).put("duration", p.segundos)
        if (p.foto != null) i.put("start_image", dataUri(p.foto)) else i.put("aspect_ratio", if (p.horizontal) "16:9" else "9:16")
        return trabajo(post("$R/models/$MODELO/predictions", h(key), JSONObject().put("input", i)), "id")
    }
    override fun revisar(key: String, trabajo: String): Estado {
        val o = ver("$R/predictions/$trabajo", h(key))
        return when (o.optString("status")) {
            "succeeded" -> Estado(listo = o.optJSONArray("output")?.optString(0) ?: o.optString("output"))
            "failed", "canceled", "aborted" -> Estado(falla = "Replicate no pudo hacerlo")
            else -> Estado()
        }
    }
}

private object Pika : ServicioVideo("pika", "Pika") {
    private const val P = "https://api.dev.pika.art/v1/media"
    private fun h(k: String) = mapOf("X-API-Key" to k)
    override fun crear(key: String, p: Pedido): String {
        // Pika 2.5 solo hace de 5 segundos
        val j = JSONObject().put("prompt", (p.que.ifEmpty { "Smooth, natural motion" }) + if (p.foto != null) "" else if (p.horizontal) ", horizontal 16:9 video" else ", vertical 9:16 video")
            .put("resolution", "720p").put("duration_s", 5)
        if (p.foto != null) j.put("image", dataUri(p.foto))
        val o = post("$P/pika/pika-2.5/${if (p.foto != null) "image-to-video" else "text-to-video"}", h(key), j)
        if (o.optString("status") == "failed") throw Falla("Pika no aceptó ese video")
        return trabajo(o, "request_id", "id")
    }
    override fun revisar(key: String, trabajo: String): Estado {
        val o = ver("$P/jobs/$trabajo", h(key))
        return when (o.optString("status")) {
            "completed" -> Estado(listo = link(o.opt("output")) ?: link(ver("$P/jobs/$trabajo/content", h(key))) ?: "")
            "failed" -> Estado(falla = "Pika no pudo hacerlo")
            else -> Estado()
        }
    }
    /** El primer link que venga adentro */
    private fun link(x: Any?): String? = when (x) {
        is String -> x.takeIf { it.startsWith("https://") }
        is JSONObject -> link(x.opt("video")) ?: link(x.opt("url")) ?: x.keys().asSequence().firstNotNullOfOrNull { link(x.opt(it)) }
        is JSONArray -> (0 until x.length()).firstNotNullOfOrNull { link(x.opt(it)) }
        else -> null
    }
}

/**
 * SKILL VIDEO: genera videos con el servicio del que hayas puesto key en Ajustes > Skills. Sin key no manda nada.
 * El trabajo se apunta: si cierras ULTRON a la mitad, al abrirlo otra vez lo sigue esperando y no se paga doble.
 */
object SkillVideo {
    val SERVICIOS: List<ServicioVideo> = listOf(Zhipu, Pollinations, Runway, Replicate, Pika)
    const val SIN_KEY = "Agrega la API Key de video en Ajustes > Skills > Video para generar videos"
    const val GENERANDO = "Generando tu video..."
    private const val CADA = 6000L
    private const val PACIENCIA = 15 * 60_000L
    private const val MAXIMO = 300L * 1024 * 1024
    @Volatile private var turno = 0

    fun conKey() = SERVICIOS.filter { Llaves.de(it.id).isNotEmpty() }

    private const val NUMERO = "(\\d{1,3}|un|una|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|doce|quince|veinte|treinta|medio)"
    private val DURA = Regex(",? ?(?:que dure |con duracion |con duración |que sea |y que dure )?(?:de |unos |como de )*$NUMERO ?(segundos?|segs?|s|minutos?|min)\\b\\.?", RegexOption.IGNORE_CASE)
    private val LARGO = Regex("\\b(?:mas largo|mas larga|bien largo|largo|larga duracion)\\b")
    private val CORTOS = setOf("un", "una", "dos", "tres", "cuatro", "cinco", "1", "2", "3", "4", "5")

    /** 5 segundos; si pides más, 10. También regresa lo que pediste sin la parte de los segundos. */
    fun duracion(que: String): Pair<Int, String> {
        val m = DURA.find(que) ?: return (if (LARGO.containsMatchIn(normalizar(que))) 10 else 5) to que
        val corto = m.groupValues[1].lowercase() in CORTOS && !m.groupValues[2].lowercase().startsWith("min")
        val resto = (que.removeRange(m.range)).replace(Regex("\\s+"), " ").trim().replace(Regex("^(?:de|sobre) ", RegexOption.IGNORE_CASE), "").trim(' ', ',')
        return (if (corto) 5 else 10) to resto
    }
    /** "de 10 segundos", y nada de qué */
    fun sinTema(que: String) = duracion(que).second.replace(Regex("^(?:de|sobre)$"), "").isBlank()

    fun pedir(ctx: Context, dicho: String, foto: String?, permiso: Boolean = false) {
        val con = conKey()
        if (con.isEmpty()) { Comandos.responder(SIN_KEY); return }
        val c = ctx.applicationContext
        if (!hayInternet(c)) { Comandos.responder(SIN_INTERNET); return }
        if (!permiso && AhorroDatos.on) { AhorroDatos.permiso("El video", "10 MB") { AhorroDatos.videoOk = true; pedir(ctx, dicho, foto, permiso = true) }; return }
        val (seg, que) = duracion(dicho)
        val p = ServicioVideo.Pedido(que, seg, Regex("\\b(horizontal|panoramico|para la tele|para youtube)\\b").containsMatchIn(normalizar(que)), foto?.let { Skills.archivo(it) })
        // Con foto, Pollinations va al final: para usarla hay que subirla a un link suyo
        val orden = if (p.foto != null) con.sortedBy { it === Pollinations } else con
        val mio = ++turno
        Historial.trabajando = GENERANDO
        Voz.decir("Generando tu video de ${if (orden[0] === Pika) 5 else seg} segundos.")
        Skills.hilo.execute { intentar(c, mio, p, foto, orden, ArrayList()) }
    }

    /** Fuera del hilo principal: se lo pide al primero que quiera de [orden] */
    private fun intentar(c: Context, mio: Int, p: ServicioVideo.Pedido, foto: String?, orden: List<ServicioVideo>, fallas: ArrayList<String>) {
        for ((n, s) in orden.withIndex()) {
            if (mio != turno) return
            try {
                val id = s.crear(Llaves.de(s.id), p)
                val o = JSONObject().put("servicio", s.id).put("trabajo", id).put("que", p.que).put("desde", System.currentTimeMillis())
                    .put("segundos", p.segundos).put("horizontal", p.horizontal).put("foto", foto ?: "").put("fallas", JSONArray(fallas))
                    .put("quedan", JSONArray(orden.drop(n + 1).map { it.id }))
                Skills.main.post { if (mio == turno) { Ajustes.videoPendiente = o.toString(); esperar(c, mio) } }
                return
            } catch (e: ServicioVideo.Falla) {
                fallas.add(e.dicho); if (!e.otro && !s.gratis) break
            } catch (e: Exception) {
                Log.w("ULTRON", "${s.nombre}: ${e.javaClass.simpleName}")
                fallas.add("no hubo conexión con ${s.nombre}")
                // Si ya se había mandado, tal vez sí lo está haciendo: no se le pide a otro para no pagar doble
                if (!s.gratis && e !is java.net.UnknownHostException && e !is java.net.ConnectException) break
            }
        }
        Skills.main.post { if (mio == turno) terminar(c, "No se pudo generar el video: ${fallas.joinToString(", y ")}. Inténtalo otra vez o pídelo de otra forma.") }
    }

    private fun lista(o: JSONObject, campo: String) = o.optJSONArray(campo)?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()

    /** Al abrir ULTRON: si quedó un video en camino, lo sigue esperando */
    fun retomar(ctx: Context) {
        if (Historial.trabajando != null || Ajustes.videoPendiente.isEmpty()) return
        esperar(ctx.applicationContext, ++turno)
    }

    private const val YA_ESTA = "Tu video ya está hecho y"
    private const val PESA = "10 MB"
    private fun esperar(c: Context, mio: Int) {
        val o = try { JSONObject(Ajustes.videoPendiente) } catch (e: Exception) { JSONObject() }
        val s = SERVICIOS.firstOrNull { it.id == o.optString("servicio") }
        val key = s?.let { Llaves.de(it.id) }.orEmpty()
        val id = o.optString("trabajo")
        if (s == null || key.isEmpty() || id.isEmpty() || System.currentTimeMillis() - o.optLong("desde") > 20 * 3600_000L) { Ajustes.videoPendiente = ""; Historial.trabajando = null; return }
        // Ya está hecho y ya te lo pregunté: el botón se queda en el chat y no se vuelve a preguntar cada vez que abres
        val baja = { AhorroDatos.videoOk = true; esperar(c, ++turno) }
        if (!AhorroDatos.videoOk && o.optBoolean("preguntado") && AhorroDatos.yaPreguntado(YA_ESTA, PESA, baja)) { Historial.trabajando = null; return }
        Historial.trabajando = GENERANDO
        Skills.hilo.execute {
            val limite = System.currentTimeMillis() + PACIENCIA
            var falla: String? = null
            var f: File? = null
            while (mio == turno && System.currentTimeMillis() < limite) {
                try {
                    val e = s.revisar(key, id)
                    if (e.falla != null) { falla = e.falla; break }
                    if (e.listo != null) {
                        val link = e.listo.replaceFirst("http://", "https://")
                        if (!link.startsWith("https://")) { falla = "${s.nombre} no entregó el archivo"; break }
                        // Lo pediste antes de prender el ahorro: primero se pregunta
                        if (!AhorroDatos.videoOk) { Skills.main.post { if (mio == turno) { Historial.trabajando = null; Skills.alCallar { if (mio == turno) { if (AhorroDatos.videoOk) baja() else { Ajustes.videoPendiente = o.put("preguntado", true).toString(); AhorroDatos.permiso(YA_ESTA, PESA, queda = true, si = baja) } } } } }; return@execute }
                        val tmp = Skills.nuevo("video", "tmp")
                        val r = try { Red.bajar(link, s.paraBajar(key), tmp, MAXIMO, 60_000) } catch (x: IOException) { tmp.delete(); throw x }
                        if (r.codigo in 200..299 && tmp.length() > 1000) { val mp4 = File(tmp.path.removeSuffix("tmp") + "mp4"); if (tmp.renameTo(mp4)) { f = mp4; break } }
                        tmp.delete()
                    }
                } catch (e: ServicioVideo.Falla) { falla = e.dicho; break }
                catch (e: Exception) { Log.w("ULTRON", "Video, ${s.nombre}: ${e.javaClass.simpleName}") }     // se fue el internet un rato: sigue esperando
                Thread.sleep(CADA)
            }
            val fallas = ArrayList(lista(o, "fallas"))
            falla?.let { fallas.add(it) }
            // El gratis no pudo: se lo pide al que sigue
            val siguen = if (falla != null && s.gratis) lista(o, "quedan").mapNotNull { q -> SERVICIOS.firstOrNull { it.id == q && Llaves.de(q).isNotEmpty() } } else emptyList()
            if (siguen.isNotEmpty() && mio == turno) {
                val foto = o.optString("foto").ifEmpty { null }
                val p = ServicioVideo.Pedido(o.optString("que"), o.optInt("segundos", 5), o.optBoolean("horizontal"), foto?.let { Skills.archivo(it) }?.takeIf { it.exists() })
                if (foto == null || p.foto != null) { Ajustes.videoPendiente = ""; intentar(c, mio, p, foto, siguen, fallas); return@execute }
            }
            val video = f
            val guardado = video != null && mio == turno && Galeria.guardar(c, video, video = true)
            Skills.main.post {
                if (mio != turno) { video?.delete(); return@post }
                if (video == null && falla == null) {       // ni sí ni no: se queda apuntado
                    Historial.trabajando = null
                    Skills.alCallar { Comandos.responder("${s.nombre} sigue generando tu video. Abre ULTRON más tarde para revisarlo.") }
                    return@post
                }
                Ajustes.videoPendiente = ""
                if (video == null) { terminar(c, "No se pudo generar el video: ${fallas.joinToString(", y ")}. Inténtalo otra vez o pídelo de otra forma."); return@post }
                Historial.trabajando = null
                Historial.agregarMedia("assistant", o.optString("que").ifEmpty { "Tu foto animada" }, video.name)
                Skills.avisar(c, "Tu video está listo", o.optString("que"))
                Skills.alCallar { Comandos.responder(if (guardado) "Tu video está listo. Se guardó en tu Galería, en ULTRON, Videos." else "Tu video está listo.") }
            }
        }
    }

    private fun terminar(c: Context, dicho: String) {
        Ajustes.videoPendiente = ""
        Historial.trabajando = null
        Skills.avisar(c, "ULTRON", dicho)
        Skills.alCallar { Comandos.responder(dicho) }
    }

    fun cancelar() { turno++; Ajustes.videoPendiente = "" }
}
