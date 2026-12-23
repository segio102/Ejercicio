package mx.ultron.voz

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * REGLAS RÁPIDAS, SIN IA: contestan al instante, sin molestar al cerebro.
 * (Abrir apps, WhatsApp, Spotify, alarmas… los hace Comandos, que va antes que esto.)
 */
object UltronComandos {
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

    private fun yo() = Ajustes.miNombre.ifEmpty { "Sergio" }

    // Frase completa, no "contiene": "dile hola a Pedro" no es un saludo
    private val HOLA = Regex("^(hola|que onda|que tal|quiubo|que hubo|buenas|buenos dias|buenas tardes|buenas noches|hey|ey)( hola| que onda| que tal)?( ultron)?$")
    private val QUIEN = Regex("^(hola )?(ultron )?(y )?(tu )?(quien eres|como te llamas|que eres)( tu)?( ultron)?$")
    private val GRACIAS = Regex("^(muchas |mil )?gracias( ultron)?$")
    private val HORA = Regex("^(que hora es|que horas son|la hora|dime la hora)$")
    private val FECHA = Regex("^(que dia es( hoy)?|que fecha es( hoy)?|a como estamos( hoy)?|la fecha|dime la fecha)$")
    private const val N = "(\\d+(?:\\.\\d+)?|[a-z]+)"
    private const val OP = "(mas|menos|por|entre|x|dividido entre)"
    private val CUENTA = Regex("^(?:cuanto es |cuanto son |cuanto da |dime cuanto es )?$N $OP $N$")

    /** null = no es un comando: que lo piense el cerebro */
    fun detectar(mensaje: String): String? {
        val m = normalizar(mensaje)
        return when {
            m.matches(HOLA) -> "Hola, ${yo()}. ¿En qué puedo ayudar?"
            m.matches(QUIEN) -> "Soy ULTRON, tu asistente. Funciono sin internet y sin key."
            m.matches(GRACIAS) -> "De nada, ${yo()}."
            m.matches(HORA) -> "Son las " + SimpleDateFormat("h:mm a", Locale("es", "MX")).format(Calendar.getInstance().time) + "."
            m.matches(FECHA) -> "Hoy es " + SimpleDateFormat("EEEE d 'de' MMMM", Locale("es", "MX")).format(Calendar.getInstance().time) + "."
            else -> cuenta(m)
        }
    }

    /** MODO SIN CEREBRO: lo básico con reglas. Siempre contesta algo y nunca inventa. */
    fun sinCerebro(mensaje: String): String {
        detectar(mensaje)?.let { return it }
        val m = normalizar(mensaje)
        return when {
            m.contains("probando") -> "Te escucho, ${yo()}."
            m.contains(Regex("\\b(como estas|como te va|como andas|que haces)\\b")) -> "En funcionamiento y a tu disposición."
            m.contains(Regex("\\b(que puedes hacer|que sabes hacer|ayuda|ayudame)\\b")) ->
                "Puedo enviar WhatsApp, abrir apps, programar alarmas y recordatorios, encender la linterna, controlar la música, crear imágenes y videos, registrar gastos y decirte la hora."
            m.contains(Regex("\\b(chiste|algo chistoso|hazme reir)\\b")) -> { chiste = (chiste + 1) % CHISTES.size; CHISTES[chiste] }
            else -> if (ModeloCerebro.sePuede()) Nvidia.sinDescargar("Para responder eso se necesita el cerebro local. Descárgalo en Ajustes, en Cerebro.") else "No tengo esa respuesta, ${yo()}. Puedo abrir apps o enviar mensajes."
        }
    }

    /** "cuánto es 5 más 3", "8 por 7", "veinte entre cuatro". Las cuentas no se le dejan a la IA: se equivoca. */
    private fun cuenta(c: String): String? {
        val m = CUENTA.find(c) ?: return null
        fun num(s: String) = s.toDoubleOrNull() ?: NUM[s]?.toDouble()
        val a = num(m.groupValues[1]) ?: return null
        val b = num(m.groupValues[3]) ?: return null
        val r = when (m.groupValues[2]) {
            "mas" -> a + b; "menos" -> a - b; "por", "x" -> a * b
            else -> if (b == 0.0) return "No se puede dividir entre cero." else a / b
        }
        val txt = if (r == Math.floor(r) && Math.abs(r) < 1e12) r.toLong().toString() else "%.2f".format(Locale.US, r)
        return "Es $txt."
    }
}
