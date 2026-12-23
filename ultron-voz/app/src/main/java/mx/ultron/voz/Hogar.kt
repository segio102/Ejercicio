package mx.ultron.voz

import android.app.Activity
import android.content.Context
import android.util.Log

/** TV, Bocinas, Alarmas e Internet. Ese código va ya compilado (app/hogar/hogar.dex) y aquí solo se le llama. */
object Hogar {
    private val clase by lazy { try { Class.forName("mx.ultron.voz.hogar.Dispositivos") } catch (_: Throwable) { null } }

    private fun llama(que: String, tipos: Array<Class<*>>, vararg con: Any?): Any? = try { clase?.getMethod(que, *tipos)?.invoke(null, *con) }
        catch (e: Throwable) { Log.e("ULTRON", "Hogar.$que", e); null }

    /** Los botones TV, Bocinas, Alarmas e Internet de la pantalla principal */
    fun principal(a: Activity) { llama("principal", arrayOf(Activity::class.java), a) }
    /** Sus tarjetas en Ajustes */
    fun ajustes(a: Activity) { llama("ajustes", arrayOf(Activity::class.java), a) }
    fun alAbrir(a: Activity) { llama("alAbrir", arrayOf(Activity::class.java), a) }
    fun servicio(c: Context) { llama("servicio", arrayOf(Context::class.java), c) }
    /** true = era de TV, bocinas, alarmas o internet y ya se hizo */
    fun comando(ctx: Context, c: String, original: String) = llama("comando", arrayOf(Context::class.java, String::class.java, String::class.java), ctx, c, original) == true
}
