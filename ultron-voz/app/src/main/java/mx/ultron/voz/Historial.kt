package mx.ultron.voz

import org.json.JSONArray
import org.json.JSONObject

/** rol: "user" o "assistant". local = mensaje de comandos (se ve en el chat, pero no se manda al cerebro) */
data class Mensaje(val rol: String, val texto: String, val local: Boolean = false, val efimero: Boolean = false, val hora: Long = 0L, val leer: String = "",
                   val eventoId: Long = 0L, val eventoInicio: Long = 0L,
                   /** Imagen, video o diseño en Skills.carpeta. Los videos terminan en .mp4; los diseños, en .html, .svg, .kt o .txt */ val media: String = "")

/** Historial del chat. Úsalo solo desde el hilo principal. */
object Historial {
    private val lista = mutableListOf<Mensaje>()
    private var cargado = false
    private val oyentes = mutableListOf<() -> Unit>()
    var pensando = false
        set(v) { field = v; avisar() }
    /** Lo que está haciendo una skill ("Generando tu video, jefe... 🔥"), o null */
    var trabajando: String? = null
        set(v) { field = v; avisar() }

    fun todos(): List<Mensaje> { cargar(); return lista.toList() }

    /** Lo que se manda al cerebro: todo el historial, sin los mensajes de comandos */
    fun paraCerebro(): List<Mensaje> = todos().filter { !it.local }

    fun agregar(rol: String, texto: String, local: Boolean = false) {
        cargar(); lista.add(Mensaje(rol, texto, local)); guardar(); avisar()
    }

    /** Imagen o video en el chat. [texto] = lo que se pidió. Nunca va al cerebro. */
    fun agregarMedia(rol: String, texto: String, archivo: String) {
        cargar(); lista.add(Mensaje(rol, texto, local = true, media = archivo)); guardar(); avisar()
    }

    fun quitarUltimoSiEsUsuario() {
        cargar()
        if (lista.isNotEmpty() && lista.last().rol == "user" && !lista.last().local) { lista.removeAt(lista.size - 1); guardar(); avisar() }
    }

    /** Regresó el internet: la pregunta en pausa y su aviso se quitan, porque vuelve a salir con su respuesta */
    fun quitarPausa(t: String) {
        cargar()
        while (true) {
            val i = lista.indexOfLast { it.rol == "user" && it.local && normalizar(it.texto) == normalizar(t) }
            if (i < 0) break
            lista.removeAt(i)
            if (lista.getOrNull(i)?.let { it.rol == "assistant" && it.texto.startsWith("Sin internet, en pausa.") } == true) lista.removeAt(i)
        }
        guardar(); avisar()
    }

    fun borrar() { GroqTurbo.olvidarPlatica(); UltronBrainLocal.platicaNueva(); cargar(); lista.clear(); guardar(); Skills.limpiar(); avisar() }

    /** Burbuja 📩 de WhatsApp: solo en RAM, nunca se guarda en archivo. rol "whats". */
    fun agregarWhats(texto: String, paraLeer: String) {
        cargar(); lista.add(Mensaje("whats", texto, local = true, efimero = true, hora = System.currentTimeMillis(), leer = paraLeer)); avisar()
    }

    /** Quita las burbujas 📩 de antes de [limite] (30 min) */
    fun quitarEfimeros(limite: Long) {
        cargar()
        if (lista.removeAll { it.rol == "whats" && it.hora < limite }) avisar()
    }

    /** Burbuja que se ve en el chat pero NO se guarda (respuestas del calendario) */
    fun agregarEfimero(rol: String, texto: String) {
        cargar(); lista.add(Mensaje(rol, texto, local = true, efimero = true, hora = System.currentTimeMillis())); avisar()
    }

    /** Burbuja 📅 con botones "Ver en Calendario" y "Borrar" (no se guarda) */
    fun agregarEvento(texto: String, id: Long, inicio: Long) {
        cargar(); lista.add(Mensaje("evento", texto, local = true, efimero = true, hora = System.currentTimeMillis(), eventoId = id, eventoInicio = inicio)); avisar()
    }

    fun quitarEvento(id: Long) { cargar(); if (lista.removeAll { it.rol == "evento" && it.eventoId == id }) avisar() }

    fun oyente(f: () -> Unit) { oyentes.add(f) }
    fun quitarOyente(f: () -> Unit) { oyentes.remove(f) }
    fun repintar() = avisar()
    private fun avisar() { for (f in oyentes.toList()) f() }

    /** Lo que las versiones de antes dejaban escrito al cambiar de cerebro. Ya no se enseña. */
    private val RASTRO = Regex("La pregunta fue transferida a |Buscando en internet con Tavily\\.$|se la pasé a (?:Gemini|ULTRON CODE)\\.|lo estoy buscando en internet\\.\\.\\.$|sigo con mi cerebro local\\.\\.\\.$|Continúo con (?:Groq|Gemini|el cerebro local|tu pregunta)\\.$|^No se encontró respuesta\\. Resultado: |\\bMETA\\b")      // esa ya no existe

    private fun cargar() {
        if (cargado) return
        cargado = true
        try {
            val a = JSONArray(Ajustes.historialJson)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                if (o.optBoolean("local") && (if (o.getString("rol") == "assistant") RASTRO.containsMatchIn(o.getString("texto")) else "LLM_****" in o.getString("texto"))) continue
                lista.add(Mensaje(o.getString("rol"), o.getString("texto").replace("Explicación, hecha por META:", "Explicación:"), o.optBoolean("local"), media = o.optString("media")))
            }
        } catch (_: Exception) { }
    }

    private fun guardar() {
        val a = JSONArray()
        for (m in lista) if (!m.efimero) a.put(JSONObject().put("rol", m.rol).put("texto", m.texto).put("local", m.local).apply { if (m.media.isNotEmpty()) put("media", m.media) })
        Ajustes.historialJson = a.toString()
    }
}
