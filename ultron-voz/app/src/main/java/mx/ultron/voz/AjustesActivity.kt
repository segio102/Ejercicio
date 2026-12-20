package mx.ultron.voz

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/** Ajustes: KEYS, VOZ DE ULTRON, VOCES PERSONALIZADAS, PERMISOS y contactos. Todo en SharedPreferences. */
class AjustesActivity : Activity() {

    private val generos = listOf("m" to "Masculino", "f" to "Femenino")
    private lateinit var spVoz: Spinner
    private lateinit var lista: LinearLayout
    private val hilo = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** Una fila del selector de voz: encabezado, voz propia o voz de Gemini */
    private class Opcion(val texto: String, val propia: VozPropia? = null, val gemini: VozGemini? = null) {
        val encabezado get() = propia == null && gemini == null
        override fun toString() = texto
    }
    private var opciones: List<Opcion> = emptyList()

    // Audio para crear voz
    private var audio: File? = null
    private var audioNombre = ""
    private var audioMime = ""
    private var grabadora: MediaRecorder? = null
    private var segundos = 0
    private lateinit var btnGrabar: Button
    private lateinit var estadoAudio: TextView

    companion object {
        private const val ELEGIR_AUDIO = 21
        private const val PERMISO_MIC = 22
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ajustes.init(this)
        setContentView(R.layout.activity_ajustes)

        // ===== KEYS =====
        val keyGroq = findViewById<EditText>(R.id.keyGroq)
        val keyGemini = findViewById<EditText>(R.id.keyGemini)
        val keyEleven = findViewById<EditText>(R.id.keyEleven)
        val estadoGroq = findViewById<TextView>(R.id.estadoGroq)
        val estadoGemini = findViewById<TextView>(R.id.estadoGemini)
        val estadoEleven = findViewById<TextView>(R.id.estadoEleven)
        fun e(k: String) = if (k.isEmpty()) "✗ sin key" else "✓ guardada (…${k.takeLast(4)})"
        fun pintarKeys() {
            estadoGroq.text = "Groq: ${e(Ajustes.keyGroq)}"
            estadoGemini.text = "Gemini: ${e(Ajustes.keyGemini)}"
            estadoEleven.text = "ElevenLabs: ${e(Ajustes.keyEleven)}"
        }
        pintarKeys()
        findViewById<Button>(R.id.btnGuardarKeys).setOnClickListener {
            // Campo vacío = no cambiar esa key
            keyGroq.text.toString().trim().takeIf { it.isNotEmpty() }?.let { Ajustes.keyGroq = it }
            keyGemini.text.toString().trim().takeIf { it.isNotEmpty() }?.let { Ajustes.keyGemini = it }
            keyEleven.text.toString().trim().takeIf { it.isNotEmpty() }?.let { Ajustes.keyEleven = it }
            keyGroq.setText(""); keyGemini.setText(""); keyEleven.setText("")
            pintarKeys()
            Toast.makeText(this, "Keys guardadas", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnBorrarGroq).setOnClickListener { Ajustes.keyGroq = ""; pintarKeys() }
        findViewById<Button>(R.id.btnBorrarGemini).setOnClickListener { Ajustes.keyGemini = ""; pintarKeys() }
        findViewById<Button>(R.id.btnBorrarEleven).setOnClickListener { Ajustes.keyEleven = ""; pintarKeys() }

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
            Ajustes.voz = Voz.voces(g).first().nombre      // al cambiar género se elige la primera de Gemini
            Ajustes.vozPropiaId = ""
            llenarVoces()
        }
        spVoz.onItemSelectedListener = alElegir { pos -> elegirOpcion(pos) }
        findViewById<Button>(R.id.btnProbarVoz).setOnClickListener { Voz.decir(A_SUS_ORDENES) }

        // ===== VOCES PERSONALIZADAS =====
        lista = findViewById(R.id.listaVoces)
        val form = findViewById<LinearLayout>(R.id.formVoz)
        val nombreVoz = findViewById<EditText>(R.id.nombreVoz)
        val spGeneroNueva = findViewById<Spinner>(R.id.spGeneroNueva)
        btnGrabar = findViewById(R.id.btnGrabar)
        estadoAudio = findViewById(R.id.estadoAudio)
        spGeneroNueva.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, generos.map { it.second })
        findViewById<Button>(R.id.btnCrearVoz).setOnClickListener {
            form.visibility = View.VISIBLE
            spGeneroNueva.setSelection(maxOf(0, generos.indexOfFirst { it.first == Ajustes.genero }), false)
        }
        findViewById<Button>(R.id.btnCancelarVoz).setOnClickListener {
            detenerGrabacion(); form.visibility = View.GONE; quitarAudio(); nombreVoz.setText("")
        }
        findViewById<Button>(R.id.btnElegirAudio).setOnClickListener {
            detenerGrabacion()
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/mpeg", "audio/mp3", "audio/wav", "audio/x-wav",
                    "audio/wave", "audio/vnd.wave", "audio/mp4", "audio/x-m4a", "audio/m4a", "audio/aac"))
            try { startActivityForResult(i, ELEGIR_AUDIO) } catch (_: Exception) {
                Toast.makeText(this, "No hay app para elegir audios", Toast.LENGTH_SHORT).show()
            }
        }
        btnGrabar.setOnClickListener { if (grabadora != null) detenerGrabacion() else grabar() }
        findViewById<Button>(R.id.btnSubirVoz).setOnClickListener {
            detenerGrabacion()
            val nombre = nombreVoz.text.toString().trim()
            val a = audio
            when {
                Ajustes.keyEleven.isEmpty() -> aviso("Pon la key de ElevenLabs en KEYS.")
                nombre.isEmpty() -> aviso("Ponle nombre a la voz.")
                a == null || !a.exists() -> aviso("Elige un audio o graba 1 minuto.")
                else -> AlertDialog.Builder(this)
                    .setTitle("Antes de subir")
                    .setMessage("Solo sube tu voz o una que tengas permiso de usar.")
                    .setPositiveButton("Es mi voz o tengo permiso") { _, _ ->
                        subir(nombre, generos[spGeneroNueva.selectedItemPosition].first, a) {
                            form.visibility = View.GONE; nombreVoz.setText(""); quitarAudio()
                        }
                    }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
        }
        pintarLista()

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

    override fun onDestroy() {
        detenerGrabacion()
        super.onDestroy()
    }

    // ================= Selector de voz =================
    /** Arriba "Mis voces" (las personalizadas de ese género), abajo las de Gemini */
    private fun llenarVoces() {
        val g = Ajustes.genero
        val propias = Ajustes.vocesPropias().filter { it.genero == g }
        val l = ArrayList<Opcion>()
        if (propias.isNotEmpty()) {
            l.add(Opcion("— Mis voces —"))
            for (v in propias) l.add(Opcion("★ ${v.nombre}", propia = v))
            l.add(Opcion("— Voces de Gemini —"))
        }
        for (v in Voz.voces(g)) l.add(Opcion("${v.nombre} (${v.estilo})", gemini = v))
        opciones = l
        spVoz.adapter = object : ArrayAdapter<Opcion>(this, android.R.layout.simple_spinner_dropdown_item, l) {
            override fun isEnabled(position: Int) = !l[position].encabezado
            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getDropDownView(position, null, parent) as TextView
                if (l[position].encabezado) { v.setTextColor(Color.parseColor("#FF5555")); v.textSize = 13f }
                return v
            }
        }
        val propiaActual = Ajustes.vozPropiaActual()
        if (propiaActual == null) Ajustes.vozPropiaId = ""
        var i = if (propiaActual != null) l.indexOfFirst { it.propia?.id == propiaActual.id }
                else l.indexOfFirst { it.gemini?.nombre == Ajustes.voz }
        if (i < 0) { Ajustes.voz = Voz.voces(g).first().nombre; i = l.indexOfFirst { it.gemini != null } }
        spVoz.setSelection(maxOf(0, i), false)
    }

    private fun elegirOpcion(pos: Int) {
        val o = opciones.getOrNull(pos) ?: return
        when {
            o.propia != null -> {
                Ajustes.vozPropiaId = o.propia.id
                if (Ajustes.keyEleven.isEmpty())
                    aviso("No hay key de ElevenLabs. Mientras no la pongas, uso la voz de Gemini (${Ajustes.voz}).")
            }
            o.gemini != null -> { Ajustes.vozPropiaId = ""; Ajustes.voz = o.gemini.nombre }
            else -> llenarVoces()   // tocaron un encabezado
        }
    }

    // ================= Lista de mis voces =================
    private fun pintarLista() {
        lista.removeAllViews()
        val voces = Ajustes.vocesPropias()
        val dp = resources.displayMetrics.density
        if (voces.isEmpty()) {
            lista.addView(TextView(this).apply {
                text = "Todavía no creas voces."; setTextColor(Color.parseColor("#888888")); textSize = 15f
                setPadding(0, (8 * dp).toInt(), 0, 0)
            })
            return
        }
        for (v in voces) {
            val fila = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, (12 * dp).toInt(), 0, 0)
            }
            val enUso = Ajustes.vozPropiaId == v.id && Ajustes.genero == v.genero
            fila.addView(TextView(this).apply {
                text = "★ ${v.nombre}  ·  ${if (v.genero == "f") "Femenino" else "Masculino"}" + (if (enUso) "  ·  EN USO" else "")
                setTextColor(if (enUso) Color.parseColor("#FF5555") else Color.WHITE)
                textSize = 16f
            })
            val botones = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            fun boton(t: String, f: () -> Unit) = Button(this).apply {
                text = t; setTextColor(Color.WHITE)
                backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#330000"))
                setOnClickListener { f() }
                botones.addView(this, LinearLayout.LayoutParams(0, (52 * dp).toInt(), 1f))
            }
            boton("PROBAR") {
                if (Ajustes.keyEleven.isEmpty()) aviso("No hay key de ElevenLabs. Ponla en KEYS.")
                else Voz.decir(A_SUS_ORDENES, vozProbar = v)
            }
            boton("USAR") {
                Ajustes.genero = v.genero
                Ajustes.vozPropiaId = v.id
                findViewById<Spinner>(R.id.spGenero).setSelection(generos.indexOfFirst { it.first == v.genero }, false)
                llenarVoces(); pintarLista()
                if (Ajustes.keyEleven.isEmpty()) aviso("No hay key de ElevenLabs. Mientras no la pongas, uso la voz de Gemini (${Ajustes.voz}).")
                else Toast.makeText(this, "Usando ${v.nombre}", Toast.LENGTH_SHORT).show()
            }
            boton("BORRAR") { confirmarBorrar(v) }
            fila.addView(botones)
            lista.addView(fila)
        }
    }

    private fun confirmarBorrar(v: VozPropia) {
        AlertDialog.Builder(this)
            .setTitle("Borrar ${v.nombre}")
            .setMessage("Se borra del celular y de ElevenLabs.")
            .setPositiveButton("Borrar") { _, _ ->
                val key = Ajustes.keyEleven
                if (key.isEmpty()) { aviso("Pon la key de ElevenLabs para borrarla allá también."); return@setPositiveButton }
                hilo.execute {
                    val err = try { Eleven.borrar(key, v.id); null } catch (e: Exception) { e.message ?: "Error" }
                    main.post {
                        if (err == null) { quitarLocal(v); Toast.makeText(this, "Voz borrada", Toast.LENGTH_SHORT).show() }
                        else AlertDialog.Builder(this).setTitle("No se pudo borrar en ElevenLabs").setMessage(err)
                            .setPositiveButton("Borrar solo del celular") { _, _ -> quitarLocal(v) }
                            .setNegativeButton("Cancelar", null).show()
                    }
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun quitarLocal(v: VozPropia) {
        Ajustes.quitarVoz(v.id)
        Voz.borrarCache(v.id)
        llenarVoces(); pintarLista()
    }

    // ================= Crear voz =================
    private fun subir(nombre: String, genero: String, a: File, listo: () -> Unit) {
        val key = Ajustes.keyEleven
        val dlg = AlertDialog.Builder(this).setMessage("Subiendo a ElevenLabs…").setCancelable(false).show()
        val archivo = audioNombre; val mime = audioMime
        hilo.execute {
            val r = try { Result.success(Eleven.crear(key, nombre, a, archivo, mime)) } catch (e: Exception) { Result.failure(e) }
            main.post {
                dlg.dismiss()
                r.onSuccess { id ->
                    Ajustes.agregarVoz(VozPropia(id, nombre, genero))
                    listo(); llenarVoces(); pintarLista()
                    Toast.makeText(this, "Voz \"$nombre\" creada", Toast.LENGTH_LONG).show()
                }.onFailure { e ->
                    AlertDialog.Builder(this).setTitle("No se pudo crear la voz")
                        .setMessage(e.message ?: "Error desconocido").setPositiveButton("OK", null).show()
                }
            }
        }
    }

    @Deprecated("Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != ELEGIR_AUDIO || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try { copiarAudio(uri) } catch (e: Exception) { aviso("No pude leer el audio: ${e.message}") }
    }

    private fun copiarAudio(uri: Uri) {
        var nombre = "audio"
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) nombre = c.getString(0) ?: nombre
        }
        val tipo = contentResolver.getType(uri)?.lowercase(Locale.ROOT) ?: ""
        val ext = nombre.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val (extFinal, mime) = when {
            ext == "mp3" || tipo == "audio/mpeg" || tipo == "audio/mp3" -> "mp3" to "audio/mpeg"
            ext == "wav" || tipo.contains("wav") -> "wav" to "audio/wav"
            ext == "m4a" || tipo == "audio/mp4" || tipo.contains("m4a") || tipo == "audio/aac" -> "m4a" to "audio/mp4"
            else -> { aviso("Solo mp3, wav o m4a."); return }
        }
        val destino = File(cacheDir, "voz_subir.$extFinal")
        contentResolver.openInputStream(uri)?.use { inp -> destino.outputStream().use { inp.copyTo(it) } }
            ?: throw Exception("archivo vacío")
        quitarAudio()
        audio = destino
        audioNombre = if (nombre.lowercase(Locale.ROOT).endsWith(".$extFinal")) nombre else "$nombre.$extFinal"
        audioMime = mime
        estadoAudio.text = "Audio: $nombre (${destino.length() / 1024} KB)"
    }

    private fun quitarAudio() {
        audio = null; audioNombre = ""; audioMime = ""
        estadoAudio.text = "Sin audio"
    }

    private fun grabar() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), PERMISO_MIC); return
        }
        Voz.parar()
        EscuchaService.instancia?.pausar()
        val f = File(cacheDir, "voz_grabada.m4a")
        f.delete()
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44100)
            r.setAudioEncodingBitRate(128000)
            r.setMaxDuration(60000)
            r.setOutputFile(f.path)
            r.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) detenerGrabacion()
            }
            r.prepare()
            r.start()
        } catch (e: Exception) {
            r.release(); EscuchaService.instancia?.reanudar()
            aviso("No pude grabar: ${e.message}"); return
        }
        grabadora = r
        quitarAudio()
        segundos = 0
        estadoAudio.text = "Grabando… habla claro, sin ruido"
        tic()
    }

    private val ticR = Runnable { tic() }
    private fun tic() {
        if (grabadora == null) return
        btnGrabar.text = "⏹ DETENER (${60 - segundos} s)"
        segundos++
        if (segundos > 61) { detenerGrabacion(); return }
        main.postDelayed(ticR, 1000)
    }

    private fun detenerGrabacion() {
        val r = grabadora ?: return
        grabadora = null
        main.removeCallbacks(ticR)
        val ok = try { r.stop(); true } catch (_: Exception) { false }
        r.release()
        EscuchaService.instancia?.reanudar()
        btnGrabar.text = "🎙 GRABAR 1 MINUTO"
        val f = File(cacheDir, "voz_grabada.m4a")
        if (ok && f.length() > 1000) {
            audio = f; audioNombre = "grabacion.m4a"; audioMime = "audio/mp4"
            estadoAudio.text = "Audio: grabación de ${minOf(segundos, 60)} s"
        } else { quitarAudio(); estadoAudio.text = "La grabación salió vacía. Intenta otra vez." }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PERMISO_MIC && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) grabar()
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
