package mx.ultron.voz

import android.app.Activity
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.widget.Button
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Ajustes > Skills: prender o apagar Imagen y Video, y las API Keys (cifradas) */
class SkillsAjustes(private val a: Activity) {
    private val campo = a.findViewById<EditText>(R.id.keySkill)
    private val ojito = a.findViewById<Button>(R.id.btnVerSkill)
    private val cuales = a.findViewById<RadioGroup>(R.id.cualesSkill)
    private val donde = a.findViewById<TextView>(R.id.dondeSkill)
    private val estado = a.findViewById<TextView>(R.id.estadoSkillVideo)
    // En video, Runway es la primera de la lista
    private val servicios = SkillVideo.SERVICIOS.sortedBy { it.id == "pollinations" }
    private var cual = servicios.first()

    init {
        a.findViewById<Switch>(R.id.swSkillImagen).apply { isChecked = Ajustes.skillImagen; setOnCheckedChangeListener { _, on -> Ajustes.skillImagen = on } }
        a.findViewById<Switch>(R.id.swSkillVideo).apply { isChecked = Ajustes.skillVideo; setOnCheckedChangeListener { _, on -> Ajustes.skillVideo = on; pintar() } }
        for (s in servicios) cuales.addView(RadioButton(a).apply { tag = s.id; setTextColor(0xFFFFFFFF.toInt()); textSize = 16f; minHeight = (44 * a.resources.displayMetrics.density).toInt(); id = android.view.View.generateViewId() })
        cuales.setOnCheckedChangeListener { g, id -> val t = g.findViewById<RadioButton>(id)?.tag ?: return@setOnCheckedChangeListener; cual = servicios.first { it.id == t }; pintar() }
        campo.isSaveEnabled = false      // Android no guarda copia de lo que escribes aquí
        ver(false)
        ojito.setOnClickListener { ver(campo.transformationMethod is PasswordTransformationMethod) }
        a.findViewById<Button>(R.id.btnGuardarSkill).setOnClickListener {
            val k = campo.text.toString().trim()
            // Si la key se ve que es de otro servicio, se guarda donde va
            val suyo = servicios.firstOrNull { it.esMia(k) == true } ?: cual
            if (k.isNotEmpty() && suyo.esMia(k) == false) { aviso("Esa no parece una key de ${suyo.nombre}. Revisa cuál escogiste."); return@setOnClickListener }
            val falla = Llaves.guardar(suyo.id, k)
            if (falla == null) { campo.setText(""); ver(false); marcar(suyo) }
            aviso(falla ?: "Key de ${suyo.nombre} guardada")
        }
        a.findViewById<Button>(R.id.btnBorrarSkill).setOnClickListener { campo.setText(""); Llaves.borrar(cual.id); aviso("Key de ${cual.nombre} borrada"); pintar() }
        marcar(servicios.firstOrNull { Llaves.de(it.id).isNotEmpty() } ?: cual)
    }

    private fun marcar(s: ServicioVideo) { cual = s; cuales.check(cuales.findViewWithTag<RadioButton>(s.id).id); pintar() }
    private fun aviso(t: String) = Toast.makeText(a, t, Toast.LENGTH_LONG).show()

    private fun ver(si: Boolean) {
        campo.transformationMethod = if (si) HideReturnsTransformationMethod.getInstance() else PasswordTransformationMethod.getInstance()
        campo.setSelection(campo.text.length)
        ojito.text = if (si) "🙈" else "👁"
        ojito.contentDescription = if (si) "Ocultar key" else "Ver key"
    }

    private fun pintar() {
        for (s in servicios) { val k = Llaves.de(s.id); cuales.findViewWithTag<RadioButton>(s.id).text = s.nombre + if (k.isEmpty()) "" else "  ✓ guardada (…${k.takeLast(4)})" }
        donde.text = "Tu key de ${cual.nombre} se saca en ${cual.donde}"
        val con = SkillVideo.conKey()
        estado.text = when {
            !Ajustes.skillVideo -> "✗ apagada"
            con.isEmpty() -> "✗ le falta una API Key"
            else -> "✓ lista con " + con.joinToString(", ") { it.nombre }
        }
    }
}
