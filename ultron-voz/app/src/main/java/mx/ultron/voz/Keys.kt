package mx.ultron.voz

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.text.InputType
import android.text.SpannableString
import android.text.style.RelativeSizeSpan
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

/**
 * Las keys de ULTRON y su tarjeta en Ajustes: todas con el mismo diseño, una abajo de otra, y un solo GUARDAR KEYS.
 * Key puesta = ya se usa sola, sin preguntar. Al guardar se prueban. Nunca se enseñan completas.
 */
object Keys {
    const val SIN_FISH = "Sin key de Fish: usa la voz del celular"
    /** Por qué suena la voz del celular, en otra línea. "" = suena la de Fish */
    fun faltaVoz() = if (!Modulos.voz) "\nTe falta instalar Voz de Ultron en Módulos: suena la del celular" else if (Ajustes.keyFish.isEmpty()) "\n$SIN_FISH" else ""
    class Una(val nombre: String, val voz: String, val de: () -> String, val guardar: (String) -> String?, val borrar: () -> Unit, val probar: (((String) -> Unit) -> Unit)?) {
        /** Cómo se lee en Ajustes. Por dentro se compara con [nombre]. */
        val titulo get() = if (nombre == "NVIDIA") "NVIDIA (Nemotron)" else nombre
    }

    private fun atras(que: () -> String): ((String) -> Unit) -> Unit = { listo -> thread { val r = que(); android.os.Handler(android.os.Looper.getMainLooper()).post { listo(r) } } }

    /** Igual que Gemini.probar: si sirve, da PRO */
    private fun probarGroq() = when (Plan.revisaGroq()) {
        true -> { GroqTurbo.olvidarFallas(); "PRO activado: tu key de Groq sirve ✅" + if (Modulos.faltaEscoger) ". Escoge qué instalar en Módulos" else "" }
        false -> "Esa key no sirve" + if (Plan.pro) "" else ". Estás en GRATIS"
        null -> Plan.SE_REVISA
    }

    val TODAS = listOf(
        Una("NVIDIA", Nvidia.ENV, { Llaves.de(Nvidia.ID) }, { Nvidia.guardar(it) }, { Nvidia.borrar() }, atras { Nvidia.probar() }),
        Una("Groq", "groq|grok|groc|grock|grog|croq", { GroqTurbo.key }, { GroqTurbo.guardar(it) }, { GroqTurbo.borrar() }, atras { probarGroq() }),
        Una("Gemini", "gemini|geminis|yemini", { Llaves.de(Gemini.ID) }, { Llaves.deOtro(it, "Gemini") ?: Llaves.guardar(Gemini.ID, it) }, { Llaves.borrar(Gemini.ID) }, atras { Gemini.probar() }),
        Una("Tavily", "tavily|tavili|tabili|tavely", { Llaves.de(Tavily.ID) }, { Llaves.deOtro(it, "Tavily") ?: Llaves.guardar(Tavily.ID, it) }, { Llaves.borrar(Tavily.ID) }, atras { Tavily.probar() }),
        Una("Fish Audio", "fish|fish audio|fis", { Ajustes.keyFish }, { Llaves.guardar(Llaves.FISH, it) }, { Ajustes.keyFish = "" }, null))

    /** null = guardada. La de NVIDIA en el campo de otro no se guarda: se le mandaría al servicio equivocado. */
    private fun guardar(u: Una, texto: String): String? {
        val k = texto.trim()
        if (u.nombre != "NVIDIA" && k.startsWith("nvapi-")) return "Esa es la key de NVIDIA, no la de ${u.nombre}."
        if (u.nombre == "Fish Audio") Llaves.deOtro(k, u.nombre)?.let { return it }
        return u.guardar(k).also { if (it == null) Fallas.olvida(u.nombre) }
    }

    /** Donde se teclea una key: no sale en capturas, el teclado no la aprende y Android no guarda copia de lo que escribes */
    fun cuidar(a: Activity, vararg campos: EditText) {
        a.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        for (c in campos) { c.isSaveEnabled = false; c.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO; c.imeOptions = c.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING }
    }

    /** Qué cerebro contesta el chat: tres botones y se ve cuál está puesto. Regresa cómo volverlos a pintar. */
    private fun cerebro(a: Activity, pon: (View, Int, Int) -> Unit, boton: (String, String, Int, Int, () -> Unit) -> Button, aviso: (String) -> Unit): () -> Unit {
        pon(TextView(a).apply { text = "Cerebro: ¿quién contesta el chat?"; textSize = 18f; setTextColor(Color.WHITE); setTypeface(null, Typeface.BOLD) }, 0, 8)
        val l = ArrayList<Pair<Cerebro.Quien, Button>>()
        val dice = TextView(a).apply { textSize = 15f }
        fun pintar() {
            val va = Cerebro.escogido
            for ((q, b) in l) {
                b.text = if (q == va) "✓ ${q.nombre}" else q.nombre
                b.contentDescription = "Cerebro ${q.nombre}" + if (q == va) ", puesto" else ""
                b.backgroundTintList = ColorStateList.valueOf(Color.parseColor(if (q == va) "#FF1A1A" else "#330000"))
            }
            val falta = Cerebro.faltaDe(va).let { if (it.isNotEmpty() && (GroqTurbo.prendido || Gemini.hay || Nvidia.hay)) "$it Mientras, contestan tus otras keys." else it }
            dice.setTextColor(Color.parseColor(if (falta.isEmpty()) "#BBBBBB" else "#FFB74D"))
            dice.text = falta.ifEmpty { when (va) {
                Cerebro.Quien.AUTO -> "Escojo solo, según lo que pidas y las keys que tengas."
                Cerebro.Quien.GEMINI -> "Gemini contesta primero. Si no puede, siguen tus otras keys."
                Cerebro.Quien.NEMOTRON -> "Es el principal. Contesta Nemotron, de NVIDIA. Si no puede, sigue otro solo, sin avisarte. Lo que preguntas y las fotos que le pides revisar se mandan a NVIDIA." +
                    if (Plan.pro) "" else " La key de NVIDIA no da PRO: sigues en GRATIS."
            } }
        }
        for (q in Cerebro.Quien.values()) l.add(q to boton(q.nombre, "#330000", 60, 8) { Cerebro.elegido = q; pintar(); aviso(Cerebro.faltaDe(q).ifEmpty { "Cerebro: ${q.nombre}" }) }.apply { isAllCaps = false; textSize = 18f })
        pon(dice, 0, 6)
        pintar()
        return ::pintar
    }

    /** Los modelos de NVIDIA, abajo de su key. Regresa cómo guardarlos: null = no cambiaste nada, "" = guardados, o qué está mal. */
    private fun modelos(a: Activity, key: EditText, pon: (View, Int, Int) -> Unit, boton: (String, String, Int, Int, () -> Unit) -> Button, pinta: () -> Unit): () -> String? {
        val dp = a.resources.displayMetrics.density
        fun letra(t: String, tam: Float, color: String) = TextView(a).apply { text = t; textSize = tam; setTextColor(Color.parseColor(color)) }
        val campos = listOf(false to "Modelo NVIDIA", true to "Modelo NVIDIA para fotos").map { (foto, titulo) ->
            pon(letra(titulo, 16f, "#FFFFFF"), 0, 12)
            foto to EditText(a).apply {
                textSize = 14f; hint = if (foto) Nvidia.FOTO else Nvidia.TEXTO; contentDescription = titulo
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                minimumHeight = (52 * dp).toInt(); setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#888888")); cuidar(a, this)
                setText(Nvidia.propio(foto))
            }.also { pon(it, 0, 0) }
        }
        pon(letra("Vacío = el que ya viene. Cámbialo solo si NVIDIA lo quita.", 14f, "#BBBBBB"), 0, 2)
        val dice = letra("", 15f, "#FFFFFF")
        val guarda = {
            var cambio = false; var mal = ""
            for ((foto, campo) in campos) {
                val era = Nvidia.propio(foto)
                val falla = Nvidia.ponModelo(foto, campo.text.toString())
                if (falla != null) { mal = falla; if ("key" in falla) campo.setText(era) else campo.requestFocus() }      // la key no se queda a la vista
                else { campo.setText(Nvidia.propio(foto)); if (Nvidia.propio(foto) != era) cambio = true }
            }
            dice.text = mal
            if (cambio) pinta()
            mal.ifEmpty { if (cambio) "" else null }
        }
        lateinit var b: Button
        b = boton("Probar modelos", "#330000", 56, 6) {
            if (key.text.isNotBlank()) { dice.text = "Primero toca GUARDAR KEYS"; return@boton }
            if (!guarda().isNullOrEmpty()) return@boton
            if (!Nvidia.hay) { dice.text = Cerebro.falta("NVIDIA"); return@boton }
            dice.text = "Probando…"; b.isEnabled = false
            atras { Nvidia.probarModelos() }.invoke { r -> dice.text = r; b.isEnabled = true; pinta() }
        }.apply { isAllCaps = false }
        pon(dice, 0, 4)
        return guarda
    }

    /** La tarjeta KEYS, hasta arriba de Ajustes */
    fun ajustes(a: Activity) {
        val dp = a.resources.displayMetrics.density
        val caja = a.findViewById<LinearLayout>(R.id.cajaKeys)

        fun pon(x: View, alto: Int, arriba: Int) = caja.addView(x, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, if (alto > 0) (alto * dp).toInt() else ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (arriba * dp).toInt() })
        fun boton(t: String, color: String, alto: Int, arriba: Int, al: () -> Unit) = Button(a).apply {
            text = t; setTextColor(Color.WHITE); backgroundTintList = ColorStateList.valueOf(Color.parseColor(color)); setOnClickListener { al() }
        }.also { pon(it, alto, arriba) }
        fun aviso(t: String) = Toast.makeText(a, t, Toast.LENGTH_LONG).show()

        val alDia = ArrayList<() -> Unit>()
        val pintaCerebro = cerebro(a, ::pon, ::boton, ::aviso)
        alDia.add(pintaCerebro)
        var guardaModelos: () -> String? = { null }
        val renglones = TODAS.map { u ->
            val estado = TextView(a).apply { textSize = 16f; setTextColor(Color.WHITE) }
            val campo = EditText(a).apply {
                textSize = 16f
                hint = SpannableString("Pega la key de ${u.titulo} (vacío = no cambiar)").apply { setSpan(RelativeSizeSpan(0.75f), 0, length, 0) }      // que se lea completo
                contentDescription = "Tu key de ${u.titulo}"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; typeface = Typeface.DEFAULT      // si no, sale en letra de máquina
                minimumHeight = (52 * dp).toInt(); setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#666666"))
                cuidar(a, this)
                tag = "key ${u.nombre}"      // así lo encuentra "Abrir KEYS"
            }
            var dice = ""
            fun pintar(nota: String = "") {
                dice = nota
                estado.text = "${u.titulo}: " + (if (u.de().isEmpty()) "✗ sin key" else "✓ con key") + nota.ifEmpty { Plan.estado(u.nombre) }.let { if (it.isEmpty()) "" else "\n$it" } +
                    (if (u.de().isEmpty()) "" else Fallas.ultima(u.nombre).let { if (it.isEmpty()) "" else "\n$it" })      // la causa de verdad, para diagnosticar: solo se ve aquí
                pintaCerebro()
                if (u.probar == null) a.findViewById<TextView>(R.id.estadoVoz)?.let { it.text = it.text.toString().substringBefore('\n') + faltaVoz() }
            }
            pon(estado, 0, 18); pon(campo, 0, 0)
            val sitio = Nvidia.SITIOS.getValue(u.nombre)
            pon(TextView(a).apply {
                text = "Sácala ${if (u.nombre == "Fish Audio") "" else "gratis "}en $sitio"; textSize = 15f; setTextColor(Color.parseColor("#FF8A80")); paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
                minimumHeight = (48 * dp).toInt(); gravity = android.view.Gravity.CENTER_VERTICAL
                setOnClickListener { try { a.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://$sitio"))) } catch (_: Exception) { aviso("No hay navegador. Entra a $sitio") } }
            }, 0, 0)
            boton("BORRAR KEY DE ${u.nombre.uppercase()}", "#330000", 56, 6) { campo.setText(""); val era = Plan.pro; u.borrar(); Fallas.olvida(u.nombre); pintar()
                if (era == Plan.pro) aviso("Key de ${u.nombre} borrada" + if (Plan.daPro(u.nombre) && Plan.porKey) ". Sigues en PRO con tu key de ${Plan.conCuales}" else "") }      // si volviste a GRATIS, eso ya lo dice Plan
            pintar()
            if (u.nombre == "NVIDIA") guardaModelos = modelos(a, campo, ::pon, ::boton) { pintar() }
            // Se revisó sola, o cambió la otra. Un aviso de lo que acabas de pegar no se quita.
            if (Plan.daPro(u.nombre)) alDia.add { if (dice.isEmpty() || dice == Plan.SE_REVISA || dice.endsWith("GRATIS")) pintar() }
            Triple(u, campo, ::pintar)
        }
        val pinta = { alDia.forEach { it() } }
        if (caja.isAttachedToWindow) Plan.alCambiarKeys = pinta
        caja.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { Plan.alCambiarKeys = pinta; pinta() }
            override fun onViewDetachedFromWindow(v: View) { if (Plan.alCambiarKeys === pinta) Plan.alCambiarKeys = null }
        })
        val guarda = boton("GUARDAR KEYS", "#FF1A1A", 64, 18) {
            val nuevas = renglones.filter { it.second.text.isNotBlank() }
            var malas = 0
            val modelo = guardaModelos()
            for ((u, campo, pintar) in nuevas) {
                val falla = guardar(u, campo.text.toString())
                if (falla != null) { malas++; pintar(falla); continue }      // lo que pegaste se queda para que lo corrijas
                Llaves.olvidaCopia(a, campo.text.toString()); campo.setText("")
                val probar = u.probar
                if (probar == null) pintar("Guardada. Pruébala abajo, con PROBAR VOZ")
                else if (!hayInternet()) pintar(if (Plan.daPro(u.nombre)) "" else "Guardada. Sin internet no la puedo probar: pruébala cuando tengas")      // Gemini y Groq: PRO activado, o se revisa cuando haya internet
                else { pintar("Probando…"); val k = u.de(); probar { r -> if (u.de() == k) pintar(r) } }
            }
            if (nuevas.size > malas) Nvidia.keyNueva()      // lo que quedó en pausa ya puede salir
            aviso(when { !modelo.isNullOrEmpty() -> "Revisa el modelo de NVIDIA"; nuevas.isEmpty() -> if (modelo != null) "Modelo guardado" else "Pega una key primero"; malas > 0 -> "Revisa la key marcada"; nuevas.size == 1 -> "Key guardada"; else -> "Keys guardadas" })
        }
        guarda.textSize = 18f
    }
}
