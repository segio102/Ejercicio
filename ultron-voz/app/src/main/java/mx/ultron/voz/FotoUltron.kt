package mx.ultron.voz

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Log
import java.io.File

/** Dónde está el ojo en la foto (0 a 1) y cómo es: [largo] del centro a la punta, [angulo] y qué tan [alto] (1 = redondo) */
class Ojo(val x: Float, val y: Float, val largo: Float, val angulo: Float = 0f, val alto: Float = 1f)

/** La foto de perfil de ULTRON: la suya (foto_ultron.webp) o la que Sergio escogió de su galería. Se queda en el cel. */
object FotoUltron {
    private const val LADO = 720
    /** [ojo] = null si en la foto no se ve un ojo rojo */
    class Foto(val imagen: Bitmap, val ojo: Ojo?)

    private var actual: Foto? = null
    /** Sube con cada cambio: así los avatares saben que hay foto nueva */
    var version = 0
        private set

    private fun archivo(ctx: Context) = File(ctx.filesDir, "foto_ultron.webp")
    fun esPropia(ctx: Context) = archivo(ctx).exists()

    fun foto(ctx: Context): Foto {
        actual?.let { return it }
        val suya = if (esPropia(ctx)) BitmapFactory.decodeFile(archivo(ctx).path) else null
        val f = if (suya != null) Foto(suya, buscarOjo(suya))
            else Foto(BitmapFactory.decodeResource(ctx.resources, R.drawable.foto_ultron), Ojo(0.55f, 0.495f, 0.19f, 30f, 0.42f))
        actual = f
        return f
    }

    /** Copia la foto escogida, cuadrada y chica. Fuera del hilo principal. false = no se pudo leer. */
    fun guardar(ctx: Context, uri: Uri): Boolean = try {
        val b = leer(ctx, uri)
        val tmp = File(ctx.filesDir, "foto_ultron.tmp")
        @Suppress("DEPRECATION")
        tmp.outputStream().use { b.compress(Bitmap.CompressFormat.WEBP, 90, it) }
        tmp.length() > 0 && tmp.renameTo(archivo(ctx))
    } catch (e: Throwable) { Log.e("ULTRON", "No pude leer la foto", e); false }

    /** Hilo principal, después de [guardar] o para regresar a la original */
    fun cambio() { actual = null; version++ }
    fun original(ctx: Context) { archivo(ctx).delete(); cambio() }

    private fun leer(ctx: Context, uri: Uri): Bitmap = if (Build.VERSION.SDK_INT >= 28) leerNuevo(ctx, uri) else leerAndroid8(ctx, uri)

    private fun leerNuevo(ctx: Context, uri: Uri): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
            val w = info.size.width; val h = info.size.height
            val k = LADO / minOf(w, h).toFloat()
            val nw = maxOf(LADO, Math.round(w * k)); val nh = maxOf(LADO, Math.round(h * k))
            d.setTargetSize(nw, nh)
            val x = (nw - LADO) / 2; val y = (nh - LADO) / 2
            d.crop = android.graphics.Rect(x, y, x + LADO, y + LADO)
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }

    /** A mano, y enderezando la foto */
    private fun leerAndroid8(ctx: Context, uri: Uri): Bitmap {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }
        o.inJustDecodeBounds = false
        o.inSampleSize = maxOf(1, Integer.highestOneBit(maxOf(1, minOf(o.outWidth, o.outHeight) / LADO)))
        val b = ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }!!
        val giro = try {
            ctx.contentResolver.openInputStream(uri)!!.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
            }
        } catch (_: Exception) { 0f }
        val l = minOf(b.width, b.height)
        val m = Matrix().apply { postScale(LADO / l.toFloat(), LADO / l.toFloat()); postRotate(giro) }
        return Bitmap.createBitmap(b, (b.width - l) / 2, (b.height - l) / 2, l, l, m, true)
    }

    /** Busca lo más rojo y brillante de la foto. null = no hay un ojo rojo claro (entonces brilla el aro) */
    fun buscarOjo(b: Bitmap): Ojo? {
        val n = 48
        val c = Bitmap.createScaledBitmap(b, n, n, true)
        val p = IntArray(n * n)
        c.getPixels(p, 0, n, 0, 0, n, n)
        val rojo = FloatArray(n * n) { i ->
            val r = p[i] shr 16 and 255; val g = p[i] shr 8 and 255; val a = p[i] and 255
            if (r > 170 && r - maxOf(g, a) > 90) (r - maxOf(g, a)) / 255f else 0f
        }
        val total = rojo.sum()
        // Casi nada, o media foto roja (una playera): eso no es un ojo
        if (total < 4f || rojo.count { it > 0 } > n * n / 5) return null
        // El cuadrito de 9x9 con más rojo
        var mejor = 0f; var mx = 0; var my = 0
        for (y in 4 until n - 4) for (x in 4 until n - 4) {
            var s = 0f
            for (j in -4..4) for (i in -4..4) s += rojo[(y + j) * n + x + i]
            if (s > mejor) { mejor = s; mx = x; my = y }
        }
        if (mejor < total * 0.35f) return null
        var sx = 0f; var sy = 0f
        for (j in -4..4) for (i in -4..4) { val v = rojo[(my + j) * n + mx + i]; sx += v * (mx + i); sy += v * (my + j) }
        return Ojo((sx / mejor + 0.5f) / n, (sy / mejor + 0.5f) / n, 0.13f)
    }
}

/** El resplandor rojo del ojo. Es luz que se SUMA encima: la foto de abajo no cambia. */
class BrilloOjo {
    private fun luz(vararg colores: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(0f, 0f, 1f, colores, null, Shader.TileMode.CLAMP)
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
    private val halo = luz(0xCCFF1408.toInt(), 0x55E00800, 0x00A00000)
    private val centro = luz(0xFFFFD8C8.toInt(), 0xCCFF4030.toInt(), 0x00FF1000)

    /** [fuerza] 0 = apagado, 1 = fuerte */
    fun pintar(c: Canvas, x: Float, y: Float, largo: Float, angulo: Float, alto: Float, fuerza: Float) {
        if (fuerza <= 0.01f) return
        mancha(c, halo, x, y, largo * 2.1f, angulo, (alto * 1.35f).coerceAtMost(1f), fuerza)
        mancha(c, centro, x, y, largo * (0.75f + 0.35f * fuerza), angulo, alto * 0.62f, fuerza * 0.85f)
    }

    private fun mancha(c: Canvas, p: Paint, x: Float, y: Float, r: Float, angulo: Float, alto: Float, fuerza: Float) {
        p.alpha = (fuerza.coerceIn(0f, 1f) * 255).toInt()
        c.save()
        c.translate(x, y); c.rotate(angulo); c.scale(r, r * alto)
        c.drawCircle(0f, 0f, 1f, p)
        c.restore()
    }
}
