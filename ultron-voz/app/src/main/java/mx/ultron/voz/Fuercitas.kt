package mx.ultron.voz

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.StatFs
import android.util.Log
import android.widget.Toast
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.ZipInputStream

/**
 * El módulo Fuercitas: el Modo Entrenador con Pulso Final. No viene en el APK, se baja aparte si le picas Instalar.
 * Se hace con ultron-voz/modulos/arma.py. Tu racha y tus puntos no están aquí: si lo borras, no se pierden.
 */
object Fuercitas : Paquete("fuercitas", 1, 8_015_306L, "4eff47ad5185974b6962da434a62e6903f13a804a7dfb7f2f16c0d6a761c344f", 12_000_000L)

/**
 * Un módulo que se baja aparte (Fuercitas, Escuela): un zip que se revisa y se abre en su carpeta.
 * Solo se baja de la página oficial, y solo se instala si Sergio lo firmó (<id>.firma, junto al zip) y es el mismo que espera este APK.
 * [version]: la más vieja que se acepta. [abierto]: lo que ocupa ya abierto. [viejas]: las huellas que tuvo antes, para que siga sirviendo el que ya tenías instalado.
 */
open class Paquete(private val id: String, private val version: Int, @JvmField var bytes: Long, @JvmField var sha256: String, private val abierto: Long, private vararg val viejas: String) {
    companion object {
        /** AL PUBLICAR MÓDULOS: el commit de GitHub (los 40 caracteres) donde ya están los .zip con sus .firma. Es uno solo para todos. */
        const val COMMIT = "021011f8089f5924527828e51e587c3c1f668054"
        /** SOLO PRUEBAS: "http://127.0.0.1:puerto", para bajar de un servidor de mentiras. En la app siempre es null. */
        @JvmField var sitioPrueba: String? = null
        const val MODIFICADO = "Este módulo fue modificado. No se instaló."
        const val CAMBIO = "Este módulo fue modificado. Instálalo otra vez."
        const val INCOMPLETO = "Llegó incompleto. Intenta de nuevo."
        const val SOLO_OFICIAL = "Los módulos solo se bajan de la página oficial de Ultron."
        /** Lo que corre dentro de la página, y las lecciones */
        private val CORRE = Regex("\\.(html?|m?js|json|wasm|svg)$", RegexOption.IGNORE_CASE)
    }
    private class NoEntra(val dice: String) : IOException(dice)

    /** El zip. Su firma está junto, con el mismo nombre. */
    @JvmField var url = "https://raw.githubusercontent.com/segio102/Ejercicio/$COMMIT/ultron-voz/modulos/$id.zip"
    private fun oficial(u: String) = u.matches(Regex("https://raw\\.githubusercontent\\.com/segio102/Ejercicio/[0-9a-f]{40}/ultron-voz/modulos/${Regex.escape(id)}\\.(zip|firma)")) || sitioPrueba?.let { u.startsWith("$it/") } == true

    private fun casa(ctx: Context) = File(ctx.noBackupFilesDir, "modulos").apply { mkdirs() }
    private fun carpeta(ctx: Context) = File(casa(ctx), id)
    /** Primer renglón: la huella del zip. Los demás: la huella de cada archivo y su nombre (desde la 7.7). */
    private fun marca(ctx: Context) = File(carpeta(ctx), "version.txt")
    fun instalado(ctx: Context) = marca(ctx).exists()
    /** Tienes uno de antes: sigue sirviendo, pero ya hay otro */
    fun hayNuevo(ctx: Context) = instalado(ctx) && try { marca(ctx).bufferedReader().use { it.readLine() } != sha256 } catch (_: IOException) { true }

    private var huellas: Map<String, String>? = null
    /** Nombre → huella. Vacío = se instaló antes de la 7.7. */
    private fun lista(ctx: Context) = huellas ?: marca(ctx).readLines().drop(1).associate { it.drop(65) to it.take(64) }.also { huellas = it }
    private fun huella(f: File): String {
        val d = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }
        return Firma.hex(d.digest())
    }
    /** ¿Lo que corre sigue siendo lo que se instaló? */
    private fun sano(ctx: Context) = try {
        val l = lista(ctx)
        if (l.isEmpty()) marca(ctx).readText().trim().let { it == sha256 || it in viejas }
        else "index.html" in l && l.all { (n, h) -> !CORRE.containsMatchIn(n) || huella(File(carpeta(ctx), n)) == h }
    } catch (_: IOException) { false }

    /**
     * Un archivo de la página. null = no está, no venía en el módulo, o quiere salirse de su carpeta.
     * Al pedir index.html, o sea al abrir el módulo, revisa lo que corre; si alguien lo cambió, no lo abre. La página los pide fuera del hilo principal.
     */
    fun archivo(ctx: Context, ruta: String): File? = synchronized(this) {
        if (!instalado(ctx)) return null
        val raiz = carpeta(ctx).canonicalPath + File.separator
        val f = File(raiz, ruta).canonicalFile
        val n = f.path.removePrefix(raiz)
        if (n == f.path) return null
        if (n == "index.html" && !sano(ctx)) { cambiado(ctx); return null }
        val l = try { lista(ctx) } catch (_: IOException) { return null }
        return f.takeIf { it.isFile && (l.isEmpty() || n in l) }
    }
    /** Se borra, avisa y te deja donde se instala */
    private fun cambiado(ctx: Context) {
        borrar(ctx); falla = CAMBIO
        Skills.main.post {
            Toast.makeText(ctx.applicationContext, CAMBIO, Toast.LENGTH_LONG).show()
            (ctx as? Activity)?.takeIf { !it.isFinishing && !it.isDestroyed }?.let { it.startActivity(Intent(it, ModulosActivity::class.java)); it.finish() }
        }
    }
    fun borrar(ctx: Context) { synchronized(this) { huellas = null; carpeta(ctx).deleteRecursively() } }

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
        if (!oficial(url)) { falla = SOLO_OFICIAL; listo(false); return }
        porQueNo(c)?.let { falla = it; listo(false); return }
        if (!hayInternet(c)) { falla = Fallas.SIN_INTERNET; listo(false); return }
        falla = ""; pct = 0; sigue = true
        Thread {
            val z = File(c.cacheDir, "$id.zip"); val nueva = File(casa(c), "$id.nueva")
            val bien = try { revisarFirma(); if (sigue) bajar(z); if (sigue) abrir(c, z, nueva); sigue }
                catch (e: Exception) { Log.w("ULTRON", "$id: ${e.javaClass.simpleName} ${e.message}"); if (sigue) falla = (e as? NoEntra)?.dice ?: INCOMPLETO; false }
            z.delete(); nueva.deleteRecursively()
            Skills.main.post { pct = -1; sigue = false; listo(bien) }
        }.start()
    }

    /** Pide [u] y se lo pasa a [usa]. Nunca sigue a otra dirección. */
    private fun pedir(u: String, usa: (HttpURLConnection) -> Unit) {
        if (!oficial(u)) throw NoEntra(SOLO_OFICIAL)
        val c = URL(u).openConnection() as HttpURLConnection
        conexion = c
        try {
            c.connectTimeout = 20_000; c.readTimeout = 30_000; c.instanceFollowRedirects = false
            c.setRequestProperty("Accept-Encoding", "identity")
            val r = c.responseCode
            if (r in 300..399) throw NoEntra(SOLO_OFICIAL)
            if (r != 200) throw NoEntra("No se pudo descargar (error $r). Inténtalo otra vez en un rato.")
            usa(c)
        } finally { conexion = null; c.disconnect() }
    }

    /** <id>.firma: "ultron-modulo 1 id version bytes sha256" y abajo la firma de Sergio. Tiene que ser de este módulo, no más vieja, y del mismo zip que espera el APK. */
    private fun revisarFirma() = pedir(url.removeSuffix("zip") + "firma") { c ->
        val b = ByteArray(4096); var n = 0
        c.inputStream.use { i -> while (n < b.size) { val x = i.read(b, n, b.size - n); if (x < 0) break; n += x } }
        if (n < c.contentLengthLong && n < b.size) throw NoEntra(INCOMPLETO)
        val l = String(b, 0, n, Charsets.UTF_8).trimEnd().split("\n")
        val firma = try { Base64.getDecoder().decode(l.getOrElse(1) { "" }) } catch (_: IllegalArgumentException) { ByteArray(0) }
        val x = l[0].split(" ")
        if (l.size != 2 || !Firma.valida(l[0].toByteArray(), firma) || x.size != 6 || x[0] != "ultron-modulo" || x[1] != "1" || x[2] != id || (x[3].toIntOrNull() ?: 0) < version || x[4] != bytes.toString() || x[5] != sha256) throw NoEntra(MODIFICADO)
    }

    private fun bajar(z: File) = pedir(url) { c ->
        // Si ya de entrada dice que pesa otra cosa, no es el nuestro
        if (c.contentLengthLong >= 0 && c.contentLengthLong != bytes) throw NoEntra(MODIFICADO)
        val d = MessageDigest.getInstance("SHA-256")
        var van = 0L
        z.outputStream().use { o -> c.inputStream.use { i ->
            val b = ByteArray(64 * 1024)
            while (sigue) {
                val n = i.read(b); if (n < 0) break
                van += n; if (van > bytes) break
                d.update(b, 0, n); o.write(b, 0, n); pct = (van * 100 / bytes).toInt().coerceIn(0, 99)
            }
        } }
        if (sigue && van < bytes) throw NoEntra(INCOMPLETO)
        if (sigue && (van > bytes || Firma.hex(d.digest()) != sha256)) throw NoEntra(MODIFICADO)
    }

    /** Lo abre aparte y hasta el final lo cambia por el de antes: si algo falla, el de antes sigue */
    private fun abrir(ctx: Context, z: File, nueva: File) = try {
        nueva.deleteRecursively(); nueva.mkdirs()
        val raiz = nueva.canonicalPath + File.separator
        val l = StringBuilder(sha256)
        ZipInputStream(z.inputStream().buffered()).use { i ->
            while (true) {
                val e = i.nextEntry ?: break
                val f = File(nueva, e.name).canonicalFile
                if (!f.path.startsWith(raiz)) throw IOException("ruta rara")
                if (e.isDirectory) f.mkdirs() else { f.parentFile?.mkdirs(); f.outputStream().use { o -> i.copyTo(o) }; l.append("\n${huella(f)} ${f.path.removePrefix(raiz)}") }
            }
        }
        File(nueva, "version.txt").writeText(l.toString())
        val vieja = File(casa(ctx), "$id.vieja")
        synchronized(this) {
            vieja.deleteRecursively(); carpeta(ctx).renameTo(vieja); huellas = null
            if (!nueva.renameTo(carpeta(ctx))) { vieja.renameTo(carpeta(ctx)); throw IOException("no se pudo cambiar") }
        }
        vieja.deleteRecursively(); Unit
    } catch (e: IOException) { Log.w("ULTRON", "$id: ${e.message}"); throw NoEntra("No se pudo guardar. Intenta de nuevo.") }
}
