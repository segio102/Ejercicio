package mx.ultron.voz

import android.app.Activity
import android.app.AlertDialog
import android.util.Log
import android.widget.Toast
import java.io.File

/** Versiones de antes dejaban archivos de varios GB que ya no se usan. Se pregunta una vez y, si dices que sí, se borran. */
object Limpieza {
    private const val PESADO = 100_000_000L

    private fun peso(f: File): Long = if (f.isDirectory) f.listFiles()?.sumOf { peso(it) } ?: 0 else f.length()
    /** Lo pesado que hay en las carpetas de ULTRON. Tus imágenes y videos no cuentan. */
    private fun viejos(a: Activity): List<File> = listOfNotNull(a.filesDir, a.noBackupFilesDir, a.getExternalFilesDir(null))
        .flatMap { it.listFiles()?.toList() ?: emptyList() }.filter { it != Skills.carpeta && it != CerebroLocal.carpeta(a) && peso(it) >= PESADO }

    fun alAbrir(a: Activity) {
        // Keys de servicios que ya no existen
        if (!Ajustes.llavesLimpias) {
            Ajustes.llavesLimpias = true
            Skills.hilo.execute { Llaves.soloEstas(listOf(Nvidia.ID, Gemini.ID, Tavily.ID, Cloudflare.CUENTA, Plan.LLAVE, Servidor.PASE) + SkillsAjustes.IDS) }
        }
        if (Ajustes.viejosPreguntado) return
        Skills.hilo.execute {
            val l = try { viejos(a) } catch (e: Exception) { Log.w("ULTRON", "Limpieza", e); return@execute }
            val gb = String.format(java.util.Locale.US, "%.1f", l.sumOf { peso(it) } / 1e9)
            Skills.main.post {
                if (l.isEmpty()) { Ajustes.viejosPreguntado = true; return@post }
                if (a.isFinishing || Ajustes.viejosPreguntado || !Sistema.appVisible) return@post
                Ajustes.viejosPreguntado = true
                AlertDialog.Builder(a).setTitle("Liberar espacio").setMessage("Hay $gb GB de archivos viejos que ULTRON ya no usa. ¿Borrarlos?")
                    .setPositiveButton("Borrar") { _, _ -> Skills.hilo.execute {
                        val bien = l.all { it.deleteRecursively() }
                        Skills.main.post { Toast.makeText(a.applicationContext, if (bien) "Listo. $gb GB libres." else "No se pudo borrar todo. Inténtalo otra vez.", Toast.LENGTH_LONG).show() }
                    } }
                    .setNegativeButton("Ahora no", null).show()
            }
        }
    }
}
