package mx.ultron.voz

import android.graphics.Color
import android.net.Uri
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.URLSpan
import android.widget.TextView

/**
 * LINKS SIEMPRE CLICABLES: en el chat, [Nombre](https://…) se ve como "Nombre" en azul, y toda dirección suelta también abre su página.
 * La voz dice el nombre, nunca la dirección.
 */
object Enlaces {
    private const val AZUL = "#5AB0FF"
    const val REGLA = "Si mencionas una página, tienda o servicio de internet, termina la frase con su link, así: [Nombre de la página](https://direccion.com). Si no estás seguro de la dirección exacta, pon la de su página principal. Nunca inventes una dirección."

    /** Un archivo tuyo en Descargas/ULTRON: [Abrir juego.py](ultron://archivo/juego.py) */
    const val ARCHIVO = "ultron://archivo/"

    private const val DIR = "(?:https?://|www\\.)(?:[^\\s()<>\\[\\]\"`|]|\\([^\\s()<>]*\\))+"
    private val CON_NOMBRE = Regex("!?\\[([^\\[\\]\\n]{1,200})\\] ?\\(\\s*<?($DIR|$ARCHIVO[^\\s()<>]+)>?(?:\\s+\"[^\"\\n]*\")?\\s*\\)", RegexOption.IGNORE_CASE)
    // Sin https solo las terminaciones de siempre: "main.py" y "index.html" no son páginas
    private const val SOLA = "(?<![\\w@./:-])(?:[a-z0-9][a-z0-9-]*\\.)+(?:com|org|net|mx)(?:\\.(?:mx|ar|co|es|br))?(?![\\w@-]|\\.\\w)(?:/[^\\s()<>\\[\\]\"`|]*)?"
    private val SUELTA = Regex("(?<![\\w@/])$DIR|$SOLA", RegexOption.IGNORE_CASE)
    private val NO_SON = setOf("asp.net", "java.net", "vb.net", "ado.net")
    private val CODIGO = Regex("```[\\s\\S]*?(?:```|$)")
    private val DOMINIO = Regex("(?:https?://)?(?:[a-z0-9-]+\\.)+[a-z]{2,}(?:/\\S*)?", RegexOption.IGNORE_CASE)

    private class Link(val desde: Int, val hasta: Int, val nombre: String, val url: String)

    private fun entera(u: String) = if (u.startsWith("http", true) || u.startsWith(ARCHIVO)) u else "https://$u"
    /** "https://www.cults3d.com/x" → "cults3d.com" */
    internal fun sitio(u: String) = try { Uri.parse(entera(u)).host.orEmpty().lowercase().removePrefix("www.") } catch (_: Exception) { "" }
    // "https://google.com@otro.com" no abre Google
    private fun sirve(u: String) = u.startsWith(ARCHIVO) || "." in sitio(u) && Uri.parse(entera(u)).userInfo == null

    /** El punto del final de la frase no es de la dirección */
    private fun sinPunto(u: String) = u.trimEnd('.', ',', ';', ':', '!', '?', '*', '\'', '”', '»', '…', '¿', '¡')

    private fun links(t: String): List<Link> {
        if ('.' !in t) return emptyList()
        val codigo = CODIGO.findAll(t).map { it.range }.toList()
        val r = ArrayList<Link>()
        // Un WhatsApp no trae nombres: ahí se ve la dirección de verdad
        if (!t.startsWith("📩")) for (m in CON_NOMBRE.findAll(t)) {
            if (codigo.any { m.range.first in it } || !sirve(m.groupValues[2])) continue
            val url = m.groupValues[2]
            val n = m.groupValues[1].replace(Regex("[*`]"), "").trim().ifEmpty { sitio(url) }
            // Dice "banco.com" y abre otra: se enseña la verdadera
            val miente = !url.startsWith(ARCHIVO) && n.matches(DOMINIO) && sitio(n).let { it != sitio(url) && !sitio(url).endsWith(".$it") }
            r.add(Link(m.range.first, m.range.last + 1, if (miente) sinPunto(url) else n, entera(url)))
        }
        for (m in SUELTA.findAll(t)) {
            if (r.any { m.range.first >= it.desde && m.range.first < it.hasta }) continue
            val u = sinPunto(m.value)
            val sinHttp = !m.value.startsWith("http", true)
            if (!sirve(u) || (sinHttp && (codigo.any { m.range.first in it } || u.lowercase() in NO_SON))) continue
            r.add(Link(m.range.first, m.range.first + u.length, u, entera(u)))
        }
        return r.sortedBy { it.desde }
    }

    private fun cambiar(t: String, por: (Link) -> String): String {
        val l = links(t)
        if (l.isEmpty()) return t
        val s = StringBuilder(); var i = 0
        for (x in l) { s.append(t, i, x.desde).append(por(x)); i = x.hasta }
        return s.append(t, i, t.length).toString()
    }

    private class Azul(url: String) : URLSpan(url) {
        override fun updateDrawState(p: TextPaint) { p.color = Color.parseColor(AZUL); p.isUnderlineText = true }
        override fun onClick(v: android.view.View) { if (url.startsWith(ARCHIVO)) Entrega.tocar(v.context, Uri.decode(url.removePrefix(ARCHIVO))) else super.onClick(v) }
    }

    /** Lo que se ve, con sus links. null = no trae */
    fun pintado(t: String): CharSequence? {
        val l = links(t)
        if (l.isEmpty()) return null
        val s = SpannableStringBuilder(); var i = 0
        for (x in l) {
            s.append(t, i, x.desde)
            val a = s.length
            s.append(x.nombre).setSpan(Azul(x.url), a, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            i = x.hasta
        }
        return s.append(t, i, t.length)
    }

    /** Después de ponerle el texto a una burbuja */
    @JvmStatic fun poner(v: TextView) {
        val s = pintado(v.text.toString()) ?: return
        v.setText(s, TextView.BufferType.SPANNABLE)
        v.movementMethod = LinkMovementMethod.getInstance()      // y el texto se sigue pudiendo copiar
    }

    /** Para la voz: el nombre, o la página sin lo demás */
    fun hablado(t: String) = cambiar(t) { x -> if (x.nombre.matches(DOMINIO) || x.nombre.startsWith("http", true)) sitio(x.url) else x.nombre }

    /** Quita ** __ y # sin romper las direcciones ni tocar el código */
    fun limpiar(t: String) = t.replace(Regex("```[\\s\\S]*?(?:```|\\z)|https?://[^\\s*]+|\\*\\*|__|^#+ ", RegexOption.MULTILINE)) { if (it.value.startsWith("http") || it.value.startsWith("```")) it.value else "" }.trim()

    /** Corta lo largo sin partir ni perder los links. null = no trae */
    fun cortar(t: String, max: Int, corta: (String, Int) -> String): String? {
        val l = links(t)
        if (l.isEmpty() || l.size > 500) return null
        var n = 0
        val dicho = corta(cambiar(t) { (0xE000 + n++).toChar().toString() }, max)
        fun de(i: Int) = t.substring(l[i].desde, l[i].hasta)
        val faltan = l.indices.filter { (0xE000 + it).toChar() !in dicho }.take(3)
        return dicho.replace(Regex("[\\uE000-\\uE1F4]")) { de(it.value[0].code - 0xE000) } + faltan.joinToString("") { " " + de(it) }
    }

    fun md(nombre: String, url: String) = "[${nombre.replace(Regex("[\\[\\]\\n]"), " ").trim()}](${url.replace("(", "%28").replace(")", "%29").replace(" ", "%20")})"

    /** Solo se quedan los links que sí salieron en la búsqueda. Lo que haya inventado el cerebro, fuera. */
    fun soloDe(t: String, urls: List<String>) = cambiar(t) { x ->
        val u = urls.firstOrNull { it.trimEnd('/') == x.url.trimEnd('/') || it.replace("(", "%28").replace(")", "%29") == x.url } ?: urls.firstOrNull { sitio(it) == sitio(x.url) }
        if (u == null) x.nombre.takeIf { !it.startsWith("http", true) } ?: sitio(x.url)
        else md(if (x.nombre.startsWith("http", true)) sitio(u) else x.nombre, u)
    }

    /** "Fuentes: [espn.com](…), [record.com.mx](…)", sin repetir las que ya trae la respuesta */
    fun fuentes(t: String, urls: List<String>): String {
        val ya = links(t).map { sitio(it.url) }
        return urls.filter { sirve(it) && sitio(it) !in ya }.distinctBy { sitio(it) }.take(3).joinToString(", ") { md(sitio(it), it) }
    }
}
