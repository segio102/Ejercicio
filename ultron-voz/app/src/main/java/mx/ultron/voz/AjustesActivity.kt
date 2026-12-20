package mx.ultron.voz

import android.app.Activity
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

/** Keys, cerebro, voz y contactos. Las keys se guardan en SharedPreferences. */
class AjustesActivity : Activity() {

    private val cerebros = listOf("auto" to "Automático (Groq → Gemini)", "groq" to "Groq", "gemini" to "Gemini")
    private val voces = listOf(Voz.CELULAR) + Voz.VOCES_GEMINI

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ajustes.init(this)
        Voz.init(this)
        setContentView(R.layout.activity_ajustes)

        val keyGroq = findViewById<EditText>(R.id.keyGroq)
        val keyGemini = findViewById<EditText>(R.id.keyGemini)
        val estadoKeys = findViewById<TextView>(R.id.estadoKeys)
        val spCerebro = findViewById<Spinner>(R.id.spCerebro)
        val spVoz = findViewById<Spinner>(R.id.spVoz)
        val modeloTts = findViewById<EditText>(R.id.modeloTts)
        val contactos = findViewById<EditText>(R.id.contactos)

        fun pintarKeys() {
            fun e(k: String) = if (k.isEmpty()) "✗ sin key" else "✓ guardada (…${k.takeLast(4)})"
            estadoKeys.text = "Groq: ${e(Ajustes.keyGroq)}\nGemini: ${e(Ajustes.keyGemini)}"
        }
        pintarKeys()

        spCerebro.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, cerebros.map { it.second })
        spCerebro.setSelection(maxOf(0, cerebros.indexOfFirst { it.first == Ajustes.cerebro }))
        spVoz.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            voces.map { if (it == Voz.CELULAR) "Voz del celular (sin internet)" else "Gemini: $it" })
        spVoz.setSelection(maxOf(0, voces.indexOf(Ajustes.voz)))
        modeloTts.setText(Ajustes.modeloTts)
        contactos.setText(Ajustes.contactosTexto)

        fun guardar() {
            // Si dejas la caja vacía, se queda la key que ya estaba
            keyGroq.text.toString().trim().takeIf { it.isNotEmpty() }?.let { Ajustes.keyGroq = it }
            keyGemini.text.toString().trim().takeIf { it.isNotEmpty() }?.let { Ajustes.keyGemini = it }
            keyGroq.setText(""); keyGemini.setText("")
            Ajustes.cerebro = cerebros[spCerebro.selectedItemPosition].first
            Ajustes.voz = voces[spVoz.selectedItemPosition]
            Ajustes.modeloTts = modeloTts.text.toString()
            Ajustes.contactosTexto = contactos.text.toString()
            pintarKeys()
        }

        findViewById<Button>(R.id.btnGuardar).setOnClickListener {
            guardar(); Toast.makeText(this, "Guardado", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnProbarVoz).setOnClickListener {
            guardar(); Voz.decir("Sistemas en línea. Esta es mi nueva voz.")
        }
        findViewById<Button>(R.id.btnBorrarGroq).setOnClickListener { Ajustes.keyGroq = ""; pintarKeys() }
        findViewById<Button>(R.id.btnBorrarGemini).setOnClickListener { Ajustes.keyGemini = ""; pintarKeys() }
        findViewById<Button>(R.id.btnBorrarChat).setOnClickListener {
            Historial.borrar(); Toast.makeText(this, "Chat borrado", Toast.LENGTH_SHORT).show()
        }
    }
}
