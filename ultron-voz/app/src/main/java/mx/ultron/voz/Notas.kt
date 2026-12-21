package mx.ultron.voz

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Notas por voz: SharedPreferences "ultron_notas", solo en el cel, nunca a internet. */
object Notas {
    data class Nota(val id: Long, val texto: String, val fecha: Long)

    private val prefs get() = Ajustes.ctx.getSharedPreferences("ultron_notas", Context.MODE_PRIVATE)

    private fun leer(): MutableList<Nota> = try {
        val a = JSONArray(prefs.getString("notas", "[]"))
        MutableList(a.length()) { i -> a.getJSONObject(i).let { Nota(it.getLong("id"), it.getString("texto"), it.getLong("fecha")) } }
    } catch (_: Exception) { mutableListOf() }

    private fun guardar(l: List<Nota>) {
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("id", it.id).put("texto", it.texto).put("fecha", it.fecha)) }
        prefs.edit().putString("notas", a.toString()).apply()
    }

    fun agregar(texto: String): Nota {
        val n = Nota(System.currentTimeMillis(), texto.trim(), System.currentTimeMillis())
        guardar(leer() + n)
        return n
    }

    /** Las nuevas primero */
    fun todas(): List<Nota> = leer().sortedByDescending { it.fecha }

    /** Solo se llama después de que dijiste "sí" */
    fun borrar(id: Long) = guardar(leer().filter { it.id != id })
    fun borrarTodas() = guardar(emptyList())

    fun buscar(palabra: String): List<Nota> {
        val p = normalizar(palabra)
        if (p.isEmpty()) return emptyList()
        return todas().filter { normalizar(it.texto).contains(p) }
    }
}
