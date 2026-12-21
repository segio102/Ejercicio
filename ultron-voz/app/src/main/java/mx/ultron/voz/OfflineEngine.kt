package mx.ultron.voz

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Cerebro sin internet para cualquier cel (gama baja incluida): 0 MB, sin modelo, sin MediaPipe, sin ML Kit.
 * Los comandos (WhatsApp, Spotify, YouTube, alarmas, linterna, abrir apps…) ya los hace Comandos sin internet.
 * Esto contesta lo demás con reglas: saludos, chistes, fecha, cuentas sencillas. Nunca inventa.
 * Si no entiende: "Sin internet solo puedo mandar, poner YouTube o Spotify. Dime qué hago."
 */
object OfflineEngine {
    const val NO_ENTIENDO = "Sin internet solo puedo mandar, poner YouTube o Spotify. Dime qué hago."
    private val CHISTES = listOf(
        "¿Qué le dice un techo a otro? Techo de menos.",
        "¿Por qué el libro de matemáticas estaba triste? Porque tenía muchos problemas.",
        "¿Qué hace una abeja en el gimnasio? Zum ba.",
        "¿Cuál es el café más peligroso del mundo? El ex preso.",
        "¿Qué le dijo un pez a otro? Nada, nada.",
        "Había una vez un perro que se llamaba Pegamento. Se cayó y se pegó.",
        "¿Cómo se dice pañuelo en japonés? Saka moko.",
        "¿Qué le dice una iguana a su hermana gemela? Somos iguanitas."
    )
    private var chiste = (0 until CHISTES.size).random()

    private val NUM = mapOf("cero" to 0, "uno" to 1, "un" to 1, "una" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4, "cinco" to 5,
        "seis" to 6, "siete" to 7, "ocho" to 8, "nueve" to 9, "diez" to 10, "once" to 11, "doce" to 12, "trece" to 13,
        "catorce" to 14, "quince" to 15, "veinte" to 20, "treinta" to 30, "cuarenta" to 40, "cincuenta" to 50, "cien" to 100, "mil" to 1000)

    /** Respuesta corta para decir en voz alta. Siempre devuelve algo. */
    fun procesarSinInternet(texto: String): String {
        val c = normalizar(texto)
        return when {
            c.contains("probando") -> "¿Qué onda? Aquí ando probando contigo. Sí te escucho."
            c.matches(Regex("^(hola|que onda|que tal|quiubo|que hubo|buenas|buenos dias|buenas tardes|buenas noches|hey|ey)\\b.*")) && c.split(" ").size <= 5 ->
                "¿Qué onda? Aquí ando. Sin internet te puedo mandar WhatsApp, poner música, alarmas y decirte la hora."
            c.contains(Regex("\\b(como estas|como te va|como andas|que haces)\\b")) -> "Aquí al cien, listo para lo que ocupes."
            c.contains(Regex("\\b(gracias|muchas gracias|te pasaste|eres el mejor)\\b")) -> "De nada, para eso estoy."
            c.contains(Regex("\\b(quien eres|como te llamas|que eres)\\b")) -> "Soy ULTRON, tu asistente."
            c.contains(Regex("\\b(que puedes hacer|que sabes hacer|ayuda|ayudame)\\b")) ->
                "Sin internet puedo mandar WhatsApp, abrir apps, poner alarmas, timers y recordatorios, prender la linterna, controlar la música y decirte la hora."
            c.contains(Regex("\\b(chiste|algo chistoso|hazme reir)\\b")) -> { chiste = (chiste + 1) % CHISTES.size; CHISTES[chiste] }
            c.contains(Regex("\\b(que hora es|la hora|dime la hora)\\b")) ->
                "Son las " + SimpleDateFormat("h:mm a", Locale("es", "MX")).format(Calendar.getInstance().time) + "."
            c.contains(Regex("\\b(que dia es|que fecha es|a como estamos|la fecha|que dia es hoy)\\b")) ->
                "Hoy es " + SimpleDateFormat("EEEE d 'de' MMMM", Locale("es", "MX")).format(Calendar.getInstance().time) + "."
            else -> cuenta(c) ?: NO_ENTIENDO
        }
    }

    /** "cuánto es 5 más 3", "8 por 7", "veinte entre cuatro" */
    private fun cuenta(c: String): String? {
        val m = Regex("(\\d+(?:\\.\\d+)?|[a-z]+)\\s+(mas|menos|por|entre|x|dividido entre)\\s+(\\d+(?:\\.\\d+)?|[a-z]+)").find(c) ?: return null
        val a = m.groupValues[1].toDoubleOrNull() ?: NUM[m.groupValues[1]]?.toDouble() ?: return null
        val b = m.groupValues[3].toDoubleOrNull() ?: NUM[m.groupValues[3]]?.toDouble() ?: return null
        val r = when (m.groupValues[2]) {
            "mas" -> a + b; "menos" -> a - b; "por", "x" -> a * b
            else -> if (b == 0.0) return "No se puede dividir entre cero." else a / b
        }
        val txt = if (r == Math.floor(r) && Math.abs(r) < 1e12) r.toLong().toString() else "%.2f".format(r)
        return "Es $txt."
    }
}
