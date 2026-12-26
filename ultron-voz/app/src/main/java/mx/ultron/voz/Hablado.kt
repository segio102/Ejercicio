package mx.ultron.voz

/**
 * LO QUE SUENA en "Hablar con Ultron": corto y natural. Sin símbolos, direcciones, listas largas, tablas ni código.
 * Solo cambia la voz: en el chat se queda la respuesta completa.
 */
object Hablado {
    const val CODIGO = "El código está en tu pantalla."
    const val TABLA = "La tabla está en tu pantalla."
    const val DEMAS = "Lo demás está en tu pantalla."
    /** Como 25 segundos hablando */
    private const val MAX = 340
    private const val MAX_LISTA = 3

    private val BLOQUE = Regex("(?s)(?:```|~~~).*?(?:```|~~~|\\z)")
    private val PUNTO_LISTA = Regex("^\\s*(?:[-•*+▪●–]|\\d{1,2}[.)]|[a-hA-H]\\))\\s+(.+)$")
    private val FIN = Regex("[.!?…:;,]$")
    private const val NUM = "\\d[\\d.,]*"

    /** Una respuesta del cerebro, ya lista para decirse */
    fun corto(t: String): String {
        val sin = t.replace(Regex("(?s)<think>.*?(</think>|\\z)"), " ")
        val conCodigo = BLOQUE.containsMatchIn(sin)
        var tabla = false
        val sale = ArrayList<String>()
        val puntos = ArrayList<String>()
        fun cierraLista() {
            if (puntos.isEmpty()) return
            val dichos = puntos.take(MAX_LISTA).map { it.trim().trimEnd('.', ',', ';') }
            val faltan = puntos.size - dichos.size
            sale.add((if (dichos.size == 1) dichos[0] else if (faltan > 0) dichos.joinToString(", ") else dichos.dropLast(1).joinToString(", ") + " y " + dichos.last()) + "." +
                if (faltan > 0) (if (faltan == 1) " Y una más que está en tu pantalla." else " Y $faltan más que están en tu pantalla.") else "")
            puntos.clear()
        }
        for (linea in sin.replace(BLOQUE, "\n").lines()) {
            val l = linea.trim()
            if (l.isEmpty() || l.matches(Regex("[-*_=]{3,}"))) continue
            if (l.startsWith("|") || l.count { it == '|' } >= 2) { tabla = true; continue }
            val p = PUNTO_LISTA.find(l)
            if (p != null) { puntos.add(simbolos(p.groupValues[1])); continue }
            cierraLista()
            val s = simbolos(l.replace(Regex("^#{1,6}\\s+"), ""))
            if (s.isNotEmpty()) sale.add(if (FIN.containsMatchIn(s)) s else "$s.")
        }
        cierraLista()
        val todo = sale.joinToString(" ").trim()
        val max = if (conCodigo) 160 else MAX
        val dicho = alPunto(todo, max)
        // Lo de la lista ya avisó que el resto está en la pantalla
        val cortado = dicho.length < todo.length && !dicho.contains("en tu pantalla")
        return listOfNotNull(dicho.ifEmpty { null }, CODIGO.takeIf { conCodigo }, TABLA.takeIf { tabla && !conCodigo }, DEMAS.takeIf { cortado && !conCodigo && !tabla }).joinToString(" ")
    }

    /** Termina en una frase completa */
    private fun alPunto(s: String, max: Int): String {
        if (s.length <= max) return s
        val fin = Regex("[.!?](?=\\s)").findAll(s.take(max + 1)).lastOrNull()?.range?.last
        return if (fin != null && fin >= 30) s.substring(0, fin + 1) else s.take(max).substringBeforeLast(' ').trimEnd(',', ';', ':') + "."
    }

    /** Los símbolos, como se dicen. No recorta: también es para lo que contestan los comandos. */
    fun simbolos(t: String): String = Enlaces.hablado(t.replace(BLOQUE, " "))
        .replace(Regex("<[a-zA-Z/][^>]{0,80}>"), " ")
        .replace(Regex("`([^`\\n]*)`")) { m -> m.groupValues[1].takeIf { it.matches(Regex("[\\p{L}\\d .]{1,30}")) } ?: " " }
        .replace(Regex("\\\\[()\\[\\]]|\\$\\$"), " ")
        .replace(Regex("(?i)\\$\\s?($NUM)(?=\\s*(?:pesos|d[óo]lares|mxn|usd|mil|millones))"), "$1")
        .replace(Regex("\\$\\s?($NUM)")) { m -> val n = m.groupValues[1]; val x = n.trimEnd('.', ','); "$x ${if (x == "1") "peso" else "pesos"}${n.drop(x.length)}" }
        .replace(Regex("(?<=\\d)\\s?%"), " por ciento")
        .replace(Regex("(?<=\\d)\\s?°\\s?C\\b"), " grados").replace(Regex("(?<=\\d)\\s?°"), " grados")
        .replace(Regex("(?<=\\d)\\s?km/h\\b", RegexOption.IGNORE_CASE), " kilómetros por hora")
        .replace(Regex("(?<=[\\d)²])\\s?\\+\\s?(?=[\\d(])"), " más ").replace(Regex("(?<=[\\d)])\\s?[×x*]\\s?(?=[\\d(])"), " por ").replace(Regex("(?<=[\\d)])\\s?÷\\s?(?=[\\d(])"), " entre ")
        .replace(Regex("(?<=\\d) [-−–] (?=\\d)"), " menos ")
        .replace("²", " al cuadrado").replace("³", " al cubo").replace("√", " raíz de ")
        .replace(Regex("\\s?≈\\s?"), " más o menos ").replace(Regex("\\s?≠\\s?"), " no es igual a ").replace(Regex("\\s*={1,3}\\s*"), " igual a ")
        .replace(Regex("\\s*(?:→|⇒|->|=>)\\s*"), ", ")
        .replace(Regex("\\s*&\\s*"), " y ").replace(Regex("(?i)\\by/o\\b"), "o")
        .replace(Regex("(?<=[\\p{L}])\\s?/\\s?(?=[\\p{L}])"), " o ")
        .replace(Regex("\\s+[-–—]\\s+|\\s*—\\s*"), ", ")
        .replace(Regex("#(?=\\d)"), "número ")
        .replace(Regex("[*_~^|\\\\<>{}\\[\\]•▪●·#\"“”«»]"), " ")
        .replace(Regex("\\s+"), " ").replace(Regex("\\s+(?=[.,;:!?])"), "").replace(Regex("\\(\\s*\\)"), "").replace(Regex(",\\s*(?=[.,])"), "")
        .trim()
}
