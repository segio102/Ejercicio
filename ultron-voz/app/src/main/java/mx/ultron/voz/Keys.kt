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
    class Una(val nombre: String, val voz: String, val de: () -> String, val guardar: (String) -> String?, val borrar: () -> Unit, val probar: (((String) -> Unit) -> Unit)?)

    private fun atras(que: () -> String): ((String) -> Unit) -> Unit = { listo -> thread { val r = que(); android.os.Handler(android.os.Looper.getMainLooper()).post { listo(r) } } }

    val TODAS = listOf(
        Una("NVIDIA", Nvidia.ENV, { Llaves.de(Nvidia.ID) }, { Nvidia.guardar(it) }, { Nvidia.borrar() }, atras { Nvidia.probar() }),
        Una("Groq", "groq|grok|groc|grock|grog|croq", { GroqTurbo.key }, { GroqTurbo.guardar(it) }, { GroqTurbo.borrar() }, { GroqTurbo.probar(it) }),
        Una("Gemini", "gemini|geminis|yemini", { Llaves.de(Gemini.ID) }, { Llaves.deOtro(it, "Gemini") ?: Llaves.guardar(Gemini.ID, it) }, { Llaves.borrar(Gemini.ID) }, atras { Gemini.probar() }),
        Una("Tavily", "tavily|tavili|tabili|tavely", { Llaves.de(Tavily.ID) }, { Llaves.deOtro(it, "Tavily") ?: Llaves.guardar(Tavily.ID, it) }, { Llaves.borrar(Tavily.ID) }, atras { Tavily.probar() }),
        Una("Fish Audio", "fish|fish audio|fis", { Ajustes.keyFish }, { Llaves.guardar(Llaves.FISH, it) }, { Ajustes.keyFish = "" }, null))

    /** null = guardada. La de NVIDIA en el campo de otro no se guarda: se le mandaría al servicio equivocado. */
    private fun guardar(u: Una, texto: String): String? {
        val k = texto.trim()
        if (u.nombre != "NVIDIA" && k.startsWith("nvapi-")) return "Esa es la key de NVIDIA, no la de ${u.nombre}."
        if (u.nombre == "Fish Audio") Llaves.deOtro(k, u.nombre)?.let { return it }
        return u.guardar(k)
    }

    /** Donde se teclea una key: no sale en capturas, el teclado no la aprende y Android no guarda copia de lo que escribes */
    fun cuidar(a: Activity, vararg campos: EditText) {
        a.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        for (c in campos) { c.isSaveEnabled = false; c.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO; c.imeOptions = c.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING }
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

        val renglones = TODAS.map { u ->
            val estado = TextView(a).apply { textSize = 16f; setTextColor(Color.WHITE) }
            val campo = EditText(a).apply {
                textSize = 16f
                hint = SpannableString("Pega la key de ${u.nombre} (vacío = no cambiar)").apply { setSpan(RelativeSizeSpan(0.75f), 0, length, 0) }      // que se lea completo
                contentDescription = "Tu key de ${u.nombre}"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; typeface = Typeface.DEFAULT      // si no, sale en letra de máquina
                minimumHeight = (52 * dp).toInt(); setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#666666"))
                cuidar(a, this)
            }
            fun pintar(nota: String = "") {
                val k = u.de()
                estado.text = "${u.nombre}: " + (if (k.isEmpty()) "✗ sin key" else "✓ con key") + when {
                    nota.isNotEmpty() -> "\n$nota"
                    u.nombre != "Gemini" || Plan.conCodigo -> ""
                    k.isEmpty() -> "\n${Plan.MENSAJE_KEY}"
                    Plan.porKey -> "\nPRO activado"
                    Plan.keyMala -> "\nEsa key no sirve"
                    else -> "\n${Plan.SE_REVISA}"
                }
                if (u.probar == null) a.findViewById<TextView>(R.id.estadoVoz)?.let { it.text = it.text.toString().substringBefore('\n') + faltaVoz() }
            }
            pon(estado, 0, 18); pon(campo, 0, 0)
            boton("BORRAR KEY DE ${u.nombre.uppercase()}", "#330000", 56, 6) { campo.setText(""); val era = Plan.pro; u.borrar(); pintar()
                if (era == Plan.pro) aviso("Key de ${u.nombre} borrada") }      // si volviste a GRATIS, eso ya lo dice Plan
            pintar()
            Triple(u, campo, ::pintar)
        }
        val guarda = boton("GUARDAR KEYS", "#FF1A1A", 64, 18) {
            val nuevas = renglones.filter { it.second.text.isNotBlank() }
            var malas = 0
            for ((u, campo, pintar) in nuevas) {
                val falla = guardar(u, campo.text.toString())
                if (falla != null) { malas++; pintar(falla); continue }      // lo que pegaste se queda para que lo corrijas
                Llaves.olvidaCopia(a, campo.text.toString()); campo.setText("")
                val probar = u.probar
                if (probar == null) pintar("Guardada. Pruébala abajo, con PROBAR VOZ")
                else if (!hayInternet()) pintar(if (u.nombre == "Gemini") "" else "Sin internet para probarla")      // Gemini: PRO activado, o se revisa cuando haya internet
                else { pintar("Probando…"); val k = u.de(); probar { r -> if (u.de() == k) pintar(r) } }
            }
            if (nuevas.size > malas) Nvidia.keyNueva()      // lo que quedó en pausa ya puede salir
            aviso(when { nuevas.isEmpty() -> "Pega una key primero"; malas > 0 -> "Revisa la key marcada"; nuevas.size == 1 -> "Key guardada"; else -> "Keys guardadas" })
        }
        guarda.textSize = 18f
    }
}
