package mx.ultron.voz

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** El chat con el cerebro local. Se guarda solo en el cel, aparte del chat normal. Hilo principal. */
object HistorialLocal {
    private const val MAXIMO = 300
    private var lista: MutableList<Mensaje>? = null
    private fun archivo(ctx: Context) = File(ctx.filesDir, "chat_local.json")

    /** local = avisos de ULTRON ("Primero descarga…"): se ven, pero el cerebro no los lee */
    fun todos(ctx: Context): List<Mensaje> = cargar(ctx).toList()
    fun paraCerebro(ctx: Context) = cargar(ctx).filter { !it.local }

    fun agregar(ctx: Context, rol: String, texto: String, local: Boolean = false) {
        val l = cargar(ctx)
        l.add(Mensaje(rol, texto, local))
        while (l.size > MAXIMO) l.removeAt(0)
        guardar(ctx)
    }

    fun borrar(ctx: Context) { cargar(ctx).clear(); guardar(ctx) }

    private fun cargar(ctx: Context): MutableList<Mensaje> = lista ?: ArrayList<Mensaje>().also { l ->
        try {
            val a = JSONArray(archivo(ctx).readText())
            for (i in 0 until a.length()) a.getJSONObject(i).let { l.add(Mensaje(it.getString("rol"), it.getString("texto"), it.optBoolean("local"))) }
        } catch (_: Exception) { }
        lista = l
    }

    private fun guardar(ctx: Context) {
        val a = JSONArray()
        for (m in lista ?: return) a.put(JSONObject().put("rol", m.rol).put("texto", m.texto).put("local", m.local))
        try {   // primero a otro archivo: si se apaga el cel a la mitad, no se pierde el chat
            val t = File(ctx.filesDir, "chat_local.tmp")
            t.writeText(a.toString()); t.renameTo(archivo(ctx))
        } catch (e: Exception) { android.util.Log.e("ULTRON", "chat local", e) }
    }

    /** Para las pruebas: como si se hubiera cerrado ULTRON */
    fun olvidar() { lista = null }
}
