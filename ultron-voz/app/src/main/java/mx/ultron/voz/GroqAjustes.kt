package mx.ultron.voz

import android.app.Activity
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Ajustes > Cerebro Turbo Groq: tu key (cifrada), probarla, borrarla y prender o apagar el turbo */
class GroqAjustes(private val a: Activity) {
    private val campo = a.findViewById<EditText>(R.id.keyGroq)
    private val ojito = a.findViewById<Button>(R.id.btnVerGroq)
    private val estado = a.findViewById<TextView>(R.id.estadoGroq)
    private val prueba = a.findViewById<TextView>(R.id.pruebaGroq)
    private val turbo = a.findViewById<Switch>(R.id.swGroq)

    init {
        campo.isSaveEnabled = false      // Android no guarda copia de lo que escribes aquí
        ver(false)
        ojito.setOnClickListener { ver(campo.transformationMethod is PasswordTransformationMethod) }
        a.findViewById<Button>(R.id.btnGuardarGroq).setOnClickListener {
            val falla = GroqTurbo.guardar(campo.text.toString())
            if (falla == null) { campo.setText(""); ver(false) }
            probado("")
            aviso(falla ?: "Key guardada")
            pintar()
        }
        val probar = a.findViewById<Button>(R.id.btnProbarGroq)
        probar.setOnClickListener {
            if (campo.text.isNotBlank()) { probado("Primero pícale a Guardar Key."); return@setOnClickListener }
            probar.isEnabled = false
            probado("Probando…")
            GroqTurbo.probar { probar.isEnabled = true; probado(it); pintar() }
        }
        a.findViewById<Button>(R.id.btnBorrarGroq).setOnClickListener {
            campo.setText(""); GroqTurbo.borrar(); probado(""); aviso("Key borrada"); pintar()
        }
        turbo.setOnCheckedChangeListener { _, on ->
            if (on == Ajustes.groqActivo) return@setOnCheckedChangeListener
            if (on && GroqTurbo.key.isEmpty()) { turbo.isChecked = false; aviso("Primero guarda tu key de Groq."); return@setOnCheckedChangeListener }
            if (on) Cerebro.usarGroq(a) else Cerebro.usarLocal(a)
            pintar()
        }
        pintar()
    }

    private fun aviso(t: String) = Toast.makeText(a, t, Toast.LENGTH_LONG).show()
    private fun probado(t: String) { prueba.text = t; prueba.visibility = if (t.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE }

    private fun ver(si: Boolean) {
        campo.transformationMethod = if (si) HideReturnsTransformationMethod.getInstance() else PasswordTransformationMethod.getInstance()
        campo.setSelection(campo.text.length)
        ojito.text = if (si) "🙈" else "👁"
        ojito.contentDescription = if (si) "Ocultar key" else "Ver key"
    }

    /** También cada segundo: lo pudiste cambiar con la voz, o se fue el internet */
    fun pintar() {
        val k = GroqTurbo.key
        if (turbo.isChecked != Ajustes.groqActivo) turbo.isChecked = Ajustes.groqActivo
        estado.text = if (k.isEmpty()) "✗ sin key" else "✓ key guardada (…${k.takeLast(4)}) · " + when {
            !Ajustes.groqActivo -> "turbo apagado"
            GroqTurbo.activo(a) -> "turbo prendido"
            else -> "turbo en pausa: ${GroqTurbo.porQueNo(a)}"
        }
    }
}
