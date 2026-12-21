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

/** Lo que se dice cuando no hay internet (Groq o Fish) */
const val SIN_INTERNET = "Te escuché, pero sin internet solo puedo hacer lo básico. ¿Le mando a alguien o pongo música?"
const val SIN_INTERNET_VOZ = "No tengo internet ahorita, no pude hablar, pero aquí está escrito."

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
    fun postBytes(url: String, headers: Map<String, String>, json: String): Pair<Int, ByteArray> {
        val c = abrir(url, "POST", headers)
        try {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            return leer(c)
        } finally { c.disconnect() }
    }

    fun get(url: String, headers: Map<String, String> = emptyMap()): Pair<Int, String> {
        val c = abrir(url, "GET", headers)
        try {
            val (code, b) = leer(c)
            return Pair(code, String(b, Charsets.UTF_8))
        } finally { c.disconnect() }
    }

    /** Cualquier método (GET, PUT, POST…) con JSON opcional. PUT/POST sin cuerpo mandan Content-Length 0. */
    fun pedir(metodo: String, url: String, headers: Map<String, String>, json: String? = null): Pair<Int, String> {
        val c = abrir(url, metodo, headers)
        try {
            if (metodo != "GET") {
                c.doOutput = true
                if (json != null) c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write((json ?: "").toByteArray(Charsets.UTF_8)) }
            }
            val (code, b) = leer(c)
            return Pair(code, String(b, Charsets.UTF_8))
        } finally { c.disconnect() }
    }

    /** POST application/x-www-form-urlencoded (tokens de Spotify) */
    fun form(url: String, cuerpo: String): Pair<Int, String> {
        val c = abrir(url, "POST", emptyMap())
        try {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.outputStream.use { it.write(cuerpo.toByteArray(Charsets.UTF_8)) }
            val (code, b) = leer(c)
            return Pair(code, String(b, Charsets.UTF_8))
        } finally { c.disconnect() }
    }

    /** POST JSON. Devuelve código HTTP y cuerpo. */
    fun post(url: String, headers: Map<String, String>, json: String): Pair<Int, String> {
        val (code, b) = postBytes(url, headers, json)
        return Pair(code, String(b, Charsets.UTF_8))
    }
}
