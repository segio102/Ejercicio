package mx.ultron.voz

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

/**
 * Las keys de ULTRON y su tarjeta en Ajustes: todas con el mismo diseño, una abajo de otra, y un solo GUARDAR KEYS.
 * Al guardar se prueban solas. Nunca se enseñan completas.
 */
object Keys {
    class Una(val nombre: String, val voz: String, val de: () -> String, val guardar: (String) -> String?, val borrar: () -> Unit, val probar: (((String) -> Unit) -> Unit)?, val apagada: () -> Boolean = { false })

    private fun atras(que: () -> String): ((String) -> Unit) -> Unit = { listo -> thread { val r = que(); android.os.Handler(android.os.Looper.getMainLooper()).post { listo(r) } } }

    val TODAS = listOf(
        Una("NVIDIA", Nvidia.ENV, { Llaves.de(Nvidia.ID) }, { Nvidia.guardar(it) }, { Nvidia.borrar() }, atras { Nvidia.probar() }, { !Nvidia.activo }),
        Una("Groq", "groq|grok|groc|grock|grog|croq", { GroqTurbo.key }, { GroqTurbo.guardar(it) ?: run { Cerebro.usarGroq(Ajustes.ctx); null } }, { GroqTurbo.borrar() }, { GroqTurbo.probar(it) }, { !Ajustes.groqActivo }),
        Una("Gemini", "gemini|geminis|yemini", { Llaves.de(Gemini.ID) }, { Llaves.deOtro(it, "Gemini") ?: Llaves.guardar(Gemini.ID, it) }, { Llaves.borrar(Gemini.ID) }, atras { Gemini.probar() }),
        Una("Tavily", "tavily|tavili|tabili|tavely", { Llaves.de(Tavily.ID) }, { Llaves.deOtro(it, "Tavily") ?: Llaves.guardar(Tavily.ID, it) }, { Llaves.borrar(Tavily.ID) }, atras { Tavily.probar() }),
        Una("Fish Audio", "fish|fish audio|fis", { Ajustes.keyFish }, { Ajustes.keyFish = it; null }, { Ajustes.keyFish = "" }, null))

    /** Con esta ya hay quién conteste por internet: no se ofrece descargar nada. Fish solo es la voz. */
    val alguna get() = TODAS.any { it.probar != null && it.de().isNotEmpty() }

    /** null = guardada. La de NVIDIA en el campo de otro no se guarda: se le mandaría al servicio equivocado. */
    private fun guardar(u: Una, texto: String): String? {
        val k = texto.trim()
        if (u.nombre != "NVIDIA" && k.startsWith("nvapi-")) return "Esa es la key de NVIDIA, no la de ${u.nombre}."
        if (u.nombre == "Fish Audio") Llaves.deOtro(k, u.nombre)?.let { return it }
        return u.guardar(k)
    }

    /** Se arma con código y con getIdentifier: también corre en el APK que ya trae sus propios recursos. */
    fun ajustes(a: Activity) {
        fun <V : View> v(n: String): V? = a.findViewById(a.resources.getIdentifier(n, "id", a.packageName))
        val dp = a.resources.displayMetrics.density
        val titulo = v<TextView>("tituloKeys") ?: return
        val caja = v<View>("keyFish")?.parent as? LinearLayout ?: return      // la de Fish: ahí van todas
        val vieja = titulo.parent as ViewGroup
        for (i in 0 until caja.childCount) caja.getChildAt(i).visibility = View.GONE
        vieja.removeView(titulo); vieja.visibility = View.GONE
        caja.addView(titulo)

        fun pon(x: View, alto: Int, arriba: Int) = caja.addView(x, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, if (alto > 0) (alto * dp).toInt() else ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (arriba * dp).toInt() })
        fun boton(t: String, color: String, alto: Int, arriba: Int, al: () -> Unit) = Button(a).apply {
            text = t; setTextColor(Color.WHITE); backgroundTintList = ColorStateList.valueOf(Color.parseColor(color)); setOnClickListener { al() }
        }.also { pon(it, alto, arriba) }
        fun aviso(t: String) = Toast.makeText(a, t, Toast.LENGTH_LONG).show()

        val renglones = TODAS.map { u ->
            val estado = TextView(a).apply { textSize = 16f; setTextColor(Color.WHITE) }
            val campo = EditText(a).apply {
                hint = "Pega la key de ${u.nombre} (vacío = no cambiar)"; contentDescription = "Tu key de ${u.nombre}"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; typeface = Typeface.DEFAULT      // si no, sale en letra de máquina
                minimumHeight = (52 * dp).toInt(); setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#666666"))
                isSaveEnabled = false; importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO      // Android no guarda copia de lo que escribes aquí
            }
            fun pintar(nota: String = "") {
                val k = u.de()
                estado.text = "${u.nombre}: " + (if (k.isEmpty()) "✗ sin key" else "✓ guardada (…${k.takeLast(4)})") +
                    (if (nota.isNotEmpty()) "\n$nota" else if (k.isNotEmpty() && u.apagada()) "\nApagada. Di: usa ${u.nombre}" else "")
                if (u.probar == null) v<TextView>("estadoVoz")?.let { it.text = it.text.toString().substringBefore('\n') + if (k.isEmpty()) "\nSin key de Fish: usa la voz del celular" else "" }
                // Con una key ya no se ofrece descargar el cerebro, sin salir de Ajustes
                v<ViewGroup>("cajaCerebro")?.let { c -> for (i in 0 until c.childCount) (c.getChildAt(i) as? Button)?.let { if (it.text == "DESCARGAR CEREBRO") it.visibility = if (alguna) View.GONE else View.VISIBLE } }
            }
            pon(estado, 0, 18); pon(campo, 0, 0)
            boton("BORRAR KEY DE ${u.nombre.uppercase()}", "#330000", 56, 6) { campo.setText(""); u.borrar(); pintar(); aviso("Key de ${u.nombre} borrada") }
            pintar()
            Triple(u, campo, ::pintar)
        }
        val guarda = boton("GUARDAR KEYS", "#FF1A1A", 60, 14) {
            val nuevas = renglones.filter { it.second.text.isNotBlank() }
            var malas = 0
            for ((u, campo, pintar) in nuevas) {
                val falla = guardar(u, campo.text.toString())
                if (falla != null) { malas++; pintar(falla); continue }      // lo que pegaste se queda para que lo corrijas
                campo.setText("")
                val probar = u.probar
                if (probar == null) pintar("")
                else if (!hayInternet()) pintar("Sin internet para probarla")
                else { pintar("Probando…"); val k = u.de(); probar { r -> if (u.de() == k) pintar(r) } }
            }
            aviso(when { nuevas.isEmpty() -> "Pega una key primero"; malas > 0 -> "Revisa la key marcada"; nuevas.size == 1 -> "Key guardada"; else -> "Keys guardadas" })
        }
        guarda.textSize = 17f
        // Hasta arriba de Ajustes: KEYS y luego VOZ DE ULTRON
        val raiz = caja.parent as? ViewGroup ?: return
        val voz = v<View>("estadoVoz")?.parent as? View ?: return
        if (voz.parent !== raiz) return
        raiz.removeView(caja); raiz.removeView(voz)
        val i = (0 until raiz.childCount).firstOrNull { raiz.getChildAt(it) is ViewGroup } ?: raiz.childCount
        raiz.addView(caja, i); raiz.addView(voz, i + 1)
    }
}
