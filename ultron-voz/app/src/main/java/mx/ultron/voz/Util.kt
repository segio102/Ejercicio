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

/** Quita markdown para que la voz no lea asteriscos */
fun limpiarMarkdown(t: String): String =
    t.replace(Regex("```[\\s\\S]*?```"), " ")
        .replace(Regex("\\[([^\\]]*)\\]\\([^)]*\\)"), "$1")
        .replace(Regex("[*_#`>|~]"), "")
        .replace(Regex("(?m)^\\s*[-•]\\s+"), "")
        .trim()

object Red {
    /** POST JSON. Devuelve código HTTP y cuerpo. */
    fun post(url: String, headers: Map<String, String>, json: String): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 20000
            c.readTimeout = 60000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            for ((k, v) in headers) c.setRequestProperty(k, v)
            c.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return Pair(code, body)
        } finally {
            c.disconnect()
        }
    }
}
