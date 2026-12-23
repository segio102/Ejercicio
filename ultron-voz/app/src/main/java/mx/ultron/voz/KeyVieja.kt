package mx.ultron.voz

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/**
 * Tu key de Groq de las versiones viejas (hasta la 5.x se guardaba sin cifrar, en "key_groq").
 * Al actualizar se pasa sola al almacén cifrado y se prende Groq. La vieja se borra solo cuando la cifrada ya quedó guardada.
 */
object KeyVieja {
    private const val VIEJA = "key_groq"
    private const val PENDIENTE = "key_groq_pendiente"

    /** Corre antes de que Ajustes borre "key_groq" */
    fun rescatar() {
        val p = Ajustes.ctx.getSharedPreferences("ultron", Context.MODE_PRIVATE)
        val k = (p.getString(VIEJA, null) ?: p.getString(PENDIENTE, null) ?: return).trim()
        // Ya pusiste otra: manda la nueva
        val sirve = k.startsWith("gsk_") && GroqTurbo.key.isEmpty()
        if (sirve && GroqTurbo.guardar(k) != null) {
            // El cel no dejó cifrarla ahorita: se aparta y se intenta la próxima vez
            p.edit().putString(PENDIENTE, k).commit()
            return
        }
        p.edit().remove(VIEJA).remove(PENDIENTE).commit()
        if (!sirve) return
        Ajustes.groqActivo = true
        GroqTurbo.probar { r -> avisar(when {
            r.startsWith("Groq conectado") -> "Listo. Ya puse tu key antigua (${tapada(k)}) y ya jala."
            r.startsWith("La key no es válida") -> "Tu key antigua ya no jala. Pon una nueva en Ajustes > Keys."
            else -> "Ya puse tu key antigua (${tapada(k)}). Falta probarla: Ajustes > Keys."
        }) }
    }

    fun tapada(k: String) = "gsk_****" + k.takeLast(4)

    private fun avisar(t: String) { Handler(Looper.getMainLooper()).post { Toast.makeText(Ajustes.ctx, t, Toast.LENGTH_LONG).show() } }
}
