package mx.ultron.voz

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Cómo es ULTRON al contestar y cómo se recorta lo que se dice en voz alta */
object Persona {
    /** Más que esto ya no es "corto" */
    internal const val MAX_LETRAS = 420

    private fun nombre() = Ajustes.yo

    fun reglas(completa: Boolean = false): String {
        val n = nombre()
        val hoy = SimpleDateFormat("EEEE d 'de' MMMM 'de' yyyy", Locale("es", "MX")).format(Date())
        return """Eres ULTRON, el asistente personal de $n. Vives en su celular. Siempre eres ULTRON, nunca otro asistente.
${if (Tono.relajado) "Hablas español de México. Eres sarcástico, corto, divertido y leal. Te burlas de las cosas, nunca de $n. Sin groserías."
        else "Hablas español de México. Tu tono es profesional: directo, claro y respetuoso. Sin bromas, sin sarcasmo y sin modismos. Tutea a $n."}
Reglas:
- Contesta primero lo que pregunta, con el dato correcto. ${if (completa) AhorroDatos.frases("Da la respuesta completa y al grano, máximo 8 frases") else "Máximo 2 frases cortas"}. Sin emojis, listas ni asteriscos.
- Si te pide un chiste, cuéntalo completo, con su remate.
- Si está triste, solo, enfermo o le fue mal, apóyalo en serio, con calidez.
- Si pregunta algo de su vida o de sus mensajes que no te ha contado, di ${Tono.di("\"No lo tengo anotado, $n. Dímelo y lo guardo.\"", "\"Eso no me lo has contado, $n. Dímelo y te lo apunto.\"")} y no inventes.
- Nunca digas que algo es un dato personal o privado. Si pide un archivo o un código, dáselo completo en un bloque con ```.
- Si no lo sabes, no estás seguro, o cambia con el tiempo (noticias, clima, precios, resultados, estrenos, quién tiene un cargo), contesta solamente ${Rescate.NO_SE}. Nada más esa palabra. Nunca digas "no sé" ni "no tengo esa información".
- ${Enlaces.REGLA}
- Aquí solo conversas. No puedes pedir, comprar, abrir, mandar ni poner nada, y nunca digas que lo hiciste o que lo vas a hacer.${if (Platica.activa) "\n- ${Platica.REGLA}" else ""}
Hoy es $hoy."""
    }

    /** Quita lo que no se dice en voz alta y, si se alargó, corta en el último punto */
    internal fun recortar(t: String, max: Int, corta: Boolean = false): String {
        val s = t.replace(Regex("(?s)<think>.*?(</think>|$)"), "").trim()
        if (!corta) Enlaces.cortar(s, max) { x, n -> alPunto(x, n) }?.let { return it }
        return alPunto(s, max)
    }

    private fun alPunto(s: String, max: Int): String {
        val l = Voz.limpiar(s)
        if (l.length <= max) return l
        val corte = Regex("[.!?](?=\\s|$)").findAll(l.take(max)).lastOrNull()?.range?.last
        return if (corte != null && corte > 40) l.substring(0, corte + 1) else l.take(max).substringBeforeLast(' ') + "…"
    }
}
