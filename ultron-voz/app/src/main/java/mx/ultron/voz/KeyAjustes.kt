package mx.ultron.voz

import android.app.Activity
import android.text.method.HideReturnsTransformationMethod
import android.text.method.PasswordTransformationMethod
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

/** Ajustes > Keys: la de Gemini y la de Tavily. Pegar, cambiar, probar y borrar. La de Groq está en GroqAjustes, con su interruptor. */
class KeyAjustes(private val a: Activity, private val caja: ViewGroup, private val id: String, private val nombre: String, titulo: String, para: String, pista: String, probarla: () -> String) {
    private val campo: EditText
    private val ojito: Button
    private val estado: TextView
    private val prueba: TextView

    init {
        a.layoutInflater.inflate(R.layout.bloque_key, caja, true)
        campo = caja.findViewById(R.id.campoKey); ojito = caja.findViewById(R.id.btnVerKey)
        estado = caja.findViewById(R.id.estadoKey); prueba = caja.findViewById(R.id.pruebaKey)
        caja.findViewById<TextView>(R.id.tituloKey).text = titulo
        caja.findViewById<TextView>(R.id.paraKey).text = para
        campo.hint = pista
        campo.contentDescription = "Tu key de $nombre"
        campo.isSaveEnabled = false      // Android no guarda copia de lo que escribes aquí
        ver(false)
        ojito.setOnClickListener { ver(campo.transformationMethod is PasswordTransformationMethod) }
        caja.findViewById<Button>(R.id.btnGuardarKey).setOnClickListener {
            val falla = Llaves.deOtro(campo.text.toString(), nombre) ?: Llaves.guardar(id, campo.text.toString())
            if (falla == null) { campo.setText(""); ver(false) }
            probado("")
            aviso(falla ?: "Key de $nombre guardada")
            pintar()
        }
        val probar = caja.findViewById<Button>(R.id.btnProbarKey)
        probar.text = "Probar $nombre"
        probar.setOnClickListener {
            if (campo.text.isNotBlank()) { probado("Primero pícale a Guardar Key."); return@setOnClickListener }
            if (Llaves.de(id).isEmpty()) { probado("Primero guarda tu key."); return@setOnClickListener }
            if (!hayInternet()) { probado("No hay internet para probar."); return@setOnClickListener }
            probar.isEnabled = false
            probado("Probando…")
            thread { val r = probarla(); a.runOnUiThread { probar.isEnabled = true; probado(r) } }
        }
        caja.findViewById<Button>(R.id.btnBorrarKey).setOnClickListener { campo.setText(""); Llaves.borrar(id); probado(""); aviso("Key de $nombre borrada"); pintar() }
        pintar()
    }

    private fun aviso(t: String) = Toast.makeText(a, t, Toast.LENGTH_LONG).show()
    private fun probado(t: String) { prueba.text = t; prueba.visibility = if (t.isEmpty()) View.GONE else View.VISIBLE }

    private fun ver(si: Boolean) {
        campo.transformationMethod = if (si) HideReturnsTransformationMethod.getInstance() else PasswordTransformationMethod.getInstance()
        campo.setSelection(campo.text.length)
        ojito.text = if (si) "🙈" else "👁"
        ojito.contentDescription = if (si) "Ocultar key" else "Ver key"
    }

    private fun pintar() { val k = Llaves.de(id); estado.text = if (k.isEmpty()) "✗ sin key" else "✓ key guardada (…${k.takeLast(4)})" }
}
