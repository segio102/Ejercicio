package mx.ultron.voz

import android.content.Context
import android.os.StatFs
import android.util.Log
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * El módulo Fuercitas: el Modo Entrenador con Pulso Final. No viene en el APK, se baja aparte si le picas Instalar.
 * Se hace con ultron-voz/modulos/arma.py. Tu racha y tus puntos no están aquí: si lo borras, no se pierden.
 */
object Fuercitas : Paquete("fuercitas", "https://raw.githubusercontent.com/segio102/Ejercicio/8626edfa1af70e337fa736ec5e3578943e2e3f46/ultron-voz/modulos/fuercitas.zip",
    8_015_306L, "4eff47ad5185974b6962da434a62e6903f13a804a7dfb7f2f16c0d6a761c344f", 12_000_000L)

/**
 * Un módulo que se baja aparte (Fuercitas, Escuela): un zip que se revisa y se abre en su carpeta.
 * El link va fijo a un commit, con su peso y su huella; se cambian en las pruebas. [abierto]: lo que ocupa ya abierto.
 */
open class Paquete(private val id: String, @JvmField var url: String, @JvmField var bytes: Long, @JvmField var sha256: String, private val abierto: Long) {
    private fun casa(ctx: Context) = File(ctx.noBackupFilesDir, "modulos").apply { mkdirs() }
    private fun carpeta(ctx: Context) = File(casa(ctx), id)
    private fun marca(ctx: Context) = File(carpeta(ctx), "version.txt")
    fun instalado(ctx: Context) = marca(ctx).exists()
    /** Tienes uno de antes: sigue sirviendo, pero ya hay otro */
    fun hayNuevo(ctx: Context) = instalado(ctx) && try { marca(ctx).readText() != sha256 } catch (_: IOException) { true }
    /** Un archivo de la página. null = no está, o quiere salirse de su carpeta. */
    fun archivo(ctx: Context, ruta: String): File? {
        val raiz = carpeta(ctx).canonicalFile
        return File(raiz, ruta).canonicalFile.takeIf { it.path.startsWith(raiz.path + File.separator) && it.isFile }
    }
    fun borrar(ctx: Context) { carpeta(ctx).deleteRecursively() }

    @Volatile var pct = -1            // -1 = no se está bajando
        private set
    val bajando get() = pct >= 0
    @Volatile var falla = ""
        private set
    @Volatile private var sigue = false
    @Volatile private var conexion: HttpURLConnection? = null

    /** null = sí cabe */
    fun porQueNo(ctx: Context): String? {
        val libre = try { StatFs(casa(ctx).path).availableBytes } catch (_: Exception) { Long.MAX_VALUE }
        return if (libre < bytes + abierto + 20_000_000L) "Falta espacio: necesita ${(bytes + abierto + 20_000_000L) / 1_000_000} MB libres y tienes ${libre / 1_000_000} MB." else null
    }

    fun cancelar() { sigue = false; val c = conexion; if (c != null) Skills.hilo.execute { try { c.disconnect() } catch (_: Exception) { } } }

    /** Contesta en el hilo principal: true = quedó instalado */
    fun instalar(ctx: Context, listo: (Boolean) -> Unit) {
        if (bajando) return
        val c = ctx.applicationContext
        porQueNo(c)?.let { falla = it; listo(false); return }
        if (!hayInternet(c)) { falla = "No hay internet."; listo(false); return }
        falla = ""; pct = 0; sigue = true
        Thread {
            val z = File(c.cacheDir, "$id.zip"); val nueva = File(casa(c), "$id.nueva")
            val bien = try { bajar(z); if (sigue) abrir(c, z, nueva); sigue } catch (e: Exception) { Log.w("ULTRON", "$id: ${e.javaClass.simpleName} ${e.message}"); if (sigue && falla.isEmpty()) falla = "Se cortó la descarga. Intenta de nuevo."; false }
            z.delete(); nueva.deleteRecursively()
            Skills.main.post { pct = -1; sigue = false; listo(bien) }
        }.start()
    }

    private fun bajar(z: File) {
        val d = MessageDigest.getInstance("SHA-256")
        val c = URL(url).openConnection() as HttpURLConnection
        conexion = c
        try {
            c.connectTimeout = 20_000; c.readTimeout = 30_000
            c.setRequestProperty("Accept-Encoding", "identity")
            val r = c.responseCode
            if (r != 200) { falla = "No se pudo descargar (error $r). Intenta más tarde."; throw IOException("HTTP $r") }
            var van = 0L
            z.outputStream().use { o -> c.inputStream.use { i ->
                val b = ByteArray(64 * 1024)
                while (sigue) {
                    val n = i.read(b); if (n < 0) break
                    van += n; if (van > bytes) break
                    d.update(b, 0, n); o.write(b, 0, n); pct = (van * 100 / bytes).toInt().coerceIn(0, 99)
                }
            } }
            if (!sigue) return
            if (van != bytes || d.digest().joinToString("") { "%02x".format(it) } != sha256) { falla = "Llegó dañado. Intenta de nuevo."; throw IOException("huella") }
        } finally { conexion = null; c.disconnect() }
    }

    /** Lo abre aparte y hasta el final lo cambia por el de antes: si algo falla, el de antes sigue */
    private fun abrir(ctx: Context, z: File, nueva: File) {
        nueva.deleteRecursively(); nueva.mkdirs()
        val raiz = nueva.canonicalPath + File.separator
        ZipInputStream(z.inputStream().buffered()).use { i ->
            while (true) {
                val e = i.nextEntry ?: break
                val f = File(nueva, e.name)
                if (!f.canonicalPath.startsWith(raiz)) throw IOException("ruta rara")
                if (e.isDirectory) f.mkdirs() else { f.parentFile?.mkdirs(); f.outputStream().use { o -> i.copyTo(o) } }
            }
        }
        File(nueva, "version.txt").writeText(sha256)
        carpeta(ctx).deleteRecursively()
        if (!nueva.renameTo(carpeta(ctx))) throw IOException("no se pudo guardar")
    }
}
