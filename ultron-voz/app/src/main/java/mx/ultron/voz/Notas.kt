package mx.ultron.voz

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** Tu diario y tus notas por voz: SharedPreferences "ultron_notas", solo en el cel. Nunca a internet ni al cerebro. */
object Notas {
    data class Nota(val id: Long, val texto: String, val fecha: Long)

    private val prefs get() = Ajustes.ctx.getSharedPreferences("ultron_notas", Context.MODE_PRIVATE)

    /** null = no se pudieron leer: entonces tampoco se escribe encima */
    private fun leer(): List<Nota>? = try {
        val a = JSONArray(prefs.getString("notas", "[]"))
        List(a.length()) { i -> a.getJSONObject(i).let { Nota(it.getLong("id"), it.getString("texto"), it.getLong("fecha")) } }
    } catch (_: Exception) { null }

    /** true = de verdad quedó en el cel */
    private fun guardar(l: List<Nota>?): Boolean {
        if (l == null) return false
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("id", it.id).put("texto", it.texto).put("fecha", it.fecha)) }
        return prefs.edit().putString("notas", a.toString()).commit()
    }

    fun agregar(texto: String): Boolean {
        val l = leer() ?: return false
        val ahora = System.currentTimeMillis()
        return guardar(l + Nota(maxOf(ahora, (l.maxOfOrNull { it.id } ?: 0L) + 1), texto.trim(), ahora))
    }

    const val NO_LEO = "No pude leer tus notas."
    /** El archivo está dañado: no es lo mismo que no tener notas */
    val ilegibles get() = leer() == null

    /** Las nuevas primero */
    fun todas(): List<Nota> = (leer() ?: emptyList()).sortedByDescending { it.fecha }

    fun editar(id: Long, texto: String) = guardar(leer()?.map { if (it.id == id) it.copy(texto = texto.trim()) else it })

    /** Solo se llama después de que dijiste "sí" */
    fun borrar(id: Long) = guardar(leer()?.filter { it.id != id })
    fun borrarTodas() = guardar(emptyList())

    fun buscar(palabra: String): List<Nota> {
        val p = normalizar(palabra)
        if (p.isEmpty()) return emptyList()
        return todas().filter { normalizar(it.texto).contains(p) }
    }

    // ================= Por día =================

    /** Las de ese día, en el orden en que las dijiste */
    fun deDia(dia: Calendar): List<Nota> {
        val fin = (dia.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis
        return todas().filter { it.fecha in dia.timeInMillis until fin }.reversed()
    }

    private val SEMANA = listOf("domingo", "lunes", "martes", "miercoles", "jueves", "viernes", "sabado")
    private val MESES = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    private val FECHA = Regex("^(?:el )?(?:dia )?(\\d{1,2}|primero)(?: de (${MESES.joinToString("|")}))?(?: del? (\\d{4}))?$")
    /** Hablas de cuándo, aunque no sea un día que yo entienda */
    val CUANDO = Regex("\\b(dias?|semanas?|mes|meses|ano|manana|${(SEMANA + MESES).joinToString("|")})\\b")

    /** "hoy", "ayer", "el martes", "el 3 de diciembre": siempre el que ya pasó. null = no es un día. */
    fun dia(texto: String, ahora: Long = System.currentTimeMillis()): Calendar? {
        val t = normalizar(texto)
        val c = Calendar.getInstance().apply { timeInMillis = ahora; FechaVoz.limpiar(this) }
        val hoy = c.timeInMillis
        when (t) {
            "hoy", "el dia de hoy" -> return c
            "ayer", "el dia de ayer" -> return c.apply { add(Calendar.DAY_OF_MONTH, -1) }
            "antier", "anteayer", "antes de ayer" -> return c.apply { add(Calendar.DAY_OF_MONTH, -2) }
        }
        // "el martes" en martes es el de hace una semana: el de hoy se pide con "hoy"
        val s = SEMANA.indexOf(t.removePrefix("el ").removeSuffix(" pasado"))
        if (s >= 0) return c.apply { do add(Calendar.DAY_OF_MONTH, -1) while (get(Calendar.DAY_OF_WEEK) != s + 1) }
        val m = FECHA.find(t) ?: return null
        val d = m.groupValues[1].toIntOrNull() ?: 1
        val mes = MESES.indexOf(m.groupValues[2]); val ano = m.groupValues[3].toIntOrNull()
        c.set(Calendar.DAY_OF_MONTH, 1)
        repeat(12 * 30) {
            if ((mes < 0 || c.get(Calendar.MONTH) == mes) && (ano == null || c.get(Calendar.YEAR) == ano) && d in 1..c.getActualMaximum(Calendar.DAY_OF_MONTH)) {
                val x = (c.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, d) }
                if (x.timeInMillis <= hoy) return x
            }
            c.add(Calendar.MONTH, -1)
        }
        return null
    }

    /** "Hoy", "Ayer", "El martes 22 de diciembre" */
    fun decirDia(ms: Long, ahora: Long = System.currentTimeMillis()): String {
        val f = SimpleDateFormat("yyyyMMdd", Locale.US)
        val ayer = Calendar.getInstance().apply { timeInMillis = ahora; add(Calendar.DAY_OF_MONTH, -1) }.timeInMillis
        return when (f.format(ms)) {
            f.format(ahora) -> "Hoy"
            f.format(ayer) -> "Ayer"
            else -> "El " + SimpleDateFormat(if (ahora - ms > 300 * 86_400_000L) "EEEE d 'de' MMMM 'de' yyyy" else "EEEE d 'de' MMMM", Locale("es", "MX")).format(ms)
        }
    }

    /** Todo, del más viejo al más nuevo, para el archivo .txt */
    fun enTexto(): String {
        val f = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US)
        return "Diario de Ultron\n\n" + todas().reversed().joinToString("\n\n") { "${f.format(it.fecha)}\n${it.texto}" } + "\n"
    }
}

/** "Entrené pierna y luego fui por…": en [n] letras, sin cortar palabras */
fun recorte(t: String, n: Int) = if (t.length <= n) t else t.take(n).let { it.substringBeforeLast(' ', it) }.trimEnd(',', '.', ' ') + "…"
