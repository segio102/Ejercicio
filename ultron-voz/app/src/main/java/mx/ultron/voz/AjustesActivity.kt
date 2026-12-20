package mx.ultron.voz

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.Voice
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

/** Keys, cerebro, voces, tono, velocidad y contactos. Todo en SharedPreferences. */
class AjustesActivity : Activity() {

    private val cerebros = listOf("auto" to "Automático (Groq → Gemini)", "groq" to "Groq", "gemini" to "Gemini")
    private val vocesGemini = listOf(Voz.CELULAR) + Voz.VOCES_GEMINI
    private var vocesCel: List<Voice> = emptyList()
    private var listoParaProbar = false   // evita hablar con la selección automática al abrir

    private lateinit var spVoz: Spinner

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ajustes.init(this)
        Voz.init(this)
        setContentView(R.layout.activity_ajustes)

        val keyGroq = findViewById<EditText>(R.id.keyGroq)
        val keyGemini = findViewById<EditText>(R.id.keyGemini)
        val estadoKeys = findViewById<TextView>(R.id.estadoKeys)
        val spCerebro = findViewById<Spinner>(R.id.spCerebro)
        spVoz = findViewById(R.id.spVoz)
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
            vocesGemini.map { if (it == Voz.CELULAR) "No usar Gemini: voz del celular" else "Gemini: $it" })
        spVoz.setSelection(maxOf(0, vocesGemini.indexOf(Ajustes.voz)))
        modeloTts.setText(Ajustes.modeloTts)
        contactos.setText(Ajustes.contactosTexto)

        prepararVozCelular()

        fun guardar() {
            // Si dejas la caja vacía, se queda la key que ya estaba
            keyGroq.text.toString().trim().takeIf { it.isNotEmpty() }?.let { Ajustes.keyGroq = it }
            keyGemini.text.toString().trim().takeIf { it.isNotEmpty() }?.let { Ajustes.keyGemini = it }
            keyGroq.setText(""); keyGemini.setText("")
            Ajustes.cerebro = cerebros[spCerebro.selectedItemPosition].first
            Ajustes.voz = vocesGemini[spVoz.selectedItemPosition]
            Ajustes.modeloTts = modeloTts.text.toString()
            Ajustes.contactosTexto = contactos.text.toString()
            pintarKeys()
        }

        findViewById<Button>(R.id.btnGuardar).setOnClickListener {
            guardar(); Toast.makeText(this, "Guardado", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnProbarVoz).setOnClickListener {
            guardar(); Voz.decir("Soy ULTRON.")
        }
        findViewById<Button>(R.id.btnBorrarGroq).setOnClickListener { Ajustes.keyGroq = ""; pintarKeys() }
        findViewById<Button>(R.id.btnBorrarGemini).setOnClickListener { Ajustes.keyGemini = ""; pintarKeys() }
        findViewById<Button>(R.id.btnBorrarChat).setOnClickListener {
            Historial.borrar(); Toast.makeText(this, "Chat borrado", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnMotorVoz).setOnClickListener {
            try {
                startActivity(Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // por si regresas de instalar voces o cambiar el motor
        if (::spVoz.isInitialized) Voz.cuandoListo { llenarVocesCelular() }
    }

    // ================= Voz del celular =================
    private fun prepararVozCelular() {
        val txtTono = findViewById<TextView>(R.id.txtTono)
        val txtVel = findViewById<TextView>(R.id.txtVelocidad)
        val sbTono = findViewById<SeekBar>(R.id.sbTono)
        val sbVel = findViewById<SeekBar>(R.id.sbVelocidad)

        // 0..30 -> 0.5..2.0 en pasos de 0.05
        fun aValor(p: Int) = 0.5f + p * 0.05f
        fun aPaso(v: Float) = Math.round((v - 0.5f) / 0.05f).coerceIn(0, 30)
        fun etiquetas() {
            txtTono.text = String.format(Locale.US, "Tono: %.2f   (0.6 grave tipo ULTRON · 1.4 agudo)", Ajustes.tono)
            txtVel.text = String.format(Locale.US, "Velocidad: %.2f", Ajustes.velocidad)
        }
        sbTono.progress = aPaso(Ajustes.tono)
        sbVel.progress = aPaso(Ajustes.velocidad)
        etiquetas()

        val oyente = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, delUsuario: Boolean) {
                if (!delUsuario) return
                if (sb === sbTono) Ajustes.tono = aValor(p) else Ajustes.velocidad = aValor(p)
                etiquetas()
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) { probarCelular() }
        }
        sbTono.setOnSeekBarChangeListener(oyente)
        sbVel.setOnSeekBarChangeListener(oyente)

        findViewById<Spinner>(R.id.spVozCelular).onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                if (!listoParaProbar || pos !in vocesCel.indices) return
                Ajustes.vozCelular = vocesCel[pos].name      // nombre exacto
                probarCelular()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        findViewById<TextView>(R.id.infoVoces).text = "Cargando voces del celular…"
        Voz.cuandoListo { llenarVocesCelular() }
    }

    private fun llenarVocesCelular() {
        listoParaProbar = false
        val info = findViewById<TextView>(R.id.infoVoces)
        val sp = findViewById<Spinner>(R.id.spVozCelular)
        vocesCel = Voz.vocesEspanol()
        val x = vocesCel.size
        info.text = when {
            x == 0 -> "Tu cel no tiene voces en español. Instala Google Speech Services."
            x <= 2 -> "Tu cel solo tiene $x voces, instala Google Speech Services"
            else -> "Tu cel tiene $x voces en español."
        }
        info.setTextColor(if (x <= 2) 0xFFFF5555.toInt() else 0xFFBBBBBB.toInt())
        sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, vocesCel.map { etiqueta(it) })
        val actual = vocesCel.indexOfFirst { it.name == Ajustes.vozCelular }
        if (actual >= 0) sp.setSelection(actual, false)
        sp.post { listoParaProbar = true }
    }

    private fun etiqueta(v: Voice): String {
        val pais = v.locale.getDisplayCountry(Locale("es")).ifEmpty { v.locale.toString() }
        val extras = mutableListOf<String>()
        if (v.isNetworkConnectionRequired) extras.add("internet")
        if (v.features?.contains("notInstalled") == true) extras.add("no instalada")
        return v.name + " · " + pais + if (extras.isEmpty()) "" else " (" + extras.joinToString(", ") + ")"
    }

    /** Usa la voz del celular y dice "Soy ULTRON" para escuchar el cambio */
    private fun probarCelular() {
        if (Ajustes.voz != Voz.CELULAR) {
            Ajustes.voz = Voz.CELULAR             // si estaba Gemini, no oirías el cambio
            spVoz.setSelection(0)
        }
        Voz.probarCelular("Soy ULTRON.")
    }
}
