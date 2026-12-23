package mx.ultron.voz

import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Pantalla CANVA Y DISEÑOS: haces uno nuevo, guardas los colores de tu negocio y abres los que ya tienes */
class CanvaActivity : Activity() {
    private lateinit var caja: LinearLayout
    private lateinit var scroll: ScrollView
    private val dp by lazy { resources.displayMetrics.density }
    private var nuevo = false
    private var haciendo = false
    private var tipo = Canva.Tipo.POST
    private var dicho = ""
    private var colores = listOf<String>()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ajustes.init(this)
        caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(20), px(16), px(20), px(24)) }
        scroll = ScrollView(this).apply { setBackgroundColor(Color.BLACK); isFillViewport = true; addView(caja, MATCH_PARENT, WRAP_CONTENT) }
        setContentView(scroll)
        if (b != null) { nuevo = b.getBoolean("nuevo"); tipo = Canva.Tipo.valueOf(b.getString("tipo") ?: "POST"); dicho = b.getString("dicho") ?: ""; colores = b.getStringArrayList("colores") ?: listOf() }
        pintar()
    }
    override fun onSaveInstanceState(b: Bundle) { super.onSaveInstanceState(b); b.putBoolean("nuevo", nuevo); b.putString("tipo", tipo.name); b.putString("dicho", dicho); b.putStringArrayList("colores", ArrayList(colores)) }
    override fun onResume() { super.onResume(); Sistema.appVisible = true; if (!nuevo) pintar() }
    override fun onPause() { Sistema.appVisible = false; super.onPause() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (nuevo) { nuevo = false; pintar() } else @Suppress("DEPRECATION") super.onBackPressed() }

    private fun pintar() {
        caja.removeAllViews()
        texto("CANVA Y DISEÑOS", 24f, "#FF2A2A", negritas = true).letterSpacing = 0.1f
        if (nuevo) formulario() else inicio()
    }

    // ================= Mis diseños =================
    private fun inicio() {
        boton("Nuevo diseño", arriba = 16) { nuevo = true; dicho = ""; colores = Canva.misColores(this); pintar(); scroll.scrollTo(0, 0) }

        titulo("MIS COLORES DEL NEGOCIO")
        val mios = Canva.misColores(this)
        texto(if (mios.isEmpty()) "Elige 3 colores. ULTRON los usará siempre." else "ULTRON los usa si no dices otros. Toca uno para cambiarlo.", 15f, "#AAAAAA")
        tresColores(mios) { l -> Canva.ponerColores(this, l); pintar() }

        titulo("MIS DISEÑOS")
        val l = Canva.disenos(this)
        if (l.isEmpty()) texto("Aún no hay diseños. También puedes decir: \"ULTRON, hazme un post para vender tacos a 25 pesos\".", 16f, "#AAAAAA", arriba = 4)
        for (d in l) tarjeta(d)
    }

    private fun tarjeta(d: Canva.Diseno) {
        texto("${d.tipo.nombre} · ${SimpleDateFormat("d MMM yyyy", Locale("es", "MX")).format(Date(d.fecha))}", 14f, "#AAAAAA", arriba = 14)
        val fondo = d.colores.first()
        caja.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(px(18), px(22), px(18), px(22))
            background = GradientDrawable().apply { setColor(Color.parseColor(fondo)); cornerRadius = px(12).toFloat(); setStroke(px(1), Color.parseColor("#444444")) }
            val letra = encima(fondo, d.colores.drop(1))
            fun renglon(t: String, tam: Float, negritas: Boolean, color: Int = letra, forma: String? = null) = addView(TextView(this@CanvaActivity).apply {
                text = t; textSize = tam; gravity = Gravity.CENTER; setTextColor(color); if (negritas) typeface = Typeface.DEFAULT_BOLD
                if (forma != null) { background = GradientDrawable().apply { setColor(Color.parseColor(forma)); cornerRadius = px(20).toFloat() }; setPadding(px(16), px(6), px(16), px(6)) }
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { if (childCount > 0) topMargin = px(8) })
            renglon(d.titulo, 26f, true)
            if (d.texto.isNotEmpty()) renglon(d.texto, 16f, false)
            val pastilla = d.colores.lastOrNull { contraste(Color.parseColor(it), Color.parseColor(fondo)) >= 1.6 } ?: "#111111"
            if (d.llamado.isNotEmpty()) renglon(d.llamado, 15f, true, encima(pastilla, emptyList()), pastilla)
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(4) })
        texto("Colores: ${d.colores.joinToString(", ") { Canva.nombreColor(it) }}\nImagen sugerida: ${d.imagen}\nTamaño: ${d.tipo.medida}", 14f, "#AAAAAA", arriba = 6)
        boton("Abrir en Canva") {
            if (Canva.abrir(this, d) == Sistema.NO_ABRIO) aviso("No se pudo abrir Canva. El texto quedó copiado.")
        }
        val fila = LinearLayout(this)
        caja.addView(fila, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        chico(fila, "Copiar texto") { Canva.copiar(this, d); aviso("Texto copiado.") }
        chico(fila, "Borrar") {
            AlertDialog.Builder(this).setTitle("¿Borrar este diseño?").setMessage(d.titulo).setPositiveButton("Borrar") { _, _ -> Canva.borrar(this, d); pintar() }.setNegativeButton("Cancelar", null).show()
        }
    }

    // ================= Nuevo diseño =================
    private fun formulario() {
        titulo("¿PARA QUÉ ES?")
        Canva.Tipo.values().toList().chunked(3).forEach { tres ->
            val fila = LinearLayout(this)
            caja.addView(fila, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            for (t in tres) chico(fila, t.nombre, rojo = t == tipo) { tipo = t; pintar() }.contentDescription = t.nombre + if (t == tipo) ", elegido" else ""
        }
        titulo(when (tipo) { Canva.Tipo.LOGO -> "NOMBRE DEL LOGO"; Canva.Tipo.MENU -> "PRODUCTOS Y PRECIOS"; else -> "¿QUÉ QUIERES QUE DIGA?" })
        val e = EditText(this).apply {
            hint = when (tipo) { Canva.Tipo.LOGO -> "Ejemplo: Tacos Don Beto"; Canva.Tipo.MENU -> "Ejemplo: tacos 25, refresco 20"; else -> "Ejemplo: tacos a 25 pesos" }
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            textSize = 18f; setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#999999")); minHeight = px(52); maxLines = 5
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FF1A1A")); setText(dicho); setSelection(text.length)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun afterTextChanged(s: android.text.Editable) { dicho = s.toString() }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
            })
        }
        caja.addView(e, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        texto("Escribe el precio si quieres que salga. ULTRON no inventa precios.", 14f, "#AAAAAA", arriba = 4)
        titulo("COLORES")
        tresColores(colores) { colores = it; pintar() }
        boton(if (haciendo) "Preparando tu diseño…" else "Crear diseño", arriba = 20) {
            if (haciendo) return@boton
            if (dicho.isBlank()) { e.error = "Escribe qué quieres que diga."; e.requestFocus(); return@boton }
            if (Historial.trabajando != null) { aviso("Un momento. La tarea anterior sigue en proceso."); return@boton }
            haciendo = true
            val q = Canva.Pedido(tipo, dicho.trim(), exacto = true, colores = colores.filter { it.isNotEmpty() })
            pintar()
            Canva.preparar(applicationContext, q) { haciendo = false; nuevo = false; if (!isDestroyed) { pintar(); scroll.scrollTo(0, 0); aviso("Diseño listo. Toca Abrir en Canva.") } }
        }
        boton("Cancelar", rojo = false) { nuevo = false; pintar() }
    }

    // ================= Piezas =================
    /** Tres cuadros de color. Se guardan los que haya, en orden. */
    private fun tresColores(ya: List<String>, usar: (List<String>) -> Unit) {
        val fila = LinearLayout(this)
        caja.addView(fila, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(8) })
        for (i in 0 until 3) {
            val hex = ya.getOrNull(i)
            fila.addView(TextView(this).apply {
                text = if (hex == null) "+ Color ${i + 1}" else Canva.nombreColor(hex).replaceFirstChar { it.uppercase() }
                textSize = 15f; gravity = Gravity.CENTER; setTextColor(if (hex == null) Color.WHITE else encima(hex, emptyList()))
                contentDescription = "Color ${i + 1}: " + (hex?.let { Canva.nombreColor(it) } ?: "sin elegir")
                background = GradientDrawable().apply { setColor(Color.parseColor(hex ?: "#1A1A1A")); cornerRadius = px(10).toFloat(); setStroke(px(1), Color.parseColor("#777777")) }
                setOnClickListener { elegir(i, ya, usar) }
            }, LinearLayout.LayoutParams(0, px(56), 1f).apply { if (i > 0) marginStart = px(8) })
        }
    }
    private fun elegir(i: Int, ya: List<String>, usar: (List<String>) -> Unit) {
        val nombres = Canva.COLORES.keys.toList()
        AlertDialog.Builder(this).setTitle("Color ${i + 1}").setAdapter(object : android.widget.ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, nombres) {
            override fun getView(n: Int, v: View?, g: android.view.ViewGroup): View = (super.getView(n, v, g) as TextView).apply {
                val hex = Canva.COLORES[nombres[n]]!!
                text = Canva.nombreColor(hex).replaceFirstChar { it.uppercase() }; setBackgroundColor(Color.parseColor(hex)); setTextColor(encima(hex, emptyList()))
            }
        }) { _, n -> val l = ya.toMutableList(); val hex = Canva.COLORES[nombres[n]]!!; if (i < l.size) l[i] = hex else l.add(hex); usar(l.distinct()) }.setNegativeButton("Cancelar", null).show()
    }

    private fun canal(v: Int): Double { val x = v / 255.0; return if (x <= 0.03928) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4) }
    private fun luz(c: Int) = 0.2126 * canal(Color.red(c)) + 0.7152 * canal(Color.green(c)) + 0.0722 * canal(Color.blue(c))
    private fun contraste(a: Int, b: Int): Double { val x = luz(a); val y = luz(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }
    /** Uno de tus colores que sí se lea sobre [fondo]; si ninguno, blanco o negro */
    private fun encima(fondo: String, otros: List<String>): Int {
        val f = Color.parseColor(fondo)
        return otros.map { Color.parseColor(it) }.firstOrNull { contraste(it, f) >= 4.0 } ?: if (contraste(Color.WHITE, f) >= 3.5) Color.WHITE else Color.BLACK
    }

    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
    private fun px(n: Int) = (n * dp).toInt()
    private fun texto(t: String, tam: Float, color: String = "#FFFFFF", negritas: Boolean = false, arriba: Int = 0) = TextView(this).apply {
        text = t; textSize = tam; setTextColor(Color.parseColor(color)); if (negritas) typeface = Typeface.DEFAULT_BOLD
        caja.addView(this, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(arriba) })
    }
    private fun titulo(t: String) = texto(t, 14f, "#FF5A5A", negritas = true, arriba = 24).apply { letterSpacing = 0.1f }
    private fun vestir(b: Button, t: String, rojo: Boolean, alTocar: () -> Unit) = b.apply {
        text = t; isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE); minHeight = px(52)
        backgroundTintList = ColorStateList.valueOf(Color.parseColor(if (rojo) "#FF1A1A" else "#330000")); setOnClickListener { alTocar() }
    }
    private fun boton(t: String, rojo: Boolean = true, arriba: Int = 6, alTocar: () -> Unit) = vestir(Button(this), t, rojo, alTocar).also { caja.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(arriba) }) }
    private fun chico(fila: LinearLayout, t: String, rojo: Boolean = false, alTocar: () -> Unit) = vestir(Button(this), t, rojo, alTocar).also { fila.addView(it, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }
}
