package mx.ultron.voz

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Spotify sin cuenta: solo abre la app buscando lo que pediste, y tú le das play.
 * No usa la API de Spotify, ni login, ni tokens.
 */
object UltronSpotify {
    const val PAQUETE = "com.spotify.music"

    private fun yo() = Ajustes.miNombre.ifEmpty { "Sergio" }
    fun noInstalado() = "No tienes Spotify instalado, ${yo()}"

    /** Permiso (Ajustes) y app instalada. Si falta algo, ya lo dijo. */
    private fun inicio(ctx: Context): Intent? {
        if (!UltronAppPermissions.deja("spotify")) return null
        val i = ctx.packageManager.getLaunchIntentForPackage(PAQUETE)
        if (i == null) Comandos.responder(noInstalado())
        return i
    }

    /** "Pon la playlist forzaken": abre la búsqueda. No adivina cuál playlist es. */
    fun buscar(ctx: Context, nombre: String, playlist: Boolean) {
        val app = inicio(ctx) ?: return
        val q = Uri.encode(nombre)
        val planes = listOf(
            Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:$q")).setPackage(PAQUETE),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com/search/$q")).setPackage(PAQUETE))
        for (i in planes) when (Sistema.abrir(ctx, i, "Spotify", avisar = false)) {
            Sistema.ABIERTA -> {
                Comandos.responder("Listo ${yo()}, abrí Spotify buscando $nombre, dale play" + if (playlist) " a la playlist" else "")
                return
            }
            Sistema.CON_TOQUE -> return      // Android no dejó abrirla sola: quedó la notificación y ya lo dijo
            else -> { }                      // no se pudo: el que sigue
        }
        // Ni con el link: por lo menos la abre
        if (Sistema.abrir(ctx, app, "Spotify") == Sistema.ABIERTA) Comandos.responder("Abrí Spotify, pero no me dejó buscar $nombre.")
    }

    /** "Pon música": Spotify en Inicio */
    fun abrir(ctx: Context) {
        val app = inicio(ctx) ?: return
        if (Sistema.abrir(ctx, app, "Spotify") == Sistema.ABIERTA) Comandos.responder("Listo ${yo()}, abrí Spotify, dale play")
    }
}
