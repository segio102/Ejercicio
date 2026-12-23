package mx.ultron.voz

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

/** ¿Se está calentando el cel? Lo dice Android (10 en adelante) y la temperatura de la batería. */
object Calor {
    enum class Nivel { BIEN, CALIENTE, MUCHO }

    private const val CALIENTE = 42.0
    private const val MUCHO = 46.0

    /** Grados de la batería, o 0 si no se sabe */
    fun grados(ctx: Context): Double = try {
        (ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
    } catch (_: Exception) { 0.0 }

    fun nivel(ctx: Context): Nivel {
        val g = grados(ctx)
        val s = if (Build.VERSION.SDK_INT >= 29) try { ctx.getSystemService(PowerManager::class.java).currentThermalStatus } catch (_: Exception) { 0 } else 0
        return when {
            g >= MUCHO || s >= PowerManager.THERMAL_STATUS_CRITICAL -> Nivel.MUCHO
            g >= CALIENTE || s >= PowerManager.THERMAL_STATUS_SEVERE -> Nivel.CALIENTE
            else -> Nivel.BIEN
        }
    }

    private fun cuanto(ctx: Context) = grados(ctx).let { if (it > 0) " (${it.toInt()}°)" else "" }
    fun aviso(ctx: Context) = "La temperatura del celular está subiendo${cuanto(ctx)}. Conviene hacer una pausa o quitarle la funda."
    fun alto(ctx: Context) = "Proceso detenido: el celular está muy caliente${cuanto(ctx)}. Espera unos minutos."
}
