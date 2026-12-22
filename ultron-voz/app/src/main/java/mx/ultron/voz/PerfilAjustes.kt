package mx.ultron.voz

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.provider.MediaStore
import android.view.View
import android.widget.Button
import android.widget.Toast

/** Ajustes > PERFIL: la foto de ULTRON y [Cambiar foto] desde tu galería */
class PerfilAjustes(private val a: Activity) {
    companion object { const val PEDIR_FOTO = 41 }

    private val avatar = a.findViewById<AvatarView>(R.id.avatarPerfil)
    private val original = a.findViewById<Button>(R.id.btnFotoOriginal)

    init {
        a.findViewById<Button>(R.id.btnCambiarFoto).setOnClickListener { abrirGaleria() }
        original.setOnClickListener { FotoUltron.original(a); pintar() }
        pintar()
    }

    private fun pintar() {
        avatar.refrescar()
        original.visibility = if (FotoUltron.esPropia(a)) View.VISIBLE else View.GONE
    }

    /** El selector de fotos de Android: ULTRON solo ve la que escoges, por eso no pide permiso */
    private fun abrirGaleria() {
        val opciones = ArrayList<Intent>()
        if (Build.VERSION.SDK_INT >= 33) opciones.add(Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*"))
        opciones.add(Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI))
        opciones.add(Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE))
        for (i in opciones) try {
            @Suppress("DEPRECATION")
            a.startActivityForResult(i, PEDIR_FOTO)
            return
        } catch (_: ActivityNotFoundException) { }
        aviso("No encontré tu galería.")
    }

    fun escogida(datos: Intent?) {
        val uri = datos?.data ?: return
        val c = a.applicationContext
        Thread {
            val bien = FotoUltron.guardar(c, uri)
            a.runOnUiThread {
                if (bien) FotoUltron.cambio()
                pintar()
                aviso(if (bien) "Foto cambiada" else "No pude abrir esa foto. Escoge otra.")
            }
        }.start()
    }

    private fun aviso(t: String) = Toast.makeText(a, t, Toast.LENGTH_SHORT).show()
}
