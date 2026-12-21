package mx.ultron.voz

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors

/**
 * Spotify Web API con OAuth (PKCE: solo Client ID, sin secreto).
 * Nunca dice que puso algo si Spotify no contestó que sí. Nunca inventa canciones.
 */
object Spotify {
    const val REDIRECT = "ultronvoz://spotify"
    const val NO_CONECTADO = "No tienes Spotify conectado, conéctalo en Ajustes."
    const val NADA_SONANDO = "No está sonando nada ahorita."
    /** Spotify no está abierto en ningún dispositivo: hay que abrirlo */
    const val SIN_DISPOSITIVO = "Spotify no está abierto en ningún lado."
    private const val CUENTAS = "https://accounts.spotify.com"
    private const val API = "https://api.spotify.com/v1"
    private const val SCOPES = "user-read-playback-state user-modify-playback-state user-read-currently-playing playlist-read-private playlist-read-collaborative"

    private val hilo = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** Lo que se le dice al usuario (sin JSON) */
    class Falla(msg: String) : Exception(msg)

    fun conectado() = Ajustes.spotifyRefresh.isNotEmpty()

    // ================= Conectar (OAuth PKCE) =================
    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    /** URL para abrir en el navegador. null si no hay Client ID. */
    fun urlConectar(): String? {
        val id = Ajustes.spotifyClientId
        if (id.isEmpty()) return null
        val rnd = SecureRandom()
        val verifier = b64(ByteArray(48).also { rnd.nextBytes(it) })
        val estado = b64(ByteArray(16).also { rnd.nextBytes(it) })
        Ajustes.spotifyVerifier = verifier
        Ajustes.spotifyEstado = estado
        val challenge = b64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
        return "$CUENTAS/authorize?" + form(mapOf(
            "client_id" to id, "response_type" to "code", "redirect_uri" to REDIRECT,
            "code_challenge_method" to "S256", "code_challenge" to challenge,
            "scope" to SCOPES, "state" to estado))
    }

    /** Spotify regresó a ultronvoz://spotify?code=…: cambia el código por token y refresh token */
    fun terminarConexion(uri: Uri, listo: (error: String?) -> Unit) {
        val err = uri.getQueryParameter("error")
        val code = uri.getQueryParameter("code")
        if (err != null || code == null) { listo("Spotify no dio permiso (${err ?: "sin código"})."); return }
        if (uri.getQueryParameter("state") != Ajustes.spotifyEstado) { listo("La respuesta de Spotify no coincide. Intenta conectar otra vez."); return }
        hilo.execute {
            val r = try {
                val (c, t) = Red.form("$CUENTAS/api/token", form(mapOf(
                    "grant_type" to "authorization_code", "code" to code, "redirect_uri" to REDIRECT,
                    "client_id" to Ajustes.spotifyClientId, "code_verifier" to Ajustes.spotifyVerifier)))
                if (c !in 200..299) { Log.e("ULTRON", "Spotify token $c: $t"); "Spotify no me dio el token (error $c). Revisa el Client ID y el Redirect URI." }
                else { guardarToken(JSONObject(t)); null }
            } catch (e: Exception) { Log.e("ULTRON", "Spotify token", e); "No pude conectar con Spotify. Revisa tu internet." }
            Ajustes.spotifyVerifier = ""; Ajustes.spotifyEstado = ""
            main.post { listo(r) }
        }
    }

    fun desconectar() { Ajustes.spotifyToken = ""; Ajustes.spotifyRefresh = ""; Ajustes.spotifyExpira = 0L }

    private fun guardarToken(j: JSONObject) {
        Ajustes.spotifyToken = j.getString("access_token")
        j.optString("refresh_token").takeIf { it.isNotEmpty() }?.let { Ajustes.spotifyRefresh = it }
        Ajustes.spotifyExpira = System.currentTimeMillis() + (j.optLong("expires_in", 3600) - 60) * 1000
    }

    private fun refrescar() {
        val (c, t) = Red.form("$CUENTAS/api/token", form(mapOf(
            "grant_type" to "refresh_token", "refresh_token" to Ajustes.spotifyRefresh, "client_id" to Ajustes.spotifyClientId)))
        if (c == 400 || c == 401) { Log.e("ULTRON", "Spotify refresh $c: $t"); desconectar(); throw Falla(NO_CONECTADO) }
        if (c !in 200..299) { Log.e("ULTRON", "Spotify refresh $c: $t"); throw Falla("Spotify no me contestó. Intenta otra vez.") }
        guardarToken(JSONObject(t))
    }

    private fun token(): String {
        if (!conectado()) throw Falla(NO_CONECTADO)
        if (Ajustes.spotifyToken.isEmpty() || System.currentTimeMillis() > Ajustes.spotifyExpira) refrescar()
        return Ajustes.spotifyToken
    }

    private fun form(m: Map<String, String>) = m.entries.joinToString("&") { it.key + "=" + URLEncoder.encode(it.value, "UTF-8").replace("+", "%20") }
    private fun q(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    /** Llamada a la API con el token; si da 401 refresca una vez */
    private fun api(metodo: String, ruta: String, body: String? = null): Pair<Int, String> {
        var r = Red.pedir(metodo, API + ruta, mapOf("Authorization" to "Bearer ${token()}"), body)
        if (r.first == 401) { refrescar(); r = Red.pedir(metodo, API + ruta, mapOf("Authorization" to "Bearer ${token()}"), body) }
        if (r.first !in 200..299) Log.e("ULTRON", "Spotify $metodo $ruta → ${r.first}: ${r.second}")
        return r
    }

    /** Errores de control que sí se le pueden decir al usuario */
    private fun fallaDeControl(code: Int, txt: String): Falla = when {
        txt.contains("PREMIUM_REQUIRED") || (code == 403 && txt.contains("premium", true)) ->
            Falla("Para controlar la música desde ULTRON, Spotify pide cuenta Premium.")
        code == 404 -> Falla(SIN_DISPOSITIVO)
        code == 429 -> Falla("Spotify dice que espere un momento. Intenta otra vez.")
        else -> Falla("Spotify no me dejó hacerlo.")
    }

    /** Ejecuta un control (play, pausa…). Si no hay dispositivo activo, usa el primero disponible. */
    private fun control(metodo: String, ruta: String, body: String? = null) {
        val (c, t) = api(metodo, ruta, body)
        if (c in 200..299) return
        if (c != 404) throw fallaDeControl(c, t)
        // Sin dispositivo activo: busca uno (el celular de preferencia) y lo intenta ahí
        val (cd, td) = api("GET", "/me/player/devices")
        val devs = if (cd in 200..299) JSONObject(td).optJSONArray("devices") ?: JSONArray() else JSONArray()
        if (devs.length() == 0) throw Falla(SIN_DISPOSITIVO)
        var elegido = devs.getJSONObject(0)
        for (i in 0 until devs.length()) { val d = devs.getJSONObject(i); if (d.optString("type") == "Smartphone") { elegido = d; break } }
        val id = elegido.getString("id")
        val sep = if (ruta.contains("?")) "&" else "?"
        val (c2, t2) = api(metodo, "$ruta${sep}device_id=${q(id)}", body)
        if (c2 !in 200..299) throw fallaDeControl(c2, t2)
    }

    // ================= Lo que pide el usuario =================
    private fun enFondo(trabajo: () -> String, listo: (String, Boolean) -> Unit) {
        hilo.execute {
            val (txt, error) = try { trabajo() to false }
                catch (e: Falla) { (e.message ?: "Spotify falló.") to true }
                catch (e: Exception) { Log.e("ULTRON", "Spotify", e); "No pude hablar con Spotify. Revisa tu internet." to true }
            main.post { listo(txt, error) }
        }
    }

    /** Canción y artista que suenan ahorita */
    fun queSuena(listo: (String, Boolean) -> Unit) = enFondo({
        val (c, t) = api("GET", "/me/player/currently-playing")
        if (c == 204 || t.isBlank()) return@enFondo NADA_SONANDO
        if (c !in 200..299) throw Falla("Spotify no me dijo qué suena.")
        val j = JSONObject(t)
        val item = j.optJSONObject("item")
        if (!j.optBoolean("is_playing") || item == null) return@enFondo NADA_SONANDO
        val artistas = item.optJSONArray("artists")
        val artista = if (artistas != null && artistas.length() > 0) artistas.getJSONObject(0).optString("name") else ""
        val nombre = item.optString("name")
        if (artista.isEmpty()) "Es $nombre." else "Es $nombre, de $artista."
    }, listo)

    fun pausar(listo: (String, Boolean) -> Unit) = enFondo({ control("PUT", "/me/player/pause"); "Pausado." }, listo)
    fun seguir(listo: (String, Boolean) -> Unit) = enFondo({ control("PUT", "/me/player/play"); "Reproduciendo." }, listo)
    fun siguiente(listo: (String, Boolean) -> Unit) = enFondo({ control("POST", "/me/player/next"); "Siguiente canción." }, listo)
    fun anterior(listo: (String, Boolean) -> Unit) = enFondo({ control("POST", "/me/player/previous"); "Canción anterior." }, listo)

    /** Busca la playlist por nombre (primero en las tuyas) y la pone a sonar de verdad */
    fun ponerPlaylist(nombre: String, listo: (String, Boolean) -> Unit) = enFondo({
        val n = normalizar(nombre)
        var mejor: JSONObject? = null
        var nivelMejor = 0
        var offset = 0
        while (offset < 200) {
            val (c, t) = api("GET", "/me/playlists?limit=50&offset=$offset")
            if (c !in 200..299) throw Falla("Spotify no me dejó ver tus playlists.")
            val items = JSONObject(t).optJSONArray("items") ?: JSONArray()
            for (i in 0 until items.length()) {
                val p = items.optJSONObject(i) ?: continue
                val nv = Contactos.nivel(n, normalizar(p.optString("name")))
                if (nv > nivelMejor) { nivelMejor = nv; mejor = p }
            }
            if (items.length() < 50 || nivelMejor == 4) break
            offset += 50
        }
        var deSpotify = false
        if (mejor == null) {
            val (c, t) = api("GET", "/search?type=playlist&limit=5&q=${q(nombre)}")
            if (c !in 200..299) throw Falla("Spotify no me dejó buscar.")
            val items = JSONObject(t).optJSONObject("playlists")?.optJSONArray("items") ?: JSONArray()
            for (i in 0 until items.length()) { val p = items.optJSONObject(i); if (p != null) { mejor = p; deSpotify = true; break } }
        }
        val p = mejor ?: throw Falla("No encontré la playlist $nombre.")
        control("PUT", "/me/player/play", JSONObject().put("context_uri", p.getString("uri")).toString())
        val titulo = p.optString("name")
        if (deSpotify) "No la encontré en tus playlists. Puse $titulo de Spotify." else "Poniendo tu playlist $titulo."
    }, listo)

    /** "Pon Bad Bunny": artista si coincide, si no la canción */
    fun poner(busqueda: String, listo: (String, Boolean) -> Unit) = enFondo({
        val (c, t) = api("GET", "/search?type=artist,track&limit=1&q=${q(busqueda)}")
        if (c !in 200..299) throw Falla("Spotify no me dejó buscar.")
        val j = JSONObject(t)
        val artista = j.optJSONObject("artists")?.optJSONArray("items")?.optJSONObject(0)
        val cancion = j.optJSONObject("tracks")?.optJSONArray("items")?.optJSONObject(0)
        val n = normalizar(busqueda)
        if (artista != null && Contactos.nivel(n, normalizar(artista.optString("name"))) >= 3) {
            control("PUT", "/me/player/play", JSONObject().put("context_uri", artista.getString("uri")).toString())
            return@enFondo "Poniendo ${artista.optString("name")}."
        }
        if (cancion == null) throw Falla("No encontré $busqueda en Spotify.")
        control("PUT", "/me/player/play", JSONObject().put("uris", JSONArray().put(cancion.getString("uri"))).toString())
        val a = cancion.optJSONArray("artists")?.optJSONObject(0)?.optString("name").orEmpty()
        "Poniendo ${cancion.optString("name")}" + (if (a.isNotEmpty()) ", de $a." else ".")
    }, listo)
}
