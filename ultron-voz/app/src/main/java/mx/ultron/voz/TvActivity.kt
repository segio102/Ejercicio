package mx.ultron.voz

import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** CONTROL DE TV: buscar, emparejar con el código que enseña la TV y el control con botones */
class TvActivity : Activity() {
    private lateinit var caja: LinearLayout
    private var estado: TextView? = null
    private val dp by lazy { resources.displayMetrics.density }
    private enum class Paso { CONTROL, BUSCANDO, LISTA, CODIGO }
    private var paso = Paso.CONTROL
    private val vistas = ArrayList<ControlTv.Tv>()
    private var elegida: ControlTv.Tv? = null
    private var aviso = ""
    private var ocupado = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ajustes.init(this)
        caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(20), px(16), px(20), px(24)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.BLACK); isFillViewport = true; addView(caja, MATCH_PARENT, WRAP_CONTENT) })
        if (ControlTv.tv == null || intent.getBooleanExtra("buscar", false)) buscar() else pintar()
    }
    override fun onNewIntent(i: android.content.Intent) { super.onNewIntent(i); if (i.getBooleanExtra("buscar", false) && paso != Paso.CODIGO) buscar() }
    override fun onResume() {
        super.onResume(); Sistema.appVisible = true
        ControlTv.alCambiar = { pintarEstado() }
        if (paso == Paso.CONTROL && ControlTv.tv != null) { aviso = ""; ControlTv.conectarse(this) { decir(it) } }
    }
    override fun onPause() { Sistema.appVisible = false; ControlTv.alCambiar = null; ControlTv.soltarLuego(); super.onPause() }
    override fun onDestroy() { ControlTv.dejarDeBuscar(); if (paso == Paso.CODIGO) ControlTv.cancelarCodigo(); super.onDestroy() }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            paso == Paso.CODIGO -> { ControlTv.cancelarCodigo(); paso = Paso.LISTA; aviso = ""; pintar() }
            paso != Paso.CONTROL && ControlTv.tv != null -> { ControlTv.dejarDeBuscar(); paso = Paso.CONTROL; aviso = ""; pintar() }
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    private fun buscar() {
        vistas.clear(); aviso = ""; paso = Paso.BUSCANDO; pintar()
        ControlTv.buscar(this, { vistas.add(it); pintar() }) { n ->
            paso = Paso.LISTA
            if (n == 0) { aviso = ControlTv.NO_HAY; Voz.decir(aviso) }
            pintar()
        }
    }

    private fun elegir(t: ControlTv.Tv) {
        if (ocupado) return
        ControlTv.dejarDeBuscar(); ocupado = true; elegida = t; paso = Paso.LISTA; aviso = "Conectando con ${t.nombre}..."; pintar()
        ControlTv.emparejar(this, t) { e ->
            ocupado = false
            if (isDestroyed) { ControlTv.cancelarCodigo(); return@emparejar }
            aviso = e.orEmpty()
            if (e == null) { paso = Paso.CODIGO; Voz.decir(PIDE) } else Voz.decir(e)
            pintar()
        }
    }

    private fun mandarCodigo(e: EditText) {
        if (ocupado) return
        ocupado = true
        ControlTv.codigo(e.text.toString()) { r ->
            ocupado = false
            if (r != null) { e.error = r; Voz.decir(r) }
            else { paso = Paso.CONTROL; aviso = ""; pintar(); Voz.decir("TV emparejada."); ControlTv.conectarse(this) { decir(it) } }
        }
    }

    private fun decir(t: String?) { aviso = t.orEmpty(); pintarEstado() }
    private fun pintarEstado() {
        val on = ControlTv.encendida
        estado?.text = aviso.ifEmpty { when (on) { true -> "Conectada"; false -> "Conectada. La TV está apagada."; null -> "Conectando..." } }
        estado?.setTextColor(Color.parseColor(if (aviso.isEmpty()) "#AAAAAA" else "#FFB74D"))
    }

    private fun pintar() {
        caja.removeAllViews(); estado = null
        texto("CONTROL DE TV", 24f, "#FF2A2A", true).letterSpacing = 0.1f
        // El código no debe quedarse en capturas ni en recientes
        if (paso == Paso.CODIGO) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        when (paso) {
            Paso.CONTROL -> control()
            Paso.BUSCANDO, Paso.LISTA -> {
                texto(if (paso == Paso.BUSCANDO) "Buscando TV en la red WiFi..." else if (vistas.isEmpty()) "Sin resultados" else "Seleccione su TV", 18f, negritas = true, arriba = 20)
                if (aviso.isNotEmpty()) texto(aviso, 16f, "#FFB74D", arriba = 8)
                for (t in vistas) boton(caja, "📺  ${t.nombre}", alto = 60) { elegir(t) }.apply { isEnabled = !ocupado }
                if (paso == Paso.LISTA) boton(caja, "Buscar TV", rojo = vistas.isEmpty()) { buscar() }.isEnabled = !ocupado
                texto("El celular y la TV deben estar en la misma red WiFi.", 15f, "#AAAAAA", arriba = 16)
            }
            Paso.CODIGO -> {
                texto(elegida?.nombre.orEmpty(), 16f, "#AAAAAA", arriba = 20)
                texto(PIDE, 22f, negritas = true, arriba = 4)
                val e = campo("4A7F2C").apply {
                    id = R.id.codigoTv; textSize = 26f; letterSpacing = 0.3f; filters = arrayOf(InputFilter.LengthFilter(7), InputFilter.AllCaps())
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS; imeOptions = EditorInfo.IME_ACTION_DONE
                    setOnEditorActionListener { _, a, _ -> if (a == EditorInfo.IME_ACTION_DONE) { mandarCodigo(this); true } else false }
                    requestFocus()
                }
                boton(caja, "Emparejar", rojo = true) { mandarCodigo(e) }
                boton(caja, "Cancelar") { @Suppress("DEPRECATION") onBackPressed() }
            }
        }
    }

    // ================= El control =================
    private fun tecla(k: Int) = ControlTv.tecla(this, k) { decir(it) }

    private fun control() {
        val t = ControlTv.tv ?: return
        texto(t.nombre, 18f, negritas = true, arriba = 8)
        estado = texto("", 15f); pintarEstado()

        fila(8).apply {
            boton(this, "Encendido", rojo = true, dice = "Encender o apagar la TV") {
                val prender = ControlTv.encendida != true
                aviso = if (prender) "Encendiendo la TV..." else ""; pintarEstado()
                ControlTv.encender(this@TvActivity, prender) { e, _ -> decir(e) }
            }
            boton(this, "Atrás") { tecla(ControlTv.ATRAS) }
            boton(this, "Inicio") { tecla(ControlTv.INICIO) }
        }
        fila(14).apply { hueco(this); boton(this, "▲", alto = 64, dice = "Arriba") { tecla(ControlTv.ARRIBA) }; hueco(this) }
        fila(0).apply {
            boton(this, "◀", alto = 64, dice = "Izquierda") { tecla(ControlTv.IZQUIERDA) }
            boton(this, "OK", rojo = true, alto = 64) { tecla(ControlTv.OK) }
            boton(this, "▶", alto = 64, dice = "Derecha") { tecla(ControlTv.DERECHA) }
        }
        fila(0).apply { hueco(this); boton(this, "▼", alto = 64, dice = "Abajo") { tecla(ControlTv.ABAJO) }; hueco(this) }

        titulo("VOLUMEN")
        fila(0).apply {
            boton(this, "−", dice = "Bajar volumen") { tecla(ControlTv.BAJA_VOL) }
            boton(this, "Silencio") { tecla(ControlTv.SILENCIO) }
            boton(this, "+", dice = "Subir volumen") { tecla(ControlTv.SUBE_VOL) }
        }
        titulo("CANAL")
        fila(0).apply { boton(this, "Bajar canal") { tecla(ControlTv.BAJA_CANAL) }; boton(this, "Subir canal") { tecla(ControlTv.SUBE_CANAL) } }
        titulo("APPS")
        fila(0).apply { for ((n, p) in ControlTv.APPS) boton(this, n) { ControlTv.app(this@TvActivity, p) { decir(it) } } }

        titulo("ESCRIBIR EN LA TV")
        val e = campo("Texto para buscar").apply { id = R.id.textoTv; imeOptions = EditorInfo.IME_ACTION_SEND }
        fun mandar() { val x = e.text.toString().trim(); if (x.isNotEmpty()) ControlTv.escribir(this, x) { r -> decir(r); if (r == null) e.setText("") else e.error = r } }
        e.setOnEditorActionListener { _, a, _ -> if (a == EditorInfo.IME_ACTION_SEND) { mandar(); true } else false }
        fila(0).apply {
            boton(this, "Enviar", rojo = true) { mandar() }
            boton(this, "Borrar") { tecla(ControlTv.BORRAR) }
            boton(this, "Buscar") { tecla(ControlTv.ENTRAR) }
        }
        texto("Seleccione primero el campo de búsqueda en la TV.", 14f, "#AAAAAA", arriba = 4)

        titulo("CONEXIÓN")
        boton(caja, "Buscar otra TV") { buscar() }
        boton(caja, "Olvidar esta TV") {
            AlertDialog.Builder(this).setTitle("¿Olvidar ${t.nombre}?").setMessage("Para usarla de nuevo deberá ingresar un código.")
                .setPositiveButton("Olvidar") { _, _ -> ControlTv.olvidar(); finish() }.setNegativeButton("Cancelar", null).show()
        }
    }

    // ================= Piezas =================
    private fun px(n: Int) = (n * dp).toInt()
    private fun texto(t: String, tam: Float, color: String = "#FFFFFF", negritas: Boolean = false, arriba: Int = 0) = TextView(this).apply {
        text = t; textSize = tam; setTextColor(Color.parseColor(color)); if (negritas) typeface = Typeface.DEFAULT_BOLD
        caja.addView(this, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(arriba) })
    }
    private fun titulo(t: String) = texto(t, 14f, "#FF5A5A", true, 18).apply { letterSpacing = 0.1f }
    private fun fila(arriba: Int) = LinearLayout(this).apply { isBaselineAligned = false; caja.addView(this, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(arriba) }) }
    private fun hueco(f: LinearLayout) = f.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
    private fun boton(donde: LinearLayout, t: String, rojo: Boolean = false, alto: Int = 56, dice: String? = null, alTocar: () -> Unit) = Button(this).apply {
        text = t; contentDescription = dice; isAllCaps = false; textSize = if (t.length < 3) 22f else 16f; setTextColor(Color.WHITE); minHeight = px(alto); minWidth = 0; minimumWidth = 0; setPadding(px(4), 0, px(4), 0)
        backgroundTintList = ColorStateList.valueOf(Color.parseColor(if (rojo) "#FF1A1A" else "#330000"))
        setOnClickListener { alTocar() }
        donde.addView(this, if (donde === caja) LinearLayout.LayoutParams(MATCH_PARENT, px(alto)).apply { topMargin = px(6) } else LinearLayout.LayoutParams(0, px(alto), 1f))
    }
    private fun campo(ejemplo: String) = EditText(this).apply {
        hint = ejemplo; textSize = 18f; setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#999999")); minHeight = px(52); isSingleLine = true
        backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FF1A1A"))
        caja.addView(this, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(4) })
    }
    companion object { const val PIDE = "Ingrese el código que muestra la TV" }
}
