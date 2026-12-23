package mx.ultron.voz

/**
 * CÓMO HABLA ULTRON: profesional, directo y claro, sin bromas ni modismos.
 * Solo con la Creatividad al máximo (Ajustes > Cómo habla) habla relajado.
 * Todo texto nuevo que diga ULTRON va en tono profesional; usa [di] nada más si también tiene versión relajada.
 */
object Tono {
    val relajado get() = Ajustes.creatividad == 2
    fun di(profesional: String, relajado: String) = if (this.relajado) relajado else profesional
}
