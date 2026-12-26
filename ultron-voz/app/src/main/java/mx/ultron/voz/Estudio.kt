package mx.ultron.voz

import android.content.Context
import org.json.JSONObject
import java.time.LocalDate

/** Lo que llevas hoy en Modo Escuela: lo manda su página con UltronApp.estudio(json), {"fecha":"2026-12-25","hoy":3,"racha":4,"meta":3,"fallas":5}. Se queda en el cel. */
object Estudio {
    private fun p() = Ajustes.ctx.getSharedPreferences("estudio", Context.MODE_PRIVATE)
    private val CAMPOS = listOf("hoy", "racha", "meta", "fallas")

    /** Si llega mal, se queda lo que ya había */
    fun guardar(json: String) {
        if (json.length > 500) return
        val o = try { JSONObject(json) } catch (_: Exception) { return }
        val fecha = try { LocalDate.parse(o.optString("fecha")).toString() } catch (_: Exception) { return }
        val e = p().edit().putString("fecha", fecha)
        if (o.opt("hoy") !is Number) return
        for (c in CAMPOS) if (o.opt(c) is Number) e.putInt(c, o.optInt(c).coerceIn(0, 9999))
        e.apply()
    }

    private fun de(c: String) = try { p().getInt(c, 0) } catch (_: Exception) { 0 }
    /** Lecciones hechas hoy. Lo de ayer ya no cuenta. */
    fun hoy(): Int = if (p().getString("fecha", "") == LocalDate.now().toString()) de("hoy") else 0
    val racha get() = de("racha")
    val meta get() = de("meta")
    val fallas get() = de("fallas")
}
