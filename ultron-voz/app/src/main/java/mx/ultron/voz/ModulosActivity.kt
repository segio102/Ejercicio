package mx.ultron.voz

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import mx.ultron.voz.BajaCerebro.Paso
import mx.ultron.voz.CerebroLocal.Modelo
import mx.ultron.voz.Modulos.Extra

/** "¿Qué quieres instalar?": sale la primera vez, y después en Ajustes > Módulos. Nada se descarga hasta que le picas Instalar. */
class ModulosActivity : Activity() {
    private enum class Va { NADA, BAJANDO, LISTO }
    private class Fila(val id: String, val nombre: String, val para: String, val peso: String, val pro: Boolean, val va: () -> Va, val pct: () -> Int = { 0 }, val como: () -> String = { "" },
                       val no: () -> String? = { null }, val instalar: () -> Unit, val quitar: () -> Unit, val cancelar: () -> Unit = {}, val nuevo: Boolean = false, val cabe: Boolean = true, val extra: Pair<String, () -> Unit>? = null)

    private lateinit var caja: LinearLayout
    private lateinit var en: LinearLayout
    private val dp by lazy { resources.displayMetrics.density }
    private fun px(n: Int) = (n * dp).toInt()
    private var pintado = ""
    private val dijoNo = HashSet<String>()
    private val barras = HashMap<String, Pair<TextView, ProgressBar>>()
    private val primera by lazy { !Ajustes.modulosVistos }
    private val main = Handler(Looper.getMainLooper())
    private val relojR = object : Runnable { override fun run() { pintar(); main.postDelayed(this, 700) } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ajustes.init(this)
        b?.getStringArrayList("no")?.let { dijoNo.addAll(it) }
        primera
        caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(16), px(18), px(16), px(28)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.BLACK); isFillViewport = true; addView(caja, MATCH_PARENT, WRAP_CONTENT) })
    }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putStringArrayList("no", ArrayList(dijoNo)) }
    override fun onResume() { super.onResume(); Sistema.appVisible = true; BajaCerebro.retomar(this); relojR.run() }
    override fun onPause() { Sistema.appVisible = false; main.removeCallbacks(relojR); super.onPause() }
    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun onBackPressed() { Ajustes.modulosVistos = true; super.onBackPressed() }

    // ================= Lo que se puede instalar =================
    private fun filas(): List<Fila> = listOf(
        cerebro(false),
        extra(Extra.VOZ, "Voz de Ultron", "Te contesta con la voz de Ultron. Necesita internet." + if (Ajustes.keyFish.isEmpty() && !Servidor.hay) " Todavía te falta la key de Fish Audio en Ajustes." else ""),
        Fila("fuercitas", "Fuercitas", "Modo Entrenador en 3D y Pulso Final contra JARVIS. Ya instalado funciona sin internet.", peso(Fuercitas), false,
            { if (Fuercitas.bajando) Va.BAJANDO else if (Fuercitas.instalado(this)) Va.LISTO else Va.NADA }, { Fuercitas.pct }, { "Descargando... ${Fuercitas.pct}%" }, { Fuercitas.falla.ifEmpty { Fuercitas.porQueNo(this) } },
            { paquete(Fuercitas, "Fuercitas quedó instalado.") }, { quitar("¿Borrar Fuercitas?", "Se liberan 12 MB. Tu racha y tus puntos se quedan.") { Fuercitas.borrar(this) } }, { Fuercitas.cancelar() }, nuevo = Fuercitas.hayNuevo(this)),
        Fila("escuela", "Escuela", "Secundaria: Matemáticas de 1° y 2°, y Biología de 1°. Lecciones y ejercicios sin internet. El examen, el refuerzo, los resúmenes y las fotos de tus apuntes son PRO.", peso(Escuela), false,
            { if (Escuela.bajando) Va.BAJANDO else if (Escuela.instalado(this)) Va.LISTO else Va.NADA }, { Escuela.pct }, { "Descargando... ${Escuela.pct}%" }, { Escuela.falla.ifEmpty { Escuela.porQueNo(this) } },
            { paquete(Escuela, "Escuela quedó instalada.") }, { quitar("¿Borrar Escuela?", "Tu avance se queda. La puedes instalar otra vez cuando quieras.") { Escuela.borrar(this) } }, { Escuela.cancelar() }, nuevo = Escuela.hayNuevo(this),
            extra = if (Escuela.instalado(this) && !Escuela.bajando) "Abrir" to { startActivity(Intent(this, EscuelaActivity::class.java)) } else null),
        cerebro(true),
        extra(Extra.VOZ_PRO, "Voz rápida, Gojo y clonar voz", "Contesta más rápido, y escoges entre Ultron, Gojo o tu propia voz."),
        extra(Extra.VIVO, "Memoria e internet en vivo", "Se acuerda de la plática y busca lo de hoy en internet."))

    private fun extra(e: Extra, nombre: String, para: String) = Fila(e.id, nombre, para, "No ocupa espacio", e.pro, { if (Modulos.tiene(e)) Va.LISTO else Va.NADA }, instalar = { Modulos.poner(e, true) }, quitar = { Modulos.poner(e, false); dijoNo.add(e.id) })

    /** El que ya tienes, el que se está bajando, o el que le conviene a este cel. Los 6 están en CEREBROS. */
    private fun cerebro(coder: Boolean): Fila {
        val l = Modelo.values().filter { it.coder == coder }
        val m = BajaCerebro.cual.takeIf { it in l && BajaCerebro.ocupado } ?: l.lastOrNull { CerebroLocal.instalado(this, it) } ?: l.lastOrNull { BajaCerebro.bajado(this, it) > 0 } ?: CerebroLocal.conviene(this, coder) ?: l.first()
        val p = BajaCerebro.paso(this, m)
        return Fila(if (coder) "coder" else "cerebro", if (coder) "Cerebro de código" else "Cerebro sin internet", "${m.nombre}: " + (if (coder) "hace código" else "contesta") + " dentro de tu cel." + if (p == Paso.NADA && CerebroLocal.conviene(this, coder) == m) " Este te conviene, we." else "", m.peso, coder,
            { when (p) { Paso.LISTO -> Va.LISTO; Paso.NADA, Paso.FALLO -> Va.NADA; else -> Va.BAJANDO } }, { BajaCerebro.pct(this, m) }, { "${BajaCerebro.estado(this, m)} · ${BajaCerebro.cuanto(this, m)}" },
            { if (p == Paso.FALLO) BajaCerebro.estado(this, m) else CerebroLocal.porQueNo(this, m) ?: if (BajaCerebro.ocupado && BajaCerebro.cual != m) "Espera a que termine la otra descarga." else BajaCerebro.porQueNo(this, m).takeIf { it != Plan.ES_PRO } },
            { bajar(m) }, { quitar("¿Borrar el ${m.nombre}?", "Se liberan ${m.gb}. Lo demás se queda.") { CerebroLocal.borrar(this, m) } }, { quitar("¿Cancelar la descarga?", "Se borra lo que llevas. Para pausarla, entra a Ver los cerebros.") { BajaCerebro.cancelar(this, m) } },
            cabe = CerebroLocal.porQueNo(this, m) == null, extra = if (p == Paso.PAUSADA) "Seguir" to { bajar(m) } else "Ver los ${if (coder) "3 de código" else "3 tamaños"}" to { startActivity(Intent(this, CerebroActivity::class.java)) })
    }

    private fun bajar(m: Modelo) {
        if (!BajaCerebro.soloDatos(this)) { BajaCerebro.empezar(this, m); return }
        AlertDialog.Builder(this).setTitle("No tienes WiFi").setMessage(BajaCerebro.preguntaDatos(this, m))
            .setPositiveButton("Sí, con datos") { _, _ -> BajaCerebro.empezar(this, m, datos = true); pintar() }
            .setNegativeButton("Esperar el WiFi") { _, _ -> BajaCerebro.empezar(this, m); pintar() }.setNeutralButton("No", null).show()
    }
    private fun peso(p: Paquete) = if (p.bytes < 1_000_000) "%.0f KB".format(p.bytes / 1e3) else "%.0f MB".format(p.bytes / 1e6)
    private fun paquete(p: Paquete, ya: String) {
        fun va() = p.instalar(this) { bien -> Toast.makeText(applicationContext, if (bien) ya else p.falla.ifEmpty { "Descarga cancelada." }, Toast.LENGTH_LONG).show(); if (!isFinishing) pintar() }
        if (!BajaCerebro.soloDatos(this)) { va(); return }
        AlertDialog.Builder(this).setTitle("No tienes WiFi").setMessage("¿Seguro? Son ${peso(p)} con datos.").setPositiveButton("Sí, con datos") { _, _ -> va(); pintar() }.setNegativeButton("No", null).show()
    }
    private fun quitar(t: String, dice: String, al: () -> Unit) { AlertDialog.Builder(this).setTitle(t).setMessage(dice).setPositiveButton("Borrar") { _, _ -> al(); pintar() }.setNegativeButton("No", null).show() }

    // ================= Cómo se ve =================
    private fun texto(t: String, tam: Float, color: String = "#FFFFFF", negritas: Boolean = false, arriba: Int = 8) = TextView(this).apply {
        text = t; textSize = tam; setTextColor(Color.parseColor(color)); if (negritas) setTypeface(null, Typeface.BOLD)
    }.also { en.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(arriba) }) }
    private fun botones(vararg l: Pair<String, () -> Unit>, fuerte: Boolean = false) {
        val f = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((i, x) in l.withIndex()) f.addView(Button(this).apply {
            text = x.first; isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE); maxLines = 1
            backgroundTintList = ColorStateList.valueOf(Color.parseColor(if (fuerte && i == 0) "#FF1A1A" else "#330000"))
            setOnClickListener { x.second(); pintar() }
        }, LinearLayout.LayoutParams(0, px(54), 1f).apply { if (i > 0) marginStart = px(10) })
        en.addView(f, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(12) })
    }

    private fun pintar() {
        val l = filas()
        val clave = "${Plan.pro}|$dijoNo|" + l.joinToString { "${it.id}${it.va()}${it.no()}${it.nuevo}${it.nombre}${it.para}${it.extra?.first}" }
        if (clave != pintado) { pintado = clave; armar(l) }
        for (f in l) barras[f.id]?.let { (t, b) -> t.text = f.como(); b.progress = f.pct() }
    }

    private fun armar(l: List<Fila>) {
        caja.removeAllViews(); barras.clear(); en = caja
        Metal.letras(texto(if (primera) "¿Qué quieres instalar?" else "MÓDULOS", 26f, "#FF2A2A", negritas = true, arriba = 0))
        texto("Nada se descarga hasta que le piques Instalar." + if (primera) " Después lo cambias en Ajustes, en Módulos." else "", 15f, "#BBBBBB", arriba = 6)
        for (pro in listOf(false, true)) {
            en = caja
            texto(if (pro) "PRO" else "GRATIS", 18f, "#FF6A5E", negritas = true, arriba = 22).letterSpacing = 0.12f
            for (f in l) if (f.pro == pro) tarjeta(f)
        }
        en = caja
        if (primera) botones("LISTO" to { Ajustes.modulosVistos = true; finish() }, fuerte = true)
        else {
            texto("ULTRON ${Actualiza.version(this)}", 15f, "#999999", arriba = 22)
            if (!Ajustes.esPrueba) botones("Buscar versión nueva" to { Actualiza.buscar(this) { pudo, n -> if (isFinishing || isDestroyed) return@buscar; if (n != null) Actualiza.preguntar(this, n) else Toast.makeText(this, if (pudo) "Ya tienes la última." else "No pude revisar. Checa tu internet.", Toast.LENGTH_LONG).show() } })
        }
    }

    private fun tarjeta(f: Fila) {
        en = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundResource(R.drawable.tarjeta); setPadding(px(18), px(16), px(18), px(18)) }
        caja.addView(en, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(12) })
        val candado = f.pro && !Plan.pro
        val arriba = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        arriba.addView(TextView(this).apply { text = f.nombre; textSize = 19f; setTextColor(Color.WHITE); setTypeface(null, Typeface.BOLD) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (candado) arriba.addView(ImageView(this).apply { contentDescription = "Con candado: es PRO"; try { setImageBitmap(assets.open("metal/candado.webp").use { BitmapFactory.decodeStream(it) }) } catch (_: Exception) { } }, LinearLayout.LayoutParams(px(34), px(40)))
        en.addView(arriba, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        texto(f.para, 15f, "#CCCCCC", arriba = 4)
        texto(f.peso, 15f, "#FF9A90", negritas = true, arriba = 4)
        fun esPro() { AlertDialog.Builder(this).setTitle(Plan.ES_PRO).setMessage("${f.nombre} no viene en GRATIS.").setPositiveButton("Ver PRO") { _, _ -> Plan.abrir(this) }.setNegativeButton("Cerrar", null).show() }
        if (candado) { en.setOnClickListener { esPro() }; botones("Instalar" to ::esPro); return }
        val no = f.no()
        when (f.va()) {
            Va.LISTO -> {
                texto("Instalado", 16f, negritas = true, arriba = 10)
                if (f.nuevo && no != null) texto(no, 14f, "#FFB74D")      // no entró el nuevo: sigues con el de antes
                val l = arrayListOf<Pair<String, () -> Unit>>()
                if (f.nuevo) l.add("Actualizar" to f.instalar)
                l.add((if (f.peso.startsWith("No")) "Quitar" else "Borrar") to f.quitar)
                if (!f.nuevo) f.extra?.let { l.add(it) }
                botones(*l.toTypedArray(), fuerte = f.nuevo)
                if (f.nuevo) f.extra?.let { botones(it) }      // tres en una fila no caben
            }
            Va.BAJANDO -> {
                val t = texto("", 16f, negritas = true, arriba = 10)
                val b = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; scaleY = 3f; progressTintList = ColorStateList.valueOf(Color.parseColor("#FF1A1A")); progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#552222")) }
                en.addView(b, LinearLayout.LayoutParams(MATCH_PARENT, px(28)).apply { topMargin = px(6) })
                barras[f.id] = t to b
                botones(*listOfNotNull("Cancelar" to f.cancelar, f.extra).toTypedArray())
            }
            Va.NADA -> {
                if (no != null) texto(no, 14f, "#FFB74D")
                if (!f.cabe) f.extra?.let { botones(it) }
                else if (f.id in dijoNo) { texto("No instalado", 15f, "#999999"); botones(*listOfNotNull("Instalar" to { dijoNo.remove(f.id); f.instalar() }, f.extra).toTypedArray()) }
                else {
                    botones("Instalar" to f.instalar, "No gracias" to { dijoNo.add(f.id); Unit }, fuerte = true)
                    f.extra?.let { botones(it) }
                }
            }
        }
    }
}
