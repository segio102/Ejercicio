package mx.ultron.voz

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

/** Ajustes: KEYS, VOZ DE ULTRON (Gojo con Fish o Gemini), PERMISOS y contactos. Todo en SharedPreferences. */
class AjustesActivity : Activity() {

    private val generos = listOf("m" to "Masculino", "f" to "Femenino")
    private lateinit var spVoz: Spinner

    /** Una fila del selector de voz: Gojo (Fish) o una voz de Gemini */
    private class Opcion(val texto: String, val gemini: VozGemini? = null) {
        override fun toString() = texto
    }
    private var opciones: List<Opcion> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ajustes.init(this)
        setContentView(R.layout.activity_ajustes)

        // ===== KEYS =====
        val keyGroq = findViewById<EditText>(R.id.keyGroq)
        val keyGemini = findViewById<EditText>(R.id.keyGemini)
        val keyFish = findViewById<EditText>(R.id.keyFish)
        val estadoGroq = findViewById<TextView>(R.id.estadoGroq)
        val estadoGemini = findViewById<TextView>(R.id.estadoGemini)
        val estadoFish = findViewById<TextView>(R.id.estadoFish)
        fun e(k: String) = if (k.isEmpty()) "✗ sin key" else "✓ guardada (…${k.takeLast(4)})"
        fun pintarKeys() {
            estadoGroq.text = "Groq: ${e(Ajustes.keyGroq)}"
            estadoGemini.text = "Gemini: ${e(Ajustes.keyGemini)}"
            estadoFish.text = "Fish Audio: ${e(Ajustes.keyFish)}"
        }
        pintarKeys()
        findViewById<Button>(R.id.btnGuardarKeys).setOnClickListener {
            // Campo vacío = no cambiar esa key
            keyGroq.text.toString().trim().takeIf { it.isNotEmpty() }?.let { Ajustes.keyGroq = it }
            keyGemini.text.toString().trim().takeIf { it.isNotEmpty() }?.let { Ajustes.keyGemini = it }
            keyFish.text.toString().trim().takeIf { it.isNotEmpty() }?.let { Ajustes.keyFish = it }
            keyGroq.setText(""); keyGemini.setText(""); keyFish.setText("")
            pintarKeys()
            Toast.makeText(this, "Keys guardadas", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnBorrarGroq).setOnClickListener { Ajustes.keyGroq = ""; pintarKeys() }
        findViewById<Button>(R.id.btnBorrarGemini).setOnClickListener { Ajustes.keyGemini = ""; pintarKeys() }
        findViewById<Button>(R.id.btnBorrarFish).setOnClickListener { Ajustes.keyFish = ""; pintarKeys() }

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
            Ajustes.voz = Voz.voces(g).first().nombre      // la primera de Gemini de ese género (Gojo sigue si lo usas)
            llenarVoces()
        }
        spVoz.onItemSelectedListener = alElegir { pos -> elegirOpcion(pos) }
        findViewById<Button>(R.id.btnProbarVoz).setOnClickListener { Voz.decir(A_SUS_ORDENES) }

        // Código de voz Fish: vacío = Gojo. Al cambiarlo se borra la caché del anterior.
        val codigo = findViewById<EditText>(R.id.codigoFish)
        if (Ajustes.codigoFish != FISH_CODIGO_DEFAULT) codigo.setText(Ajustes.codigoFish)
        findViewById<Button>(R.id.btnGuardarCodigo).setOnClickListener {
            val nuevo = codigo.text.toString().trim().ifEmpty { FISH_CODIGO_DEFAULT }
            val anterior = Ajustes.codigoFish
            if (nuevo != anterior) { Voz.borrarCacheFish(anterior); Ajustes.codigoFish = nuevo }
            Toast.makeText(this, if (nuevo == FISH_CODIGO_DEFAULT) "Voz Fish: Gojo" else "Código de voz guardado", Toast.LENGTH_SHORT).show()
        }

        // ===== PERMISOS =====
        findViewById<Button>(R.id.btnAccesibilidad).setOnClickListener {
            abrirPantalla(Intent(Settings.ACTION_ACCESSIBILITY_DETAILS_SETTINGS)
                .putExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName(this, UltronService::class.java).flattenToString()),
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<Button>(R.id.btnNotis).setOnClickListener {
            abrirPantalla(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(this, NotisService::class.java).flattenToString()),
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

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

    override fun onResume() {
        super.onResume()
        pintarPermisos()
    }

    // ================= Selector de voz =================
    /** 1) Gojo (Fish), por defecto. 2) Las voces de Gemini del género elegido. */
    private fun llenarVoces() {
        val l = ArrayList<Opcion>()
        l.add(Opcion("Gojo (Fish)"))
        for (v in Voz.voces(Ajustes.genero)) l.add(Opcion("${v.nombre} (${v.estilo})", gemini = v))
        opciones = l
        spVoz.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, l)
        var i = if (Ajustes.usarFish) 0 else l.indexOfFirst { it.gemini?.nombre == Ajustes.voz }
        if (i < 0) { Ajustes.voz = Voz.voces(Ajustes.genero).first().nombre; i = 1 }
        spVoz.setSelection(i, false)
    }

    private fun elegirOpcion(pos: Int) {
        val o = opciones.getOrNull(pos) ?: return
        if (o.gemini == null) {
            Ajustes.usarFish = true
            if (Ajustes.keyFish.isEmpty()) aviso("No hay key de Fish Audio. Mientras no la pongas, uso la voz de Gemini (${Ajustes.voz}).")
        } else { Ajustes.usarFish = false; Ajustes.voz = o.gemini.nombre }
    }

    // ================= Permisos =================
    private fun pintarPermisos() {
        val acc = (Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "")
            .contains("$packageName/")
        val notis = NotisService.activo(this)
        findViewById<TextView>(R.id.estadoPermisos).text =
            "Accesibilidad: ${if (acc) "✓ activa" else "✗ apagada"}\nLectura de notificaciones: ${if (notis) "✓ activa" else "✗ apagada"}"
    }

    private fun abrirPantalla(exacta: Intent, general: Intent) {
        try { startActivity(exacta) } catch (_: Exception) {
            try { startActivity(general) } catch (_: Exception) { aviso("No pude abrir los ajustes del celular.") }
        }
    }

    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun alElegir(f: (Int) -> Unit) = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) { f(pos) }
        override fun onNothingSelected(parent: AdapterView<*>?) {}
    }
}
