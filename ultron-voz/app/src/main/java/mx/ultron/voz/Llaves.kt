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
    @Synchronized fun de(id: String): String {
        leidas[id]?.let { return it }
        // Nunca guardaste ninguna: ni se abre el almacén
        val k = if (!File(Ajustes.ctx.dataDir, "shared_prefs/$ARCHIVO.xml").exists()) "" else
            try { caja()?.getString(id, "") ?: "" } catch (e: Exception) { Log.w("ULTRON", "No pude leer una key: ${e.javaClass.simpleName}"); return "" }      // falló esta vez: la próxima se vuelve a leer
        leidas[id] = k
        return k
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
        if (id == Gemini.ID) Plan.keyPuesta()      // con ella hay PRO gratis: se revisa sola
        return null
    }

    /** Quita lo que no es de ninguno de estos servicios: keys de versiones de antes que ya no se usan */
    @Synchronized fun soloEstas(ids: Collection<String>) {
        if (!File(Ajustes.ctx.dataDir, "shared_prefs/$ARCHIVO.xml").exists()) return
        try { caja()?.let { p -> val sobran = p.all.keys.filter { it !in ids }; if (sobran.isNotEmpty()) p.edit().apply { sobran.forEach { remove(it) } }.commit(); sobran.forEach { leidas.remove(it) } } } catch (e: Exception) { Log.w("ULTRON", "Llaves: ${e.javaClass.simpleName}") }
    }

    /** Pegaste la key de otro: no se guarda donde no va, porque se le mandaría al servicio equivocado */
    fun deOtro(texto: String, para: String): String? {
        val k = texto.trim()
        val de = when { k.startsWith("gsk_") -> "Groq"; k.startsWith("tvly-") -> "Tavily"; k.startsWith("AIza") || k.startsWith("AQ.") -> "Gemini"; else -> return null }
        return if (de == para) null else "Esa es la key de $de, no la de $para."
    }

    @Synchronized fun borrar(id: String) {
        val eraPro = id == Gemini.ID && Plan.pro
        val bien = try { !File(Ajustes.ctx.dataDir, "shared_prefs/$ARCHIVO.xml").exists() || caja()?.edit()?.remove(id)?.commit() == true } catch (_: Exception) { false }
        if (!bien) { Skills.main.post { android.widget.Toast.makeText(Ajustes.ctx, "El celular no dejó borrar la key. Intenta otra vez.", android.widget.Toast.LENGTH_LONG).show() }; return }
        leidas[id] = ""
        if (id == Gemini.ID) Plan.keyQuitada(eraPro)
    }
}
