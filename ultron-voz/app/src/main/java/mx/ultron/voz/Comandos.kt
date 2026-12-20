package mx.ultron.voz

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Calendar
import java.util.Locale

/** Decide si lo que dijiste es un comando (abrir app, WhatsApp, picar…) o va al cerebro. */
object Comandos {
    private val APPS = LinkedHashMap<String, String>()
    private val NOMBRES = HashMap<String, String>()

    init {
        app("WhatsApp", "com.whatsapp", "whatsapp", "whats", "wasap", "guasap")
        app("YouTube", "com.google.android.youtube", "youtube", "you tube", "yutub")
        app("Spotify", "com.spotify.music", "spotify", "musica")
        app("Canva", "com.canva.editor", "canva", "kanva", "canba")
        app("Duolingo", "com.duolingo", "duolingo", "duo lingo", "dulingo")
        app("Claude", "com.anthropic.claude", "claude", "clod", "cloud")
        app("Notas", "com.samsung.android.app.notes", "notas", "nota", "samsung notes")
        app("Reloj", "com.sec.android.app.clockpackage", "reloj", "alarma", "alarmas")
        app("Call of Duty", "com.activision.callofduty.shooter", "call of duty", "cal of duty", "calof", "cod")
        app("Cámara", "com.sec.android.app.camera", "camara", "la camara")
    }

    private fun app(nombre: String, paquete: String, vararg dichos: String) {
        for (d in dichos) APPS[d] = paquete
        NOMBRES[paquete] = nombre
    }

    private val MANDAR = Regex("^(mandale|manda|mandar|enviale|envia|enviar|escribele)\\s+(un\\s+)?(mensaje|whatsapp|wasap|msj)?\\s*(de whatsapp\\s+|por whatsapp\\s+)?a\\s+(.+?)\\s+(que diga|que dice|diciendo|que)\\s+(.+)$")
    private val ABRIR = Regex("^(abre|abrir|abreme|inicia|lanza|pon|ponme|entra a|entra en)\\s+(.+)")
    private val PICAR = Regex("^(pica|picale|toca|tocale|presiona|oprime|aprieta|dale clic a|dale click a|dale a|dale|da clic en|clic en|click en)\\s+(a\\s+|en\\s+|el\\s+|la\\s+|los\\s+|las\\s+)?(.+)")

    /** Punto de entrada del chat y de la voz */
    fun procesar(ctx: Context, texto: String) {
        val t = texto.trim()
        if (t.isEmpty()) return
        if (ejecutar(ctx, normalizar(t), t)) return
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
    fun responder(t: String) {
        Historial.agregar("assistant", t, local = true)
        Voz.decir(t)
    }

    private fun ejecutar(ctx: Context, c: String, original: String): Boolean {
        val usuario = { Historial.agregar("user", original, local = true) }
        val servicio = UltronService.instancia

        if (c.matches(Regex("^(apagate|apaga te|deja de escuchar|duermete|desactivate)\\b.*"))) {
            usuario(); Ajustes.escuchaActiva = false; servicio?.actualizarEscucha()
            responder("Escucha desactivada. Enciéndeme desde la app.")
            return true
        }
        if (c.matches(Regex("^(enciendete|prendete|activate|despierta|escucha)\\b.*"))) {
            usuario(); Ajustes.escuchaActiva = true; servicio?.actualizarEscucha()
            responder(if (servicio != null) "Escucha activada." else "Activa primero el servicio de accesibilidad.")
            return true
        }
        MANDAR.find(c)?.let { m ->
            usuario(); mandarWhatsApp(ctx, m.groupValues[5], mensajeOriginal(original, m.groupValues[7]))
            return true
        }
        ABRIR.find(c)?.let { m ->
            val pkg = buscarApp(m.groupValues[2]) ?: return@let
            usuario(); abrirApp(ctx, pkg); return true
        }
        PICAR.find(c)?.let { m ->
            usuario()
            if (servicio == null) responder("Activa el servicio de accesibilidad para picar botones.")
            else servicio.picar(m.groupValues[3])
            return true
        }
        if (c.matches(Regex("^(escribe|escribir|escribeme)\\s+.+"))) {
            usuario()
            val txt = original.replaceFirst(Regex("(?i)^\\s*escrib\\S*\\s+"), "")
            if (servicio == null) responder("Activa el servicio de accesibilidad para escribir.") else servicio.escribir(txt)
            return true
        }
        val accion = when {
            c.matches(Regex(".*\\b(lee|leeme)\\b.*\\bpantalla\\b.*|^(que dice|que hay en) la pantalla.*")) -> "leer"
            c.matches(Regex("^(atras|regresa|regresar|vuelve)\\b.*")) -> "atras"
            c.matches(Regex("^(inicio|home|pantalla de inicio|pantalla principal|sal|salir)$")) -> "inicio"
            c.matches(Regex("^(recientes|apps abiertas)$")) -> "recientes"
            c.matches(Regex("^(notificaciones|abre notificaciones)$")) -> "notificaciones"
            c.matches(Regex("^(baja|bajale|desliza abajo|scroll abajo|mas abajo)$")) -> "baja"
            c.matches(Regex("^(sube|subele|desliza arriba|scroll arriba|mas arriba)$")) -> "sube"
            else -> null
        }
        if (accion != null) {
            usuario()
            if (servicio == null) responder("Activa el servicio de accesibilidad primero.") else servicio.accion(accion)
            return true
        }
        if (c.matches(Regex("^(que hora es|dime la hora|la hora)$"))) { usuario(); responder(hora()); return true }
        if (c.matches(Regex("^(silencio|callate|detente|alto)$"))) { usuario(); Voz.parar(); return true }
        // "Ultron WhatsApp" sin verbo (solo frases cortas)
        if (c.split(" ").size <= 3) buscarApp(c)?.let { usuario(); abrirApp(ctx, it); return true }
        return false
    }

    private fun buscarApp(nombre: String): String? {
        for ((dicho, pkg) in APPS) if (Regex(".*\\b" + Regex.escape(dicho) + "\\b.*").matches(nombre)) return pkg
        return null
    }

    private fun abrirApp(ctx: Context, pkg: String) {
        val i = ctx.packageManager.getLaunchIntentForPackage(pkg)
        if (i == null) { responder("No tienes esa app."); return }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        ctx.startActivity(i)
        responder("Abriendo ${NOMBRES[pkg]}.")
    }

    /** El mensaje con acentos tal como lo dijiste */
    private fun mensajeOriginal(original: String, normal: String): String {
        val nfc = Normalizer.normalize(original.trim(), Normalizer.Form.NFC)
        val palabras = normal.split(" ").size
        val orig = nfc.split(Regex("\\s+"))
        return if (orig.size >= palabras) orig.takeLast(palabras).joinToString(" ") else normal
    }

    private fun mandarWhatsApp(ctx: Context, nombreDicho: String, mensaje: String) {
        val contactos = Ajustes.contactos()
        val nombre = normalizar(nombreDicho)
        val num = contactos[nombre]
            ?: contactos.entries.firstOrNull { nombre.contains(it.key) || it.key.contains(nombre) }?.value
        if (num == null) { responder("No tengo el número de $nombreDicho. Agrégalo en Ajustes."); return }
        val numero = if (num.length == 10) "52$num" else num
        val texto = URLEncoder.encode(mensaje, "UTF-8").replace("+", "%20")
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$numero?text=$texto"))
            .setPackage("com.whatsapp")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { ctx.startActivity(i) } catch (e: Exception) { responder("No tienes esa app."); return }
        val servicio = UltronService.instancia
        if (servicio == null) responder("Revísalo y pica enviar.")
        else { Voz.decir("Enviando mensaje a $nombreDicho."); servicio.picarEnviarWhatsApp() }
    }

    private fun hora(): String {
        val c = Calendar.getInstance()
        val h = if (c.get(Calendar.HOUR) == 0) 12 else c.get(Calendar.HOUR)
        val m = c.get(Calendar.MINUTE)
        return (if (h == 1) "Es la una" else "Son las $h") + (if (m == 0) " en punto." else " con $m.")
    }
}
