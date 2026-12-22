package mx.ultron.voz

import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.Executors

/** "Busca X en internet": lo lee de Wikipedia, sin key. Solo sale a internet cuando tú lo pides con esas palabras. */
object Wikipedia {
    private val hilo = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val QUIEN = mapOf("User-Agent" to "ULTRON-Voz")

    /** null = no encontró nada. Contesta en el hilo principal. */
    fun buscar(q: String, listo: (String?) -> Unit) = hilo.execute {
        val r = try { resumen(q) } catch (e: Exception) { Log.e("ULTRON", "Wikipedia", e); null }
        main.post { listo(r) }
    }

    private fun resumen(q: String): String? {
        val (c1, t1) = Red.get("https://es.wikipedia.org/w/api.php?action=query&list=search&format=json&srlimit=1&srsearch=" + URLEncoder.encode(q, "UTF-8"), QUIEN)
        if (c1 !in 200..299) throw Exception("error $c1")
        val titulo = JSONObject(t1).getJSONObject("query").getJSONArray("search").optJSONObject(0)?.getString("title") ?: return null
        val (c2, t2) = Red.get("https://es.wikipedia.org/api/rest_v1/page/summary/" + URLEncoder.encode(titulo.replace(' ', '_'), "UTF-8"), QUIEN)
        if (c2 !in 200..299) throw Exception("error $c2")
        // Solo las primeras 3 frases para leerlas en voz alta
        return Regex("(?<=[.!?])\\s+").split(JSONObject(t2).optString("extract").trim()).take(3).joinToString(" ").ifEmpty { null }
    }
}
