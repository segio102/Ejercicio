package mx.ultron.voz

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Locale

/** Tu diario: ver, editar, borrar y sacarlo a un .txt donde tú digas. No sale de tu cel. */
class DiarioActivity : Activity() {
    private lateinit var caja: LinearLayout
    private val dp by lazy { resources.displayMetrics.density }
    private fun px(n: Int) = (n * dp).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ajustes.init(this)
        caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(16), px(16), px(16), px(28)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.BLACK); isFillViewport = true; addView(caja, MATCH_PARENT, WRAP_CONTENT) })
    }
    override fun onResume() { super.onResume(); Sistema.appVisible = true; pintar() }
    override fun onPause() { Sistema.appVisible = false; super.onPause() }

    private fun texto(t: String, tam: Float, color: String, en: LinearLayout = caja, fuerte: Boolean = false) = en.addView(TextView(this).apply {
        text = t; textSize = tam; setTextColor(Color.parseColor(color)); if (fuerte) setTypeface(null, Typeface.BOLD); setPadding(0, px(8), 0, 0)
    }, MATCH_PARENT, WRAP_CONTENT)
    private fun boton(t: String, en: LinearLayout, ancho: LinearLayout.LayoutParams, al: () -> Unit) = en.addView(Button(this).apply {
        text = t; isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE)
        backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#330000")); setOnClickListener { al() }
    }, ancho)
    private fun di(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun pintar() {
        caja.removeAllViews()
        val l = Notas.todas()
        texto("DIARIO Y NOTAS", 24f, "#FF2A2A", fuerte = true)
        texto(if (Notas.ilegibles) Notas.NO_LEO else if (l.isEmpty()) "Todavía no hay nada. Dile a Ultron: anota que hoy entrené pierna." else "Solo están en tu cel. Dile a Ultron: anota que… o ¿qué anoté hoy?", 15f, "#BBBBBB")
        if (l.isNotEmpty()) boton("Guardar en un archivo .txt", caja, LinearLayout.LayoutParams(MATCH_PARENT, px(56)).apply { topMargin = px(12) }) { exportar() }
        var dia = ""
        for (n in l) {
            val d = Notas.decirDia(n.fecha)
            if (d != dia) { dia = d; texto(d, 18f, "#FF2A2A", fuerte = true) }
            val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundResource(R.drawable.tarjeta); setPadding(px(16), px(8), px(16), px(12)) }
            caja.addView(c, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(10) })
            texto(SimpleDateFormat("HH:mm", Locale.US).format(n.fecha), 14f, "#AAAAAA", c)
            texto(n.texto, 17f, "#FFFFFF", c)
            val f = LinearLayout(this); c.addView(f, MATCH_PARENT, WRAP_CONTENT)
            fun mitad() = LinearLayout.LayoutParams(0, px(52), 1f).apply { topMargin = px(8) }
            boton("Editar", f, mitad()) { editar(n) }
            boton("Borrar", f, mitad()) { borrar(n) }
        }
    }

    private fun editar(n: Notas.Nota) {
        val e = EditText(this).apply { setText(n.texto); setSelection(text.length) }
        AlertDialog.Builder(this).setTitle("Editar nota").setView(e).setNegativeButton("Cancelar", null).setPositiveButton("Guardar") { _, _ ->
            val t = e.text.toString()
            when {
                t.isBlank() -> di("La nota quedó vacía: no se cambió. Para quitarla usa Borrar.")
                !Notas.editar(n.id, t) -> di(NO_GUARDO)
            }
            pintar()
        }.show()
    }

    private fun borrar(n: Notas.Nota) {
        AlertDialog.Builder(this).setTitle("¿Borro esta nota?").setMessage(recorte(n.texto, 200) + "\n\nYa no se puede recuperar.")
            .setNegativeButton("Cancelar", null).setPositiveButton("Borrar") { _, _ -> if (!Notas.borrar(n.id)) di(NO_BORRO); pintar() }.show()
    }

    private fun exportar() {
        try {
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain")
                .putExtra(Intent.EXTRA_TITLE, "diario-ultron-${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(System.currentTimeMillis())}.txt"), ARCHIVO)
        } catch (_: Exception) { di("Tu cel no me dejó escoger dónde guardar el archivo.") }
    }

    override fun onActivityResult(cual: Int, res: Int, i: Intent?) {
        super.onActivityResult(cual, res, i)
        val u = i?.data
        if (cual != ARCHIVO || res != RESULT_OK || u == null) return
        if (Notas.ilegibles) { di(Notas.NO_LEO); return }
        di(try {
            contentResolver.openOutputStream(u, "wt")!!.use { it.write(Notas.enTexto().toByteArray()) }
            "Tu diario quedó guardado en el archivo."
        } catch (_: Exception) { "No pude guardar el archivo. Escoge otro lugar o revisa que haya espacio." })
    }

    companion object {
        private const val ARCHIVO = 41
        const val NO_GUARDO = "No pude guardar la nota. Revisa que tu cel tenga espacio."
        const val NO_BORRO = "No pude borrar la nota. Sigue guardada."
    }
}
