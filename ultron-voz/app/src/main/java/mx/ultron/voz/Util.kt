package mx.ultron.voz

import java.io.File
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

    /** POST JSON. Devuelve código HTTP y cuerpo. */
    fun post(url: String, headers: Map<String, String>, json: String): Pair<Int, String> {
        val (code, b) = postBytes(url, headers, json)
        return Pair(code, String(b, Charsets.UTF_8))
    }

    fun delete(url: String, headers: Map<String, String>): Pair<Int, String> {
        val c = abrir(url, "DELETE", headers)
        try {
            val (code, b) = leer(c)
            return Pair(code, String(b, Charsets.UTF_8))
        } finally { c.disconnect() }
    }

    /** POST multipart/form-data: campos de texto + archivos (campo, archivo, nombre, mime). */
    fun multipart(url: String, headers: Map<String, String>, campos: Map<String, String>,
                  archivos: List<Triple<String, File, Pair<String, String>>>): Pair<Int, String> {
        val limite = "----ultron" + System.currentTimeMillis()
        val c = abrir(url, "POST", headers)
        c.readTimeout = 120000
        try {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$limite")
            c.outputStream.use { o ->
                fun w(t: String) = o.write(t.toByteArray(Charsets.UTF_8))
                for ((k, v) in campos) {
                    w("--$limite\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n")
                }
                for ((campo, f, nm) in archivos) {
                    w("--$limite\r\nContent-Disposition: form-data; name=\"$campo\"; filename=\"${nm.first}\"\r\n")
                    w("Content-Type: ${nm.second}\r\n\r\n")
                    f.inputStream().use { it.copyTo(o) }
                    w("\r\n")
                }
                w("--$limite--\r\n")
            }
            val (code, b) = leer(c)
            return Pair(code, String(b, Charsets.UTF_8))
        } finally { c.disconnect() }
    }
}
