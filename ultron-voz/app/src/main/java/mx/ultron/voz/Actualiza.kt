package mx.ultron.voz

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import android.widget.Toast
import java.net.HttpURLConnection
import java.net.URL

/**
 * ¿Hay ULTRON nuevo? Una vez al día lee la primera parte de la página de descarga, donde viene la versión. Nunca actualiza solo: pregunta, y el APK lo baja tu navegador.
 * ULTRON Prueba no busca: lo publicado es la app normal.
 * Solo ofrece el de las dos direcciones oficiales. Android solo lo instala encima si trae la misma firma: un APK de otro no entra.
 */
object Actualiza {
    /** La copia de la carpeta de Netlify que está en GitHub. Sirve mientras no se sabe el link de Netlify; cuando ya se sabe, esta misma página lo dice y ULTRON lo guarda. */
    @JvmField var GITHUB = "https://raw.githubusercontent.com/segio102/Ejercicio/claude/beautiful-clarke-v3lkiw/ultron-descarga"
    class Nueva(val codigo: Long, val version: String, val bytes: Long, val link: String)

    private val DATOS = Regex("<meta name=\"ultron\" content=\"(\\d{1,6})\\|([\\d.]{1,12})\\|(\\d{1,12})\\|([a-z0-9.:/-]*)\">")
    private val NETLIFY = Regex("https://[a-z0-9-]+\\.netlify\\.app")
    /** El Netlify de Sergio, o "" si todavía no se sabe */
    private val sitio get() = Ajustes.sitio.takeIf { it.matches(NETLIFY) } ?: ""
    private fun oficial(link: String) = link == "$GITHUB/ultron.apk" || sitio.isNotEmpty() && link == "$sitio/ultron.apk"
    /** Dónde está el original. Sin Netlify va directo al APK: GitHub no enseña la página, solo su código. */
    val pagina get() = sitio.ifEmpty { "$GITHUB/ultron.apk" }
    private const val DIA = 24 * 3600_000L

    private fun yo(ctx: Context) = ctx.packageManager.getPackageInfo(ctx.packageName, 0).let { if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong() }
    fun version(ctx: Context): String = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
    /** De Play Store se actualiza por Play Store */
    private fun dePlay(ctx: Context) = try { (if (Build.VERSION.SDK_INT >= 30) ctx.packageManager.getInstallSourceInfo(ctx.packageName).installingPackageName else @Suppress("DEPRECATION") ctx.packageManager.getInstallerPackageName(ctx.packageName)) == "com.android.vending" } catch (_: Exception) { false }

    /** La que está publicada, o null si no se pudo leer. Fuera del hilo principal. */
    private fun publicada(): Nueva? {
        for (base in listOf(sitio, GITHUB).filter { it.isNotEmpty() }.distinct()) try {
            val c = URL("$base/index.html").openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 10_000; c.readTimeout = 10_000; c.instanceFollowRedirects = false
                if (c.responseCode != 200) continue
                val b = ByteArray(4096); var n = 0
                c.inputStream.use { i -> while (n < b.size) { val x = i.read(b, n, b.size - n); if (x < 0) break; n += x } }
                val m = DATOS.find(String(b, 0, n, Charsets.UTF_8)) ?: continue
                val (codigo, version, bytes, nuevo) = m.destructured
                if (base == GITHUB && nuevo.matches(NETLIFY)) Ajustes.sitio = nuevo      // solo GitHub dice cuál es el Netlify
                return Nueva(codigo.toLong(), version, bytes.toLong(), "$base/ultron.apk")
            } finally { c.disconnect() }
        } catch (e: Exception) { Log.i("ULTRON", "actualización: ${e.javaClass.simpleName}") }
        return null
    }

    /** Contesta en el hilo principal: (se pudo revisar, la nueva o null si ya tienes la última) */
    fun buscar(ctx: Context, listo: (Boolean, Nueva?) -> Unit) {
        if (Ajustes.esPrueba) { listo(true, null); return }
        val c = ctx.applicationContext
        Skills.hilo.execute {
            val x = publicada()
            Skills.main.post {
                val n = x?.takeIf { it.codigo > yo(c) }
                if (x != null && n == null) Ajustes.revisado = System.currentTimeMillis()      // si hay nueva, cuenta hasta que la viste
                listo(x != null, n)
            }
        }
    }

    /** Al abrir ULTRON, una vez al día y sin estorbar */
    fun alAbrir(a: Activity) {
        if (Ajustes.esPrueba || !Ajustes.modulosVistos || !Ajustes.manualVisto || Ajustes.bloqueado || System.currentTimeMillis() - Ajustes.revisado < DIA || !hayInternet(a) || dePlay(a)) return
        // Si están platicando, el aviso espera a que terminen
        fun sale(n: Nueva) { if (!a.isFinishing && !a.isDestroyed && Sistema.appVisible) { if (Platica.activa) Skills.main.postDelayed({ sale(n) }, 3000) else preguntar(a, n) } }
        buscar(a) { _, n -> if (n != null) sale(n) }
    }

    /** Lo abre tu navegador */
    fun abrir(a: Activity, link: String) { try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) } catch (_: ActivityNotFoundException) { Toast.makeText(a, "No encontré tu navegador.", Toast.LENGTH_LONG).show() } }

    fun preguntar(a: Activity, n: Nueva) {
        if (!oficial(n.link)) return
        Ajustes.revisado = System.currentTimeMillis()
        AlertDialog.Builder(a).setTitle("Hay Ultron nuevo, ¿lo descargas?").setMessage("Versión ${n.version} · %.1f MB. Se instala encima y no se borra nada.".format(java.util.Locale.US, n.bytes / 1e6))
            .setPositiveButton("Descargar") { _, _ -> abrir(a, n.link) }.setNegativeButton("Ahora no", null).show()
    }
}
