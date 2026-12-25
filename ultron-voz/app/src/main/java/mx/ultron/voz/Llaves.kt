package mx.ultron.voz

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.SystemClock
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File
import java.security.KeyStore
import javax.crypto.AEADBadTagException

/**
 * Todas las API Keys, cifradas en el cel (EncryptedSharedPreferences) con una llave de Android Keystore que no sale de aquí:
 * copiar los archivos a otro cel no sirve. La de Groq vive aparte (GroqTurbo), con esta misma caja.
 * No van en el código ni en el log, y cada una solo viaja a su servicio. Un ULTRON modificado no las puede usar (Firma).
 */
object Llaves {
    private const val ARCHIVO = "ultron_skills"
    const val FISH = "fish"
    const val MODIFICADO = "Este Ultron fue modificado. Baja el original."
    private val leidas = HashMap<String, String>()
    private val fallo = HashMap<String, Long>()      // archivo → hasta cuándo ni se intenta

    internal fun existe(archivo: String) = File(Ajustes.ctx.dataDir, "shared_prefs/$archivo.xml").exists()

    /** "" = no hay */
    @Synchronized fun de(id: String): String {
        if (!Firma.original(Ajustes.ctx)) return ""
        leidas[id]?.let { return it }
        // Nunca guardaste ninguna: ni se abre el almacén
        val k = if (!existe(ARCHIVO)) "" else
            try { (caja(ARCHIVO) ?: return "").getString(id, "") ?: "" } catch (e: Exception) { Log.w("ULTRON", "No pude leer una key: ${e.javaClass.simpleName}"); return "" }      // falló esta vez: la próxima se vuelve a leer
        leidas[id] = k
        return k
    }

    private fun almacen() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    /** Eso ya no se puede descifrar nunca: los archivos son de otro cel, o Android perdió la llave */
    private fun perdida(e: Throwable) = generateSequence(e) { it.cause }.take(8).any { it is AEADBadTagException || it is KeyPermanentlyInvalidatedException || it is java.io.IOException }

    /** El archivo cifrado. null = ahorita no se pudo. [limpia] = vas a guardar una key: si no abre de ninguna forma, se empieza de cero. */
    @Synchronized internal fun caja(archivo: String, limpia: Boolean = false): SharedPreferences? {
        val c = Ajustes.ctx
        if (!limpia && (fallo[archivo] ?: 0L) > SystemClock.elapsedRealtime()) return null
        fun abrir(): SharedPreferences {
            val m = MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            // Sin la llave del cel, la librería dejaría la suya sin cifrar: mejor no se guarda nada
            check(almacen().containsAlias(MasterKey.DEFAULT_MASTER_KEY_ALIAS))
            val p: SharedPreferences = EncryptedSharedPreferences.create(c, archivo, m, EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV, EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
            fallo.remove(archivo)
            return p
        }
        var nunca = limpia
        repeat(2) { try { return abrir() } catch (e: Exception) { Log.w("ULTRON", "Almacén cifrado: ${e.javaClass.simpleName}"); if (perdida(e)) nunca = true } }
        // Se empieza limpio y pides las keys otra vez. Lo demás de ULTRON (tu avance, tus módulos) no se toca.
        if (nunca) try { c.deleteSharedPreferences(archivo); return abrir() } catch (_: Exception) { }
        // La llave del cel es la misma para todas: solo se cambia si tampoco así dejó guardar
        if (limpia) try { almacen().deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS); c.deleteSharedPreferences(archivo); return abrir() } catch (_: Exception) { }
        fallo[archivo] = SystemClock.elapsedRealtime() + 30_000
        return null
    }

    /** true = quedó cifrada y se vuelve a leer igual */
    internal fun poner(p: SharedPreferences?, id: String, v: String) = try { p != null && p.edit().putString(id, v).commit() && p.getString(id, "") == v } catch (_: Exception) { false }
    /** Lo del plan, que también va cifrado */
    @Synchronized internal fun aparte(id: String, v: String): Boolean = poner(caja(ARCHIVO), id, v).also { if (it) leidas[id] = v }

    /** null = guardada. Si no, por qué no. Nunca la guarda sin cifrar. */
    fun guardar(id: String, texto: String): String? = guarda(id, texto).also { if (it == null && id == Gemini.ID) Plan.keyPuesta() }      // con ella hay PRO gratis: se revisa sola
    // Al plan se le avisa ya sin el candado: él también lee la key de Groq, y así nadie se queda esperando a nadie
    @Synchronized private fun guarda(id: String, texto: String): String? {
        if (!Firma.original(Ajustes.ctx)) return MODIFICADO
        val k = texto.filter { !it.isWhitespace() && it != '\u200B' && it != '\uFEFF' }
        if (k.isEmpty()) return "Pega tu key primero."
        if (!k.matches(Regex("[\\x21-\\x7E]{16,400}"))) return "El texto no parece una API Key. Cópiala completa."
        if (!poner(caja(ARCHIVO, limpia = true), id, k)) return "El celular no permitió guardarla cifrada. No se guardó."
        leidas[id] = k
        return null
    }

    /** Quita lo que no es de ninguno de estos servicios: keys de versiones de antes que ya no se usan */
    @Synchronized fun soloEstas(ids: Collection<String>) {
        if (!existe(ARCHIVO)) return
        try { caja(ARCHIVO)?.let { p -> val sobran = p.all.keys.filter { it !in ids && it != FISH && it != Plan.VALIDADA && it != Plan.VALIDADA_GROQ }; if (sobran.isNotEmpty()) p.edit().apply { sobran.forEach { remove(it) } }.commit(); sobran.forEach { leidas.remove(it) } } } catch (e: Exception) { Log.w("ULTRON", "Llaves: ${e.javaClass.simpleName}") }
    }

    /** Pegaste la key de otro: no se guarda donde no va, porque se le mandaría al servicio equivocado */
    fun deOtro(texto: String, para: String): String? {
        val k = texto.trim()
        val de = when { k.startsWith("gsk_") -> "Groq"; k.startsWith("tvly-") -> "Tavily"; k.startsWith("AIza") || k.startsWith("AQ.") -> "Gemini"; else -> return null }
        return if (de == para) null else "Esa es la key de $de, no la de $para."
    }

    fun borrar(id: String) { if (quita(id) && id == Gemini.ID) Plan.keyQuitada() }
    @Synchronized private fun quita(id: String): Boolean {
        val bien = try { !existe(ARCHIVO) || caja(ARCHIVO)?.edit()?.remove(id)?.commit() == true } catch (_: Exception) { false }
        if (!bien) { Skills.main.post { android.widget.Toast.makeText(Ajustes.ctx, "El celular no dejó borrar la key. Intenta otra vez.", android.widget.Toast.LENGTH_LONG).show() }; return false }
        leidas[id] = ""
        return true
    }

    // ================= Las que andan sueltas =================
    /** Cómo se ven las keys, menos las de Gemini y NVIDIA, que en el chat se guardan solas (Plan, Nvidia) */
    val OTRAS = Regex("(?<![\\w-])(?:gsk_\\w{20,}|tvly-[\\w-]{16,}|sk[-_](?=[\\w-]*\\d)[\\w-]{20,}|r8_\\w{20,}|key_\\w{40,}|[0-9a-f]{32}\\.\\w{8,40})|^\\s*[0-9a-f]{32}\\s*$")
    private val TODAS = Regex("(?<![\\w-])(?:(?:AIza|AQ\\.)[\\w.-]{29,}[\\w-]|nvapi-[\\w-]{20,})|" + OTRAS.pattern)
    /** El mismo texto, con las keys tapadas */
    fun tapar(t: String) = t.replace(TODAS, "••••••••")

    /** Ya se guardó: la copia que quedó en el portapapeles se borra */
    fun olvidaCopia(c: Context, k: String) = try {
        val cm = c.getSystemService(ClipboardManager::class.java)
        val hay = cm.primaryClip?.let { x -> (0 until x.itemCount).any { x.getItemAt(it).text?.contains(k.trim()) == true } } == true
        if (!hay || k.isBlank()) { } else if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip() else cm.setPrimaryClip(ClipData.newPlainText("", ""))
    } catch (_: Exception) { }
}
