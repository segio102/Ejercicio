package mx.ultron.voz

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 📷 Las fotos de tu apunte (Modo Escuela). Entran de la cámara o la galería, se enderezan, se achican y se quedan en la carpeta temporal
 * de ULTRON mientras las usas. Al volver a guardarse pierden la ubicación y los datos de la cámara. No van a la Galería ni a internet: eso lo decide EscuelaIA.
 */
object Fotos {
    const val MAX = 8
    private const val LADO = 1800
    private const val CALIDAD = 82
    private const val MINI = 400
    /** Más que esto no es una foto de cel */
    private const val PESO_MAX = 120L * 1024 * 1024
    /** Igual que en el manifest. Cada app tiene la suya: Android no instala dos con la misma. */
    private val SITIO get() = "${Ajustes.ctx.packageName}.fotos"
    private val LISTA = Regex("f_(\\d{1,9})\\.jpg")
    private val TOMA = Regex("toma_\\d{1,19}\\.jpg")
    private val FECHA = Regex("[12]\\d{3}:\\d\\d:\\d\\d \\d\\d:\\d\\d:\\d\\d")

    private val hilo = Executors.newSingleThreadExecutor()      // de una en una: dos fotos gigantes a la vez acaban la memoria
    private val enCurso = AtomicInteger()
    private val candado = Any()
    /** Cambia al limpiar: lo que venía en camino ya no entra */
    @Volatile private var turno = 0
    private var ultimo = 0

    private fun carpeta(ctx: Context) = File(ctx.cacheDir, "escuela_fotos").apply { mkdirs() }
    private fun num(f: File) = LISTA.matchEntire(f.name)?.groupValues?.get(1)?.toInt()

    // ================= Las que ya tienes =================
    /** En orden: la 1 es la que entró primero */
    fun lista(ctx: Context = Ajustes.ctx): List<Int> = carpeta(ctx).listFiles().orEmpty().mapNotNull { num(it) }.sorted()
    fun archivo(ctx: Context, id: Int): File? = File(carpeta(ctx), "f_$id.jpg").takeIf { it.length() > 0 }
    /** Un número ya usado no se repite: la página creería que es la que quitaste */
    fun quitar(ctx: Context, id: Int) { synchronized(candado) { if (File(carpeta(ctx), "f_$id.jpg").delete()) ultimo = max(ultimo, id) } }
    /** Borra todas y cancela las que venían en camino */
    fun limpiar(ctx: Context) { synchronized(candado) { turno++; ultimo = max(ultimo, lista(ctx).lastOrNull() ?: 0); carpeta(ctx).listFiles()?.forEach { it.delete() } } }
    /** Al abrir ULTRON: si Android cerró Escuela de golpe, sus fotos no se quedan guardadas */
    fun viejas(ctx: Context) { if (enCurso.get() == 0) carpeta(ctx).listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 3_600_000) it.delete() } }
    /** Lo que quedó a medias si Android cerró la app. [menos] = la que la cámara está tomando. */
    fun restos(ctx: Context, menos: String?) { if (enCurso.get() == 0) carpeta(ctx).listFiles()?.forEach { if (it.name != menos && num(it) == null) it.delete() } }

    /** Chiquita, para verla en la página. "" = no se pudo. */
    fun miniatura(ctx: Context, id: Int): String {
        val f = archivo(ctx, id) ?: return ""
        return try {
            val o = medidas(f)
            o.inSampleSize = muestra(o, MINI)
            o.inJustDecodeBounds = false
            val b = BitmapFactory.decodeFile(f.path, o) ?: return ""
            val s = ByteArrayOutputStream()
            b.compress(Bitmap.CompressFormat.JPEG, 70, s); b.recycle()
            "data:image/jpeg;base64," + Base64.encodeToString(s.toByteArray(), Base64.NO_WRAP)
        } catch (e: Throwable) { Log.w("ULTRON", "Miniatura: ${e.javaClass.simpleName}"); "" }
    }

    // ================= Cámara =================
    /** Un archivo vacío para que la cámara guarde ahí. null = no hay espacio. */
    fun nuevaToma(ctx: Context): String? = "toma_${System.currentTimeMillis()}.jpg".takeIf { try { File(carpeta(ctx), it).run { delete(); createNewFile() } } catch (_: IOException) { false } }
    /** Solo las fotos que se están tomando, y solo de nuestra carpeta */
    fun toma(ctx: Context, nombre: String?): File? = nombre?.takeIf { it.matches(TOMA) }?.let { File(carpeta(ctx), it) }?.takeIf { it.isFile }
    fun uri(nombre: String): Uri = Uri.parse("content://$SITIO/$nombre")

    // ================= Entran =================
    /** [listo] (cuántas entraron, qué decir o "") en el hilo principal. No llega si ya limpiaste. */
    fun deCamara(ctx: Context, nombre: String, listo: (Int, String) -> Unit) = meter(ctx, 1, false, listo) { c, _ -> toma(c, nombre) ?: throw FileNotFoundException() }
    /** Van después de las que ya tenías: por la hora en que se tomaron si todas la traen; si no, como las escogiste. [enOrden] = la galería te las numeró 1, 2, 3: se respeta. */
    fun deGaleria(ctx: Context, us: List<Uri>, enOrden: Boolean = false, listo: (Int, String) -> Unit) {
        val caben = max(0, MAX - lista(ctx).size)
        meter(ctx, us.size, false, listo, enOrden, caben) { c, i -> copia(c, us[i]) }
    }

    private fun meter(ctx: Context, n: Int, sobran: Boolean, listo: (Int, String) -> Unit, enOrden: Boolean = false, tope: Int = MAX, saca: (Context, Int) -> File) {
        val c = ctx.applicationContext
        val mio = turno
        enCurso.incrementAndGet()
        hilo.execute {
            var entran = 0; var malas = 0; var mas = sobran
            try {
                val hechas = ArrayList<Pair<String, File>>()
                for (i in 0 until n) {
                    if (mio != turno) break
                    if (hechas.size >= tope) { mas = true; break }      // las dañadas no quitan lugar
                    var cruda: File? = null
                    val chica = File(carpeta(c), "chica_${System.nanoTime()}")
                    try {
                        cruda = saca(c, i)
                        val cuando = fecha(cruda)
                        achicar(cruda, chica)
                        hechas.add(cuando to chica)
                    } catch (e: Throwable) { malas++; chica.delete(); Log.w("ULTRON", "Foto: ${e.javaClass.simpleName}") }      // dañada, no es imagen o no hubo memoria
                    finally { cruda?.delete() }
                }
                synchronized(candado) {
                    if (mio == turno) {
                        val ya = lista(c)
                        ultimo = max(ultimo, ya.lastOrNull() ?: 0)
                        for ((_, f) in if (!enOrden && hechas.all { it.first.isNotEmpty() }) hechas.sortedBy { it.first } else hechas) {
                            if (ya.size + entran >= MAX) mas = true
                            else if (f.renameTo(File(carpeta(c), "f_${++ultimo}.jpg"))) entran++ else malas++
                        }
                    }
                }
                hechas.forEach { it.second.delete() }      // las que entraron ya se llaman de otro modo
            } finally { enCurso.decrementAndGet() }
            val di = listOfNotNull(
                when { malas == 0 -> null; malas == 1 && n == 1 -> "Esa foto no se pudo abrir. Prueba con otra."; malas == 1 -> "Una foto no se pudo abrir."; else -> "$malas fotos no se pudieron abrir." },
                if (mas) "Son máximo $MAX fotos. Las demás no entraron." else null).joinToString(" ")
            Skills.main.post { if (mio == turno) listo(entran, di) }
        }
    }

    /** Se copia primero: una foto de la nube se baja una sola vez */
    private fun copia(c: Context, u: Uri): File {
        val f = File(carpeta(c), "copia_${System.nanoTime()}")
        try {
            (c.contentResolver.openInputStream(u) ?: throw FileNotFoundException()).use { de -> f.outputStream().use { a ->
                val b = ByteArray(64 * 1024); var van = 0L
                while (true) { val n = de.read(b); if (n < 0) break; van += n; if (van > PESO_MAX) throw IOException("muy pesada"); a.write(b, 0, n) }
            } }
            return f
        } catch (e: Throwable) { f.delete(); throw e }
    }

    /** Cuándo se tomó. "" = no dice. */
    private fun fecha(f: File): String = try {
        val x = ExifInterface(f.path)
        x.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.trim()?.takeIf { it.matches(FECHA) }?.let { it + "." + x.getAttribute(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL).orEmpty().trim() }.orEmpty()
    } catch (_: Exception) { "" }

    // ================= Achicar y enderezar =================
    private fun medidas(f: File) = BitmapFactory.Options().apply { inJustDecodeBounds = true; BitmapFactory.decodeFile(f.path, this) }
    /** Una captura larguísima quedaría tan angosta que no se leería: esa se deja más alta */
    private fun lado(w: Float, h: Float): Float = (750f * max(w, h) / min(w, h).coerceAtLeast(1f)).coerceIn(LADO.toFloat(), 6000f)
    /** Cuánto se puede saltar al abrirla sin que quede más chica que [lado] */
    private fun muestra(o: BitmapFactory.Options, lado: Int): Int { var s = 1; while (max(o.outWidth, o.outHeight) / (s * 2) >= lado) s *= 2; return s }

    /** La foto nunca se abre a tamaño completo: una de 108 megapixeles no cabe en la memoria */
    private fun abrir(f: File): Bitmap {
        if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { d, info, _ ->      // ya sale derecha
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            val w = info.size.width; val h = info.size.height
            val k = lado(w.toFloat(), h.toFloat()) / max(w, h)
            if (k < 1f) d.setTargetSize((w * k).roundToInt().coerceAtLeast(1), (h * k).roundToInt().coerceAtLeast(1))
        }
        val o = medidas(f)
        if (o.outWidth <= 0 || o.outHeight <= 0) throw IOException("no es imagen")
        o.inSampleSize = muestra(o, lado(o.outWidth.toFloat(), o.outHeight.toFloat()).toInt())
        o.inJustDecodeBounds = false
        return BitmapFactory.decodeFile(f.path, o) ?: throw IOException("no es imagen")
    }

    /** Las 8 formas en que un cel puede guardar una foto chueca */
    private fun gira(f: File) = Matrix().apply {
        when (try { ExifInterface(f.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) } catch (_: Exception) { 1 }) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(-90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
        }
    }

    private fun achicar(de: File, a: File) {
        var cruda: Bitmap? = null; var lisa: Bitmap? = null
        try {
            val x = abrir(de); cruda = x
            val m = if (Build.VERSION.SDK_INT >= 28) Matrix() else gira(de)
            val r = RectF(0f, 0f, x.width.toFloat(), x.height.toFloat())
            m.mapRect(r)
            val k = min(1f, lado(r.width(), r.height()) / max(r.width(), r.height()))
            m.postTranslate(-r.left, -r.top)
            m.postScale(k, k)
            val y = Bitmap.createBitmap((r.width() * k).roundToInt().coerceAtLeast(1), (r.height() * k).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888); lisa = y
            // Fondo blanco: lo transparente de un PNG saldría negro
            Canvas(y).apply { drawColor(Color.WHITE); drawBitmap(x, m, Paint(Paint.FILTER_BITMAP_FLAG)) }
            if (!a.outputStream().use { y.compress(Bitmap.CompressFormat.JPEG, CALIDAD, it) }) throw IOException("no se guardó")
        } finally { cruda?.recycle(); lisa?.recycle() }
    }
}

/** Le presta a la cámara un solo archivo vacío para guardar la foto. No sirve nada más: ni otras carpetas, ni las fotos que ya entraron. */
class FotosProvider : ContentProvider() {
    private fun de(u: Uri): File? = context?.let { c -> u.pathSegments.singleOrNull()?.let { Fotos.toma(c, it) } }
    override fun onCreate() = true
    override fun getType(uri: Uri): String = "image/jpeg"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = ParcelFileDescriptor.open(de(uri) ?: throw FileNotFoundException(), ParcelFileDescriptor.parseMode(mode))
    /** Algunas cámaras preguntan el nombre y el tamaño */
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val f = de(uri) ?: return null
        val k = (projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }
        return MatrixCursor(k.toTypedArray(), 1).apply { addRow(k.map { if (it == OpenableColumns.SIZE) f.length() else f.name }) }
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
