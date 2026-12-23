package mx.ultron.voz

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import java.io.File

/**
 * Los archivos de código que hace ULTRON: los guarda en Descargas/ULTRON y los vuelve a abrir.
 * Android solo le deja ver los que él mismo guardó. Los demás los escoges tú, y ve nada más ese.
 */
object Archivos {
    private const val CARPETA = "ULTRON"
    private val ruta = "${Environment.DIRECTORY_DOWNLOADS}/$CARPETA/"
    private const val MAXIMO = 300_000

    // ================= El nombre =================
    /** Cómo dicen las terminaciones, también cuando las dices con la voz */
    private val DICHAS = listOf("html" to "h t m l|hache te eme ele|html|htm", "json" to "json|yeison", "java" to "java", "css" to "c s s|ce ese ese|css", "csv" to "csv", "cpp" to "cpp",
        "js" to "j s|jota ese|js", "ts" to "ts", "txt" to "t x t|te equis te|txt", "md" to "md", "xml" to "xml", "svg" to "svg", "kt" to "kt", "php" to "php", "sql" to "sql", "lua" to "lua",
        "sh" to "sh", "bat" to "bat", "yml" to "ya?ml", "ini" to "ini", "cs" to "cs", "rb" to "rb", "rs" to "rs", "go" to "go", "c" to "c", "py" to "p y|pe ye|pe i griega|python|paiton|pai|pi|py")
    private val NOMBRE = Regex("(?<![\\p{L}\\d_./-])([\\p{L}\\d][\\p{L}\\d_-]*)(?:\\.|\\s+punto\\s+)(${DICHAS.joinToString("|") { it.second }})(?![\\p{L}\\d_/]|\\.[\\p{L}\\d])", RegexOption.IGNORE_CASE)

    private fun nombreDe(m: MatchResult) = m.groupValues[1] + "." + DICHAS.first { (_, d) -> m.groupValues[2].matches(Regex(d, RegexOption.IGNORE_CASE)) }.first
    /** "juego.py", también si dices "juego punto py" */
    fun nombreEn(t: String): String? = NOMBRE.find(t)?.let { nombreDe(it) }

    private val LENGUAS = mapOf("python" to "py", "py" to "py", "html" to "html", "css" to "css", "javascript" to "js", "js" to "js", "typescript" to "ts", "ts" to "ts", "json" to "json", "kotlin" to "kt", "kt" to "kt",
        "java" to "java", "c" to "c", "cpp" to "cpp", "c++" to "cpp", "csharp" to "cs", "c#" to "cs", "cs" to "cs", "php" to "php", "ruby" to "rb", "go" to "go", "rust" to "rs", "bash" to "sh", "sh" to "sh", "shell" to "sh",
        "sql" to "sql", "xml" to "xml", "svg" to "svg", "lua" to "lua", "markdown" to "md", "md" to "md", "yaml" to "yml", "yml" to "yml", "csv" to "csv", "ini" to "ini", "swift" to "swift", "dart" to "dart", "r" to "r")
    /** La terminación que le toca a un código */
    fun extension(lengua: String, codigo: String): String = LENGUAS[lengua.lowercase()] ?: when {
        DisenoVista.seVe(codigo) == DisenoKit.Tipo.LOGO -> "svg"
        DisenoVista.seVe(codigo) != null -> "html"
        Regex("(?m)^\\s*(def |from \\w+ import|import \\w+$|print\\()").containsMatchIn(codigo) -> "py"
        Regex("(?m)^\\s*(function |const |let |console\\.)").containsMatchIn(codigo) -> "js"
        else -> "txt"
    }

    /** "python juego.py": es para escribirlo en la terminal, no para guardarlo */
    fun esComando(p: ChatMedia.Parte) = p.lengua.lowercase() in listOf("bash", "sh", "shell", "cmd", "powershell", "console", "terminal") && p.texto.lines().size <= 3 && !p.texto.startsWith("#!")

    /** El nombre que ya viene puesto cuando te pregunta: el que dijiste, o uno según el código */
    fun sugerido(pedido: String, lengua: String, codigo: String): String {
        // Si el código vino sin decir en qué lenguaje está, el que pediste
        val ext = extension(lengua, codigo).let { x -> if (x != "txt") x else Regex("\\b(python|javascript|kotlin|java|html|css|sql|php)\\b").find(normalizar(pedido))?.let { LENGUAS[it.value] } ?: x }
        val dicho = deArchivo(pedido)?.first ?: nombreEn(pedido)
        return when {
            dicho != null && dicho.substringAfterLast('.') == ext -> dicho
            Regex("\\bjuego").containsMatchIn(normalizar(pedido)) -> "juego.$ext"
            ext == "html" -> "pagina.html"
            else -> "codigo.$ext"
        }
    }

    /** Lo que escribiste, listo para ser un archivo. null = no pusiste nada. */
    fun limpiar(t: String, ext: String): String? {
        var n = t.replace(Regex("\\s+punto\\s+", RegexOption.IGNORE_CASE), ".").substringAfterLast('/').substringAfterLast('\\').replace(Regex("[:*?\"<>|\\p{Cntrl}]"), "").trim().trimStart('.').trimEnd('.', ' ')
        if (n.isEmpty()) return null
        if (!Regex(".+\\.[A-Za-z][A-Za-z0-9]{0,5}").matches(n)) n = "${n.take(60)}.$ext"
        return if (n.length <= 70) n else n.substringBeforeLast('.').take(60) + "." + n.substringAfterLast('.')
    }

    // ================= Guardar =================
    private fun viejo(nombre: String) = @Suppress("DEPRECATION") File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "$CARPETA/$nombre")

    /** (nombre, dónde está) de los que guardó ULTRON, del más nuevo al más viejo */
    private fun mios(ctx: Context): List<Pair<String, Uri>> {
        if (Build.VERSION.SDK_INT < 29) return viejo("").listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() }?.map { it.name to Uri.fromFile(it) } ?: emptyList()
        val r = ArrayList<Pair<String, Uri>>()
        val donde = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        ctx.contentResolver.query(donde, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME), "${MediaStore.MediaColumns.RELATIVE_PATH}=?", arrayOf(ruta), "${MediaStore.MediaColumns.DATE_MODIFIED} DESC, ${MediaStore.MediaColumns._ID} DESC")
            ?.use { c -> while (c.moveToNext()) r.add((c.getString(1) ?: continue) to android.content.ContentUris.withAppendedId(donde, c.getLong(0))) }
        return r
    }
    private fun igual(a: String, b: String) = a.equals(b, ignoreCase = true)

    /** ¿Ya hay uno con ese nombre? Devuelve cómo se llama de verdad. */
    fun repetido(ctx: Context, nombre: String): String? = try { mios(ctx).firstOrNull { igual(it.first, nombre) }?.first } catch (e: Exception) { Log.w("ULTRON", "archivos", e); null }
    /** juego.py → juego-2.py */
    fun otroNombre(ctx: Context, nombre: String): String {
        val hay = mios(ctx).map { it.first.lowercase() }
        return (2..999).map { "${nombre.substringBeforeLast('.')}-$it.${nombre.substringAfterLast('.')}" }.first { it.lowercase() !in hay }
    }

    /** Fuera del hilo principal. Si ya había uno con ese nombre, lo cambia. Devuelve cómo quedó, o null si no se pudo. */
    fun guardar(ctx: Context, nombre: String, codigo: String): String? = guardar(ctx, nombre, (if (codigo.endsWith("\n")) codigo else codigo + "\n").toByteArray())
    /** Un respaldo o un video: nunca cambia el que ya estaba */
    fun guardarOtro(ctx: Context, nombre: String, b: ByteArray): String? = (limpiar(nombre, "txt") ?: "archivo.txt").let { n -> guardar(ctx, if (repetido(ctx, n) == null) n else otroNombre(ctx, n), b) }

    private fun guardar(ctx: Context, nombre: String, b: ByteArray): String? {
        try {
            if (Build.VERSION.SDK_INT < 29) {
                val f = viejo(nombre)
                f.parentFile!!.mkdirs()
                f.writeBytes(b)
                MediaScannerConnection.scanFile(ctx, arrayOf(f.path), null, null)
                return f.name
            }
            val r = ctx.contentResolver
            mios(ctx).firstOrNull { igual(it.first, nombre) }?.let { (n, u) -> r.openOutputStream(u, "wt")!!.use { it.write(b) }; return n }
            val uri = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, nombre)
                // El tipo que este cel le da a esa terminación: con otro, Android le agrega ".txt" al nombre
                put(MediaStore.MediaColumns.MIME_TYPE, MimeTypeMap.getSingleton().getMimeTypeFromExtension(nombre.substringAfterLast('.').lowercase()) ?: "application/octet-stream")
                put(MediaStore.MediaColumns.RELATIVE_PATH, ruta)
            }) ?: return null
            try { r.openOutputStream(uri)!!.use { it.write(b) } } catch (e: Exception) { r.delete(uri, null, null); throw e }
            return comoSeLlama(ctx, uri) ?: nombre
        } catch (e: Exception) { Log.e("ULTRON", "No pude guardar el archivo", e); return null }
    }
    fun yaQuedo(nombre: String) = Tono.di("Archivo $nombre guardado en Descargas", "Compa, ya guardé tu archivo $nombre en Descargas")

    // ================= Abrir =================
    class Abierto(val nombre: String, val codigo: String)
    class NoSePudo(m: String) : Exception(m)

    /** Uno de los que guardó ULTRON. [nombre] puede venir sin terminación. null = no lo tiene. Fuera del hilo principal. */
    fun buscar(ctx: Context, nombre: String): Abierto? {
        val l = mios(ctx)
        val n = normalizar(nombre.replace('.', '~'))
        val (como, uri) = l.firstOrNull { normalizar(it.first.replace('.', '~')) == n } ?: (if ('.' in nombre) null else l.firstOrNull { normalizar(it.first.substringBeforeLast('.')) == n }) ?: return null
        return leer(ctx, uri, como)
    }

    /** Dónde está uno de los que guardó ULTRON, por su nombre. Fuera del hilo principal. */
    fun donde(ctx: Context, nombre: String): Uri? = try { mios(ctx).firstOrNull { igual(it.first, nombre) }?.second } catch (e: Exception) { Log.w("ULTRON", "archivos", e); null }
    /** El más nuevo de esa terminación, o null */
    fun masNuevo(ctx: Context, ext: String): Abierto? = mios(ctx).firstOrNull { it.first.endsWith(".$ext", ignoreCase = true) }?.let { (n, u) -> leer(ctx, u, n) }

    private fun comoSeLlama(ctx: Context, u: Uri) = try { ctx.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } } catch (_: Exception) { null }

    /** Fuera del hilo principal. Truena con [NoSePudo] si no es de texto. */
    fun leer(ctx: Context, u: Uri, como: String? = null): Abierto {
        val nombre = como ?: comoSeLlama(ctx, u) ?: u.lastPathSegment?.substringAfterLast('/') ?: "archivo.txt"
        val b = try { ctx.contentResolver.openInputStream(u)!!.use { i -> val o = java.io.ByteArrayOutputStream(); val t = ByteArray(16_384); while (o.size() <= MAXIMO) { val n = i.read(t); if (n < 0) break; o.write(t, 0, n) }; o.toByteArray() } }
            catch (e: Exception) { Log.e("ULTRON", "No pude abrir el archivo", e); throw NoSePudo("No se pudo abrir $nombre.") }
        if (b.any { it == 0.toByte() }) throw NoSePudo("$nombre no es un archivo de texto ni de código. No se puede leer.")
        val t = String(b, Charsets.UTF_8).let { if ('\uFFFD' in it) String(b, Charsets.ISO_8859_1) else it }.removePrefix("\uFEFF").replace("\r\n", "\n").trim('\n')
        if (t.isBlank()) throw NoSePudo("$nombre está vacío.")
        return Abierto(nombre, t)
    }

    // ================= Lo que pides =================
    private const val HOLA = "^(?:(?:oye|compa|ultron|code|jefe|por favor|porfa|ahora|quiero que|puedes) )*"
    private const val MIO = "(?:(?:el|mi|un|este|ese|tu|al?) )*"
    private const val ABRIR = "abre|abreme|abrir|abras|lee|leeme|leer|carga|cargame"
    private const val ARREGLAR = "arregla|arreglame|corrige|corrigeme|mejora|mejorame|modifica|edita|termina|revisa|revisame|checa|checame|explica|explicame|optimiza"
    private val ABRE = Regex("$HOLA(?:$ABRIR|$ARREGLAR) $MIO(?:archivo\\b ?|(?:codigo |script |juego |programa |pagina )?(?=xarchivox))(?:llamado |que se llama |de nombre )?(.*)$")
    private val SOLO_ABRE = Regex("$HOLA(?:$ABRIR) .*")
    private const val HACER = "$HOLA(?:crea|creame|crear|haz|hazme|genera|generame|escribe|escribeme|programa|programame|dame)"
    private val CREA = Regex("$HACER (?:$MIO(?:archivo |documento )?(?:llamado |que se llame )?xarchivox|.*\\barchivo\\b.*xarchivox).*")
    /** "ponle colores a mi archivo juego.py", "¿qué hace mi archivo juego.py?" */
    private val EN_MIO = Regex("^(?!$HACER mi ).*\\bmi archivo xarchivox.*")
    private val GUARDA = Regex("$HOLA(?:guarda|guardalo|guardala|guardame|guardamelo|salva|salvalo) (?:.*xarchivox|$MIO(?:codigo|(?:como )?(?:un )?archivo)\\b).*")

    /** El nombre del archivo se cambia por "xarchivox", para entender la frase sin importar cómo se llama */
    fun conMarca(t: String) = normalizar(NOMBRE.replaceFirst(t, " xarchivox "))
    fun pideCrear(t: String) = t.length < 1500 && '\n' !in t.trim() && conMarca(t).let { it.matches(CREA) && !it.matches(EN_MIO) }
    fun pideGuardar(t: String) = t.length < 200 && conMarca(t).matches(GUARDA)

    /** [nombre] null = no dijiste cuál. [hacer] = además de abrirlo, le pediste algo. */
    class Pedido(val nombre: String?, val hacer: Boolean)
    fun pideAbrir(t: String): Pedido? {
        if (t.length > 1500 || '\n' in t.trim()) return null
        val n = conMarca(t)
        val m = ABRE.find(n) ?: return if (n.matches(EN_MIO) && !n.matches(GUARDA)) Pedido(nombreEn(t), true) else null
        val resto = m.groupValues[1].trim()
        val dicho = nombreEn(t)
        // "mi archivo juego y arréglalo": sin terminación
        val sin = if (dicho == null) Regex("^(?!(?:y|que|de|del|para|por|con|en|a|porfa|compa)\\b)([a-z0-9_-]+)(?= y | para | porque |$)").find(resto)?.value else null
        val falta = resto.replaceFirst("xarchivox", "").let { if (sin != null) it.removePrefix(sin) else it }.replace(Regex("\\b(por favor|porfa|compa|jefe|ultron|en ultron)\\b"), "").trim()
        return Pedido(dicho ?: sin, !n.matches(SOLO_ABRE) || falta.isNotEmpty())
    }
    fun esDeArchivos(t: String) = pideCrear(t) || pideAbrir(t) != null

    // ================= Lo que lee el cerebro =================
    private val CON_ARCHIVO = Regex("^([\\s\\S]*?)\\n\\n📄 (.+)\\n```[\\w+#]*\\n([\\s\\S]*)\\n```$")
    private val CAMBIAR = Regex("\\b(arregl|corrig|correg|mejor|modific|edit|termin|optimiz|cambi|agreg|anad|pon|quit|borr|haz|met|traduc|pas|conviert|limpi|orden)")

    /** Tu mensaje con el archivo pegado, como se ve en el chat */
    fun pegar(pide: String, a: Abierto) = "$pide\n\n📄 ${a.nombre}\n```${a.nombre.substringAfterLast('.', "")}\n${a.codigo}\n```"
    /** (nombre, código) si ese mensaje tuyo trae un archivo */
    fun deArchivo(t: String): Pair<String, String>? = CON_ARCHIVO.find(t)?.let { it.groupValues[2] to it.groupValues[3] }
    /** Le aclara al cerebro qué hacer con el archivo. En el chat se ve lo que tú escribiste. */
    fun paraElCerebro(t: String): String {
        val m = CON_ARCHIVO.find(t)
        if (m != null) {
            val (pide, nombre, codigo) = m.destructured
            return "$pide\n\nEste es mi archivo $nombre:\n```${nombre.substringAfterLast('.', "")}\n$codigo\n```" +
                if (pideAbrir(pide)?.hacer == true && CAMBIAR.containsMatchIn(normalizar(pide))) "\nDevuélveme $nombre completo y ya cambiado en un solo bloque de código, y abajo dime corto qué cambiaste." else ""
        }
        if (!pideCrear(t)) return t
        return "$t\n\nDame el código completo de ${nombreEn(t)} en un solo bloque. Si no dije de qué, invéntalo tú. ULTRON lo guarda en el archivo."
    }
}
