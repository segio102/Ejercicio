package mx.ultron.voz

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast

/**
 * Un permiso a la vez, cuando lo picas. Si ya dijiste "no" dos veces, Android ya no pregunta y el botón parecería muerto:
 * entonces abre los permisos de Ultron en Ajustes del cel.
 */
class PideUno(private val a: Activity, private val codigo: Int) {
    private var podia = false

    fun pedir(vararg p: String) {
        if (p.all { listo(it) }) return
        podia = p.any { a.shouldShowRequestPermissionRationale(it) }
        a.requestPermissions(p, codigo)
    }
    private fun listo(p: String) = a.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    /** Va en onRequestPermissionsResult */
    fun resultado(requestCode: Int, permisos: Array<out String>, dio: IntArray) {
        if (requestCode != codigo || dio.isEmpty() || dio.any { it == PackageManager.PERMISSION_GRANTED }) return
        // Antes no podía preguntar y ahora tampoco: Android contestó "no" sin enseñarte nada
        if (podia || permisos.any { a.shouldShowRequestPermissionRationale(it) }) return
        try {
            a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.packageName}")))
            Toast.makeText(a, "Android ya no me deja preguntarte. Entra a Permisos y actívalo ahí.", Toast.LENGTH_LONG).show()
        } catch (_: Exception) { Toast.makeText(a, "Actívalo en Ajustes del cel > Apps > ULTRON > Permisos.", Toast.LENGTH_LONG).show() }
    }
}
