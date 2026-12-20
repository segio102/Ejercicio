package mx.ultron.voz

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.AlarmClock
import android.view.KeyEvent
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Calendar

/** Decide si lo que dijiste es un comando (abrir app, WhatsApp, música…) o va al cerebro. */
object Comandos {
    private val APPS = LinkedHashMap<String, String>()
    private val NOMBRES = HashMap<String, String>()
    private const val TELEFONO = "tel"

    init {
        app("WhatsApp", "com.whatsapp", "whatsapp", "whats", "wasap", "guasap")
        app("YouTube", "com.google.android.youtube", "youtube", "you tube", "yutub")
        app("Spotify", "com.spotify.music", "spotify")
        app("Canva", "com.canva.editor", "canva", "kanva", "canba")
        app("Duolingo", "com.duolingo", "duolingo", "duo lingo", "dulingo")
        app("Claude", "com.anthropic.claude", "claude", "clod", "cloud")
        app("Notas", "com.samsung.android.app.notes", "notas", "nota", "samsung notes")
        app("Reloj", "com.sec.android.app.clockpackage", "reloj", "alarmas")
        app("Call of Duty", "com.activision.callofduty.shooter", "call of duty", "cal of duty", "calof", "cod")
        app("Cámara", "com.sec.android.app.camera", "camara", "la camara")
        app("Maps", "com.google.android.apps.maps", "maps", "mapas", "google maps")
        app("Teléfono", TELEFONO, "telefono", "marcador")
    }

    private fun app(nombre: String, paquete: String, vararg dichos: String) {
        for (d in dichos) APPS[d] = paquete
        NOMBRES[paquete] = nombre
    }

    private val MANDAR = Regex("^(mandale|manda|mandar|enviale|envia|enviar|escribele)\\s+(un\\s+)?(mensaje|whatsapp|wasap|msj)?\\s*(de whatsapp\\s+|por whatsapp\\s+)?a\\s+(.+?)\\s+(que diga|que dice|diciendo|que)\\s+(.+)$")
    private val CONTESTAR = Regex("^(contestale|respondele|contesta que|responde que|dile que)\\s+(que\\s+)?(.+)$")
    private val LLAMAR = Regex("^(llama|llamale|marca|marcale|haz una llamada)\\s+(a\\s+)?(.+)$")
    private val LLEVAME = Regex("^(llevame|como llego|ruta|navega|vamos)\\s+(a|al|hacia|hasta)\\s+(.+)$")
    private val YOUTUBE = Regex("^(busca|buscame|pon|ponme|reproduce)\\s+(.+?)\\s+en\\s+(youtube|you tube|yutub)$")
    private val SPOTIFY = Regex("^(pon|ponme|reproduce|toca)\\s+(.+?)(\\s+en\\s+spotify)?$")
    private val ALARMA = Regex("^(pon(me)?\\s+)?(una\\s+)?(alarma|despiertame)\\s+(a las|para las|a la|para la|en la|en las)\\s+(.+)$")
    private val TEMPORIZADOR = Regex("^(pon(me)?\\s+)?(un\\s+)?(temporizador|timer|cronometro)\\s+(de\\s+|por\\s+)?(.+)$")
    private val ABRIR = Regex("^(abre|abrir|abreme|inicia|lanza|pon|ponme|entra a|entra en)\\s+(.+)")
    private val PICAR = Regex("^(pica|picale|toca|tocale|presiona|oprime|aprieta|dale clic a|dale click a|da clic en|clic en|click en)\\s+(a\\s+|en\\s+|el\\s+|la\\s+|los\\s+|las\\s+)?(.+)")

    private val h = Handler(Looper.getMainLooper())

    // ================= Esperas: comando después de "A sus órdenes" y confirmación sí/no =================
    private var esperandoComando = false
    private var turnoComando = 0
    private var limiteComando = Long.MAX_VALUE
    private var confirmar: (() -> Unit)? = null
    private var limiteConfirmar = Long.MAX_VALUE

    fun esperandoRespuesta(): Boolean {
        val ahora = SystemClock.elapsedRealtime()
        return (confirmar != null && ahora < limiteConfirmar) || (esperandoComando && ahora < limiteComando)
    }

    /** Solo dijiste "Ultron": contesta y espera el comando 6 segundos (contados al terminar de hablar) */
    fun esperarComando() {
        esperandoComando = true
        limiteComando = Long.MAX_VALUE
        val turno = ++turnoComando
        Voz.decir(A_SUS_ORDENES) {
            if (turno != turnoComando || !esperandoComando) return@decir
            limiteComando = SystemClock.elapsedRealtime() + 6000
            vencer(6000, 0) { if (turno == turnoComando) esperandoComando = false }   // vuelve a esperar "Ultron"
        }
    }

    /** Pregunta "¿Se lo mando a mamá?" y espera "sí" o "no" 5 segundos. Si no contestas, no lo hace. */
    private fun preguntar(pregunta: String, accion: () -> Unit) {
        esperandoComando = false
        confirmar = accion
        limiteConfirmar = Long.MAX_VALUE
        responder(pregunta) {
            if (confirmar !== accion) return@responder
            limiteConfirmar = SystemClock.elapsedRealtime() + 5000
            vencer(5000, 0) { if (confirmar === accion) { confirmar = null; responder("No lo mandé.") } }
        }
    }

    /** Al vencer el tiempo: si estás hablando justo en ese momento, espera un poco más (una vez) */
    private fun vencer(ms: Long, intento: Int, alVencer: () -> Unit) {
        h.postDelayed({
            if (intento == 0 && EscuchaService.instancia?.oyendoAlgo() == true) {
                val nuevo = SystemClock.elapsedRealtime() + 2500
                if (esperandoComando) limiteComando = nuevo
                if (confirmar != null) limiteConfirmar = nuevo
                vencer(2500, 1, alVencer)
            } else alVencer()
        }, ms)
    }

    // ================= Entrada =================
    /** Punto de entrada del chat y de la voz */
    fun procesar(ctx: Context, texto: String, porVoz: Boolean = false) {
        val t = texto.trim()
        if (t.isEmpty()) return
        val c = normalizar(t)
        esperandoComando = false

        // ¿Contestando "sí" o "no"?
        val pendiente = confirmar
        if (pendiente != null) {
            confirmar = null
            Historial.agregar("user", t, local = true)
            if (c.matches(Regex("^(si|sí|claro|dale|mandalo|enviar|envialo|hazlo|ok|okey|correcto|llamale|si por favor).*"))) pendiente()
            else responder("Cancelado.")
            return
        }
        if (ejecutar(ctx, c, t)) return
        Cerebro.preguntar(t) { resp, error ->
            if (error) {
                // En el chat: el error completo. En voz: solo "Gemini error 404".
                Historial.agregar("assistant", resp, local = true)
                val cortos = Regex("(Groq|Gemini) (error \\d+|no devolvió texto|respuesta rara)").findAll(resp).map { it.value }.toList()
                Voz.decir(if (cortos.isNotEmpty()) cortos.joinToString(". ") + "." else resp.substringBefore(":").take(100))
            } else Voz.decir(limpiarMarkdown(resp))
        }
    }

    /** Respuesta de un comando: burbuja en el chat + voz */
    fun responder(t: String, alTerminar: (() -> Unit)? = null) {
        Historial.agregar("assistant", t, local = true)
        Voz.decir(t, alTerminar = alTerminar)
    }

    private fun ejecutar(ctx: Context, c: String, original: String): Boolean {
        val usuario = { Historial.agregar("user", original, local = true) }
        val acc = UltronService.instancia

        // ----- Dormir / despertar -----
        if (c.matches(Regex("^(duermete|apagate|apaga te|deja de escuchar|desactivate)\\b.*"))) {
            usuario(); Ajustes.escuchaActiva = false
            EscuchaService.instancia?.actualizarEscucha()
            responder("Me duermo. Di Ultron, despierta.")
            return true
        }
        if (c.matches(Regex("^(despierta|despiertate|enciendete|prendete|activate)\\b.*"))) {
            usuario(); Ajustes.escuchaActiva = true
            val e = EscuchaService.instancia
            if (e != null) e.actualizarEscucha() else EscuchaService.iniciar(ctx)
            responder("Escucha activada.")
            return true
        }

        // ----- WhatsApp -----
        MANDAR.find(c)?.let { m ->
            usuario(); mandarWhatsApp(ctx, m.groupValues[5], mensajeOriginal(original, m.groupValues[7]))
            return true
        }
        if (c.matches(Regex("^(leelo|leemelo|lee el mensaje|leeme el mensaje|que dice el mensaje|que me dijo)$"))) {
            usuario()
            val n = NotisService.instancia
            val w = n?.ultimoWhats
            when {
                n == null -> faltaNotis()
                w == null -> responder("No tengo mensajes nuevos.")
                else -> responder("${w.quien} dice: ${w.texto}")
            }
            return true
        }
        CONTESTAR.find(c)?.let { m ->
            val n = NotisService.instancia
            val w = n?.ultimoWhats
            usuario()
            val msg = mensajeOriginal(original, m.groupValues[3])
            when {
                n == null -> faltaNotis()
                w == null -> responder("No tengo un mensaje para contestar.")
                else -> preguntar("¿Se lo mando a ${w.quien}?") {
                    responder(if (n.contestar(msg)) "Mensaje enviado." else "No pude contestar desde la notificación.")
                }
            }
            return true
        }
        if (c.matches(Regex("^(que|cuales|lee|leeme|dime)?\\s*(notificaciones|mis notificaciones)( tengo| hay| nuevas)?$")) ||
            c.matches(Regex("^(que|cuales) notificaciones (tengo|hay)$"))) {
            usuario()
            val n = NotisService.instancia
            if (n == null) { faltaNotis(); return true }
            val l = n.ultimas(5)
            responder(if (l.isEmpty()) "No hay notificaciones nuevas." else "Tienes: " + l.joinToString(". ") + ".")
            return true
        }

        // ----- Llamar, ruta, alarma, temporizador -----
        LLAMAR.find(c)?.let { m -> usuario(); llamar(ctx, m.groupValues[3]); return true }
        LLEVAME.find(c)?.let { m ->
            usuario()
            val lugar = mensajeOriginal(original, m.groupValues[3])
            val i = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(lugar)))
                .setPackage("com.google.android.apps.maps").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { ctx.startActivity(i); responder("Ruta a $lugar.") } catch (_: Exception) { responder("No tienes esa app.") }
            return true
        }
        ALARMA.find(c)?.let { m ->
            val hm = horaDe(m.groupValues[6]) ?: return@let
            usuario()
            val i = Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, hm.first).putExtra(AlarmClock.EXTRA_MINUTES, hm.second)
                .putExtra(AlarmClock.EXTRA_MESSAGE, "ULTRON").putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { ctx.startActivity(i); responder("Alarma a las ${hm.first}:${"%02d".format(hm.second)}.") }
            catch (_: Exception) { responder("No pude poner la alarma.") }
            return true
        }
        TEMPORIZADOR.find(c)?.let { m ->
            val seg = segundosDe(m.groupValues[6]) ?: return@let
            usuario()
            val i = Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, seg).putExtra(AlarmClock.EXTRA_MESSAGE, "ULTRON")
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { ctx.startActivity(i); responder("Temporizador de ${duracion(seg)}.") }
            catch (_: Exception) { responder("No pude poner el temporizador.") }
            return true
        }

        // ----- Música sin abrir la app -----
        val musica = when {
            c.matches(Regex("^(pausa|pausala|pausar|pausa la musica|para la musica|deten la musica|quita la musica)$")) -> "pausa"
            c.matches(Regex("^(sigue|siguele|continua|reanuda|play|dale play|quita la pausa)$")) -> "play"
            c.matches(Regex("^(siguiente|siguiente cancion|la que sigue|otra cancion|cambia la cancion|salta(la)?)$")) -> "siguiente"
            c.matches(Regex("^(anterior|cancion anterior|la anterior|regresa la cancion)$")) -> "anterior"
            c.matches(Regex("^(que cancion es|que cancion es esta|como se llama (esta|la) cancion|que suena|que esta sonando)$")) -> "cual"
            else -> null
        }
        if (musica != null) { usuario(); controlarMusica(ctx, musica); return true }
        if (c.matches(Regex("^(pon|ponme|reproduce|toca)\\s+(musica|algo de musica|una cancion)$"))) {
            usuario()
            val i = ctx.packageManager.getLaunchIntentForPackage("com.spotify.music")
            if (i == null) { responder("No tienes esa app."); return true }
            ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            responder("Poniendo música.")
            h.postDelayed({ teclaMusica(ctx, KeyEvent.KEYCODE_MEDIA_PLAY) }, 3000)
            return true
        }

        // ----- YouTube / Spotify con búsqueda -----
        YOUTUBE.find(c)?.let { m ->
            usuario()
            val q = mensajeOriginal(original.replace(Regex("(?i)\\s+en\\s+(youtube|you tube|yutub)\\s*$"), ""), m.groupValues[2])
            val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(q)))
                .setPackage("com.google.android.youtube").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { ctx.startActivity(i); responder("Buscando $q en YouTube.") } catch (_: Exception) { responder("No tienes esa app.") }
            return true
        }
        ABRIR.find(c)?.let { m ->
            val pkg = buscarApp(m.groupValues[2]) ?: return@let
            usuario(); abrirApp(ctx, pkg); return true
        }
        if (!c.contains(Regex("\\b(alarma|temporizador|timer)\\b"))) SPOTIFY.find(c)?.let { m ->
            usuario()
            val artista = m.groupValues[2].replace(Regex("^(musica|canciones|algo) de\\s+"), "")
            val q = mensajeOriginal(original.replace(Regex("(?i)\\s+en\\s+spotify\\s*$"), ""), artista)
            val i = Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + Uri.encode(q)))
                .setPackage("com.spotify.music").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { ctx.startActivity(i); responder("Buscando $q en Spotify.") } catch (_: Exception) { responder("No tienes esa app.") }
            return true
        }

        // ----- Accesibilidad: solo cuando tú lo pides -----
        PICAR.find(c)?.let { m ->
            usuario()
            if (acc == null) faltaAccesibilidad() else acc.picar(m.groupValues[3])
            return true
        }
        if (c.matches(Regex("^(escribe|escribir|escribeme)\\s+.+"))) {
            usuario()
            val txt = original.replaceFirst(Regex("(?i)^\\s*escrib\\S*\\s+"), "")
            if (acc == null) faltaAccesibilidad() else acc.escribir(txt)
            return true
        }
        val accion = when {
            c.matches(Regex(".*\\b(lee|leeme)\\b.*\\bpantalla\\b.*|^(que dice|que hay en) la pantalla.*")) -> "leer"
            c.matches(Regex("^(atras|regresa|regresar|vuelve)\\b.*")) -> "atras"
            c.matches(Regex("^(inicio|home|pantalla de inicio|pantalla principal|sal|salir)$")) -> "inicio"
            c.matches(Regex("^(recientes|apps abiertas)$")) -> "recientes"
            c.matches(Regex("^(abre|baja) (las )?notificaciones$")) -> "notificaciones"
            c.matches(Regex("^(baja|bajale|desliza abajo|scroll abajo|mas abajo)$")) -> "baja"
            c.matches(Regex("^(sube|subele|desliza arriba|scroll arriba|mas arriba)$")) -> "sube"
            else -> null
        }
        if (accion != null) {
            usuario()
            if (acc == null) faltaAccesibilidad() else acc.accion(accion)
            return true
        }
        if (c.matches(Regex("^(que hora es|dime la hora|la hora)$"))) { usuario(); responder(hora()); return true }
        if (c.matches(Regex("^(silencio|callate|detente|alto)$"))) { usuario(); Voz.parar(); return true }
        // "Ultron WhatsApp" sin verbo (solo frases cortas)
        if (c.split(" ").size <= 3) buscarApp(c)?.let { usuario(); abrirApp(ctx, it); return true }
        return false
    }

    private fun faltaAccesibilidad() = responder("Activa la Accesibilidad de ULTRON en Ajustes.")
    private fun faltaNotis() = responder("Activa la lectura de notificaciones de ULTRON en Ajustes.")

    private fun buscarApp(nombre: String): String? {
        for ((dicho, pkg) in APPS) if (Regex(".*\\b" + Regex.escape(dicho) + "\\b.*").matches(nombre)) return pkg
        return null
    }

    private fun abrirApp(ctx: Context, pkg: String) {
        val i = if (pkg == TELEFONO) Intent(Intent.ACTION_DIAL) else ctx.packageManager.getLaunchIntentForPackage(pkg)
        if (i == null) { responder("No tienes esa app."); return }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try { ctx.startActivity(i) } catch (_: Exception) { responder("No tienes esa app."); return }
        responder("Abriendo ${NOMBRES[pkg]}.")
    }

    /** El texto con acentos tal como lo dijiste */
    private fun mensajeOriginal(original: String, normal: String): String {
        val nfc = Normalizer.normalize(original.trim(), Normalizer.Form.NFC)
        val palabras = normal.split(" ").size
        val orig = nfc.split(Regex("\\s+"))
        return if (orig.size >= palabras) orig.takeLast(palabras).joinToString(" ") else normal
    }

    private fun mandarWhatsApp(ctx: Context, nombreDicho: String, mensaje: String) {
        val contacto = Ajustes.buscarContacto(nombreDicho)
        if (contacto == null) { responder("No tengo el número de $nombreDicho. Agrégalo en Ajustes."); return }
        val num = contacto.second
        val numero = if (num.length == 10) "52$num" else num
        preguntar("¿Se lo mando a $nombreDicho?") {
            val texto = URLEncoder.encode(mensaje, "UTF-8").replace("+", "%20")
            val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$numero?text=$texto"))
                .setPackage("com.whatsapp")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { ctx.startActivity(i) } catch (e: Exception) { responder("No tienes esa app."); return@preguntar }
            val acc = UltronService.instancia
            if (acc == null) responder("Revísalo y pica enviar.")
            else acc.picarEnviarWhatsApp()
        }
    }

    private fun llamar(ctx: Context, dicho: String) {
        val digitos = dicho.filter { it.isDigit() }
        val (nombre, num) = if (digitos.length >= 10) dicho to digitos
            else Ajustes.buscarContacto(dicho)?.let { dicho to it.second }
                ?: run { responder("No tengo el número de $dicho. Agrégalo en Ajustes."); return }
        preguntar("¿Le llamo a $nombre?") {
            val directo = ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
            val i = Intent(if (directo) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:$num"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            responder("Llamando.") {
                try { ctx.startActivity(i) } catch (_: Exception) { responder("No pude llamar.") }
            }
        }
    }

    // ================= Música =================
    private fun controlarMusica(ctx: Context, accion: String) {
        val mc = NotisService.reproductor(ctx)
        if (accion == "cual") {
            if (!NotisService.activo(ctx)) { faltaNotis(); return }
            val md = mc?.metadata
            val titulo = md?.getString(MediaMetadata.METADATA_KEY_TITLE)
            val artista = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            responder(when {
                titulo.isNullOrBlank() -> "No está sonando nada."
                artista.isNullOrBlank() -> "Es $titulo."
                else -> "Es $titulo, de $artista."
            })
            return
        }
        val tc = mc?.transportControls
        when (accion) {
            "pausa" -> { if (tc != null) tc.pause() else teclaMusica(ctx, KeyEvent.KEYCODE_MEDIA_PAUSE); responder("Pausado.") }
            "play" -> { if (tc != null) tc.play() else teclaMusica(ctx, KeyEvent.KEYCODE_MEDIA_PLAY) }
            "siguiente" -> { if (tc != null) tc.skipToNext() else teclaMusica(ctx, KeyEvent.KEYCODE_MEDIA_NEXT) }
            "anterior" -> { if (tc != null) tc.skipToPrevious() else teclaMusica(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS) }
        }
        // "play", "siguiente" y "anterior" no hablan para no tapar la música
        if (accion != "pausa") Historial.agregar("assistant", when (accion) {
            "play" -> "Reproduciendo."; "siguiente" -> "Siguiente canción."; else -> "Canción anterior."
        }, local = true)
    }

    private fun teclaMusica(ctx: Context, code: Int) {
        val am = ctx.getSystemService(AudioManager::class.java)
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    // ================= Horas y números =================
    private val NUMEROS = mapOf(
        "un" to 1, "una" to 1, "uno" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4, "cinco" to 5, "seis" to 6,
        "siete" to 7, "ocho" to 8, "nueve" to 9, "diez" to 10, "once" to 11, "doce" to 12, "quince" to 15,
        "veinte" to 20, "treinta" to 30, "cuarenta" to 40, "cuarenta y cinco" to 45, "sesenta" to 60, "noventa" to 90
    )

    private fun numero(s: String): Int? = s.trim().toIntOrNull() ?: NUMEROS[s.trim()]

    /** "7", "7:30", "7 y media", "siete y cuarto de la tarde", "7 30 pm" → (hora 0-23, minutos) */
    fun horaDe(s: String): Pair<Int, Int>? {
        val t = s.replace(Regex("\\b(a m|am)\\b"), "de la manana").replace(Regex("\\b(p m|pm)\\b"), "de la tarde")
        val m = Regex("^(\\d{1,2}|[a-z]+)(?:[: ](\\d{2}))?(?:\\s+y\\s+(media|cuarto|\\d{1,2}|[a-z]+))?(?:\\s+(?:de la|en la|por la)\\s+(manana|tarde|noche|madrugada))?").find(t)
            ?: return null
        var hh = numero(m.groupValues[1]) ?: return null
        var mm = m.groupValues[2].toIntOrNull() ?: when (val y = m.groupValues[3]) {
            "" -> 0; "media" -> 30; "cuarto" -> 15; else -> numero(y) ?: 0
        }
        if (hh !in 0..23 || mm !in 0..59) return null
        when (m.groupValues[4]) {
            "tarde", "noche" -> if (hh in 1..11) hh += 12
            "manana", "madrugada" -> if (hh == 12) hh = 0
        }
        return hh to mm
    }

    /** "10 minutos", "una hora", "media hora", "30 segundos", "1 hora y 20 minutos" → segundos */
    fun segundosDe(s: String): Int? {
        if (Regex("^media hora").containsMatchIn(s)) return 1800
        if (Regex("^medio minuto").containsMatchIn(s)) return 30
        var total = 0
        val r = Regex("(\\d+|[a-z]+(?: y cinco)?)\\s+(horas?|minutos?|segundos?)")
        for (m in r.findAll(s)) {
            val n = numero(m.groupValues[1]) ?: continue
            total += n * when { m.groupValues[2].startsWith("h") -> 3600; m.groupValues[2].startsWith("m") -> 60; else -> 1 }
        }
        return total.takeIf { it > 0 }
    }

    private fun duracion(seg: Int): String {
        val h = seg / 3600; val m = seg % 3600 / 60; val s = seg % 60
        val p = ArrayList<String>()
        if (h > 0) p.add(if (h == 1) "1 hora" else "$h horas")
        if (m > 0) p.add(if (m == 1) "1 minuto" else "$m minutos")
        if (s > 0) p.add(if (s == 1) "1 segundo" else "$s segundos")
        return p.joinToString(" y ")
    }

    private fun hora(): String {
        val c = Calendar.getInstance()
        val h = if (c.get(Calendar.HOUR) == 0) 12 else c.get(Calendar.HOUR)
        val m = c.get(Calendar.MINUTE)
        return (if (h == 1) "Es la una" else "Son las $h") + (if (m == 0) " en punto." else " con $m.")
    }
}
