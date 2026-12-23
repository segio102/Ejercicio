package mx.ultron.voz

import android.content.Context
import android.media.AudioManager
import android.os.Build
import org.json.JSONArray
import java.util.Calendar

/**
 * "Avísame a las 8 que…", "Recuérdame en 10 min que…". La alarma la pone Tareas (AlarmManager exacto, jala con la app cerrada);
 * aquí está qué se dice, con qué suena y lo que ULTRON te repite cuando lo abres.
 */
object Avisos {
    const val TITULO = "ULTRON te avisa"
    const val PRUEBA = "Notificación de prueba. Los avisos funcionan correctamente."

    private fun yo() = Ajustes.miNombre.ifEmpty { "Sergio" }

    // ================= Cómo se dice =================
    // Tú dices "que saque la basura" y ULTRON te lo dice a ti: "que saques la basura"
    private val YO_A_TU = mapOf("tengo" to "tienes", "voy" to "vas", "debo" to "debes", "necesito" to "necesitas", "ocupo" to "ocupas", "quiero" to "quieres")
    private val HAGA = setOf("haga", "vaya", "salga", "ponga", "traiga", "coma", "beba", "lea", "escriba", "vea", "tenga", "pida", "duerma",
        "vuelva", "corra", "suba", "abra", "meta", "recoja", "barra", "diga", "responda", "encienda", "prenda", "venga")
    private val NO_ES_ORDEN = setOf("viene", "tiene", "hace", "quiere", "puede", "sale", "debe", "clase", "parte", "este", "ese")
    private val PRONOMBRE = setOf("me", "le", "les", "lo", "la", "los", "las", "se", "te", "no", "ya")
    private val INFINITIVO = Regex(".{2,}(ar|er|ir)(me|te|se|lo|la|le|los|las|les)*")

    /** Lo que se guarda: "tomar agua", "clase de inglés" o "que saques la basura", "que tienes clase" */
    fun cosa(titulo: String, dijoQue: Boolean): String {
        val p = titulo.split(" ").filter { it.isNotEmpty() }.map { if (it == "mi") "tu" else if (it == "mis") "tus" else it }.toMutableList()
        if (p.isEmpty()) return "lo que me pediste"
        if (normalizar(p[0]) == "tengo" && p.size > 2 && normalizar(p[1]) == "que") return p.drop(2).joinToString(" ")
        val v = p.indexOfFirst { normalizar(it) !in PRONOMBRE }.coerceAtLeast(0)
        val verbo = normalizar(p[v])
        if (!dijoQue || verbo.matches(INFINITIVO)) return p.joinToString(" ")
        if (verbo in YO_A_TU) p[v] = YO_A_TU[verbo]!!
        else if (verbo in HAGA || verbo.length >= 4 && verbo.endsWith("e") && verbo !in NO_ES_ORDEN) {
            p[v] = p[v] + "s"
            for (i in 0 until v) if (normalizar(p[i]) == "me") p[i] = "te"
        }
        return "que " + p.joinToString(" ")
    }

    private fun toca(cosa: String): String {
        if (!cosa.startsWith("que ")) return "te toca $cosa"
        val verbo = cosa.split(" ").drop(1).firstOrNull { normalizar(it) !in PRONOMBRE } ?: ""
        val orden = verbo.endsWith("es") || verbo.endsWith("as")
        return (if (orden && verbo !in YO_A_TU.values) "te toca " else "recuerda ") + cosa
    }

    private fun laHora(ms: Long, atrasada: Boolean): String {
        val h = FechaVoz.decirHora(ms)
        val una = Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.HOUR) == 1
        return if (atrasada) (if (una) "era la $h" else "eran las $h") else if (una) "ya es la $h" else "ya son las $h"
    }

    /** "Sergio, ya son las 8, te toca tomar agua" */
    fun texto(t: Tarea, atrasada: Boolean) =
        "${yo()}, ${laHora(t.cuando, atrasada)}, ${toca(t.texto)}" + if (atrasada) " (tu celular estaba apagado)" else ""

    // ================= Cuando suena =================
    /** ¿Lo dice con la voz de Gojo? Ocupa internet, la key de Fish y que el cel no esté en silencio. Si no: sonido normal. */
    fun conVoz(ctx: Context): Boolean = Ajustes.keyFish.isNotEmpty() && hayInternet(ctx) &&
        ctx.getSystemService(AudioManager::class.java).ringerMode == AudioManager.RINGER_MODE_NORMAL

    /** ¿Android deja mandar notificaciones? */
    fun permiso(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** Lo que hay que saber si el aviso no va a salir, o "" */
    fun pero(ctx: Context) = when {
        !Ajustes.notificaciones -> " Importante: las notificaciones están apagadas en Ajustes. Recibirás el aviso al abrir ULTRON."
        !permiso(ctx) -> " Importante: sin el permiso de Notificaciones no verás el aviso. Actívalo en Ajustes."
        else -> ""
    }

    // ================= Cuando abres ULTRON =================
    fun apuntar(cosa: String) {
        val a = try { JSONArray(Ajustes.avisosPendientes) } catch (_: Exception) { JSONArray() }
        Ajustes.avisosPendientes = a.put(cosa).toString()
    }

    /** "Sergio, te dije que te avisara que…" con lo que sonó mientras no estabas en ULTRON. Se dice una vez. */
    fun alAbrir(): Boolean {
        if (Ajustes.bloqueado) return false
        val a = try { JSONArray(Ajustes.avisosPendientes) } catch (_: Exception) { JSONArray() }
        if (a.length() == 0) return false
        Ajustes.avisosPendientes = "[]"
        val l = (0 until a.length()).map { a.getString(it) }.distinct().takeLast(4).map { if (it.startsWith("que ")) it else "que te toca $it" }
        Voz.decir("${yo()}, te dije que te avisara " + l.joinToString(", y también ") + ".")
        return true
    }
}
