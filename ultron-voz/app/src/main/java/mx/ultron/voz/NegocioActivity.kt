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

/** Pantalla del MODO NEGOCIO: primero tus días y tu ingreso, luego la gráfica y lo que vas a ganar. Abajo, tu meta de ahorro y tus gastos (otras preguntas, si la quieres). */
class NegocioActivity : Activity() {
    private lateinit var caja: LinearLayout
    private val dp by lazy { resources.displayMetrics.density }
    /** 0 a 3 = la pregunta en la que vas. -1 = ya tienes plan. */
    private var paso = -1
    private val dicho = arrayOf("", "", "", "")
    private var elegida = 0L
    /** 0 a 3 = la pregunta de tus días de trabajo en la que vas, hasta [fin]. -1 = ninguna. */
    private var trabajo = -1
    private var fin = 3
    private val dichoT = arrayOf("", "", "", "")
    private var vista = GraficaView.Vista.SEMANA
    private var picado: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ajustes.init(this)
        caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(20), px(16), px(20), px(24)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.BLACK); isFillViewport = true; addView(caja, MATCH_PARENT, WRAP_CONTENT) })
        if (savedInstanceState != null) {
            paso = savedInstanceState.getInt("paso", -1); elegida = savedInstanceState.getLong("elegida")
            savedInstanceState.getStringArray("dicho")?.copyInto(dicho)
            trabajo = savedInstanceState.getInt("trabajo", -1); fin = savedInstanceState.getInt("fin", 3); savedInstanceState.getStringArray("dichoT")?.copyInto(dichoT)
        }
        if (savedInstanceState != null) pintar() else atender()
    }
    override fun onNewIntent(i: android.content.Intent) { super.onNewIntent(i); setIntent(i); atender() }

    /** Lo que pediste por voz: la gráfica del mes, cambiar tus días, tu ingreso o tu meta */
    private fun atender() {
        val ver = intent.getStringExtra("ver").orEmpty(); val meta = intent.getBooleanExtra("cambiar", false)
        intent.removeExtra("ver"); intent.removeExtra("cambiar")
        when {
            !Jornada.lista -> preguntar(0, 3)
            meta -> cambiar()
            ver == "dias" -> preguntar(0, 1)
            ver == "ingreso" -> preguntar(2, 3)
            else -> { trabajo = -1; paso = -1; vista = when (ver) { "mes" -> GraficaView.Vista.MES; "todo" -> GraficaView.Vista.TODO; "semana" -> GraficaView.Vista.SEMANA; else -> vista }; pintar() }
        }
    }

    override fun onSaveInstanceState(b: Bundle) { super.onSaveInstanceState(b); b.putInt("paso", paso); b.putLong("elegida", elegida); b.putStringArray("dicho", dicho); b.putInt("trabajo", trabajo); b.putInt("fin", fin); b.putStringArray("dichoT", dichoT) }
    override fun onResume() { super.onResume(); Sistema.appVisible = true; Negocio.asegurar(this); if (paso < 0 && trabajo < 0) pintar() }
    override fun onPause() { Sistema.appVisible = false; super.onPause() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val primera = if (fin == 1) 0 else if (Jornada.lista) 2 else 0
        when { trabajo > primera -> { trabajo--; pintar() }; trabajo >= 0 && Jornada.lista -> { trabajo = -1; pintar() }
            paso > 1 -> { paso--; pintar() }; paso >= 0 -> { paso = -1; pintar() }; else -> @Suppress("DEPRECATION") super.onBackPressed() }
    }

    private fun pintar(decir: Boolean = false) {
        caja.removeAllViews()
        texto("MODO NEGOCIO", 24f, "#FF2A2A", negritas = true).letterSpacing = 0.1f
        if (trabajo >= 0) preguntaTrabajo(decir) else if (paso >= 0) pregunta(decir) else { trabajoYGrafica(); tablero() }
    }

    // ================= Tus días y tu ingreso =================
    private fun preguntar(desde: Int, hasta: Int) {
        if (Jornada.lista) { dichoT[0] = Jornada.lista(Jornada.dias); dichoT[1] = Jornada.decirHoras(Jornada.horas); dichoT[2] = Negocio.pesos(Jornada.ingreso); dichoT[3] = if (Jornada.varia) "varía" else "fijo" }
        else Negocio.plan?.let { dichoT[2] = Negocio.pesos(it.ingreso) }      // ya lo habías dicho en tu meta
        trabajo = desde; fin = hasta; paso = -1
        pintar(decir = true)
    }

    private fun preguntaTrabajo(decir: Boolean) {
        val n = trabajo
        if (fin == 3 && !Jornada.lista) texto("Pregunta ${n + 1} de 4", 14f, "#AAAAAA", arriba = 24)
        texto(Jornada.PREGUNTAS[n], 24f, negritas = true, arriba = if (Jornada.lista) 24 else 4)
        if (n == 3) {
            for ((t, v) in listOf("Es fijo" to "fijo", "Varía" to "varía")) boton(t, rojo = dichoT[3] == v || dichoT[3].isEmpty()) { dichoT[3] = v; seguirTrabajo(v, null) }
        } else {
            val e = campo(listOf("Ejemplo: Lunes a Sábado", "Ejemplo: 8", "Ejemplo: 500")[n], dichoT[n], numero = n > 0)
            e.imeOptions = EditorInfo.IME_ACTION_NEXT
            e.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_NEXT || id == EditorInfo.IME_ACTION_DONE) { seguirTrabajo(e.text.toString(), e); true } else false }
            if (n == 0) {
                texto("También puedes tocarlos:", 15f, "#AAAAAA", arriba = 10)
                val puestos = Jornada.entenderDias(e.text.toString()).toMutableSet()
                val b = ArrayList<Button>()
                fun pinta() = b.forEachIndexed { i, x -> val si = i + 1 in puestos; x.text = (if (si) "✓  " else "     ") + Jornada.DIAS[i]; x.backgroundTintList = ColorStateList.valueOf(Color.parseColor(if (si) "#1E8449" else "#333333")); x.contentDescription = "${Jornada.DIAS[i]}: ${if (si) "sí trabajo" else "no trabajo"}" }
                for (i in 0..6) b.add(boton(Jornada.DIAS[i], rojo = false) { if (!puestos.remove(i + 1)) puestos.add(i + 1); e.setText(Jornada.lista(puestos)); e.setSelection(e.text.length); pinta() })
                e.addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, a: Int, x: Int, y: Int) {}
                    override fun onTextChanged(s: CharSequence?, a: Int, x: Int, y: Int) {}
                    override fun afterTextChanged(s: android.text.Editable?) { puestos.clear(); puestos.addAll(Jornada.entenderDias(s.toString())); pinta() }
                })
                pinta()
            }
            boton(if (n < fin) "Continuar" else "Guardar") { seguirTrabajo(e.text.toString(), e) }
            if (n > 0) e.requestFocus()
        }
        if (n > 0 && !(n == 2 && fin == 3 && Jornada.lista)) boton("Atrás", rojo = false) { trabajo--; pintar() }
        else if (Jornada.lista) boton("Cancelar", rojo = false) { trabajo = -1; pintar() }
        if (decir) Voz.decir(Jornada.PREGUNTAS[n])
    }

    private fun seguirTrabajo(t: String, e: EditText?) {
        val falta = when (trabajo) {
            0 -> if (Jornada.entenderDias(t).isEmpty()) "Dime los días. Ejemplo: Lunes a Sábado" else null
            1 -> if (Jornada.entenderHoras(t) == null) "Escribe las horas. Ejemplo: 8" else null
            2 -> if ((Negocio.monto(t) ?: 0) <= 0) "Escribe una cantidad. Ejemplo: 500" else null
            else -> null
        }
        if (falta != null) { e?.error = falta; return }
        dichoT[trabajo] = t.trim()
        if (trabajo < fin) { trabajo++; pintar(decir = true); return }
        val primera = !Jornada.lista
        Jornada.guardar(Jornada.entenderDias(dichoT[0]), Jornada.entenderHoras(dichoT[1])!!, Negocio.monto(dichoT[2])!!, dichoT[3] == "varía")
        trabajo = -1
        pintar()
        Voz.decir("Listo. A la semana vas a ganar aproximadamente ${Jornada.pesos(Jornada.vasAGanar(Jornada.semana()))}, y este mes como ${Jornada.pesos(Jornada.vasAGanar(Jornada.mes()))}." + if (primera) " Cada día dime si trabajaste." else "")
    }

    /** Siempre arriba: la gráfica, lo que llevas y tus datos */
    private fun trabajoYGrafica() {
        val hoy = Negocio.clave()
        val dias = when (vista) { GraficaView.Vista.SEMANA -> Jornada.semana(); GraficaView.Vista.MES -> Jornada.mes(); else -> Jornada.todo() }
        if (picado !in dias) picado = null
        fila(GraficaView.Vista.values().map { v ->
            Triple(when (v) { GraficaView.Vista.SEMANA -> "Semana"; GraficaView.Vista.MES -> "Mes"; else -> "Todo" }, if (v == vista) "#FF1A1A" else "#330000") { vista = v; picado = null; pintar() }
        }, 12)
        val g = GraficaView(this).apply { poner(this@NegocioActivity.vista, dias, picado); alElegir = { picado = it; val s = (caja.parent as ScrollView).scrollY; pintar(); (caja.parent as ScrollView).post { (caja.parent as ScrollView).scrollTo(0, s) } } }
        caja.addView(g, LinearLayout.LayoutParams(MATCH_PARENT, px(230)).apply { topMargin = px(10) })
        val llevas = Jornada.pesos(Jornada.llevas(dias))
        texto(when (vista) {
            GraficaView.Vista.SEMANA -> "Llevas $llevas esta semana de ${Jornada.pesos(Jornada.esperado(dias))} que esperabas"
            GraficaView.Vista.MES -> "Llevas $llevas este mes de ${Jornada.pesos(Jornada.esperado(dias))} que esperabas"
            else -> "Llevas $llevas desde ${Negocio.cuando(dias.first()).let { if (it == "hoy") it else it.removePrefix("el ").let { d -> "el $d" } }}"
        }, 20f, negritas = true, arriba = 8)
        texto(picado?.let { Jornada.detalle(it) } ?: "Toca ${if (vista == GraficaView.Vista.SEMANA) "una barra" else "un punto"} para ver ese día.", 17f, if (picado == null) "#AAAAAA" else "#FFD600", arriba = 4)

        // Los botones son de hoy, o del día que tocaste si ya pasó
        val k = picado?.takeIf { it < hoy } ?: hoy
        val de = if (k == hoy) "Hoy" else Jornada.nombre(k)
        val ya = Jornada.ganado(k)
        fila(listOf(Triple((if ((ya ?: 0) > 0) "✓ " else "") + "$de sí trabajé", "#1E8449") { avisar(Jornada.marcarYDecir(k, true)) },
            Triple((if (ya == 0L) "✓ " else "") + "$de no trabajé", "#444444") { avisar(Jornada.marcarYDecir(k, false)) }), 10)

        titulo("MI TRABAJO")
        val d = Jornada.dias
        texto("Días que trabajo: ${Jornada.lista(d)}\nDías de descanso: ${Jornada.lista((1..7).toSet() - d).ifEmpty { "ninguno" }}\nHoras al día: ${Jornada.decirHoras(Jornada.horas)}\nIngreso diario aproximado: ${Jornada.pesos(Jornada.ingreso)}${if (Jornada.varia) " (varía)" else ""}", 17f).setLineSpacing(0f, 1.25f)
        texto("Esta semana voy a ganar: ${Jornada.pesos(Jornada.vasAGanar(Jornada.semana()))}\nEste mes voy a ganar: ${Jornada.pesos(Jornada.vasAGanar(Jornada.mes()))}", 19f, negritas = true, arriba = 8).setLineSpacing(0f, 1.25f)
        texto("Son cantidades aproximadas.", 15f, "#AAAAAA", arriba = 2)
        fila(listOf(Triple("Editar mis días", "#330000") { preguntar(0, 1) }, Triple("Editar mi ingreso", "#330000") { preguntar(2, 3) }), 10)
    }

    private fun fila(l: List<Triple<String, String, () -> Unit>>, arriba: Int) {
        val f = LinearLayout(this)
        for ((i, x) in l.withIndex()) f.addView(Button(this).apply {
            text = x.first; isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE); minHeight = px(54); setPadding(px(6), px(6), px(6), px(6))
            backgroundTintList = ColorStateList.valueOf(Color.parseColor(x.second)); setOnClickListener { x.third() }
        }, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { if (i > 0) marginStart = px(4) })
        caja.addView(f, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(arriba) })
    }

    // ================= Las 4 preguntas =================
    private fun pregunta(decir: Boolean) {
        val p = Negocio.PREGUNTAS[paso]
        texto("Meta de ahorro: pregunta $paso de 3", 14f, "#AAAAAA", arriba = 24)
        texto(p, 24f, negritas = true, arriba = 4)
        val e = campo(listOf("Ejemplo: 400", "Ejemplo: 200", "Ejemplo: Un celular nuevo de 9,000", "Ejemplo: Para las vacaciones")[paso], dicho[paso], numero = paso < 2)
        e.imeOptions = if (paso < 3) EditorInfo.IME_ACTION_NEXT else EditorInfo.IME_ACTION_DONE
        e.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_NEXT || id == EditorInfo.IME_ACTION_DONE) { seguir(e); true } else false }
        if (paso == 0) texto("Cantidad en pesos por día.", 15f, "#AAAAAA", arriba = 8)
        if (paso == 1) texto("Incluya comida, transporte y otros gastos del día.", 15f, "#AAAAAA", arriba = 8)
        if (paso == 2) texto("Escriba qué quiere comprar y cuánto cuesta.", 15f, "#AAAAAA", arriba = 8)
        if (paso == 3) boton("Elegir el día en el calendario", rojo = false) { calendario { e.setText(FechaVoz.decirDia(it).removePrefix("el ")); elegida = it } }
        boton(if (paso < 3) "Continuar" else "Guardar mi meta") { seguir(e) }
        boton(if (paso > 1) "Atrás" else "Cancelar", rojo = false) { dicho[paso] = e.text.toString(); if (paso > 1) paso-- else paso = -1; pintar() }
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
        Voz.decir(Tono.di("Meta guardada. ", "Listo, compa. Ya guardé tu meta. ") + Negocio.tiempo())
    }

    private fun cambiar() {
        Negocio.plan?.let {
            dicho[0] = Negocio.pesos(it.ingreso); dicho[1] = Negocio.pesos(it.gasto); dicho[3] = it.fecha; elegida = it.dia
            dicho[2] = if (it.paraQue.isEmpty()) Negocio.pesos(it.meta) else "${it.paraQue} de ${Negocio.pesos(it.meta)}"
        }
        // Lo que ganas ya está en MI TRABAJO: aquí no se vuelve a preguntar
        dicho[0] = Negocio.pesos(Jornada.ingreso)
        trabajo = -1; paso = 1
        pintar(decir = true)
    }

    // ================= Cómo vas =================
    private fun tablero() {
        val p = Negocio.plan.takeIf { Negocio.activo }
        titulo("MI META DE AHORRO")
        if (p == null) { texto("Pon una meta para llevar tus gastos y saber cuándo la juntas. Es opcional.", 16f); boton("Poner una meta de ahorro", rojo = false) { cambiar() }; return }
        texto(p.paraQue.ifEmpty { "Meta de ahorro" }, 20f, negritas = true)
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
        boton("Cambiar mi meta", rojo = false) { cambiar() }
        boton("Corregir el total guardado", rojo = false) { cantidad("Total guardado", "Cantidad real que tiene guardada", Negocio.pesos(Negocio.guardado())) { avisar(Negocio.tengo(it)) } }
        boton("Quitar mi meta de ahorro", rojo = false) {
            AlertDialog.Builder(this).setTitle("¿Quitar la meta de ahorro?").setMessage("Se detiene el recordatorio diario. Tus días, tu gráfica y tus gastos quedan guardados.")
                .setPositiveButton("Quitar") { _, _ -> Negocio.desactivar(this); pintar() }.setNegativeButton("Cancelar", null).show()
        }
    }

    /** Solo si la fecha es un día claro */
    private fun paraLaFecha(p: Negocio.Plan): String? {
        val dias = (p.dia - System.currentTimeMillis()) / 86_400_000L + 1
        if (p.dia <= 0 || Negocio.falta() == 0L) return null
        if (p.dia < System.currentTimeMillis()) return "La fecha de la meta ya pasó. Puede cambiarla en Cambiar mi meta."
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
