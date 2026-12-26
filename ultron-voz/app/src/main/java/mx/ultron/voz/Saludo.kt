package mx.ultron.voz

import java.util.Calendar

/** El saludo al abrir: según la hora, con tu nombre de Ajustes y con lo que ya estudiaste hoy. Solo se ve: no se guarda, no se manda al cerebro y no se dice en voz alta. */
object Saludo {
    private const val N = "%n"      // aquí va ", Sergio", o nada
    private val DIA = listOf("Buenos días$N. ¿Qué hacemos?", "Qué onda$N, buenos días. ¿Por dónde empezamos?", "Buenos días$N. Sistemas en línea, ¿cuál es el plan?", "Buenos días$N. Yo ya desperté, ¿y tú?")
    private val TARDE = listOf("Buenas tardes$N. ¿Qué hacemos?", "Qué onda$N, buenas tardes. ¿Qué se arma?", "Buenas tardes$N. Aquí sigo, tú dime.", "Buenas tardes$N. ¿En qué te echo la mano?")
    private val NOCHE = listOf("Buenas noches$N. ¿Qué hacemos?", "Qué onda$N, buenas noches. ¿Le damos a algo antes de dormir?", "Buenas noches$N. Yo no duermo, así que tú dime.", "Buenas noches$N. ¿Cerramos el día con algo?")

    /** 0 = mañana (5 a 11), 1 = tarde (12 a 18), 2 = noche */
    fun parte(hora: Int) = when (hora) { in 5..11 -> 0; in 12..18 -> 1; else -> 2 }

    fun texto(hora: Int, nombre: String, lecciones: Int, cual: Int): String {
        val n = nombre.replace(Regex("\\s+"), " ").trim().take(30).trim()
        val con = if (n.isEmpty()) "" else ", " + n.replaceFirstChar { it.uppercase() }
        val frases = listOf(DIA, TARDE, NOCHE)[parte(hora)]
        val f = if (lecciones > 0) frases[0].substringBefore(" ¿") + " Ya llevas $lecciones ${if (lecciones == 1) "lección" else "lecciones"} hoy, ¿seguimos?" else frases[Math.floorMod(cual, frases.size)]
        return f.replace(N, con)
    }

    // ================= En el chat =================
    /** El de ahorita, y después de cuántos mensajes va */
    var ahora = ""
        private set
    private var lugar = 0
    private var firma = ""
    private var salio = 0L
    private var cual = -1

    /** Abriste ULTRON o regresaste. Siempre hay uno solo: si cambió la hora, tu nombre, lo que estudiaste, o ya pasó media hora, se cambia por el nuevo. */
    fun alAbrir(mensajes: Int, reloj: Long = System.currentTimeMillis()) {
        val h = Calendar.getInstance().apply { timeInMillis = reloj }.get(Calendar.HOUR_OF_DAY)
        val hoy = Estudio.hoy()
        val f = "${parte(h)}|${Ajustes.miNombre}|$hoy"
        if (ahora.isNotEmpty() && f == firma && reloj - salio in 0 until 30 * 60_000L) return
        cual = if (cual < 0) (0..99).random() else cual + 1
        firma = f; lugar = mensajes; salio = reloj
        ahora = texto(h, Ajustes.miNombre, hoy, cual)
    }
    fun alSalir(reloj: Long = System.currentTimeMillis()) { salio = reloj }
    /** Dónde se pinta. Si borraste el chat, al principio. */
    fun lugar(mensajes: Int) = minOf(lugar, mensajes)
}
