package mx.ultron.voz

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout

/** ULTRON sin ULTRON CODE: no se ve, no se descarga y no contesta. El código lo hacen las keys. */
object SinCode {
    /** Solo las pruebas viejas de ULTRON CODE lo ponen en false */
    @JvmField var fuera = true
    private var preguntado = false

    /** [boton] = el de "Descargar ULTRON CODE" de la pantalla principal. Se va con su switch, y MODO NEGOCIO se queda. */
    fun ocultar(boton: View) {
        val a = boton.context as? Activity ?: return
        boton.visibility = View.GONE
        val sw = a.findViewById<View>(a.resources.getIdentifier("swModo", "id", a.packageName)) ?: return
        val fila = sw.parent as? LinearLayout ?: return
        val negocio = a.resources.getIdentifier("btnNegocio", "id", a.packageName)
        for (i in 0 until fila.childCount) fila.getChildAt(i).let { if (it.id != negocio) it.visibility = View.GONE }
        fila.gravity = Gravity.CENTER_VERTICAL or Gravity.END
        ofreceBorrar(a)
    }

    private fun ocupa(ctx: Context) = Cerebro7B.carpeta(ctx).listFiles().orEmpty().sumOf { it.length() }

    /** Lo que ya habías bajado pesa GB y ya no se usa. Solo se borra si dices que sí; se pregunta una vez. */
    private fun ofreceBorrar(a: Activity) {
        if (preguntado) return
        preguntado = true
        Ajustes.bajando7B = false
        val p = a.getSharedPreferences("sin_code", Context.MODE_PRIVATE)
        val pesa = ocupa(a)
        if (pesa < 1_000_000 || p.getBoolean("dijo", false)) return
        AlertDialog.Builder(a).setTitle("¿Borrar ULTRON CODE?").setMessage("ULTRON ya no lo usa y ocupa ${ModeloCerebro.decirPeso(pesa)} en tu celular.")
            .setPositiveButton("Borrar") { _, _ -> p.edit().putBoolean("dijo", true).apply(); borrar(a) }
            .setNegativeButton("Dejarlo") { _, _ -> p.edit().putBoolean("dijo", true).apply() }.show()
    }
    private fun borrar(ctx: Context) { Descarga7B.cancelar(ctx); Cerebro7B.carpeta(ctx).listFiles().orEmpty().forEach { it.delete() } }

    private const val VERBO = "(?:abre|abrir|usa|usar|activa|prende|pon|ponme|ponte|cambia|cambiate|pasa|pasate|entra|baja|bajar|bajame|descarga|descargar|descargame|instala|instalar|quiero)"
    private val PIDE = Regex("^(?:oye )?(?:ultron )?(?:por favor )?(?:quiero )?(?:$VERBO )?(?:(?:a|al|en|el|la|tu|mi|un|de|con|modo|skill|cerebro|chat|para) )*(?:ultron )?(?:code|cod|kode|kod|qwen|cuen|kwen|ligero|mediano|completo|7b|siete b|4b|3b|gama baja)(?: (?:7b|siete b|4b|3b|por favor|ultron))*$")
    private val BORRA = Regex("^(?:oye )?(?:ultron )?(?:borra|borrar|elimina|quita|desinstala) (?:a |el )?ultron (?:code|cod|kode|kod)$")

    /** Lo que antes abría o descargaba ULTRON CODE. true = era de eso y ya se contestó */
    @JvmStatic fun comando(ctx: Context, c: String, original: String): Boolean {
        if (!fuera) return false
        val r = when {
            c.matches(BORRA) -> { val pesa = ocupa(ctx); borrar(ctx); if (pesa > 0) "Listo. Borré ULTRON CODE y se liberaron ${ModeloCerebro.decirPeso(pesa)}." else "ULTRON CODE ya no está en tu celular." }
            c.matches(PIDE) || Archivos.pideAbrir(original) != null || (Archivos.pideCrear(original) && !Nvidia.haceArchivo(ctx, original)) -> "${NO_ESTA}."
            else -> return false
        }
        Historial.agregar("user", original, local = true)
        Comandos.responder(r)
        return true
    }

    /** Para Descarga7B: por qué no se baja, o null */
    @JvmStatic fun noBaja(): String? = if (fuera) { Ajustes.bajando7B = false; "$NO_ESTA." } else null

    val NO_ESTA get() = "ULTRON CODE ya no está en esta versión. " + if (Nvidia.hayCodigo) "Pídeme el código aquí mismo" else "Para código, pon tu key de NVIDIA en Ajustes, en Keys"
}
