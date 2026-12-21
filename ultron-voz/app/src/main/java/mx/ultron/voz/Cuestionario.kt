package mx.ultron.voz

/** Cuestionario de 5 preguntas con Groq (el mismo cerebro). Todo en RAM. */
object Cuestionario {
    class Pregunta(val texto: String, val opciones: List<String>, val correcta: Int)

    var preguntas: List<Pregunta> = emptyList(); private set
    var actual = 0; private set
    var aciertos = 0; private set
    var tema = ""; private set
    val activo get() = preguntas.isNotEmpty() && actual < preguntas.size

    private val LETRAS = listOf("A", "B", "C")

    fun generarCuestionario(t: String, listo: (String?) -> Unit) {
        tema = t
        val sistema = "Eres un maestro de secundaria en México. Escribe EXACTAMENTE 5 preguntas de opción múltiple sobre el tema que te den, " +
            "en español, fáciles de leer en voz alta. Una por línea, con este formato y nada más: " +
            "PREGUNTA|opcion A|opcion B|opcion C|letra correcta (A, B o C). Sin numeración, sin markdown, sin texto extra."
        Cerebro.simple(sistema, "Tema: $t") { r ->
            val l = r?.let { leer(it) } ?: emptyList()
            if (l.size < 3) { preguntas = emptyList(); listo(null); return@simple }
            preguntas = l.take(5); actual = 0; aciertos = 0
            listo(decirActual())
        }
    }

    private fun leer(txt: String): List<Pregunta> = txt.lines().mapNotNull { linea ->
        val p = linea.trim().trimStart('-', '*', ' ').replace(Regex("^\\d+[.)]\\s*"), "").split("|").map { it.trim() }
        if (p.size < 5) return@mapNotNull null
        val ops = p.subList(1, 4).map { it.replace(Regex("^[ABCabc][).:-]\\s*"), "") }
        val letra = p[4].uppercase().firstOrNull { it in "ABC" } ?: return@mapNotNull null
        Pregunta(p[0], ops, "ABC".indexOf(letra))
    }

    fun decirActual(): String {
        val p = preguntas[actual]
        return "Pregunta ${actual + 1} de ${preguntas.size}: ${p.texto} " + p.opciones.mapIndexed { i, o -> "${LETRAS[i]}) $o" }.joinToString(". ") + "."
    }

    /** ¿Lo que dijiste es una respuesta? A/B/C ("la a", "be", "ce") o el texto de la opción. -1 = no es respuesta. */
    fun opcionDicha(c: String): Int {
        val t = c.replace(Regex("^(es |creo que |la |el |opcion |inciso |respuesta )+"), "").trim()
        when (t) {
            "a" -> return 0
            "b", "be", "ve", "be grande", "b grande" -> return 1
            "c", "ce", "se" -> return 2
        }
        if (activo) preguntas[actual].opciones.forEachIndexed { i, o -> if (normalizar(o) == t) return i }
        return -1
    }

    /** Califica y regresa lo que se dice (incluye la siguiente pregunta o el resultado) */
    fun contestar(i: Int): String {
        val p = preguntas[actual]
        val bien = i == p.correcta
        if (bien) aciertos++
        actual++
        val r = if (bien) "Bien." else "Mal, la correcta es la ${LETRAS[p.correcta]}: ${p.opciones[p.correcta]}."
        if (actual < preguntas.size) return "$r ${decirActual()}"
        val total = preguntas.size
        val fin = "$r Terminaste, sacaste $aciertos de $total" + when {
            aciertos == total -> ", perfecto."
            aciertos * 2 > total -> ", bien hecho."
            else -> ". Échale otra repasada a $tema."
        }
        preguntas = emptyList()
        return fin
    }

    fun cancelar() { preguntas = emptyList() }
}
