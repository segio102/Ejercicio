package mx.ultron.voz

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

/** Ajustes: KEYS, VOZ DE ULTRON (Gemini) y contactos. Todo en SharedPreferences. */
class AjustesActivity : Activity() {

    private val generos = listOf("m" to "Masculino", "f" to "Femenino")
    private var vocesGenero: List<VozGemini> = emptyList()
    private lateinit var spVoz: Spinner

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ajustes.init(this)
        setContentView(R.layout.activity_ajustes)

        // ===== KEYS =====
        val keyGroq = findViewById<EditText>(R.id.keyGroq)
        val keyGemini = findViewById<EditText>(R.id.keyGemini)
        val estadoGroq = findViewById<TextView>(R.id.estadoGroq)
        val estadoGemini = findViewById<TextView>(R.id.estadoGemini)
        fun e(k: String) = if (k.isEmpty()) "✗ sin key" else "✓ guardada (…${k.takeLast(4)})"
        fun pintarKeys() {
            estadoGroq.text = "Groq: ${e(Ajustes.keyGroq)}"
            estadoGemini.text = "Gemini: ${e(Ajustes.keyGemini)}"
        }
        pintarKeys()
        findViewById<Button>(R.id.btnGuardarKeys).setOnClickListener {
            // Campo vacío = no cambiar esa key
            keyGroq.text.toString().trim().takeIf { it.isNotEmpty() }?.let { Ajustes.keyGroq = it }
            keyGemini.text.toString().trim().takeIf { it.isNotEmpty() }?.let { Ajustes.keyGemini = it }
            keyGroq.setText(""); keyGemini.setText("")
            pintarKeys()
            Toast.makeText(this, "Keys guardadas", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnBorrarGroq).setOnClickListener { Ajustes.keyGroq = ""; pintarKeys() }
        findViewById<Button>(R.id.btnBorrarGemini).setOnClickListener { Ajustes.keyGemini = ""; pintarKeys() }

        // ===== VOZ DE ULTRON =====
        val spGenero = findViewById<Spinner>(R.id.spGenero)
        spVoz = findViewById(R.id.spVoz)
        spGenero.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, generos.map { it.second })
        spGenero.setSelection(maxOf(0, generos.indexOfFirst { it.first == Ajustes.genero }), false)
        llenarVoces()

        spGenero.onItemSelectedListener = alElegir { pos ->
            val g = generos[pos].first
            if (g == Ajustes.genero) return@alElegir
            Ajustes.genero = g
            Ajustes.voz = Voz.voces(g).first().nombre      // al cambiar género se elige la primera
            llenarVoces()
        }
        spVoz.onItemSelectedListener = alElegir { pos ->
            if (pos in vocesGenero.indices) Ajustes.voz = vocesGenero[pos].nombre
        }
        findViewById<Button>(R.id.btnProbarVoz).setOnClickListener { Voz.decir("Soy ULTRON, a tus órdenes.") }

        // ===== CONTACTOS =====
        val contactos = findViewById<EditText>(R.id.contactos)
        contactos.setText(Ajustes.contactosTexto)
        findViewById<Button>(R.id.btnGuardarContactos).setOnClickListener {
            Ajustes.contactosTexto = contactos.text.toString()
            Toast.makeText(this, "Contactos guardados", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnBorrarChat).setOnClickListener {
            Historial.borrar(); Toast.makeText(this, "Chat borrado", Toast.LENGTH_SHORT).show()
        }
    }

    /** Solo las voces del género elegido, con su estilo entre paréntesis */
    private fun llenarVoces() {
        vocesGenero = Voz.voces(Ajustes.genero)
        spVoz.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            vocesGenero.map { "${it.nombre} (${it.estilo})" })
        val i = vocesGenero.indexOfFirst { it.nombre == Ajustes.voz }
        if (i < 0) Ajustes.voz = vocesGenero.first().nombre
        spVoz.setSelection(maxOf(0, i), false)
    }

    private fun alElegir(f: (Int) -> Unit) = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) { f(pos) }
        override fun onNothingSelected(parent: AdapterView<*>?) {}
    }
}
