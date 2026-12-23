package mx.ultron.voz

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar

/** Pantalla del MODO NEGOCIO: primero las 4 preguntas, luego cómo vas, con la barra de tu meta */
class NegocioActivity : Activity() {
    private lateinit var caja: LinearLayout
    private val dp by lazy { resources.displayMetrics.density }
    /** 0 a 3 = la pregunta en la que vas. -1 = ya tienes plan. */
    private var paso = -1
    private val dicho = arrayOf("", "", "", "")
    private var elegida = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ajustes.init(this)
        caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(20), px(16), px(20), px(24)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.BLACK); isFillViewport = true; addView(caja, MATCH_PARENT, WRAP_CONTENT) })
        if (savedInstanceState != null) {
            paso = savedInstanceState.getInt("paso", -1); elegida = savedInstanceState.getLong("elegida")
            savedInstanceState.getStringArray("dicho")?.copyInto(dicho)
        } else if (!Negocio.activo && Negocio.plan != null) Negocio.activar(this)      // ya tenía plan: lo vuelve a prender
        if (!Negocio.activo && paso < 0) paso = 0
        if (savedInstanceState == null && intent.getBooleanExtra("cambiar", false)) cambiar() else pintar(decir = savedInstanceState == null)
    }

    override fun onSaveInstanceState(b: Bundle) { super.onSaveInstanceState(b); b.putInt("paso", paso); b.putLong("elegida", elegida); b.putStringArray("dicho", dicho) }
    override fun onResume() { super.onResume(); Sistema.appVisible = true; Negocio.asegurar(this); if (paso < 0) pintar() }
    override fun onPause() { Sistema.appVisible = false; super.onPause() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when { paso > 0 -> { paso--; pintar() }; paso == 0 && Negocio.activo -> { paso = -1; pintar() }; else -> @Suppress("DEPRECATION") super.onBackPressed() }
    }

    private fun pintar(decir: Boolean = false) {
        caja.removeAllViews()
        texto("MODO NEGOCIO", 24f, "#FF2A2A", negritas = true).letterSpacing = 0.1f
        if (paso >= 0) pregunta(decir) else tablero()
    }

    // ================= Las 4 preguntas =================
    private fun pregunta(decir: Boolean) {
        val p = Negocio.PREGUNTAS[paso]
        texto("Pregunta ${paso + 1} de 4", 14f, "#AAAAAA", arriba = 24)
        texto(p, 24f, negritas = true, arriba = 4)
        val e = campo(listOf("Ejemplo: 400", "Ejemplo: 200", "Ejemplo: Un celular nuevo de 9,000", "Ejemplo: Para las vacaciones")[paso], dicho[paso], numero = paso < 2)
        e.imeOptions = if (paso < 3) EditorInfo.IME_ACTION_NEXT else EditorInfo.IME_ACTION_DONE
        e.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_NEXT || id == EditorInfo.IME_ACTION_DONE) { seguir(e); true } else false }
        if (paso == 0) texto("Cantidad en pesos por día.", 15f, "#AAAAAA", arriba = 8)
        if (paso == 1) texto("Incluya comida, transporte y otros gastos del día.", 15f, "#AAAAAA", arriba = 8)
        if (paso == 2) texto("Escriba qué quiere comprar y cuánto cuesta.", 15f, "#AAAAAA", arriba = 8)
        if (paso == 3) boton("Elegir el día en el calendario", rojo = false) { calendario { e.setText(FechaVoz.decirDia(it).removePrefix("el ")); elegida = it } }
        boton(if (paso < 3) "Continuar" else "Activar Modo Negocio") { seguir(e) }
        if (paso > 0) boton("Atrás", rojo = false) { dicho[paso] = e.text.toString(); paso--; pintar() }
        e.requestFocus()
        if (decir) Voz.decir(p)
    }

    private fun seguir(e: EditText) {
        val t = e.text.toString().trim()
        val falta = when (paso) {
            0 -> if ((Negocio.monto(t) ?: 0) <= 0) "Escriba una cantidad. Ejemplo: 400" else null
            1 -> if (Negocio.monto(t) == null) "Escriba una cantidad. Ejemplo: 200" else null
            2 -> if (Negocio.meta(t) == null) "Falta la cantidad. Ejemplo: Un celular nuevo de 9,000" else null
            else -> null      // la fecha se puede quedar vacía
        }
        if (falta != null) { e.error = falta; return }
        dicho[paso] = t
        if (paso < 3) { paso++; pintar(decir = true); return }
        val (meta, que) = Negocio.meta(dicho[2])!!
        val dia = if (elegida > 0 && FechaVoz.decirDia(elegida).removePrefix("el ") == t) elegida else Negocio.fecha(t)
        val antes = Negocio.plan
        val nuevo = Negocio.Plan(Negocio.monto(dicho[0])!!, Negocio.monto(dicho[1])!!, meta, que, t, dia, antes?.inicial ?: 0, antes?.desde?.ifEmpty { null } ?: Negocio.clave())
        if (antes != null && Negocio.guardado() != 0L && antes.meta != meta) AlertDialog.Builder(this).setTitle("Meta nueva").setMessage("Hay ${Negocio.pesos(Negocio.guardado())} guardados de la meta anterior. ¿Se conservan?")
            .setPositiveButton("Conservar") { _, _ -> activar(nuevo) }
            .setNegativeButton("Empezar de cero") { _, _ -> Negocio.borrarRegistros(); activar(Negocio.Plan(nuevo.ingreso, nuevo.gasto, meta, que, t, dia)) }.show()
        else activar(nuevo)
    }

    private fun activar(p: Negocio.Plan) {
        Negocio.activar(this, p)
        paso = -1
        if (Build.VERSION.SDK_INT >= 33 && !Avisos.permiso(this)) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 21)
        pintar()
        Voz.decir(Tono.di("Modo Negocio activado. ", "Listo, compa. Modo negocio activado. ") + Negocio.tiempo())
    }

    private fun cambiar() {
        Negocio.plan?.let {
            dicho[0] = Negocio.pesos(it.ingreso); dicho[1] = Negocio.pesos(it.gasto); dicho[3] = it.fecha; elegida = it.dia
            dicho[2] = if (it.paraQue.isEmpty()) Negocio.pesos(it.meta) else "${it.paraQue} de ${Negocio.pesos(it.meta)}"
        }
        paso = 0
        pintar()
    }

    // ================= Cómo vas =================
    private fun tablero() {
        val p = Negocio.plan ?: return
        texto(p.paraQue.ifEmpty { "Meta de ahorro" }, 20f, negritas = true, arriba = 16)
        if (p.fecha.isNotEmpty()) texto("Fecha: ${p.fecha}", 15f, "#AAAAAA")
        caja.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            id = R.id.barraMeta; max = 100; progress = Negocio.porciento()
            progressTintList = ColorStateList.valueOf(Color.parseColor("#FF1A1A")); progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#AA4444"))
            scaleY = 2.5f; contentDescription = Negocio.barra()
        }, LinearLayout.LayoutParams(MATCH_PARENT, px(24)).apply { topMargin = px(14) })
        texto(Negocio.barra(), 20f, "#FF5A5A", negritas = true, arriba = 4)
        texto(Negocio.progreso(), 16f, arriba = 2)
        paraLaFecha(p)?.let { texto(it, 15f, "#AAAAAA", arriba = 4) }

        val hoy = Negocio.dia(Negocio.clave())
        titulo("HOY")
        if (hoy == null) texto(Negocio.FALTA_ANOTAR, 16f)
        else {
            texto("Ingreso: ${Negocio.pesos(Negocio.ingreso(hoy))}\nGasto: ${Negocio.pesos(Negocio.gasto(hoy))}\nAhorro: ${Negocio.pesos(Negocio.ahorro(hoy))}", 17f)
            if (hoy.gastos.isNotEmpty()) texto(hoy.gastos.joinToString("\n") { "• ${Negocio.pesos(it.monto)}" + if (it.en.isEmpty()) "" else " en ${it.en}" }, 15f, "#AAAAAA", arriba = 4)
            if (Negocio.sePaso(hoy)) texto(Negocio.alerta(hoy), 16f, "#FFB74D", arriba = 8)
        }
        val e = campo("Ejemplo: 150 en comida", "", numero = false)
        e.id = R.id.gastoHoy
        boton("Registrar gasto") { registrar(e, Negocio.clave()) }
        boton("Registrar ingreso de hoy", rojo = false) { cantidad("Ingreso de hoy", "Cantidad total que ganó hoy", Negocio.pesos(hoy?.let { Negocio.ingreso(it) } ?: p.ingreso)) { avisar(Negocio.anotarIngreso(Negocio.clave(), it, false)) } }
        if (hoy != null && hoy.gastos.isNotEmpty()) boton("Borrar el último gasto", rojo = false) { avisar(Negocio.borrarUltimo()) }

        val faltan = Negocio.sinRegistrar()
        val antes = Negocio.dias().filter { it.clave < Negocio.clave() }.takeLast(7)
        if (faltan.isNotEmpty() || antes.isNotEmpty()) titulo("DÍAS ANTERIORES")
        for (k in (faltan + antes.map { it.clave }).sortedDescending()) {
            val d = Negocio.dia(k)
            val cual = Negocio.cuando(k).replaceFirstChar { it.uppercase() }
            boton(if (d == null) "$cual: sin registrar. Toque para anotar." else "$cual: gasto ${Negocio.pesos(Negocio.gasto(d))}, ahorro ${Negocio.pesos(Negocio.ahorro(d))}", rojo = false) {
                val c = campoSuelto("Ejemplo: 150 en comida")
                AlertDialog.Builder(this).setTitle("$cual: ¿cuánto gastó?").setMessage("Escriba 0 si no hubo gastos.").setView(marco(c))
                    .setPositiveButton("Registrar") { _, _ -> registrar(c, k) }.setNegativeButton("Cancelar", null).show()
            }
        }

        titulo("OPCIONES")
        boton("Recordatorio diario: ${Apagado.bonita(Negocio.hora.substringBefore(":").toInt(), Negocio.hora.substringAfter(":").toInt())}", rojo = false) {
            TimePickerDialog(this, { _, h, m -> Negocio.ponerHora(this, h, m); pintar() }, Negocio.hora.substringBefore(":").toInt(), Negocio.hora.substringAfter(":").toInt(), false).show()
        }
        if (!Ajustes.notificaciones || !Avisos.permiso(this)) texto("Las notificaciones de ULTRON están apagadas. Actívelas en Ajustes para recibir el recordatorio.", 15f, "#FFB74D", arriba = 6)
        boton("Cambiar plan o meta", rojo = false) { cambiar() }
        boton("Corregir el total guardado", rojo = false) { cantidad("Total guardado", "Cantidad real que tiene guardada", Negocio.pesos(Negocio.guardado())) { avisar(Negocio.tengo(it)) } }
        boton("Desactivar Modo Negocio", rojo = false) {
            AlertDialog.Builder(this).setTitle("¿Desactivar el Modo Negocio?").setMessage("Se detiene el recordatorio diario. Sus datos quedan guardados.")
                .setPositiveButton("Desactivar") { _, _ -> Negocio.desactivar(this); finish() }.setNegativeButton("Cancelar", null).show()
        }
    }

    /** Solo si la fecha es un día claro */
    private fun paraLaFecha(p: Negocio.Plan): String? {
        val dias = (p.dia - System.currentTimeMillis()) / 86_400_000L + 1
        if (p.dia <= 0 || Negocio.falta() == 0L) return null
        if (p.dia < System.currentTimeMillis()) return "La fecha de la meta ya pasó. Puede cambiarla en Cambiar plan o meta."
        return "Para llegar a la fecha (${if (dias == 1L) "1 día" else "$dias días"}) se necesita ahorrar ${Negocio.pesos((Negocio.falta() / 100 + dias - 1) / dias * 100)} al día."
    }

    /** Lo que escribes en el campo: "150", "150 en comida" o "100 en comida y 50 en camiones" */
    private fun registrar(e: EditText, clave: String) {
        val t = e.text.toString().trim().lowercase()
        val l = Negocio.gastosDe(if (Regex("gast[eé]|pagu[eé]").containsMatchIn(t)) t else "gasté $t")
        if (l == null) { e.error = "Escriba la cantidad. Ejemplo: 150 en comida"; Toast.makeText(this, "Falta la cantidad. Ejemplo: 150 en comida", Toast.LENGTH_LONG).show(); return }
        avisar(Negocio.anotarGastos(if (l.first == Negocio.clave()) clave else l.first, l.second))
    }

    private fun avisar(t: String) { pintar(); Toast.makeText(this, t, Toast.LENGTH_LONG).show(); Voz.decir(t) }

    private fun cantidad(titulo: String, ayuda: String, ya: String, usar: (Long) -> Unit) {
        val c = campoSuelto("Ejemplo: 400").apply { setText(ya); selectAll(); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL; keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789.,") }
        AlertDialog.Builder(this).setTitle(titulo).setMessage(ayuda).setView(marco(c))
            .setPositiveButton("Guardar") { _, _ -> Negocio.monto(c.text.toString())?.let(usar) ?: Toast.makeText(this, "Escriba una cantidad.", Toast.LENGTH_SHORT).show() }.setNegativeButton("Cancelar", null).show()
    }

    private fun calendario(usar: (Long) -> Unit) {
        val c = Calendar.getInstance()
        DatePickerDialog(this, { _, a, m, d -> usar(Calendar.getInstance().apply { set(a, m, d); FechaVoz.limpiar(this) }.timeInMillis) }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
            .apply { datePicker.minDate = System.currentTimeMillis() + 86_400_000L }.show()
    }

    // ================= Piezas =================
    private fun px(n: Int) = (n * dp).toInt()
    private fun texto(t: String, tam: Float, color: String = "#FFFFFF", negritas: Boolean = false, arriba: Int = 0) = TextView(this).apply {
        text = t; textSize = tam; setTextColor(Color.parseColor(color)); if (negritas) typeface = Typeface.DEFAULT_BOLD
        caja.addView(this, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(arriba) })
    }
    private fun titulo(t: String) = texto(t, 14f, "#FF5A5A", negritas = true, arriba = 24).apply { letterSpacing = 0.1f }
    private fun boton(t: String, rojo: Boolean = true, alTocar: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE); minHeight = px(52); gravity = if (rojo) Gravity.CENTER else Gravity.CENTER_VERTICAL or Gravity.START; setPadding(px(16), px(6), px(16), px(6))
        backgroundTintList = ColorStateList.valueOf(Color.parseColor(if (rojo) "#FF1A1A" else "#330000"))
        setOnClickListener { alTocar() }
        caja.addView(this, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(6) })
    }
    private fun campoSuelto(ejemplo: String) = EditText(this).apply {
        hint = ejemplo; textSize = 18f; setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#999999")); minHeight = px(52); isSingleLine = true
        backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FF1A1A"))
    }
    private fun campo(ejemplo: String, ya: String, numero: Boolean) = campoSuelto(ejemplo).apply {
        inputType = if (numero) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        if (numero) keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789.,")
        setText(ya); setSelection(text.length)
        caja.addView(this, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(12) })
    }
    private fun marco(v: View) = LinearLayout(this).apply { setPadding(px(20), px(4), px(20), 0); addView(v, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
}
