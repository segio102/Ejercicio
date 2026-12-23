package mx.ultron.voz

import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File

/**
 * Las API Keys de Gemini, de Tavily y de las skills, cifradas en el cel (EncryptedSharedPreferences), igual que la de Groq.
 * No van en el código ni en el log, y cada una solo viaja a su servicio.
 */
object Llaves {
    private const val ARCHIVO = "ultron_skills"
    private val leidas = HashMap<String, String>()

    /** "" = no hay */
    @Synchronized fun de(id: String): String = leidas.getOrPut(id) {
        // Nunca guardaste ninguna: ni se abre el almacén
        if (!File(Ajustes.ctx.dataDir, "shared_prefs/$ARCHIVO.xml").exists()) return@getOrPut ""
        try { caja()?.getString(id, "") ?: "" } catch (e: Exception) { Log.w("ULTRON", "No pude leer una key: ${e.javaClass.simpleName}"); "" }
    }

    private fun caja(): SharedPreferences? {
        val c = Ajustes.ctx
        fun abrir() = EncryptedSharedPreferences.create(c, ARCHIVO, MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV, EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
        repeat(2) { try { return abrir() } catch (e: Exception) { Log.w("ULTRON", "Almacén de skills: ${e.javaClass.simpleName}") } }
        // Ya no se puede descifrar: se empieza limpio y pides las keys otra vez. La llave del cel no se toca, la usa también Groq.
        return try { c.deleteSharedPreferences(ARCHIVO); abrir() } catch (e: Exception) { null }
    }

    /** null = guardada. Si no, por qué no. Nunca la guarda sin cifrar. */
    @Synchronized fun guardar(id: String, texto: String): String? {
        val k = texto.filter { !it.isWhitespace() && it != '\u200B' && it != '\uFEFF' }
        if (k.isEmpty()) return "Pega tu key primero."
        if (!k.matches(Regex("[\\x21-\\x7E]{16,400}"))) return "El texto no parece una API Key. Cópiala completa."
        val bien = try { caja()?.edit()?.putString(id, k)?.commit() == true } catch (e: Exception) { false }
        if (!bien) return "El celular no permitió guardarla cifrada. No se guardó."
        leidas[id] = k
        return null
    }

    /** Algo propio de ULTRON, no una key que pegas (la llave de la TV). false = no se pudo cifrar, y no se guarda. */
    @Synchronized fun secreto(id: String, texto: String): Boolean {
        val bien = try { caja()?.edit()?.putString(id, texto)?.commit() == true } catch (e: Exception) { false }
        if (bien) leidas[id] = texto
        return bien
    }

    /** Pegaste la key de otro: no se guarda donde no va, porque se le mandaría al servicio equivocado */
    fun deOtro(texto: String, para: String): String? {
        val k = texto.trim()
        val de = when { k.startsWith("gsk_") -> "Groq"; k.startsWith("tvly-") -> "Tavily"; k.startsWith("AIza") || k.startsWith("AQ.") -> "Gemini"; else -> return null }
        return if (de == para) null else "Esa es la key de $de, no la de $para."
    }

    @Synchronized fun borrar(id: String) {
        try { caja()?.edit()?.remove(id)?.commit() } catch (_: Exception) { }
        leidas[id] = ""
    }
}
