package mx.ultron.voz

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.concurrent.Executors

/**
 * YouTube, Instagram y TikTok con Intents y Deep Links (sin APIs privadas).
 * Si la app no está instalada, abre lo mismo en el navegador.
 * Nunca dice que mandó algo: en Instagram solo deja el mensaje escrito; en TikTok no manda nada.
 */
object Redes {
    const val YOUTUBE = "com.google.android.youtube"
    const val INSTAGRAM = "com.instagram.android"
    private val TIKTOK = listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")
    const val RED_IG = "Instagram"
    const val RED_TT = "TikTok"

    private val hilo = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private fun instalado(ctx: Context, pkg: String) = ctx.packageManager.getLaunchIntentForPackage(pkg) != null
    private fun tiktok(ctx: Context) = TIKTOK.firstOrNull { instalado(ctx, it) }
    private fun q(s: String) = Uri.encode(s)
    /** Permiso de la app y, si no está instalada, también el del navegador. Si no hay, ya lo dijo. */
    private fun deja(ctx: Context, app: String, pkg: String?) =
        UltronAppPermissions.deja(app) && (pkg != null && instalado(ctx, pkg) || UltronAppPermissions.deja("chrome"))

    /** Abre la URL en la app si está instalada y la entiende; si no, en el navegador. Devuelve true si fue en la app. */
    private fun abrirUrl(ctx: Context, url: String, pkg: String?, nombre: String): Boolean {
        val enApp = pkg != null && instalado(ctx, pkg) &&
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg).resolveActivity(ctx.packageManager) != null
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        if (enApp) i.setPackage(pkg)
        Sistema.abrir(ctx, i, if (enApp) nombre else "el navegador")
        return enApp
    }

    // ================= YouTube =================
    /** Abre YouTube buscando ese texto */
    fun buscarYouTube(ctx: Context, texto: String) {
        if (!deja(ctx, "youtube", YOUTUBE)) return
        abrirUrl(ctx, "https://www.youtube.com/results?search_query=" + q(texto), YOUTUBE, "YouTube")
        Comandos.responder("Buscando $texto en YouTube.")
    }

    /** Busca y pone el primer resultado. Si no lo encuentra, deja abierta la búsqueda (y lo dice). */
    fun ponerYouTube(ctx: Context, texto: String) {
        if (!deja(ctx, "youtube", YOUTUBE)) return
        if (!hayInternet(ctx)) {
            abrirUrl(ctx, "https://www.youtube.com/results?search_query=" + q(texto), YOUTUBE, "YouTube")
            Comandos.responder("Sin internet no se puede reproducir el video. YouTube quedó abierto con $texto.")
            return
        }
        hilo.execute {
            val id = try {
                val (c, html) = Red.get("https://www.youtube.com/results?search_query=" + q(texto),
                    mapOf("User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64)", "Accept-Language" to "es-MX,es;q=0.9"))
                if (c in 200..299) Regex("\"videoId\":\"([A-Za-z0-9_-]{11})\"").find(html)?.groupValues?.get(1) else null
            } catch (e: Exception) { Log.e("ULTRON", "YouTube primer resultado", e); null }
            main.post {
                if (id == null) {
                    abrirUrl(ctx, "https://www.youtube.com/results?search_query=" + q(texto), YOUTUBE, "YouTube")
                    Comandos.responder("No se pudo abrir el primer video. La búsqueda de $texto quedó abierta en YouTube.")
                } else {
                    abrirUrl(ctx, "https://www.youtube.com/watch?v=$id", YOUTUBE, "YouTube")
                    Comandos.responder("Reproduciendo $texto en YouTube.")
                }
            }
        }
    }

    /** Sin tema: Shorts general. Con tema: búsqueda con el filtro de Shorts. */
    fun abrirShorts(ctx: Context, tema: String) {
        if (!deja(ctx, "youtube", YOUTUBE)) return
        if (tema.isBlank()) {
            abrirUrl(ctx, "https://www.youtube.com/shorts", YOUTUBE, "YouTube")
            Comandos.responder("Abriendo Shorts.")
        } else {
            // sp=EgIQCQ%3D%3D es el filtro "Shorts" de la búsqueda de YouTube
            abrirUrl(ctx, "https://www.youtube.com/results?search_query=" + q(tema) + "&sp=EgIQCQ%253D%253D", YOUTUBE, "YouTube")
            Comandos.responder("Abriendo Shorts de $tema.")
        }
    }

    private fun sesionYouTube(ctx: Context) = NotisService.sesiones(ctx).firstOrNull { it.packageName == YOUTUBE }

    fun pausarYouTube(ctx: Context) {
        if (!NotisService.activo(ctx)) { Comandos.responder("Activa Leer notificaciones en Ajustes."); return }
        val s = sesionYouTube(ctx)
        if (s == null || s.playbackState?.state != PlaybackState.STATE_PLAYING) { Comandos.responder("YouTube no está en reproducción."); return }
        s.transportControls.pause()
        Comandos.responder("Video en pausa.")
    }

    fun siguienteYouTube(ctx: Context) {
        if (!NotisService.activo(ctx)) { Comandos.responder("Activa Leer notificaciones en Ajustes."); return }
        val s = sesionYouTube(ctx) ?: run { Comandos.responder("YouTube no está abierto."); return }
        if ((s.playbackState?.actions ?: 0L) and PlaybackState.ACTION_SKIP_TO_NEXT == 0L) {
            Comandos.responder("YouTube no permite pasar al siguiente en este video."); return
        }
        s.transportControls.skipToNext()
        Comandos.responder("Siguiente video.")
    }

    // ================= Instagram =================
    /** Abre la app (o instagram.com). Con usuario: su perfil, si existe. */
    fun abrirInstagram(ctx: Context, usuario: String?) {
        if (!deja(ctx, "instagram", INSTAGRAM)) return
        if (usuario == null) {
            val i = ctx.packageManager.getLaunchIntentForPackage(INSTAGRAM)
            if (i != null) Sistema.abrir(ctx, i, "Instagram") else abrirUrl(ctx, "https://www.instagram.com/", null, "Instagram")
            Comandos.responder("Abriendo Instagram.")
            return
        }
        existeInstagram(usuario) {
            abrirUrl(ctx, "https://www.instagram.com/$usuario/", INSTAGRAM, "Instagram")
            Comandos.responder("Abriendo el Instagram de $usuario.")
        }
    }

    fun abrirDMsInstagram(ctx: Context) {
        if (!deja(ctx, "instagram", INSTAGRAM)) return
        abrirUrl(ctx, "https://www.instagram.com/direct/inbox/", INSTAGRAM, "Instagram")
        Comandos.responder("Abriendo tus mensajes de Instagram.")
    }

    /** Abre el chat y deja el mensaje escrito. NUNCA lo envía. */
    fun abrirDMInstagram(ctx: Context, usuario: String, mensaje: String, quien: String) {
        if (!deja(ctx, "instagram", INSTAGRAM)) return
        existeInstagram(usuario) {
            val enApp = abrirUrl(ctx, "https://ig.me/m/$usuario", INSTAGRAM, "Instagram")
            if (mensaje.isBlank()) { Comandos.responder("Chat de Instagram abierto con $quien."); return@existeInstagram }
            copiar(ctx, mensaje)
            val env = EnviarService.instancia
            if (enApp && env != null) env.escribirInstagram(mensaje)   // responde "Te dejé el mensaje listo para enviar"
            else Comandos.responder("Chat abierto con $quien. El mensaje está copiado: pégalo y toca Enviar.")
        }
    }

    fun abrirReels(ctx: Context) {
        if (!deja(ctx, "instagram", INSTAGRAM)) return
        abrirUrl(ctx, "https://www.instagram.com/reels/", INSTAGRAM, "Instagram")
        Comandos.responder("Abriendo Reels.")
    }

    /** Si Instagram contesta 404, ese usuario no existe. Cualquier otra cosa: lo abre. */
    private fun existeInstagram(usuario: String, si: () -> Unit) {
        hilo.execute {
            val code = try { Red.get("https://www.instagram.com/$usuario/", mapOf("User-Agent" to "Mozilla/5.0")).first }
                catch (e: Exception) { Log.e("ULTRON", "Instagram existe", e); 0 }
            main.post { if (code == 404) Comandos.responder("No encontré ese Instagram.") else si() }
        }
    }

    private fun copiar(ctx: Context, t: String) {
        try { ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("ULTRON", t)) } catch (_: Exception) { }
    }

    // ================= TikTok =================
    fun abrirTikTok(ctx: Context) {
        if (!deja(ctx, "tiktok", tiktok(ctx))) return
        val pkg = tiktok(ctx)
        val i = pkg?.let { ctx.packageManager.getLaunchIntentForPackage(it) }
        if (i != null) Sistema.abrir(ctx, i, "TikTok") else abrirUrl(ctx, "https://www.tiktok.com/", null, "TikTok")
        Comandos.responder("Abriendo TikTok.")
    }

    fun buscarTikTok(ctx: Context, texto: String) {
        if (!deja(ctx, "tiktok", tiktok(ctx))) return
        abrirUrl(ctx, "https://www.tiktok.com/search?q=" + q(texto), tiktok(ctx), "TikTok")
        Comandos.responder("Buscando $texto en TikTok.")
    }

    fun abrirPerfilTikTok(ctx: Context, usuario: String) {
        if (!deja(ctx, "tiktok", tiktok(ctx))) return
        abrirUrl(ctx, "https://www.tiktok.com/@$usuario", tiktok(ctx), "TikTok")
        Comandos.responder("Abriendo el TikTok de $usuario.")
    }

    fun abrirInboxTikTok(ctx: Context) {
        if (!deja(ctx, "tiktok", tiktok(ctx))) return
        val pkg = tiktok(ctx)
        if (!abrirUrl(ctx, "https://www.tiktok.com/messages", pkg, "TikTok") && pkg != null) {
            // La app no entendió el link: por lo menos abre TikTok
            ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { Sistema.abrir(ctx, it, "TikTok") }
        }
        Comandos.responder("Abriendo tu bandeja de TikTok.")
    }

    // ================= Mis redes: @ por contacto =================
    /** "pedro punto garcia guion bajo 10", "arroba pedrog" → "pedro.garcia_10". null si no es un @ válido. */
    fun limpiarUsuario(dicho: String): String? {
        // Como normalizar() pero sin quitar puntos (los @ los usan)
        val base = java.text.Normalizer.normalize(dicho.lowercase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}"), "").replace(Regex("[¿?¡!,;:\"]"), " ").trim().removeSuffix(".")
        val u = base
            .replace(Regex("\\b(es|el|la|su|arroba|instagram|insta|tiktok|tik tok|de)\\b"), " ")
            .replace(Regex("\\bguion bajo\\b"), "_").replace(Regex("\\bpunto\\b"), ".").replace(Regex("\\bguion\\b"), "_")
            .replace("@", "").replace(Regex("\\s+"), "")
        return u.takeIf { it.matches(Regex("^[a-z0-9._]{1,30}$")) }
    }

    /** ¿Lo que dijiste ya es un @? Solo si dijiste "arroba" o trae número, punto o guion bajo. */
    fun yaEsUsuario(dicho: String): String? {
        val n = normalizar(dicho)
        val pinta = n.contains("arroba") || dicho.contains("@") || Regex("[0-9_]|[a-z]\\.[a-z0-9]").containsMatchIn(dicho.lowercase()) ||
            Regex("[0-9]|\\bpunto\\b|\\bguion\\b").containsMatchIn(n)
        return if (pinta) limpiarUsuario(dicho) else null
    }

    /** Pedro → "Pedro García" si está en tus contactos (uno solo); si no, lo que dijiste */
    fun quien(dicho: String): String {
        val l = Contactos.buscar(dicho)
        return if (l.size == 1 && !l[0].id.startsWith("manual:")) l[0].nombre else Contactos.limpiarDicho(dicho)
    }

    /** Una línea por persona: "pedro garcia: ig=pedro.garcia tt=pedrog" */
    private fun leer(): LinkedHashMap<String, MutableMap<String, String>> {
        val m = LinkedHashMap<String, MutableMap<String, String>>()
        for (linea in Ajustes.redesTexto.lines()) {
            val i = linea.indexOf(':').takeIf { it > 0 } ?: linea.indexOf('=').takeIf { it > 0 } ?: continue
            val nombre = normalizar(linea.substring(0, i))
            if (nombre.isEmpty()) continue
            val redes = m.getOrPut(nombre) { LinkedHashMap() }
            for (r in Regex("\\b(ig|tt)\\s*=\\s*@?([A-Za-z0-9._]+)").findAll(linea.substring(i + 1)))
                redes[r.groupValues[1]] = r.groupValues[2].lowercase()
        }
        return m
    }

    private fun clave(red: String) = if (red == RED_IG) "ig" else "tt"

    /** El @ guardado de esa persona en esa red (busca por nombre completo y por nombre parcial) */
    fun arroba(nombre: String, red: String): String? {
        val n = normalizar(nombre)
        val m = leer()
        m[n]?.get(clave(red))?.let { return it }
        return m.entries.filter { Contactos.nivel(n, it.key) >= 3 || Contactos.nivel(it.key, n) >= 3 }
            .mapNotNull { it.value[clave(red)] }.singleOrNull()
    }

    /** Lo guarda para la próxima (también se ve y se edita en Ajustes > MIS REDES) */
    fun guardar(nombre: String, red: String, usuario: String) {
        val m = leer()
        m.getOrPut(normalizar(nombre)) { LinkedHashMap() }[clave(red)] = usuario
        Ajustes.redesTexto = m.entries.joinToString("\n") { (n, r) -> "$n: " + r.entries.joinToString(" ") { "${it.key}=${it.value}" } }
    }
}
