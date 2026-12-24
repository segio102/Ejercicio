package mx.ultron.voz

import android.content.Context
import android.content.Intent

/**
 * Lo que quieres y lo que no (skill ultron-netlify-descarga). El APK va chiquito y cada quien instala lo suyo en Ajustes > Módulos.
 * Fuercitas, Escuela y los cerebros sí se descargan. Las voces y la memoria con internet no ocupan espacio: instalar es prenderlas.
 */
object Modulos {
    enum class Extra(val id: String, val pro: Boolean) { VOZ("voz", false), VOZ_PRO("voz_pro", true), VIVO("vivo", true) }

    private fun p() = Ajustes.ctx.getSharedPreferences("ultron", Context.MODE_PRIVATE)
    /** Quien ya tenía ULTRON sigue con todo prendido. En uno nuevo, nada hasta que le piques Instalar. */
    fun tiene(e: Extra) = p().getBoolean("mod_${e.id}", !Ajustes.nuevo)
    fun poner(e: Extra, si: Boolean) { p().edit().putBoolean("mod_${e.id}", si).apply(); if (!si) Voz.parar() }

    /** La voz rápida, Gojo y la tuya */
    val vozPro get() = Plan.pro && tiene(Extra.VOZ_PRO)
    /** ¿Habla con la voz de Ultron? Si no, con la del celular. */
    val voz get() = tiene(Extra.VOZ) || vozPro
    /** Se acuerda de la plática y busca en internet en vivo */
    val vivo get() = Plan.pro && tiene(Extra.VIVO)
    const val FALTA_VIVO = "Te falta el módulo Memoria e internet en vivo. Está en Ajustes, en Módulos."
    /** Acabas de ser PRO y no has escogido nada de lo de PRO */
    val faltaEscoger get() = Plan.pro && !tiene(Extra.VOZ_PRO) && !tiene(Extra.VIVO)

    fun abrir(ctx: Context) { Sistema.abrir(ctx, Intent(ctx, ModulosActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), "Módulos", avisar = false) }

    // ================= Por voz =================
    private const val YO = "^(?:(?:oye|ultron|por favor) )*"
    private const val FUER = "(?:(?:el|la|las|los|modulo|de) )*(?:fuercitas|pulso final|modo entrenador|entrenador)$"
    /** "quita el modo escuela" no va aquí: eso apaga el Modo Foco */
    private const val ESC = "(?:(?:el|la|mi|modulo|modo|de) )*escuela$"
    private val PON_ESC = Regex("$YO(?:instala|instalar|instalame|descarga|descargar|baja|bajar|bajame) $ESC")
    private val QUITA_ESC = Regex("$YO(?:(?:borra|borrar|elimina|desinstala) $ESC|quita (?:el )?modulo (?:de )?(?:la )?escuela$)")
    private val ABRE = Regex("$YO(?:(?:abre|abreme|muestra|muestrame|ver|ve a|quiero) )?(?:(?:los|mis|el|la|pantalla|de) )*modulos$|$YO(?:que puedo instalar|instala(?:r)? modulos)$")
    private val PON = Regex("$YO(?:instala|instalar|instalame|descarga|descargar|baja|bajar|bajame) $FUER")
    private val QUITA = Regex("$YO(?:borra|borrar|elimina|desinstala|quita) $FUER")
    /** null = no era de esto */
    fun comando(ctx: Context, c: String): String? = when {
        c.matches(ABRE) -> { abrir(ctx); "Aquí están los módulos." }
        c.matches(PON) -> if (Fuercitas.instalado(ctx)) "Fuercitas ya está instalado." else { abrir(ctx); "Aquí está Fuercitas. Pícale Instalar." }
        c.matches(QUITA) -> if (!Fuercitas.instalado(ctx)) "No tienes Fuercitas instalado."
            else { Skills.main.post { Comandos.preguntar("Se borra Fuercitas. Tu racha y tus puntos se quedan. ¿Lo borro?", "Sin cambios.") { Fuercitas.borrar(ctx); Comandos.responder("Listo. Borré Fuercitas.") } }; "" }
        c.matches(PON_ESC) -> if (Escuela.instalado(ctx)) "Escuela ya está instalada." else { abrir(ctx); "Aquí está Escuela. Pícale Instalar." }
        c.matches(QUITA_ESC) -> if (!Escuela.instalado(ctx)) "No tienes Escuela instalada."
            else { Skills.main.post { Comandos.preguntar("Se borra Escuela. Tu avance se queda. ¿La borro?", "Sin cambios.") { Escuela.borrar(ctx); Comandos.responder("Listo. Borré Escuela.") } }; "" }
        else -> null
    }
}
