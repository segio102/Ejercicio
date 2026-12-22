package mx.ultron.voz

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.File

/** Tu galería: escoger una foto y guardar lo que hace ULTRON en la carpeta ULTRON (los videos en ULTRON/Videos) */
object Galeria {
    /** El selector de fotos de Android: ULTRON solo ve la que escoges, por eso no pide permiso. false = no hay galería */
    fun escoger(a: Activity, codigo: Int): Boolean {
        val opciones = ArrayList<Intent>()
        if (Build.VERSION.SDK_INT >= 33) opciones.add(Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*"))
        opciones.add(Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI))
        opciones.add(Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE))
        for (i in opciones) try {
            @Suppress("DEPRECATION")
            a.startActivityForResult(i, codigo)
            return true
        } catch (_: ActivityNotFoundException) { }
        return false
    }

    /** La foto completa y derecha, con el lado largo de [lado] pixeles o menos. Truena si no es una foto. */
    fun leer(ctx: Context, uri: Uri, lado: Int): Bitmap {
        if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
            val k = lado / maxOf(info.size.width, info.size.height).toFloat()
            if (k < 1) d.setTargetSize(maxOf(1, Math.round(info.size.width * k)), maxOf(1, Math.round(info.size.height * k)))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        return leerAndroid8(ctx, uri, lado)
    }

    private fun leerAndroid8(ctx: Context, uri: Uri, lado: Int): Bitmap {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }
        o.inJustDecodeBounds = false
        o.inSampleSize = maxOf(1, Integer.highestOneBit(maxOf(1, maxOf(o.outWidth, o.outHeight) / lado)))
        val b = ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }!!
        val giro = try {
            ctx.contentResolver.openInputStream(uri)!!.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
            }
        } catch (_: Exception) { 0f }
        val k = minOf(1f, lado / maxOf(b.width, b.height).toFloat())
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postScale(k, k); postRotate(giro) }, true)
    }

    /** En Android 8 y 9 hace falta el permiso de almacenamiento. Del 10 en adelante, ninguno. */
    fun puedeGuardar(ctx: Context) = Build.VERSION.SDK_INT >= 29 ||
        ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    /** Fuera del hilo principal. true = ya está en tu galería. */
    fun guardar(ctx: Context, f: File, video: Boolean): Boolean {
        if (!f.exists() || !puedeGuardar(ctx)) return false
        val tipo = if (video) "video/mp4" else if (f.extension == "png") "image/png" else if (f.extension == "webp") "image/webp" else "image/jpeg"
        val carpeta = "${Environment.DIRECTORY_DCIM}/ULTRON" + if (video) "/Videos" else ""
        val nombre = "ULTRON_${f.name}"
        try {
            if (Build.VERSION.SDK_INT < 29) {
                @Suppress("DEPRECATION")
                val d = File(Environment.getExternalStorageDirectory(), carpeta)
                d.mkdirs()
                val copia = f.copyTo(File(d, nombre), overwrite = true)
                MediaScannerConnection.scanFile(ctx, arrayOf(copia.path), arrayOf(tipo), null)
                return true
            }
            val r = ctx.contentResolver
            val donde = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            // ¿Ya está? No se repite
            r.query(donde, arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.SIZE}=?",
                arrayOf(nombre, f.length().toString()), null)?.use { if (it.moveToFirst()) return true }
            val v = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, nombre)
                put(MediaStore.MediaColumns.MIME_TYPE, tipo)
                put(MediaStore.MediaColumns.RELATIVE_PATH, carpeta)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = r.insert(donde, v) ?: return false
            try {
                r.openOutputStream(uri)!!.use { s -> f.inputStream().use { it.copyTo(s) } }
                r.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) { r.delete(uri, null, null); throw e }
            return true
        } catch (e: Exception) { Log.e("ULTRON", "No pude guardar en la galería", e); return false }
    }
}
