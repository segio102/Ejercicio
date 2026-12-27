package mx.ultron.voz

import android.Manifest
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings

/**
 * "Android me había cerrado": la escucha estaba prendida y se murió sin que la apagaras.
 * No sale si reiniciaste el cel, actualizaste, la apagaste tú o le diste Forzar detención.
 */
object Regreso {
    const val DICE = "Android me había cerrado. Ya estoy de vuelta."
    const val FALLE = "Me cerré por una falla. Ya estoy de vuelta."

    /** Este arranque del cel, esta instalación, esta vez que se abrió Ultron, y su proceso */
    private fun ahora(c: Context): List<String> = listOf(
        Settings.Global.getInt(c.contentResolver, Settings.Global.BOOT_COUNT, 0),
        try { c.packageManager.getPackageInfo(c.packageName, 0).lastUpdateTime } catch (_: Exception) { 0 },
        Process.getStartElapsedRealtime(), Process.myPid()).map { it.toString() }

    /** La escucha está viva: se apunta una vez por arranque */
    fun anotar(c: Context) {
        if (EscuchaService.instancia == null || !Ajustes.segundoPlano) return
        val x = ahora(c).joinToString("|")
        if (Ajustes.orejaViva != x) Ajustes.orejaViva = x
    }

    /** Al volver, antes de prenderla otra vez. null = no la cerró Android. */
    fun revisar(c: Context): String? {
        val antes = Ajustes.orejaViva.split('|')
        if (antes.size != 4) return null
        val ya = ahora(c)
        if (antes == ya && EscuchaService.instancia != null) return null      // sigue viva
        Ajustes.orejaViva = ""
        if (!Ajustes.segundoPlano || antes.take(2) != ya.take(2) || c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return null
        return if (antes == ya) DICE else porque(c, antes[3].toIntOrNull() ?: 0)
    }

    /** Android 11+ guarda por qué se cerró */
    private fun porque(c: Context, pid: Int): String? {
        if (Build.VERSION.SDK_INT < 30 || pid == 0) return DICE
        val r = try { c.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(c.packageName, pid, 1).firstOrNull()?.reason } catch (_: Exception) { null }
        return when (r) {
            // Tú: forzar detención, cerrarla desde "apps activas", cambiar de usuario o quitarle un permiso. Y 15 y 16: la tocaron o se actualizó.
            ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED, ApplicationExitInfo.REASON_PERMISSION_CHANGE, 15, 16 -> null
            ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_ANR -> FALLE
            else -> DICE
        }
    }

    fun decir(t: String, c: Context) {
        if (Historial.todos().lastOrNull()?.texto?.startsWith(t) == true) return
        Historial.agregar("assistant", t + if (Sistema.bateriaLibre(c)) "" else " Para que no pase otra vez, toca el puntito de la foto y quítame la restricción de batería.", local = true)
    }
}
