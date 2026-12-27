package mx.ultron.voz

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast

const val NOTIFICACIONES = "android.permission.POST_NOTIFICATIONS"

/**
 * Un permiso a la vez, cuando lo picas. Si ya dijiste "no" dos veces, Android ya no pregunta y el botón parecería muerto:
 * entonces abre los permisos de Ultron en Ajustes del cel.
 */
class PideUno(private val a: Activity, private val codigo: Int) {
    private companion object { const val AL_INSTANTE = 500L }
    private var desde = 0L

    fun pedir(vararg p: String) {
        if (p.all { listo(it) }) return
        desde = SystemClock.elapsedRealtime()
        a.requestPermissions(p, codigo)
    }
    private fun listo(p: String) = a.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    /** Va en onRequestPermissionsResult */
    fun resultado(requestCode: Int, permisos: Array<out String>, dio: IntArray) {
        // Lo que se sabe de Notificaciones: que Android ya te preguntó
        if (dio.isNotEmpty() && NOTIFICACIONES in permisos) Ajustes.permisosPedidos = true
        if (requestCode != codigo || dio.isEmpty() || dio.any { it == PackageManager.PERMISSION_GRANTED }) return
        // Android contestó "no" sin enseñarte nada: nadie pica tan rápido. Si tardó, el "no" (o el "atrás") fue tuyo.
        if (SystemClock.elapsedRealtime() - desde > AL_INSTANTE || permisos.any { a.shouldShowRequestPermissionRationale(it) }) return
        try {
            a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.packageName}")))
            Toast.makeText(a, "Android ya no me deja preguntarte. Entra a Permisos y actívalo ahí.", Toast.LENGTH_LONG).show()
        } catch (_: Exception) { Toast.makeText(a, "Actívalo en Ajustes del cel > Apps > ULTRON > Permisos.", Toast.LENGTH_LONG).show() }
    }
}
