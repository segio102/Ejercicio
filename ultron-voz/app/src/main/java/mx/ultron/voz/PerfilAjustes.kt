package mx.ultron.voz

import android.app.Activity
import android.content.Intent
import android.view.View
import android.widget.Button
import android.widget.Toast

/** Ajustes > PERFIL: la foto de ULTRON y [Cambiar foto] desde tu galería */
class PerfilAjustes(private val a: Activity) {
    companion object { const val PEDIR_FOTO = 41 }

    private val avatar = a.findViewById<AvatarView>(R.id.avatarPerfil)
    private val original = a.findViewById<Button>(R.id.btnFotoOriginal)

    init {
        a.findViewById<Button>(R.id.btnCambiarFoto).setOnClickListener { if (!Galeria.escoger(a, PEDIR_FOTO)) aviso("No encontré tu galería.") }
        original.setOnClickListener { FotoUltron.original(a); pintar() }
        pintar()
    }

    private fun pintar() {
        avatar.refrescar()
        original.visibility = if (FotoUltron.esPropia(a)) View.VISIBLE else View.GONE
    }

    fun escogida(datos: Intent?) {
        val uri = datos?.data ?: return
        val c = a.applicationContext
        Thread {
            val bien = FotoUltron.guardar(c, uri)
            a.runOnUiThread {
                if (bien) FotoUltron.cambio()
                pintar()
                aviso(if (bien) "Foto cambiada" else "No se pudo abrir la foto. Elige otra.")
            }
        }.start()
    }

    private fun aviso(t: String) = Toast.makeText(a, t, Toast.LENGTH_SHORT).show()
}
