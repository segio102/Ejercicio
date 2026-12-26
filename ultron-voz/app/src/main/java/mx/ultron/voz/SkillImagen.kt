package mx.ultron.voz

import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.File
import java.io.IOException
import kotlin.random.Random

/**
 * SKILL IMAGEN: primero con tu key de Cloudflare (gratis cada día) y, si no hay o falla, con Pollinations, que no pide key.
 * A internet solo se va lo que pediste que dibujara.
 * Con una foto tuya: si hay key la rehace con IA; si no, la hace aquí en el cel (EstiloUltron).
 */
object SkillImagen {
    private const val GRATIS = "https://image.pollinations.ai/prompt/"
    private val OTRA get() = Skills.PREGUNTA
    /** En este orden se usan los que tengan key */
    val PINTORES: List<Pintor> = listOf(Cloudflare, PollinationsImagen)

    /** [foto] = nombre del archivo que se usa como base, o null */
    class Pedido(val que: String, val semilla: Int, val foto: String? = null)
    var ultimo: Pedido? = null
        private set
    private var turno = 0

    fun olvidar() { ultimo = null }
    fun cancelar() { turno++ }
    fun conKey() = PINTORES.filter { it.listo() }

    /** La última foto o imagen del chat, si todavía existe */
    fun fotoDelChat(): String? = Historial.todos().lastOrNull { it.media.isNotEmpty() && !it.media.endsWith(".mp4") && !SkillDiseno.esDiseno(it.media) && Skills.archivo(it.media).exists() }?.media

    private fun semilla() = Random.nextInt(1, 1_000_000_000)
    fun pedir(ctx: Context, que: String) = hacer(ctx, Pedido(que, semilla()))
    fun estiloUltron(ctx: Context, foto: String) = hacer(ctx, Pedido("", semilla(), foto))
    fun otraVez(ctx: Context) { val u = ultimo ?: return; hacer(ctx, Pedido(u.que, semilla(), u.foto)) }

    fun cambiar(ctx: Context, cambio: String) {
        val u = ultimo ?: return
        if (u.foto != null && conKey().isEmpty()) {
            Comandos.responder("El estilo ULTRON se aplica dentro del celular. Para otros cambios, agrega una key de Cloudflare, que es gratis, en Ajustes, en Skills. $OTRA")
            return
        }
        hacer(ctx, Pedido(if (u.que.isEmpty()) cambio else "${u.que}, $cambio", u.semilla, u.foto))
    }

    private fun hacer(ctx: Context, p: Pedido, permiso: Boolean = false) {
        val c = ctx.applicationContext
        val aqui = p.foto != null && p.que.isEmpty() && (conKey().isEmpty() || !hayInternet(c))       // estilo ULTRON en el cel
        ultimo = p
        if (!aqui && !hayInternet(c)) {
            Comandos.responder("$SIN_INTERNET Cuando regrese, di \"otra imagen\".")
            return
        }
        if (!aqui && !permiso && AhorroDatos.on) { AhorroDatos.permiso("La imagen", "1 MB") { hacer(ctx, p, permiso = true) }; return }
        val mio = ++turno
        val sigue = { mio == turno }
        Historial.trabajando = if (p.foto != null) "Aplicando el estilo ULTRON..." else "Generando tu imagen..."
        Skills.hilo.execute {
            var falla = ""
            var nota = ""
            val f: File? = try {
                if (p.foto == null) dibujar(p, sigue)
                else if (!Skills.archivo(p.foto).exists()) throw Pintor.Falla("la foto ya no está disponible; envíala de nuevo")
                else if (aqui) EstiloUltron.hacer(Skills.archivo(p.foto), p.semilla)
                else {
                    val fallas = ArrayList<String>()
                    conLlave(p, conKey(), fallas, sigue) ?: run {
                        if (!sigue() || p.que.isNotEmpty()) throw Pintor.Falla(fallas.joinToString(", y "))
                        // Ninguna IA quiso: de todos modos te la hace, aquí en el cel
                        nota = "Se hizo dentro del celular, porque en internet no se pudo ahorita. "
                        EstiloUltron.hacer(Skills.archivo(p.foto), p.semilla)
                    }
                }
            } catch (e: Pintor.Falla) { falla = e.dicho; null }
            catch (e: Throwable) { Log.e("ULTRON", "Imagen: ${e.javaClass.simpleName}"); falla = if (sinInternet(e)) "se perdió la conexión" else "la imagen llegó mal"; null }
            val guardada = f != null && sigue() && Galeria.guardar(c, f, video = false)
            Skills.main.post {
                if (!sigue()) { f?.delete(); return@post }
                Historial.trabajando = null
                if (f == null) { Skills.alCallar { Comandos.responderYEsperar("${Fallas.deSkill("No pude con esa imagen", falla)} $OTRA") }; return@post }
                Historial.agregarMedia("assistant", p.que.ifEmpty { "Estilo ULTRON" }, f.name)
                Skills.avisar(c, "Tu imagen está lista", p.que)
                Skills.alCallar { Comandos.responderYEsperar("Imagen lista${if (guardada) ", ya está en tu Galería" else ""}. $nota$OTRA") }
            }
        }
    }

    /** Con tus keys, una tras otra. null = ninguna pudo, y en [fallas] queda por qué */
    private fun conLlave(p: Pedido, quienes: List<Pintor>, fallas: MutableList<String>, sigue: () -> Boolean): File? {
        for (s in quienes) {
            if (!sigue()) return null
            try { return s.hacer(p) }
            catch (e: Pintor.Falla) { fallas.add(e.dicho) }
            catch (e: IOException) { Log.w("ULTRON", "${s.nombre}: ${e.javaClass.simpleName}"); fallas.add(if (hayInternet()) "${s.nombre} no me contestó" else "se perdió la conexión") }
        }
        return null
    }

    private fun dibujar(p: Pedido, sigue: () -> Boolean): File {
        val fallas = ArrayList<String>()
        val (pollen, antes) = conKey().partition { it === PollinationsImagen }
        conLlave(p, antes, fallas, sigue)?.let { return it }
        // Pollinations sin key. Si guardaste su key, no se queda haciendo fila: prueba una vez y usa la key.
        sinKey(p, insiste = pollen.isEmpty(), fallas, sigue)?.let { return it }
        conLlave(p, pollen, fallas, sigue)?.let { return it }
        throw Pintor.Falla(fallas.distinct().joinToString(", y "))
    }

    /** Lo gratis se llena seguido: insiste unas veces antes de rendirse */
    private fun sinKey(p: Pedido, insiste: Boolean, fallas: MutableList<String>, sigue: () -> Boolean): File? {
        val (w, h) = Pintor.medidas(p.que)
        val url = "$GRATIS${Uri.encode(p.que.take(900))}?width=$w&height=$h&seed=${p.semilla}&nologo=true&private=true&safe=true"
        var dicho = "Pollinations está saturado en este momento"
        for (seg in if (insiste) intArrayOf(8, 15, 20, 0) else intArrayOf(0)) {
            if (!sigue()) return null
            var pausa = seg
            val tmp = Skills.nuevo("imagen", "tmp")
            try {
                val r = Red.bajar(url, emptyMap(), tmp, Pintor.MAXIMO, 90_000)
                if (r.codigo in 200..299) Pintor.comoImagen(tmp)?.let { return it }
                Log.w("ULTRON", "Pollinations dijo ${r.codigo}")
                when (r.codigo) {
                    400, 403, 422, 451 -> { fallas.add("Pollinations rechazó la solicitud; descríbela de otra forma"); return null }
                    404, 410 -> { fallas.add(if (Cloudflare.listo()) "Pollinations ya no la ofrece gratis" else "te falta la key de Cloudflare"); return null }
                }
                r.espera?.let { pausa = it.coerceIn(3, 30).toInt() }
            } catch (e: IOException) {
                Log.w("ULTRON", "Pollinations: ${e.javaClass.simpleName}")
                if (!hayInternet()) { fallas.add("se perdió la conexión"); return null }
                dicho = "Pollinations no responde"
            } finally { tmp.delete() }
            if (seg > 0) for (i in 0 until pausa) { if (!sigue()) return null; Thread.sleep(1000) }
        }
        fallas.add(dicho)
        return null
    }
}
