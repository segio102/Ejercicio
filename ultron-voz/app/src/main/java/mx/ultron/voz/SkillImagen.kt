package mx.ultron.voz

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.random.Random

/**
 * SKILL IMAGEN: dibuja con Pollinations (gratis, sin key). A internet solo se va lo que pediste que dibujara.
 * Con una foto tuya: si guardaste key de Pollinations la rehace con IA; si no, la hace aquí en el cel (EstiloUltron).
 */
object SkillImagen {
    private const val GRATIS = "https://image.pollinations.ai/prompt/"
    private const val CON_KEY = "https://gen.pollinations.ai/image/"
    private const val EDITAR = "https://gen.pollinations.ai/v1/images/edits"
    /** Lo más barato que sirve con key (no pide saldo pagado) */
    private const val MODELO = "tongyi-mai/z-image-turbo"
    private const val MAXIMO = 30L * 1024 * 1024
    private const val VESTIR = "Restyle this photo as ULTRON: black battle-worn metal armor plates, glowing red cracks and circuits, " +
        "red glowing eyes, pure black background with red embers, cinematic light. Keep the same person, pose, framing and composition."

    /** [foto] = nombre del archivo que se usa como base, o null */
    class Pedido(val que: String, val semilla: Int, val foto: String? = null)
    var ultimo: Pedido? = null
        private set
    private var turno = 0

    fun olvidar() { ultimo = null }
    fun cancelar() { turno++ }

    /** La última foto o imagen del chat, si todavía existe */
    fun fotoDelChat(): String? = Historial.todos().lastOrNull { it.media.isNotEmpty() && !it.media.endsWith(".mp4") && Skills.archivo(it.media).exists() }?.media

    fun pedir(ctx: Context, que: String) = hacer(ctx, Pedido(que, Random.nextInt(1, 1_000_000_000)))
    fun estiloUltron(ctx: Context, foto: String) = hacer(ctx, Pedido("", Random.nextInt(1, 1_000_000_000), foto))
    fun otraVez(ctx: Context) { val u = ultimo ?: return; hacer(ctx, Pedido(u.que, Random.nextInt(1, 1_000_000_000), u.foto)) }

    fun cambiar(ctx: Context, cambio: String) {
        val u = ultimo ?: return
        if (u.foto != null && Llaves.de("pollinations").isEmpty()) {
            Comandos.responder("A tu foto le pongo el estilo ULTRON aquí en el cel. Para cambiarle más cosas, ponme una key de Pollinations en Ajustes, en Skills. $OTRA")
            return
        }
        hacer(ctx, Pedido(if (u.que.isEmpty()) cambio else "${u.que}, $cambio", u.semilla, u.foto))
    }
    private const val OTRA = Skills.PREGUNTA

    private class Falla(val dicho: String) : Exception(dicho)

    private fun hacer(ctx: Context, p: Pedido) {
        val c = ctx.applicationContext
        val key = Llaves.de("pollinations")
        val aqui = p.foto != null && p.que.isEmpty() && (key.isEmpty() || !hayInternet(c))       // estilo ULTRON en el cel
        if (!aqui && !hayInternet(c)) {
            ultimo = p
            Comandos.responder("Para dibujar ocupo internet, jefe, y ahorita no hay. En cuanto regrese me dices \"otra imagen\" y la hago.")
            return
        }
        ultimo = p
        val mio = ++turno
        Historial.trabajando = if (p.foto != null) "Haciéndola estilo ULTRON, jefe... 🔥" else "Haciendo tu imagen, jefe... 🔥"
        Skills.hilo.execute {
            var falla = ""
            var nota = ""
            val f: File? = try {
                if (p.foto == null) dibujar(p, key) { mio == turno }
                else if (!Skills.archivo(p.foto).exists()) throw Falla("esa foto ya no está, mándamela otra vez")
                else if (aqui) EstiloUltron.hacer(Skills.archivo(p.foto), p.semilla)
                else try { editar(p, key) } catch (e: Exception) {
                    // La IA no quiso: de todos modos te la hace, aquí en el cel
                    if (p.que.isNotEmpty()) throw e
                    nota = "La hice aquí en el cel, porque ${if (e is Falla) e.dicho else "Pollinations no contesta"}. "
                    EstiloUltron.hacer(Skills.archivo(p.foto), p.semilla)
                }
            }
                catch (e: Falla) { falla = e.dicho; null }
                catch (e: Throwable) { Log.e("ULTRON", "Imagen: ${e.javaClass.simpleName}"); falla = if (sinInternet(e)) "se fue el internet" else "algo falló"; null }
            val guardada = f != null && mio == turno && Galeria.guardar(c, f, video = false)
            Skills.main.post {
                if (mio != turno) { f?.delete(); return@post }
                Historial.trabajando = null
                if (f == null) { Skills.alCallar { Comandos.responderYEsperar("No me salió, jefe: $falla. $OTRA") }; return@post }
                Historial.agregarMedia("assistant", p.que.ifEmpty { "Estilo ULTRON" }, f.name)
                Skills.avisar(c, "Tu imagen está lista 🔥", p.que)
                Skills.alCallar { Comandos.responderYEsperar("Lista${if (guardada) ", ya está en tu Galería" else ""}. $nota$OTRA") }
            }
        }
    }

    /** Vertical si es para fondo de pantalla, horizontal si lo pides, y si no, cuadrada */
    private fun medidas(que: String): Pair<Int, Int> {
        val t = normalizar(que)
        return when {
            Regex("\\b(fondo de pantalla|wallpaper|vertical|poster)\\b").containsMatchIn(t) -> 768 to 1344
            Regex("\\b(horizontal|panoramica|banner|portada)\\b").containsMatchIn(t) -> 1344 to 768
            else -> 1024 to 1024
        }
    }

    /** Lo gratis se llena seguido: insiste unas veces antes de rendirse */
    private fun dibujar(p: Pedido, key: String, sigue: () -> Boolean): File {
        val (w, h) = medidas(p.que)
        val prompt = Uri.encode(p.que.take(900))
        val gratis = "$GRATIS$prompt?width=$w&height=$h&seed=${p.semilla}&nologo=true&private=true&safe=true"
        val esperas = intArrayOf(8, 15, 20, 0)
        var dicho = "Pollinations está lleno ahorita"
        for (seg in esperas) {
            if (!sigue()) throw Falla("cancelada")
            var pausa = seg
            try {
                val tmp = Skills.nuevo("imagen", "tmp")
                val r = try { Red.bajar(gratis, emptyMap(), tmp, MAXIMO, 90_000) } catch (e: Exception) { tmp.delete(); throw e }
                if (r.codigo in 200..299) esImagen(tmp)?.let { return it }
                tmp.delete()
                Log.w("ULTRON", "Pollinations dijo ${r.codigo}")
                when (r.codigo) {
                    400, 403, 422, 451 -> throw Falla("Pollinations no quiso hacer esa, dímela de otra forma")
                    404, 410 -> { dicho = "Pollinations ya no la da gratis; ponme una key suya en Ajustes, en Skills"; break }
                }
                r.espera?.let { pausa = it.coerceIn(3, 30).toInt() }
            } catch (e: java.io.IOException) {
                Log.w("ULTRON", "Pollinations: ${e.javaClass.simpleName}")
                if (!hayInternet()) throw Falla("se fue el internet")
                dicho = "Pollinations no contesta"
            }
            if (key.isNotEmpty()) break            // con key no hace fila
            if (seg > 0) for (i in 0 until pausa) { if (!sigue()) throw Falla("cancelada"); Thread.sleep(1000) }
        }
        if (key.isEmpty()) throw Falla(dicho)
        val tmp = Skills.nuevo("imagen", "tmp")
        val r = Red.bajar("$CON_KEY$prompt?model=$MODELO&width=$w&height=$h&seed=${p.semilla}", mapOf("Authorization" to "Bearer $key"), tmp, MAXIMO, 120_000)
        if (r.codigo in 200..299) esImagen(tmp)?.let { return it }
        tmp.delete()
        throw Falla(porCodigo(r.codigo))
    }

    private fun porCodigo(c: Int) = when (c) {
        401, 403 -> "tu key de Pollinations no sirve"
        402 -> "se acabó tu saldo de Pollinations"
        429 -> "Pollinations está lleno ahorita"
        400, 422 -> "Pollinations no quiso hacer esa, dímela de otra forma"
        else -> "Pollinations no contestó bien"
    }

    private fun editar(p: Pedido, key: String): File {
        val foto = Skills.archivo(p.foto!!)
        val raya = "ultron${p.semilla}"
        val o = ByteArrayOutputStream()
        fun campo(n: String, v: String) = o.write("--$raya\r\nContent-Disposition: form-data; name=\"$n\"\r\n\r\n$v\r\n".toByteArray())
        campo("prompt", if (p.que.isEmpty()) VESTIR else "$VESTIR ${p.que}")
        campo("seed", p.semilla.toString())
        campo("response_format", "b64_json")
        o.write("--$raya\r\nContent-Disposition: form-data; name=\"image\"; filename=\"foto.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n".toByteArray())
        o.write(foto.readBytes()); o.write("\r\n--$raya--\r\n".toByteArray())
        val r = Red.postSkill(EDITAR, mapOf("Authorization" to "Bearer $key"), o.toByteArray(), "multipart/form-data; boundary=$raya", 180_000)
        if (r.codigo !in 200..299) throw Falla(porCodigo(r.codigo))
        val d = JSONObject(r.cuerpo).getJSONArray("data").getJSONObject(0)
        val tmp = Skills.nuevo("imagen", "tmp")
        if (d.optString("b64_json").isNotEmpty()) tmp.writeBytes(Base64.decode(d.getString("b64_json"), Base64.DEFAULT))
        else Red.bajar(d.getString("url"), emptyMap(), tmp, MAXIMO, 60_000)
        return esImagen(tmp) ?: throw Falla("Pollinations no contestó bien")
    }

    /** ¿De veras es una imagen? La deja con su extensión. */
    private fun esImagen(tmp: File): File? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(tmp.path, o)
        if (o.outWidth < 32 || o.outHeight < 32) { tmp.delete(); return null }
        val f = File(tmp.path.removeSuffix("tmp") + when (o.outMimeType) { "image/png" -> "png"; "image/webp" -> "webp"; else -> "jpg" })
        return if (tmp.renameTo(f)) f else null
    }
}
