package mx.ultron.voz

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.util.Log
import java.io.File
import java.security.MessageDigest

/**
 * Baja el cerebro UNA sola vez, con el descargador de Android: sigue aunque cierres ULTRON, si se va el WiFi
 * espera y continúa donde iba, y nunca usa tus datos. Aquí no se manda nada tuyo: solo se pide el archivo.
 */
object DescargaCerebro {
    enum class Paso { NADA, BAJANDO, ESPERANDO, REVISANDO, LISTO, FALLO }
    class Avance(val paso: Paso, val pct: Int = 0, val texto: String = "")

    private const val TEMPORAL = "modelo_descarga.tmp"
    private val main = Handler(Looper.getMainLooper())
    private var revisando = false
    private var falla = ""

    private fun dm(ctx: Context) = ctx.getSystemService(DownloadManager::class.java)
    private fun temporal(ctx: Context) = File(ModeloCerebro.carpeta(ctx), TEMPORAL)
    private fun modelo() = ModeloCerebro.values().firstOrNull { it.name == Ajustes.descargaModelo }
    fun activa() = Ajustes.descargaId >= 0

    private fun libre(ctx: Context) = try { StatFs(ModeloCerebro.carpeta(ctx).path).availableBytes } catch (_: Exception) { Long.MAX_VALUE }

    /** null = ya empezó. Si no, por qué no se puede. */
    fun empezar(ctx: Context, m: ModeloCerebro): String? {
        cancelar(ctx)
        val hay = libre(ctx)
        if (hay < m.espacio) return "No cabe. Necesita ${ModeloCerebro.decirPeso(m.espacio)} libres y tienes ${ModeloCerebro.decirPeso(hay)}."
        return try {
            val r = DownloadManager.Request(Uri.parse(m.url))
                .setTitle("Cerebro de ULTRON")
                .setDescription("Solo se descarga una vez")
                .setAllowedOverMetered(false)      // solo WiFi
                .setAllowedOverRoaming(false)
                .setDestinationInExternalFilesDir(ctx, null, TEMPORAL)
            Ajustes.descargaModelo = m.name
            Ajustes.descargaId = dm(ctx).enqueue(r)
            null
        } catch (e: Exception) { Log.e("ULTRON", "descarga", e); "No pude empezar la descarga. ¿Está apagado el Administrador de descargas del cel?" }
    }

    fun cancelar(ctx: Context) {
        falla = ""
        if (activa()) try { dm(ctx).remove(Ajustes.descargaId) } catch (_: Exception) { }
        Ajustes.descargaId = -1
        if (!revisando) temporal(ctx).delete()
    }

    /** Cómo va. También es quien nota que ya acabó, así que se llama seguido mientras se ve la pantalla. Hilo principal. */
    fun avance(ctx: Context): Avance {
        if (revisando) return Avance(Paso.REVISANDO, 100, "Revisando que llegó completo…")
        if (falla.isNotEmpty()) return Avance(Paso.FALLO, 0, falla)
        if (!activa()) return Avance(if (ModeloCerebro.instalado(ctx) != null) Paso.LISTO else Paso.NADA)
        val m = modelo() ?: return fallar(ctx, "Algo salió mal. Intenta otra vez.")
        dm(ctx).query(DownloadManager.Query().setFilterById(Ajustes.descargaId))?.use { c ->
            if (!c.moveToFirst()) return@use
            fun col(n: String) = c.getLong(c.getColumnIndexOrThrow(n))
            val bajado = col(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR).coerceAtLeast(0)
            val pct = (bajado * 100 / m.bytes).toInt().coerceIn(0, 100)
            val cuanto = "$pct% · ${ModeloCerebro.decirPeso(bajado)} de ${m.pesa}"
            val razon = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
            return when (c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                DownloadManager.STATUS_SUCCESSFUL -> { revisar(ctx, m); Avance(Paso.REVISANDO, 100, "Revisando que llegó completo…") }
                DownloadManager.STATUS_FAILED -> fallar(ctx, when (razon) {
                    DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Se llenó tu cel. Borra algo e intenta otra vez."
                    404, 401, 403 -> "El link del cerebro ya no jala (error $razon). Dile a Claude."
                    else -> "Se cortó la descarga (error $razon). Intenta otra vez."
                })
                DownloadManager.STATUS_PAUSED -> Avance(Paso.ESPERANDO, pct,
                    if (razon == DownloadManager.PAUSED_QUEUED_FOR_WIFI) "Esperando WiFi (no uso tus datos) · $cuanto" else "Sin internet, espero y le sigo · $cuanto")
                DownloadManager.STATUS_PENDING -> Avance(Paso.ESPERANDO, pct, if (hayInternet(ctx)) "Empezando… conéctate a WiFi" else "Conéctate a WiFi para empezar")
                else -> Avance(Paso.BAJANDO, pct, cuanto)
            }
        }
        return fallar(ctx, "Se canceló la descarga.")   // la quitaron desde la notificación
    }

    private fun fallar(ctx: Context, por: String): Avance { cancelar(ctx); falla = por; return Avance(Paso.FALLO, 0, por) }

    /** Compara el tamaño y la huella antes de usarlo: un archivo a medias tronaría a ULTRON */
    private fun revisar(ctx: Context, m: ModeloCerebro) {
        revisando = true
        Thread {
            val t = temporal(ctx)
            val bien = try { t.length() == m.bytes && sha256(t) == m.sha256 } catch (e: Exception) { Log.e("ULTRON", "revisar", e); false }
            main.post {
                val id = Ajustes.descargaId
                val listo = bien && id >= 0 && UltronBrainLocal.cambiarArchivo(ctx) { t.renameTo(ModeloCerebro.archivo(ctx)) }
                revisando = false
                if (id < 0) t.delete()   // la cancelaste mientras se revisaba
                else if (listo) {
                    try { dm(ctx).remove(id) } catch (_: Exception) { }
                    Ajustes.descargaId = -1
                    Ajustes.sinCerebro = false
                    Ajustes.cerebroNuevo = true
                } else fallar(ctx, "El archivo llegó dañado. Descárgalo otra vez.")
            }
        }.start()
    }

    private fun sha256(f: File): String {
        val d = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(1 shl 20); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }
        return d.digest().joinToString("") { "%02x".format(it) }
    }
}
