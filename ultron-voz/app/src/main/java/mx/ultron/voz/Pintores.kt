package mx.ultron.voz

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/** Un servicio que dibuja con TU key, o rehace una foto tuya */
abstract class Pintor(val id: String, val nombre: String) {
    class Falla(val dicho: String) : Exception(dicho)

    open fun listo() = Llaves.de(id).isNotEmpty()
    /** Con [SkillImagen.Pedido.foto] la rehace; sin foto la dibuja de cero. Truena con [Falla] si no quiso. */
    abstract fun hacer(p: SkillImagen.Pedido): File

    protected fun orden(p: SkillImagen.Pedido) = if (p.foto == null) p.que else if (p.que.isEmpty()) VESTIR else "$VESTIR ${p.que}"

    protected fun falla(r: Red.Respuesta): Falla {
        Log.w("ULTRON", "$nombre dijo ${r.codigo}")
        return Falla(when (r.codigo) {
            401, 403 -> "la key de $nombre no sirve (error ${r.codigo}): ponla otra vez en Ajustes, en Skills"
            402 -> "se acabó tu saldo de $nombre (error 402)"
            429 -> "$nombre está saturado (error 429), espera un minuto"
            400, 422 -> "$nombre rechazó la solicitud; descríbela de otra forma"
            else -> "$nombre está fallando (error ${r.codigo}), inténtalo en un rato"
        })
    }
    protected fun deBase64(b64: String): File {
        val tmp = Skills.nuevo("imagen", "tmp")
        try { tmp.writeBytes(Base64.decode(b64.substringAfter("base64,"), Base64.DEFAULT)) } catch (e: IllegalArgumentException) { tmp.delete() }
        return comoImagen(tmp) ?: throw Falla("la imagen de $nombre llegó mal")
    }

    companion object {
        const val MAXIMO = 30L * 1024 * 1024
        const val VESTIR = "Restyle this photo as ULTRON: black battle-worn metal armor plates, glowing red cracks and circuits, " +
            "red glowing eyes, pure black background with red embers, cinematic light. Keep the same person, pose, framing and composition."

        /** Vertical si es para fondo de pantalla, horizontal si lo pides, y si no, cuadrada */
        fun medidas(que: String): Pair<Int, Int> {
            val t = normalizar(que)
            return when {
                Regex("\\b(fondo de pantalla|wallpaper|vertical|poster)\\b").containsMatchIn(t) -> 768 to 1344
                Regex("\\b(horizontal|panoramica|banner|portada)\\b").containsMatchIn(t) -> 1344 to 768
                else -> 1024 to 1024
            }
        }

        /** ¿De veras es una imagen? La deja con su extensión. */
        fun comoImagen(tmp: File): File? {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tmp.path, o)
            if (o.outWidth < 32 || o.outHeight < 32) { tmp.delete(); return null }
            val f = File(tmp.path.removeSuffix("tmp") + when (o.outMimeType) { "image/png" -> "png"; "image/webp" -> "webp"; else -> "jpg" })
            return if (tmp.renameTo(f)) f else null
        }
    }
}

/** Cloudflare Workers AI: 10,000 neuronas gratis al día. Lleva dos datos: el token y el Account ID. */
object Cloudflare : Pintor("cloudflare", "Cloudflare") {
    const val CUENTA = "cloudflare_cuenta"
    /** Hace cualquier tamaño y también rehace fotos: ~95 imágenes gratis al día */
    private const val KLEIN = "@cf/black-forest-labs/flux-2-klein-4b"
    /** Solo cuadradas y sin foto: queda de respaldo si quitan el otro */
    private const val SCHNELL = "@cf/black-forest-labs/flux-1-schnell"

    override fun listo() = super.listo() && Llaves.de(CUENTA).isNotEmpty()
    private fun url(modelo: String) = "https://api.cloudflare.com/client/v4/accounts/${Uri.encode(Llaves.de(CUENTA))}/ai/run/$modelo"

    override fun hacer(p: SkillImagen.Pedido): File {
        val h = mapOf("Authorization" to "Bearer ${Llaves.de(id)}")
        val campos = linkedMapOf("prompt" to orden(p).take(2000), "seed" to p.semilla.toString())
        var chica: ByteArray? = null
        if (p.foto != null) {
            val b = BitmapFactory.decodeFile(Skills.archivo(p.foto).path) ?: throw Falla("no se pudo abrir la foto")
            val k = 1024f / maxOf(b.width, b.height)
            fun de16(x: Int) = (Math.round(x * k / 16) * 16).coerceIn(256, 1920)
            campos["width"] = de16(b.width).toString(); campos["height"] = de16(b.height).toString()
            chica = reducida(b, 504)       // pide fotos de menos de 512 x 512
        } else medidas(p.que).let { (w, alto) -> campos["width"] = w.toString(); campos["height"] = alto.toString() }
        val m = Red.formulario(campos, "input_image_0", chica)
        var r = Red.postSkill(url(KLEIN), h, m.first, m.second, 120_000)
        if (r.codigo in listOf(400, 404, 410) && !cuentaMala(r) && p.foto == null && medidas(p.que) == 1024 to 1024)
            r = Red.postSkill(url(SCHNELL), h, JSONObject().put("prompt", p.que.take(2000)).put("steps", 4).toString().toByteArray(), espera = 120_000)
        if (r.codigo in 200..299) {
            val img = try { JSONObject(r.cuerpo).getJSONObject("result").getString("image") } catch (e: org.json.JSONException) { "" }
            if (img.isNotEmpty()) return deBase64(img)
        }
        throw when {
            cuentaMala(r) -> Falla("el Account ID de Cloudflare no es válido")
            r.codigo == 401 || r.codigo == 403 -> Falla("el token de Cloudflare no es válido")
            r.codigo == 429 && "3036" in r.cuerpo -> Falla("se agotaron las imágenes gratis de hoy en Cloudflare")
            else -> falla(r)
        }
    }
    /** 7000 y 7003: la dirección no lleva a ninguna cuenta */
    private fun cuentaMala(r: Red.Respuesta) = r.codigo in 400..404 && Regex("\"code\"\\s*:\\s*700[03]\\b").containsMatchIn(r.cuerpo)

    private fun reducida(b: Bitmap, lado: Int): ByteArray {
        val k = minOf(1f, lado / maxOf(b.width, b.height).toFloat())
        val s = Bitmap.createScaledBitmap(b, maxOf(1, (b.width * k).toInt()), maxOf(1, (b.height * k).toInt()), true)
        return ByteArrayOutputStream().also { s.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
    }
}

/** Pollinations con key: gasta tu saldo (Pollen). Sin key está en SkillImagen. */
object PollinationsImagen : Pintor("pollinations", "Pollinations") {
    private const val G = "https://gen.pollinations.ai"
    /** Lo más barato que sirve (no pide saldo pagado) */
    private const val MODELO = "tongyi-mai/z-image-turbo"

    override fun hacer(p: SkillImagen.Pedido): File {
        val h = mapOf("Authorization" to "Bearer ${Llaves.de(id)}")
        val tmp: File
        if (p.foto == null) {
            val (w, alto) = medidas(p.que)
            tmp = Skills.nuevo("imagen", "tmp")
            val r = try { Red.bajar("$G/image/${Uri.encode(p.que.take(900))}?model=$MODELO&width=$w&height=$alto&seed=${p.semilla}", h, tmp, MAXIMO, 120_000) }
                catch (e: java.io.IOException) { tmp.delete(); throw e }
            if (r.codigo !in 200..299) { tmp.delete(); throw falla(r) }
        } else {
            val m = Red.formulario(mapOf("prompt" to orden(p), "seed" to p.semilla.toString(), "response_format" to "b64_json"), "image", Skills.archivo(p.foto).readBytes())
            val r = Red.postSkill("$G/v1/images/edits", h, m.first, m.second, 180_000)
            if (r.codigo !in 200..299) throw falla(r)
            val d = try { JSONObject(r.cuerpo).getJSONArray("data").getJSONObject(0) } catch (e: org.json.JSONException) { throw Falla("lo que mandó $nombre llegó mal") }
            if (d.optString("b64_json").isNotEmpty()) return deBase64(d.getString("b64_json"))
            tmp = Skills.nuevo("imagen", "tmp")
            Red.bajar(d.optString("url"), emptyMap(), tmp, MAXIMO, 60_000)
        }
        return comoImagen(tmp) ?: throw Falla("la imagen de $nombre llegó mal")
    }
}
