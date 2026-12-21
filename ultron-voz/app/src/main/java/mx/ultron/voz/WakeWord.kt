package mx.ultron.voz

/**
 * Palabra para llamar a ULTRON ("Oye ULTRON" por default, se cambia en Ajustes).
 * Si lo que oyó no trae esa frase, se ignora: no se procesa ni se manda a ningún lado.
 * Acepta como suena al reconocedor: "oye/hey/ey ultron/ultra/altron…".
 */
object WakeWord {
    const val DEFAULT = "Oye ULTRON"
    /** Segundos que espera el comando después de "Oye ULTRON" a secas */
    const val VENTANA_MS = 10_000L

    private val VARIANTES = mapOf(
        "ultron" to "(ultron|ultra|ultro|altron|hultron|ultrón|ultran)",
        "oye" to "(oye|oie|olle|hey|ey|ei|hei|oyes)",
        "hey" to "(oye|oie|olle|hey|ey|ei|hei|oyes)"
    )

    private var frase = ""
    private var regex = Regex("$^")

    private fun regex(): Regex {
        val f = Ajustes.palabraClave
        if (f != frase) {
            frase = f
            val palabras = normalizar(f).split(" ").filter { it.isNotEmpty() }
            val patron = palabras.joinToString("\\s+") { VARIANTES[it] ?: Regex.escape(it) }
            regex = Regex("(^|\\b)$patron\\b\\s*(.*)$")
        }
        return regex
    }

    /**
     * Busca la frase en lo que oyó (ya normalizado). null = no la dijo.
     * Si la dijo, devuelve el comando que va después ("" si solo dijo "Oye ULTRON").
     */
    fun comando(normal: String): String? = regex().find(normal)?.groupValues?.last()?.trim()

    /** El comando con acentos tal como lo dijo, sin la frase: "Oye ULTRON, ábrelo" → "ábrelo" */
    fun comandoOriginal(original: String, comandoNormal: String): String {
        if (comandoNormal.isEmpty()) return ""
        val n = comandoNormal.split(" ").size
        val orig = original.trim().split(Regex("\\s+"))
        return if (orig.size >= n) orig.takeLast(n).joinToString(" ") else comandoNormal
    }
}
