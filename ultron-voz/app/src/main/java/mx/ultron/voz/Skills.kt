package mx.ultron.voz

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.concurrent.Executors

/**
 * LAS SKILLS: imagen y video. Qué hace cada una está en skills/imagen/SKILL.md y skills/video/SKILL.md.
 * Aquí se entiende lo que pides; SkillImagen y SkillVideo lo hacen.
 */
object Skills {
    val hilo = Executors.newCachedThreadPool()!!
    val main = Handler(Looper.getMainLooper())

    val PREGUNTA get() = Tono.di("¿Genero otra versión o aplico un cambio?", "¿Te la hago otra vez o te la cambio, jefe?")
    val PREGUNTA_FOTO get() = Tono.di("¿Aplico el estilo ULTRON o la animo?", "¿La hago estilo ULTRON o te la animo, jefe?")
    private const val IMAGEN_OFF = "La skill de imagen está apagada. Actívala en Ajustes, en Skills."
    private const val VIDEO_OFF = "La skill de video está apagada. Actívala en Ajustes, en Skills."
    private const val ESPERA = "Un momento. La tarea anterior sigue en proceso."

    // ================= Los archivos del chat =================
    private const val MAXIMO = 40
    val carpeta: File get() = File(Ajustes.ctx.filesDir, "skills").apply { mkdirs() }
    fun archivo(nombre: String) = File(carpeta, File(nombre).name)
    /** Un archivo nuevo. Los más viejos se van del chat; en tu galería siguen. */
    fun nuevo(tipo: String, extension: String): File {
        val viejos = carpeta.listFiles().orEmpty().sortedByDescending { it.lastModified() }
        for (f in viejos.drop(MAXIMO)) f.delete()
        return File(carpeta, "${tipo}_${System.currentTimeMillis()}.$extension")
    }
    fun limpiar() { carpeta.listFiles()?.forEach { if (!it.name.endsWith(".tmp")) it.delete() }; SkillImagen.olvidar() }

    // ================= Lo que dices =================
    private const val YO = "^(?:(?:oye|hey|ey) )?(?:ultron )?(?:por favor |porfa )?(?:(?:me )?(?:puedes|podrias) |(?:quiero|necesito) que (?:me )?)?"
    private const val CREA = "(?:haz|hazme|hacer|hacerme|hagas|crea|creame|crear|crearme|crees|genera|generame|generar|generarme|generes|" +
        "dibuja|dibujame|dibujar|dibujarme|dibujes|pinta|pintame|disena|disename|disenar|disenarme|inventa|inventame)"
    private const val COSA = "(imagen|foto|fotografia|dibujo|ilustracion|pintura|wallpaper|fondo de pantalla|fondo|poster|logo|retrato|caricatura|avatar|sticker)"
    private val IMAGEN = Regex("$YO$CREA (?:una |un |otra |otro |la |el )?(?:nueva |nuevo )?$COSA(?: (.+))?$")
    private val DIBUJA = Regex("$YO(?:dibuja|dibujame|dibujar|dibujarme|dibujes|pintame|ilustrame)(?: (.+))?$")
    private val VIDEO = Regex("$YO$CREA (?:un |una |el |otro |otra )?(?:nuevo |nueva )?(?:video|videito|clip|animacion)(?! ?llamada)(?: (.+))?$")
    private val ANIMA = Regex("$YO(?:anima|animame|animar|animarme|animes|dale vida a|dale movimiento a|ponle movimiento a) " +
        "(?:esto|eso|esta|esa|(?:la|esta|esa|mi|el|este|ese) (?:foto|imagen|dibujo))(?: (.+))?$")
    // Contestando "¿La hago estilo ULTRON o te la animo, jefe?"
    private val ESTILO_SOLO = Regex("^(?:(?:si|sale|va|en|al|con) )*estilo ultron$")
    private val ANIMA_SOLO = Regex("^(?:(?:si|sale|va|mejor) )*(?:animala|animalo|animamela|animamelo|me la animas|que se mueva|dale vida)(?: (.+))?$")
    private val ESTILO = Regex("$YO(?:haz|hazla|hazlo|hazme|pon|ponla|ponme|convierte|conviertela|conviertelo|convierteme|transforma|transformala|pasa|pasala|dejala)" +
        "(?: (?:esta |la |mi |esa )?(?:foto|imagen))?(?: (?:al|a|en|con|como|el|un|modo|estilo|version|tipo|de))* (?:ultron|ultra|ultrones)$")
    /** "…, por favor", "…, jefe". Sin la coma no se quita: "hazme una imagen de ULTRON", "de mi jefe" */
    private val CORTESIA = Regex("(?:, ?(?:jefe|ultron)|,? (?:por favor|porfavor|porfa)(?:,? jefe)?)$", RegexOption.IGNORE_CASE)

    // Solo cuentan justo después de "¿Te la hago otra vez o te la cambio, jefe?"
    private val OTRA = Regex("^(?:(?:si|sale|va|ok|mejor|no) )*(?:(?:hazmela|hazla|haz|hazme|dame|damela|generala|quiero|dibujala|intentalo|intentala) )?" +
        "(?:otra vez|de nuevo|nuevamente|otra|una vez mas|otra igual|otra version|repitela)$")
    private val OTRA_IMAGEN = Regex("$YO(?:(?:haz|hazme|dame|quiero|genera|generame) )?otra (?:imagen|foto)(?: igual)?$")
    private val CAMBIA_SOLO = Regex("^(?:(?:si|sale|va|ok|mejor|no) )*(?:cambiala|cambiamela|me la cambias|cambia|cambiale algo)$")
    private val CAMBIA = Regex("^(?:(?:si|sale|va|ok|mejor|no|pero) )*(cambiala|cambiale|cambiame|cambia|ponle|agregale|anadele|quitale|hazla|hazlo|que sea|que este|que tenga|que traiga|con|sin) (.+)$")
    private val NO_ES_CAMBIO = Regex("\\b(cancion|musica|spotify|volumen|alarma|brillo|cerebro|groq|whatsapp|youtube|recordatorio)\\b")
    private val YA = Regex("^(?:no|no gracias|asi|asi esta bien|asi dejala|asi dejalo|ya no|ninguna|ninguno|asi me gusta|me gusta asi)$")
    private val PARALE = Regex("$YO(?:cancela|cancelar|deten|para|ya no quiero|olvida) (?:el|la|mi) (?:video|imagen|animacion)$")

    private fun orillas(s: String) = s.trim().trimEnd('.', ',', '!', '?', ' ')
    /** Quita "de", "sobre", "donde salga"… de enfrente */
    private fun limpia(s: String) = Regex("^(?:de|sobre|acerca de|donde salga|donde sale|en la que salga|en la que sale|que muestre|que se vea|que salga|del) ", RegexOption.IGNORE_CASE).replace(orillas(s), "").trim()

    /** true = era para una skill y ya se está haciendo */
    fun comando(ctx: Context, original: String): Boolean {
        // Con sus acentos y mayúsculas, como lo dijiste
        val dicho = CORTESIA.replace(orillas(original), "")
        val c = normalizar(dicho)
        val corto = c.removeSuffix(" jefe")
        val usuario = { Historial.agregar("user", original, local = true) }
        fun tal(normal: String) = orillas(Comandos.mensajeOriginal(dicho, normal))
        fun suyo(normal: String) = limpia(tal(normal))
        val foto = SkillImagen.fotoDelChat()

        if (corto.matches(PARALE)) {
            if (Historial.trabajando == null && Ajustes.videoPendiente.isEmpty()) return false
            usuario(); cancelar(); Comandos.responder("Solicitud cancelada."); return true
        }

        // ----- Contestando "¿Te la hago otra vez o te la cambio, jefe?" -----
        val ultimo = Historial.todos().lastOrNull()
        val meContesta = ultimo != null && ultimo.rol == "assistant" && ultimo.texto.endsWith(PREGUNTA) && SkillImagen.ultimo != null
        if ((meContesta && corto.matches(OTRA)) || (SkillImagen.ultimo != null && corto.matches(OTRA_IMAGEN))) {
            usuario(); imagen { SkillImagen.otraVez(ctx) }; return true
        }
        if (corto.matches(ESTILO) || corto.matches(ESTILO_SOLO)) {
            usuario()
            if (foto == null) Comandos.responder("Envía la foto: toca el 🖼 de abajo y luego di \"hazla estilo ULTRON\".")
            else imagen { SkillImagen.estiloUltron(ctx, foto) }
            return true
        }
        (ANIMA.find(c) ?: ANIMA_SOLO.find(corto)?.takeIf { foto != null })?.let { m ->
            usuario()
            val que = if (m.groupValues[1].isEmpty()) "" else suyo(m.groupValues[1])
            if (foto == null) Comandos.responder("Envía la foto: toca el 🖼 de abajo y luego di \"anímame esto\".")
            else video { SkillVideo.pedir(ctx, que, foto) }
            return true
        }
        VIDEO.find(c)?.let { m ->
            usuario()
            val que = m.groupValues[1]
            video {
                if (que.isEmpty() || SkillVideo.sinTema(que)) Comandos.preguntarCual("¿Qué debe mostrar el video?", "Solicitud cancelada.") { _, t -> SkillVideo.pedir(ctx, limpia("$que $t"), null) }
                else SkillVideo.pedir(ctx, suyo(que), null)
            }
            return true
        }
        IMAGEN.find(c)?.let { m ->
            usuario()
            val cosa = m.groupValues[1]; val que = m.groupValues[2]
            // "imagen" y "foto" sobran; "logo", "póster" o "dibujo" sí le dicen cómo hacerla
            fun con(t: String) = if (cosa == "imagen" || cosa.startsWith("foto")) t else if (cosa.startsWith("fondo") || cosa == "wallpaper") "$t, fondo de pantalla vertical" else "$cosa de $t"
            imagen {
                if (que.isEmpty()) Comandos.preguntarCual("¿Qué debe mostrar la imagen?", "Solicitud cancelada.") { _, t -> SkillImagen.pedir(ctx, con(limpia(t))) }
                else SkillImagen.pedir(ctx, con(suyo(que)))
            }
            return true
        }
        DIBUJA.find(c)?.let { m ->
            usuario()
            imagen {
                if (m.groupValues[1].isEmpty()) Comandos.preguntarCual("¿Qué dibujo necesitas?", "Solicitud cancelada.") { _, t -> SkillImagen.pedir(ctx, "dibujo de " + limpia(t)) }
                else SkillImagen.pedir(ctx, "dibujo de " + suyo(m.groupValues[1]))
            }
            return true
        }

        if (!meContesta) return false
        if (corto.matches(CAMBIA_SOLO)) {
            usuario()
            Comandos.preguntarCual("¿Qué cambio aplico?", "Sin cambios.") { n, t -> imagen { cambiar(ctx, n) { orillas(Comandos.mensajeOriginal(t, it)) } } }
            return true
        }
        if (corto.matches(YA)) { usuario(); Comandos.responder("Entendido."); return true }
        if (c.matches(CAMBIA) && !NO_ES_CAMBIO.containsMatchIn(c)) { usuario(); imagen { cambiar(ctx, c) { tal(it) } }; return true }
        return false
    }

    /** "quítale el casco" → "sin el casco"; "ponle lentes" → "con lentes"; "hazla de día" → "de día"; "cámbiala por un perro" → otra idea */
    private fun cambiar(ctx: Context, c: String, suyo: (String) -> String) {
        val m = CAMBIA.find(c)
        val que = suyo(m?.groupValues?.get(2) ?: c)
        val verbo = m?.groupValues?.get(1).orEmpty()
        when {
            verbo.startsWith("cambia") && que.startsWith("por ") -> SkillImagen.pedir(ctx, que.removePrefix("por "))
            verbo == "quitale" || verbo == "sin" -> SkillImagen.cambiar(ctx, "sin $que")
            verbo in setOf("ponle", "agregale", "anadele", "que tenga", "que traiga", "con") -> SkillImagen.cambiar(ctx, "con $que")
            else -> SkillImagen.cambiar(ctx, que)
        }
    }

    private fun imagen(hacer: () -> Unit) = si(Ajustes.skillImagen, IMAGEN_OFF, hacer)
    private fun video(hacer: () -> Unit) = si(Ajustes.skillVideo, VIDEO_OFF, hacer)
    private fun si(prendida: Boolean, apagada: String, hacer: () -> Unit) = when {
        !prendida -> Comandos.responder(apagada)
        Historial.trabajando != null -> Comandos.responder(ESPERA)
        else -> hacer()
    }

    /** Escogiste una foto con el 🖼 del chat. Se queda en tu cel hasta que pidas algo con ella. */
    fun fotoElegida(ctx: Context, datos: Intent?) {
        val uri = datos?.data ?: return
        val c = ctx.applicationContext
        hilo.execute {
            val f = nuevo("foto", "jpg")
            val bien = try {
                val b = Galeria.leer(c, uri, 1280)
                f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
            } catch (e: Throwable) { f.delete(); false }
            main.post {
                if (!bien) { Comandos.responder("No se pudo abrir la foto. Elige otra."); return@post }
                Historial.agregarMedia("user", "", f.name)
                if (SkillDiseno.modo && Ajustes.skillDiseno) { SkillDiseno.criticar(c, f.name); return@post }
                Comandos.responderYEsperar(PREGUNTA_FOTO)
            }
        }
    }

    fun cancelar() { SkillImagen.cancelar(); SkillVideo.cancelar(); SkillDiseno.cancelar(); Historial.trabajando = null }

    /** Lo que se terminó de hacer no le corta la palabra ni pisa un "¿Se lo mando?": espera su turno */
    fun alCallar(intento: Int = 0, hacer: () -> Unit) {
        if (intento < 60 && (Voz.hablando || Comandos.esperandoRespuesta())) main.postDelayed({ alCallar(intento + 1, hacer) }, 500) else hacer()
    }

    /** Si no estás viendo el chat, te aviso con una notificación */
    fun avisar(ctx: Context, titulo: String, texto: String) {
        if (Sistema.appVisible) return
        Sistema.notificar(ctx, titulo, texto, PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
    }
}
