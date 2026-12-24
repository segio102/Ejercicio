package mx.ultron.voz

import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.util.Locale

/** minúsculas, sin acentos, sin signos y con espacios simples */
fun normalizar(s: String): String =
    Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "")
        .replace(Regex("[¿?¡!.,;:\"]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

/** Lo que se dice cuando pides algo que sí ocupa internet */
const val SIN_INTERNET = "Esa función necesita internet, y en este momento no hay."
const val SIN_INTERNET_VOZ = "Sin internet uso la voz del celular."

/** ¿Hay internet ahorita? (WiFi o datos con salida a internet) */
fun hayInternet(ctx: android.content.Context = Ajustes.ctx): Boolean = try {
    val cm = ctx.getSystemService(android.net.ConnectivityManager::class.java)
    val caps = cm.getNetworkCapabilities(cm.activeNetwork)
    caps != null && caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
} catch (_: Exception) { true }   // si no se puede saber, lo intenta

/** ¿Falló por falta de internet? (UnknownHost, conexión abortada, timeout, sin ruta…) */
fun sinInternet(e: Throwable?): Boolean {
    var x = e
    while (x != null) {
        if (x is java.net.UnknownHostException || x is java.net.ConnectException || x is java.net.SocketTimeoutException ||
            x is java.net.NoRouteToHostException || x is java.net.SocketException || x is javax.net.ssl.SSLException ||
            x is java.io.InterruptedIOException) return true
        val m = x.message?.lowercase() ?: ""
        if ("unable to resolve host" in m || "connection abort" in m || "network is unreachable" in m || "failed to connect" in m) return true
        x = x.cause
    }
    return false
}

/** Quita markdown para que la voz no lea asteriscos */
fun limpiarMarkdown(t: String): String =
    t.replace(Regex("```[\\s\\S]*?```"), " ")
        .replace(Regex("\\[([^\\]]*)\\]\\([^)]*\\)"), "$1")
        .replace(Regex("[*_#`>|~]"), "")
        .replace(Regex("(?m)^\\s*[-•]\\s+"), "")
        .trim()

object Red {
    private fun abrir(url: String, metodo: String, headers: Map<String, String>): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = metodo
        c.connectTimeout = 20000
        c.readTimeout = 60000
        for ((k, v) in headers) c.setRequestProperty(k, v)
        return c
    }

    private fun leer(c: HttpURLConnection): Pair<Int, ByteArray> {
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        return Pair(code, stream?.use { it.readBytes() } ?: ByteArray(0))
    }

    /** POST JSON. Devuelve código HTTP y cuerpo como bytes (para audio). */
    fun postBytes(url: String, headers: Map<String, String>, json: String, espera: Int = 60000): Pair<Int, ByteArray> {
        val c = abrir(url, "POST", headers)
        c.readTimeout = espera
        try {
            c.instanceFollowRedirects = false      // la key no va a otro lado
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            return leer(c)
        } finally { c.disconnect() }
    }

    class Respuesta(val codigo: Int, val cuerpo: String, val espera: Long?)

    /** Para parar una petición a medias: cancelaste y no tiene caso seguir gastando tus datos */
    class Corte {
        @Volatile private var c: HttpURLConnection? = null
        @Volatile private var ya = false
        internal fun va(x: HttpURLConnection?) { c = x; if (ya) x?.disconnect() }
        fun cortar() { ya = true; val x = c; if (x != null) Skills.hilo.execute { try { x.disconnect() } catch (_: Exception) { } } }
        val cortado get() = ya
    }

    /** POST JSON con prisa: si no contesta pronto, mejor que siga el otro. No sigue redirecciones: la key no va a otro lado. */
    fun postRapido(url: String, headers: Map<String, String>, json: String, espera: Int = 15000, corte: Corte? = null): Respuesta {
        val c = abrir(url, "POST", headers)
        try {
            corte?.va(c)
            if (corte?.cortado == true) throw java.io.IOException("cancelado")
            c.connectTimeout = 6000
            c.readTimeout = espera
            c.instanceFollowRedirects = false
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            val (code, b) = leer(c)
            return Respuesta(code, String(b, Charsets.UTF_8), c.getHeaderField("retry-after")?.toDoubleOrNull()?.let { Math.ceil(it).toLong() })
        } finally { corte?.va(null); c.disconnect() }
    }

    /**
     * Baja a un archivo. Si el servicio manda a otra dirección, la key no va con él: solo la ve su dueño.
     * cuerpo = el tipo de archivo, o lo que dijo el servicio si falló.
     */
    fun bajar(url: String, headers: Map<String, String>, destino: java.io.File, maximo: Long, espera: Int): Respuesta {
        var u = URL(url)
        var h = headers
        repeat(5) {
            if (u.protocol != "https") throw java.io.IOException("Dirección sin candado")
            val c = abrir(u.toString(), "GET", h)
            try {
                c.instanceFollowRedirects = false
                c.readTimeout = espera
                val code = c.responseCode
                val otra = if (code in 300..399) c.getHeaderField("Location") else null
                if (otra != null) { val n = URL(u, otra); if (n.host != u.host) h = emptyMap(); u = n; return@repeat }
                if (code !in 200..299) return Respuesta(code, String(leer(c).second, Charsets.UTF_8).take(2000), c.getHeaderField("retry-after")?.toDoubleOrNull()?.toLong())
                var van = 0L
                destino.outputStream().use { s ->
                    c.inputStream.use { e ->
                        val b = ByteArray(64 * 1024)
                        while (true) { val n = e.read(b); if (n < 0) break; van += n; if (van > maximo) throw java.io.IOException("Archivo muy grande"); s.write(b, 0, n) }
                    }
                }
                return Respuesta(code, c.getHeaderField("Content-Type") ?: "", null)
            } finally { c.disconnect() }
        }
        throw java.io.IOException("Demasiadas vueltas")
    }

    /** POST sin seguir redirecciones: la key no va a otro lado. Con [tipo] se mandan archivos. */
    fun postSkill(url: String, headers: Map<String, String>, cuerpo: ByteArray, tipo: String = "application/json; charset=utf-8", espera: Int = 60000): Respuesta {
        val c = abrir(url, "POST", headers)
        try {
            c.instanceFollowRedirects = false
            c.readTimeout = espera
            c.doOutput = true
            c.setRequestProperty("Content-Type", tipo)
            c.setFixedLengthStreamingMode(cuerpo.size)
            c.outputStream.use { it.write(cuerpo) }
            val (code, b) = leer(c)
            return Respuesta(code, String(b, Charsets.UTF_8), c.getHeaderField("retry-after")?.toDoubleOrNull()?.toLong())
        } finally { c.disconnect() }
    }

    /** Un formulario con archivo, como lo piden los que rehacen fotos. Regresa el cuerpo y su tipo. */
    fun formulario(campos: Map<String, String>, nombre: String, foto: ByteArray?): Pair<ByteArray, String> {
        val raya = "ultron" + java.util.UUID.randomUUID().toString().replace("-", "")
        val o = java.io.ByteArrayOutputStream()
        for ((k, v) in campos) o.write("--$raya\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n".toByteArray())
        if (foto != null) {
            o.write("--$raya\r\nContent-Disposition: form-data; name=\"$nombre\"; filename=\"foto.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n".toByteArray())
            o.write(foto); o.write("\r\n".toByteArray())
        }
        o.write("--$raya--\r\n".toByteArray())
        return o.toByteArray() to "multipart/form-data; boundary=$raya"
    }

    fun getSkill(url: String, headers: Map<String, String>): Respuesta {
        val c = abrir(url, "GET", headers)
        try {
            c.instanceFollowRedirects = false
            val (code, b) = leer(c)
            return Respuesta(code, String(b, Charsets.UTF_8), c.getHeaderField("retry-after")?.toDoubleOrNull()?.toLong())
        } finally { c.disconnect() }
    }

    fun get(url: String, headers: Map<String, String> = emptyMap()): Pair<Int, String> {
        val c = abrir(url, "GET", headers)
        try {
            val (code, b) = leer(c)
            return Pair(code, String(b, Charsets.UTF_8))
        } finally { c.disconnect() }
    }
}
