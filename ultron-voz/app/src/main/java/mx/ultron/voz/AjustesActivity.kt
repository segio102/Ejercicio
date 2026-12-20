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
        if (::spAvanzado.isInitialized) Voz.cuandoListo { llenarVocesCelular() }
    }

    // ================= Voz del celular: género, perfiles, tono, velocidad =================
    private val generos = listOf("m" to "Masculino", "f" to "Femenino")
    private var perfilesGenero: List<Perfil> = emptyList()
    private var ignorar = false           // cambios hechos por código, no por ti

    private lateinit var spGenero: Spinner
    private lateinit var spPerfil: Spinner
    private lateinit var spAvanzado: Spinner
    private lateinit var sbTono: SeekBar
    private lateinit var sbVel: SeekBar
    private lateinit var txtTono: TextView
    private lateinit var txtVel: TextView
    private lateinit var info: TextView

    // 0..30 -> 0.5..2.0 en pasos de 0.05
    private fun aValor(p: Int) = 0.5f + p * 0.05f
    private fun aPaso(v: Float) = Math.round((v - 0.5f) / 0.05f).coerceIn(0, 30)

    private fun prepararVozCelular() {
        spGenero = findViewById(R.id.spGenero)
        spPerfil = findViewById(R.id.spPerfil)
        spAvanzado = findViewById(R.id.spVozCelular)
        sbTono = findViewById(R.id.sbTono)
        sbVel = findViewById(R.id.sbVelocidad)
        txtTono = findViewById(R.id.txtTono)
        txtVel = findViewById(R.id.txtVelocidad)
        info = findViewById(R.id.infoVoces)

        ignorar = true
        spGenero.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, generos.map { it.second })
        spGenero.setSelection(maxOf(0, generos.indexOfFirst { it.first == Ajustes.genero }), false)
        llenarPerfiles()
        moverBarras()
        spGenero.post { ignorar = false }

        spGenero.onItemSelectedListener = alElegir { pos ->
            if (generos[pos].first == Ajustes.genero) return@alElegir   // misma opción: no hacer nada
            Ajustes.genero = generos[pos].first          // carga perfil/voz/tono/velocidad guardados de ese género
            ignorar = true; llenarPerfiles(); moverBarras(); llenarAvanzado(); spGenero.post { ignorar = false }
            probarCelular()
        }
        spPerfil.onItemSelectedListener = alElegir { pos ->
            if (pos in perfilesGenero.indices && perfilesGenero[pos].nombre != Ajustes.perfil) {
                Perfiles.aplicar(perfilesGenero[pos])
                ignorar = true; moverBarras(); llenarAvanzado(); spPerfil.post { ignorar = false }
                probarCelular()
            }
        }
        spAvanzado.onItemSelectedListener = alElegir { pos ->
            if (pos in vocesCel.indices && vocesCel[pos].name != Ajustes.vozCelular) {
                Ajustes.vozCelular = vocesCel[pos].name     // nombre exacto
                volverPersonalizado()
                probarCelular()
            }
        }
        val oyente = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, delUsuario: Boolean) {
                if (!delUsuario) return
                if (sb === sbTono) Ajustes.tono = aValor(p) else Ajustes.velocidad = aValor(p)
                etiquetas()
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) { volverPersonalizado(); probarCelular() }
        }
        sbTono.setOnSeekBarChangeListener(oyente)
        sbVel.setOnSeekBarChangeListener(oyente)

        info.text = "Cargando voces del celular…"
        Voz.cuandoListo { llenarVocesCelular() }
    }

    private fun alElegir(f: (Int) -> Unit) = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) { if (!ignorar) f(pos) }
        override fun onNothingSelected(parent: AdapterView<*>?) {}
    }

    /** Perfiles del género actual + "Personalizado" al final */
    private fun llenarPerfiles() {
        perfilesGenero = Perfiles.deGenero(Ajustes.genero)
        val nombres = perfilesGenero.map { it.nombre } + Perfiles.PERSONALIZADO
        spPerfil.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, nombres)
        val i = nombres.indexOf(Ajustes.perfil)
        spPerfil.setSelection(if (i >= 0) i else nombres.size - 1, false)
    }

    /** Si mueves algo a mano, el perfil pasa a "Personalizado" */
    private fun volverPersonalizado() {
        if (Ajustes.perfil == Perfiles.PERSONALIZADO) return
        Ajustes.perfil = Perfiles.PERSONALIZADO
        ignorar = true
        spPerfil.setSelection(perfilesGenero.size, false)
        spPerfil.post { ignorar = false }
    }

    private fun moverBarras() {
        sbTono.progress = aPaso(Ajustes.tono)
        sbVel.progress = aPaso(Ajustes.velocidad)
        etiquetas()
    }

    private fun etiquetas() {
        txtTono.text = String.format(Locale.US, "Tono: %.2f   (0.6 grave · 1.4 agudo)", Ajustes.tono)
        txtVel.text = String.format(Locale.US, "Velocidad: %.2f", Ajustes.velocidad)
    }

    private fun llenarVocesCelular() {
        vocesCel = Voz.vocesEspanol()
        ignorar = true
        llenarAvanzado()
        spAvanzado.post { ignorar = false }
        pintarInfo()
    }

    /** Lista completa (Avanzado) marcando la voz del perfil actual */
    private fun llenarAvanzado() {
        spAvanzado.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, vocesCel.map { etiqueta(it) })
        val i = vocesCel.indexOfFirst { it.name == Ajustes.vozCelular }
        if (i >= 0) spAvanzado.setSelection(i, false)
    }

    private fun pintarInfo() {
        val x = vocesCel.size
        Voz.configurarCelular()
        val pedida = Ajustes.vozCelular
        val respaldo = if (pedida.isNotEmpty() && Voz.vozAplicada != pedida)
            "\nLa voz $pedida no está en tu cel; uso ${Voz.vozAplicada} con el tono y velocidad del perfil." else ""
        info.text = when {
            x == 0 -> "Tu cel no tiene voces en español. Instala Google Speech Services."
            x <= 2 -> "Tu cel solo tiene $x voces, instala Google Speech Services"
            else -> "Tu cel tiene $x voces en español."
        } + respaldo
        info.setTextColor(if (x <= 2 || respaldo.isNotEmpty()) 0xFFFF5555.toInt() else 0xFFBBBBBB.toInt())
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
        if (vocesCel.isNotEmpty()) pintarInfo()
        Voz.probarCelular("Soy ULTRON.")
    }
}
