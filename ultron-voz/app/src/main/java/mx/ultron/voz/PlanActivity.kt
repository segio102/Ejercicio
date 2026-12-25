package mx.ultron.voz

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Tu plan: qué trae GRATIS, qué trae PRO, cuánto llevas hoy y PRO gratis con tu key de Gemini o de Groq. El código de PRO está dormido: su lugar solo sale con COBRAR_PRO. Aquí no se pide ninguna tarjeta. */
class PlanActivity : Activity() {
    private lateinit var caja: LinearLayout
    private val dp by lazy { resources.displayMetrics.density }
    private fun px(n: Int) = (n * dp).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ajustes.init(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)      // el código no sale en capturas
        caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(16), px(16), px(16), px(28)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.BLACK); isFillViewport = true; addView(caja, MATCH_PARENT, WRAP_CONTENT) })
    }
    override fun onResume() { super.onResume(); Sistema.appVisible = true; Plan.alCambiar = { if (!isFinishing) pintar() }; pintar(); Plan.revisarKey(this) }
    override fun onPause() { Plan.alCambiar = null; Sistema.appVisible = false; super.onPause() }

    private fun texto(t: String, tam: Float, color: String = "#FFFFFF", negritas: Boolean = false, arriba: Int = 8, en: LinearLayout = caja) = TextView(this).apply {
        text = t; textSize = tam; setTextColor(Color.parseColor(color)); if (negritas) setTypeface(null, Typeface.BOLD)
    }.also { en.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(arriba) }) }
    private fun boton(t: String, fuerte: Boolean, en: LinearLayout = caja, al: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; textSize = 17f; setTextColor(Color.WHITE)
        backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor(if (fuerte) "#FF1A1A" else "#330000"))
        setOnClickListener { al() }
    }.also { en.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, px(60)).apply { topMargin = px(12) }) }
    private fun tarjeta() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundResource(R.drawable.tarjeta); setPadding(px(18), px(16), px(18), px(20)) }
        .also { caja.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(14) }) }

    private fun pintar() {
        caja.removeAllViews()
        val pro = Plan.pro
        texto("TU PLAN", 24f, "#FF2A2A", negritas = true, arriba = 0).letterSpacing = 0.1f
        val yo = tarjeta()
        Metal.letras(texto(Plan.nombre, 34f, "#FF2A2A", negritas = true, arriba = 0, en = yo))
        if (pro) texto("Todo ilimitado, sin anuncios y al instante.", 16f, "#DDDDDD", en = yo)
        else {
            texto("Hoy llevas ${Plan.preguntas} de ${Plan.PREGUNTAS + Plan.extras} preguntas, ${Plan.comandos} de ${Plan.COMANDOS} comandos y ${Plan.audios} de ${Plan.AUDIOS} audios.", 16f, "#DDDDDD", en = yo)
            if (Plan.extras < Plan.EXTRAS) boton("Ver un anuncio: +1 pregunta", false, yo) { Plan.anuncio(this, true) }
        }
        if (!Plan.conCodigo) tarjetaKey()
        val t = tarjeta()
        fila(t, "", "GRATIS", "PRO", true)
        for ((a, b, c) in listOf(
            Triple("Preguntas al día", "${Plan.PREGUNTAS}", "Ilimitadas"), Triple("Comandos al día", "${Plan.COMANDOS}", "Ilimitados"), Triple("Audios al día", "${Plan.AUDIOS}", "Ilimitados"),
            Triple("Respuesta", "5 a 8 s", "Al instante"), Triple("Anuncios", "Sí", "No"), Triple("Cerebros del celular", "3 Normales", "Los 6, con Coder"),
            Triple("Código", "No", "Sí"), Triple("Internet en vivo", "No", "Sí"), Triple("Fotos y archivos", "No", "Sí"), Triple("Se acuerda de la plática", "No", "Sí"),
            Triple("Voz", "Ultron", "Ultron, Gojo o la tuya"), Triple("Modo Escuela", "Lecciones y ejercicios", "También examen, refuerzo y resúmenes"),
            Triple("Precio", "$0", Plan.PRECIO))) if (a != "Precio" || Plan.COBRAR_PRO) fila(t, a, b, c)
        if (!Plan.COBRAR_PRO || Plan.conCodigo) return
        val k = tarjeta()
        texto("¿Tienes código de PRO?", 18f, negritas = true, arriba = 0, en = k)
        val campo = EditText(this).apply {
            hint = "Escribe tu código"; textSize = 18f; setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#888888"))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
            Metal.ranura(this)
        }
        k.addView(campo, LinearLayout.LayoutParams(MATCH_PARENT, px(56)).apply { topMargin = px(10) })
        var b: Button? = null
        b = boton("ACTIVAR PRO", true, k) {
            val x = campo.text.toString()
            b?.isEnabled = false; b?.text = "Revisando..."
            Skills.hilo.execute {
                val bien = Plan.activar(x)
                runOnUiThread {
                    if (isFinishing) return@runOnUiThread
                    if (bien) { Toast.makeText(this, Plan.LISTO_PRO, Toast.LENGTH_LONG).show(); pintar(); if (Modulos.faltaEscoger) Modulos.abrir(this) }
                    else { b?.isEnabled = true; b?.text = "ACTIVAR PRO"; Toast.makeText(this, "Ese código no es.", Toast.LENGTH_SHORT).show() }
                }
            }
        }
        texto("Comprar PRO (${Plan.PRECIO}) todavía no se puede: se activa cuando ULTRON esté en Play Store. Aquí nunca se pide una tarjeta.", 14f, "#AAAAAA", arriba = 14, en = k)
    }

    /** PRO gratis con tu key. La key se pone en Ajustes, en KEYS: aquí no hay otro campo. */
    private fun tarjetaKey() {
        val g = tarjeta()
        if (Plan.porKey) {
            texto("PRO con tu key de ${Plan.conCuales}", 20f, negritas = true, arriba = 0, en = g)
            texto("Si te quedas sin key vuelves a GRATIS, pero no pierdes nada: tu avance, tus cerebros y tus módulos se quedan.", 16f, "#DDDDDD", en = g)
            for (x in Plan.pendientes()) texto(x, 16f, "#FF6A5E", en = g)
            boton("VER MI KEY EN AJUSTES", false, g) { aKeys() }
        } else {
            texto(Plan.MENSAJE_KEY, 20f, negritas = true, arriba = 0, en = g)
            for (x in Plan.pendientes()) texto(x, 16f, "#FF6A5E", en = g)
            Enlaces.poner(texto("Consíguela gratis aquí. Con una basta:\nGemini: https://aistudio.google.com/apikey\nGroq: https://console.groq.com/keys", 17f, "#DDDDDD", arriba = 12, en = g))
            boton("METER MI KEY", true, g) { aKeys() }
        }
        texto("La key es tuya y se guarda cifrada solo en tu cel. Google y Groq piden tener 18 años. Google, en su versión gratis, puede leer lo que mandas.", 14f, "#AAAAAA", arriba = 14, en = g)
    }
    private fun aKeys() = startActivity(android.content.Intent(this, AjustesActivity::class.java).putExtra("ir", "keys"))

    private fun fila(en: LinearLayout, a: String, b: String, c: String, titulo: Boolean = false) {
        val f = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, px(7), 0, px(7)) }
        fun celda(t: String, peso: Float, color: String) = f.addView(TextView(this).apply { text = t; textSize = 14.5f; setPadding(0, 0, px(8), 0); setTextColor(Color.parseColor(color)); if (titulo) setTypeface(null, Typeface.BOLD) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, peso))
        celda(a, 1.05f, "#BBBBBB"); celda(b, 1f, if (titulo) "#CCCCCC" else "#FFFFFF"); celda(c, 1.05f, "#FF6A5E")
        en.addView(f, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }
}

/** El anuncio de GRATIS. Es el de ULTRON PRO; cuando haya cuenta de AdMob, aquí van los de Google. */
class AnuncioActivity : Activity() {
    private var faltan = SEGUNDOS
    private lateinit var cerrar: Button
    private var visto = false
    companion object { @JvmField var SEGUNDOS = 5 }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Ajustes.init(this)
        Plan.viendo(true)
        faltan = b?.getInt("faltan") ?: SEGUNDOS
        val dp = resources.displayMetrics.density
        fun px(n: Int) = (n * dp).toInt()
        val caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(px(22), px(18), px(22), px(22)); setBackgroundColor(Color.BLACK) }
        fun texto(t: String, tam: Float, color: String, arriba: Int, negritas: Boolean = true) = TextView(this).apply { text = t; textSize = tam; gravity = Gravity.CENTER; setTextColor(Color.parseColor(color)); if (negritas) setTypeface(null, Typeface.BOLD) }
            .also { caja.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(arriba) }) }
        texto("ANUNCIO", 12f, "#999999", 0).letterSpacing = 0.2f
        val foto = android.widget.ImageView(this).apply { scaleType = android.widget.ImageView.ScaleType.CENTER_CROP; contentDescription = "ULTRON"
            try { setImageBitmap(assets.open("metal/avatar.webp").use { android.graphics.BitmapFactory.decodeStream(it) }) } catch (_: Exception) { } }
        caja.addView(foto, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = px(12) })
        Metal.letras(texto("ULTRON PRO", 34f, "#FF2A2A", 16))
        texto("Preguntas ilimitadas, respuesta al instante, código, fotos e internet en vivo. Sin anuncios.", 17f, "#EEEEEE", 8, negritas = false)
        texto(if (Plan.COBRAR_PRO) Plan.PRECIO else Plan.MENSAJE_KEY, if (Plan.COBRAR_PRO) 24f else 19f, "#FFFFFF", 10)
        fun boton(t: String, color: String, al: () -> Unit) = Button(this).apply { text = t; isAllCaps = false; textSize = 17f; setTextColor(Color.WHITE); backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor(color)); setOnClickListener { al() } }
            .also { caja.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, px(60)).apply { topMargin = px(12) }) }
        boton(if (Plan.COBRAR_PRO) "Ver PRO" else "PRO gratis con mi key", "#FF1A1A") { Plan.abrir(this); finish() }
        cerrar = boton("", "#330000") { if (faltan <= 0) finish() }
        setContentView(caja)
        contar()
    }

    private val reloj = Runnable { faltan--; contar() }
    private fun contar() {
        cerrar.removeCallbacks(reloj)
        cerrar.isEnabled = faltan <= 0
        cerrar.text = if (faltan <= 0) "Cerrar" else "Cerrar en $faltan"
        if (faltan > 0) cerrar.postDelayed(reloj, 1000)
        else if (!visto) { visto = true; if (intent.getBooleanExtra("premio", false) && Plan.premio()) { cerrar.text = "Cerrar: ya tienes 1 pregunta más" } }
    }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putInt("faltan", faltan) }
    override fun onResume() { super.onResume(); Sistema.appVisible = true }
    override fun onPause() { Sistema.appVisible = false; super.onPause() }
    override fun onDestroy() { cerrar.removeCallbacks(reloj); Plan.viendo(false); super.onDestroy() }
}
