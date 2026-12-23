package mx.ultron.voz

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Sección ANTI-ROBO de Ajustes (todo visible: PIN, voz, contacto de confianza, alarma de prueba, registro). */
class AntiRoboAjustes(private val a: Activity, private val caja: LinearLayout) {
    companion object { const val PEDIR_AUDIO = 77 }
    private val dp = a.resources.displayMetrics.density
    private var ocupado = false
    private lateinit var estado: TextView

    fun pintar() {
        caja.removeAllViews()
        fun txt(t: String, color: String = "#AAAAAA", tam: Float = 14f) = TextView(a).apply {
            text = t; setTextColor(Color.parseColor(color)); textSize = tam; setPadding(0, (8 * dp).toInt(), 0, 0)
        }
        fun boton(t: String, click: () -> Unit) = Button(a).apply {
            text = t; setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#330000"))
            setOnClickListener { click() }
        }.also { caja.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (56 * dp).toInt())) }

        val sw = Switch(a).apply {
            text = "Anti-Robo"; setTextColor(Color.WHITE); textSize = 16f
            minHeight = (48 * dp).toInt()
            isChecked = Ajustes.antiRobo
        }
        caja.addView(sw)
        sw.setOnCheckedChangeListener { v, on ->
            if (!on) { AntiRobo.desactivar(a); pintar(); return@setOnCheckedChangeListener }
            val falta = when {
                !AntiRobo.hayPin() -> "Primero crea tu PIN de ULTRON."
                !MiVoz.entrenada() -> "Primero entrena tu voz en MI VOZ."
                Ajustes.contactoConfianza.isBlank() -> "Primero agrega tu contacto de confianza."
                else -> null
            }
            if (falta != null) { v.isChecked = false; aviso(falta); return@setOnCheckedChangeListener }
            pedirPermisos()
            AntiRobo.activar(a)
            pintar()
        }
        estado = txt(
            (if (Ajustes.antiRobo) "🛡️ Activo. " else "Apagado. ") +
            (if (AntiRobo.hayPin()) "PIN ✓  " else "PIN ✗  ") +
            (if (MiVoz.entrenada()) "Voz ✓  " else "Voz ✗  ") +
            (if (Ajustes.contactoConfianza.isNotBlank()) "Contacto ✓" else "Contacto ✗"), "#FFFFFF")
        caja.addView(estado)

        boton(if (AntiRobo.hayPin()) "Cambiar PIN" else "Crear PIN") { if (AntiRobo.hayPin()) cambiarPin() else nuevoPin() }
        if (AntiRobo.hayPin()) boton("Olvidé mi PIN") { olvidePin() }

        caja.addView(txt("Contacto de confianza (número con lada, le llega SMS con tu ubicación si algo pasa):", "#FFFFFF", 15f))
        val num = EditText(a).apply {
            setText(Ajustes.contactoConfianza); hint = "5512345678"
            inputType = InputType.TYPE_CLASS_PHONE
            setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#666666"))
        }
        caja.addView(num)
        boton("Guardar contacto") {
            val n = num.text.toString().filter { it.isDigit() || it == '+' }
            if (n.length < 10) { aviso("Escribe un número de 10 dígitos."); return@boton }
            Ajustes.contactoConfianza = n; aviso("Contacto guardado"); pintar()
        }
        // ----- Tus frases -----
        caja.addView(txt("Tu frase de BLOQUEO (solo funciona si la mandas desde tu número de confianza):", "#FFFFFF", 15f))
        val fb = EditText(a).apply { setText(Ajustes.fraseBloqueo); setTextColor(Color.WHITE); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS }
        caja.addView(fb)
        caja.addView(txt("Tu frase de DESBLOQUEO:", "#FFFFFF", 15f))
        val fd = EditText(a).apply { setText(Ajustes.fraseDesbloqueo); setTextColor(Color.WHITE); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS }
        caja.addView(fd)
        boton("Guardar mis frases") {
            val b = AntiRobo.limpiarFrase(fb.text.toString()); val d = AntiRobo.limpiarFrase(fd.text.toString())
            when {
                !AntiRobo.fraseValida(b) || !AntiRobo.fraseValida(d) -> aviso("Cada frase debe tener de 6 a 40 letras.")
                b == d -> aviso("La de bloqueo y la de desbloqueo tienen que ser diferentes.")
                else -> { Ajustes.fraseBloqueo = b; Ajustes.fraseDesbloqueo = d; AntiRobo.registrar("Frases cambiadas"); aviso("Frases guardadas: $b / $d"); pintar() }
            }
        }

        // ----- Tu alarma -----
        caja.addView(txt("Alarma: " + if (AntiRobo.tieneAlarmaPropia(a)) "🎵 tu audio" else "🚨 sirena de ULTRON", "#FFFFFF", 15f))
        boton("Elegir mi alarma (mi voz, sirena u otro audio)") { elegirAlarma() }
        if (AntiRobo.tieneAlarmaPropia(a)) boton("Usar la sirena de ULTRON") {
            java.io.File(a.filesDir, "alarma_personalizada.mp3").delete(); aviso("Sirena de ULTRON restablecida"); pintar()
        }
        caja.addView(Switch(a).apply {
            text = "Que la alarma diga \"Este celular es de ULTRON\""; setTextColor(Color.WHITE); textSize = 15f
            minHeight = (48 * dp).toInt(); isChecked = Ajustes.alarmaConVoz
            setOnCheckedChangeListener { _, on -> Ajustes.alarmaConVoz = on }
        })
        boton("Probar alarma (5 s)") { AntiRobo.sonar(a, 5) }
        boton("Probar bloqueo (10 s)") {
            if (!AntiRobo.hayPin()) { aviso("Primero crea tu PIN."); return@boton }
            AntiRobo.probarBloqueo(a)
        }
        caja.addView(txt((if (UltronAccessibilityService.activo(a)) "✓" else "✗") +
            " Para que no se pueda salir del bloqueo con Inicio, Recientes o la barra, activa \"ULTRON ver y usar el celular\" en Accesibilidad (PERMISOS). Sin eso, la pantalla de PIN regresa en 2 segundos.", "#CCCCCC"))
        boton("Encontrar mi dispositivo (Google)") {
            try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AntiRobo.ENCONTRAR))) } catch (_: Exception) { aviso("No encontré navegador.") }
        }
        caja.addView(txt("Si te roban, desde tu número de confianza manda \"${Ajustes.fraseBloqueo}\" (SMS o WhatsApp): se bloquea, suena tu alarma sin parar y te llega la ubicación. Para quitarlo manda \"${Ajustes.fraseDesbloqueo}\". Desde cualquier otro celular: ULTRON BLOQUEAR + tu PIN (también ULTRON UBICACION, ULTRON SONAR, ULTRON DESBLOQUEAR + PIN). Sin tu número o sin el PIN correcto no hace nada."))
        caja.addView(txt("Si cambian la SIM se bloquea solo. Al encender el celular pide el PIN de ULTRON. No toma fotos, no borra nada y no impide apagar."))
        caja.addView(txt("Esta protección es para tu propio celular. Usa Encontrar mi dispositivo de Google como respaldo (ahí se borra el celular si hace falta).", "#FFB74D"))

        caja.addView(txt("REGISTRO DE INTENTOS", "#FF5555", 15f))
        val reg = AntiRobo.registro()
        caja.addView(txt(if (reg.isEmpty()) "Sin intentos." else reg.joinToString("\n")))
    }

    // ================= Tu audio de alarma =================
    fun elegirAlarma() {
        try {
            a.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), PEDIR_AUDIO)
        } catch (_: Exception) { aviso("No encontré dónde elegir audios.") }
    }

    /** Copia el audio que elegiste a la memoria de ULTRON (alarma_personalizada.mp3). Máx 15 MB. */
    fun audioElegido(uri: Uri) {
        try {
            val dest = java.io.File(a.filesDir, "alarma_personalizada.mp3")
            var total = 0L
            a.contentResolver.openInputStream(uri)?.use { inp ->
                dest.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) { val n = inp.read(buf); if (n <= 0) break; total += n; if (total > 15_000_000) break; out.write(buf, 0, n) }
                }
            }
            if (total > 15_000_000 || total == 0L) { dest.delete(); aviso("El audio está vacío o es muy grande (máximo 15 MB).") }
            else { AntiRobo.registrar("Alarma cambiada"); aviso("Alarma guardada. Toca Probar alarma.") }
        } catch (_: Exception) { aviso("No pude usar ese audio.") }
        pintar()
    }

    private fun pedirPermisos() {
        val faltan = listOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.RECEIVE_SMS, Manifest.permission.SEND_SMS,
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.RECORD_AUDIO)
            .filter { a.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (faltan.isNotEmpty()) a.requestPermissions(faltan.toTypedArray(), 7)
        else if (Build.VERSION.SDK_INT >= 29 && a.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED)
            aviso("En PERMISOS activa \"Ubicación todo el tiempo\" para mandar tu ubicación con el celular guardado.")
    }

    // ================= PIN =================
    private fun pedirTexto(titulo: String, listo: (String) -> Unit) {
        val e = EditText(a).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            hint = "4 a 6 números"
        }
        AlertDialog.Builder(a).setTitle(titulo).setView(e)
            .setPositiveButton("OK") { _, _ -> listo(e.text.toString()) }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun nuevoPin() {
        pedirTexto("PIN nuevo de ULTRON") { p1 ->
            if (!AntiRobo.pinValido(p1)) { aviso("El PIN es de 4 a 6 números."); return@pedirTexto }
            pedirTexto("Confírmalo") { p2 ->
                if (p1 != p2) { aviso("No coinciden. Intenta de nuevo."); return@pedirTexto }
                AntiRobo.guardarPin(p1)
                AntiRobo.registrar("PIN creado/cambiado")
                aviso("PIN guardado ✓"); pintar()
            }
        }
    }

    /** Cambiar: PIN viejo + tu voz */
    private fun cambiarPin() {
        pedirTexto("PIN actual") { viejo ->
            if (!AntiRobo.pinCorrecto(viejo)) { AntiRobo.intentoFallido(a, "PIN incorrecto al cambiar PIN"); aviso("PIN incorrecto. Intento registrado."); pintar(); return@pedirTexto }
            if (!MiVoz.entrenada()) { nuevoPin(); return@pedirTexto }
            verificarVoz(1, MiVoz.UMBRAL) { ok -> if (ok) nuevoPin() else aviso("Voz no reconocida.") }
        }
    }

    /** Olvidé: 3 veces tu voz, cada una ≥ 90% */
    private fun olvidePin() {
        if (!MiVoz.entrenada()) { aviso("Sin voz entrenada no se puede recuperar. Desinstala y vuelve a instalar ULTRON."); return }
        verificarVoz(3, 0.90) { ok ->
            if (ok) nuevoPin() else { AntiRobo.intentoFallido(a, "Voz no coincide en \"Olvidé mi PIN\""); aviso("Tu voz no coincidió. Intento registrado."); pintar() }
        }
    }

    /** Graba [veces] tomas de 3 s ("Oye ULTRON, soy yo"); todas deben pasar [umbral]. El audio no se guarda. */
    private fun verificarVoz(veces: Int, umbral: Double, listo: (Boolean) -> Unit) {
        if (ocupado) return
        if (a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 5); return
        }
        ocupado = true
        EscuchaService.instancia?.pausar()
        Voz.parar()
        Thread {
            var ok = true
            for (i in 1..veces) {
                a.runOnUiThread { estado.text = "🎙️ Di: \"Oye ULTRON, soy yo\" ($i de $veces)…" }
                Thread.sleep(500)
                val (pcm, n) = try { MiVoz.grabar(3000) } catch (_: Exception) { ShortArray(0) to 0 }
                val h = MiVoz.huella(pcm, n)
                val p = if (h == null) 0.0 else MiVoz.parecido(h)
                a.runOnUiThread { estado.text = "Toma $i: ${(p * 100).toInt()}%" }
                if (p < umbral) { ok = false; break }
                Thread.sleep(600)
            }
            a.runOnUiThread {
                ocupado = false
                EscuchaService.instancia?.reanudar()
                listo(ok)
            }
        }.start()
    }

    private fun aviso(t: String) = Toast.makeText(a, t, Toast.LENGTH_LONG).show()
}
