package mx.ultron.voz

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** tipo: "alarma", "timer" o "recordatorio". cuando: hora en milisegundos. */
data class Tarea(val id: Int, val tipo: String, val cuando: Long, val texto: String)

/**
 * Alarmas, timers y recordatorios propios de ULTRON, sin abrir el Reloj.
 * Se guardan en el celular y se vuelven a programar al prenderlo (InicioReceiver).
 * Se usa AlarmManager exacto: WorkManager no es puntual al minuto.
 */
object Tareas {
    private const val PREF = "tareas"

    fun lista(): List<Tarea> {
        val out = ArrayList<Tarea>()
        try {
            val a = JSONArray(Ajustes.ctx.getSharedPreferences("ultron", Context.MODE_PRIVATE).getString(PREF, "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                out.add(Tarea(o.getInt("id"), o.getString("tipo"), o.getLong("cuando"), o.optString("texto")))
            }
        } catch (_: Exception) { }
        return out.sortedBy { it.cuando }
    }

    private fun guardar(l: List<Tarea>) {
        val a = JSONArray()
        for (t in l) a.put(JSONObject().put("id", t.id).put("tipo", t.tipo).put("cuando", t.cuando).put("texto", t.texto))
        Ajustes.ctx.getSharedPreferences("ultron", Context.MODE_PRIVATE).edit().putString(PREF, a.toString()).apply()
    }

    /** Programa y devuelve true si quedó exacta (con el permiso de Alarmas exactas) */
    fun programar(ctx: Context, tipo: String, cuando: Long, texto: String): Boolean {
        val usados = lista().map { it.id }.toSet()
        var id = (System.currentTimeMillis() % 1_000_000_000).toInt()
        while (id in usados) id++   // dos tareas en el mismo milisegundo (aviso + apagado)
        val t = Tarea(id, tipo, cuando, texto)
        guardar(lista() + t)
        return agendar(ctx, t)
    }

    private fun pi(ctx: Context, id: Int) = PendingIntent.getBroadcast(ctx, id,
        Intent(ctx, AlarmaReceiver::class.java).setAction(AlarmaReceiver.SONAR).putExtra("id", id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun agendar(ctx: Context, t: Tarea): Boolean {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val exacta = Sistema.alarmasExactas(ctx)
        try {
            if (exacta && (t.tipo == "alarma" || t.tipo == "resumen")) {
                val ver = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
                am.setAlarmClock(AlarmManager.AlarmClockInfo(t.cuando, ver), pi(ctx, t.id))
            } else if (exacta) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.cuando, pi(ctx, t.id))
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.cuando, pi(ctx, t.id))
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.cuando, pi(ctx, t.id)); return false
        }
        return exacta
    }

    /** Borra las de ese tipo (o todas). Devuelve cuántas. */
    fun cancelar(ctx: Context, tipo: String?): Int {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val (fuera, quedan) = lista().partition { if (tipo == null) it.tipo != Negocio.TIPO else it.tipo == tipo }
        for (t in fuera) am.cancel(pi(ctx, t.id))
        guardar(quedan)
        return fuera.size
    }

    /** Al prender el cel: vuelve a programar. Las que pasaron con el cel apagado avisan ya. */
    fun reprogramar(ctx: Context) {
        for (t in lista()) {
            if (t.cuando < System.currentTimeMillis() - 60_000) disparar(ctx, t.id, atrasada = true)
            else agendar(ctx, t)
        }
    }

    /** [alTerminar]: ya acabó de sonar (para que Android no duerma a ULTRON a media frase) */
    fun disparar(ctx: Context, id: Int, atrasada: Boolean = false, alTerminar: () -> Unit = {}) {
        val t = lista().firstOrNull { it.id == id } ?: return alTerminar()
        guardar(lista().filter { it.id != id })
        if (t.tipo == "recordatorio" || t.tipo == "prueba") { avisar(ctx, t, atrasada, alTerminar); return }
        alTerminar()
        if (t.tipo == Negocio.TIPO) { Negocio.noche(ctx, t.cuando); return }
        // Apagado programado
        if (t.tipo == "apagado_aviso") { if (!atrasada) Apagado.avisoAntes(ctx); return }
        if (t.tipo == "apagado") { if (!atrasada) Apagado.ejecutar(ctx) else if (Ajustes.apagadoRepetir != Apagado.HOY) Apagado.horaDe(Ajustes.apagadoHora)?.let { (hh, mm) -> Apagado.programar(ctx, hh, mm, Ajustes.apagadoRepetir) } else Ajustes.apagadoActivo = false; return }
        // Modo foco: se acabó el tiempo
        if (t.tipo == "foco") {
            Foco.desactivar(ctx)
            Sistema.notificar(ctx, "🎯 Se acabó el modo foco", "Tus notificaciones vuelven a llegar de forma normal.")
            if (!atrasada) { Historial.agregarEfimero("assistant", "Se acabó el modo foco."); Voz.decir("Se acabó el modo foco.") }
            return
        }
        val abrir = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val detener = PendingIntent.getBroadcast(ctx, id,
            Intent(ctx, AlarmaReceiver::class.java).setAction(AlarmaReceiver.DETENER).putExtra("id", id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val accion = Notification.Action.Builder(null, "DETENER", detener).build()
        val extra = if (atrasada) " (con el celular apagado)" else ""
        val (titulo, texto, voz) = when (t.tipo) {
            "alarma" -> Triple("⏰ Alarma$extra", t.texto.ifEmpty { "Es hora." }, "Es hora. " + t.texto)
            // Despertador con resumen: calendario + notas + mensajes de verdad, nunca inventados
            "resumen" -> Triple("⏰ Buenos días$extra", "Tu resumen de hoy", Resumen.texto(ctx))
            else -> Triple("⏱ Se acabó el tiempo$extra", t.texto.ifEmpty { "Temporizador terminado." }, "Se acabó el tiempo.")
        }
        val sonar = !atrasada
        Sistema.notificar(ctx, titulo, texto, abrir, id = id,
            canal = if (sonar) Sistema.CANAL_ALARMAS else Sistema.CANAL_AVISOS,
            insistente = sonar, acciones = if (sonar) listOf(accion) else emptyList())
        if (!atrasada) {
            if (t.tipo == "resumen") Historial.agregarEfimero("assistant", voz) else Historial.agregar("assistant", "$titulo: $texto", local = true)
            if (t.tipo == "resumen") Voz.decirAqui(voz) else Voz.decir(voz.trim())      // el resumen trae tu calendario y tus notas
        }
    }

    /** "ULTRON te avisa": notificación con la voz de Gojo si hay internet; si no, con el sonido normal */
    private fun avisar(ctx: Context, t: Tarea, atrasada: Boolean, alTerminar: () -> Unit) {
        val prueba = t.tipo == "prueba"
        val texto = if (prueba) t.texto else Avisos.texto(t, atrasada)
        val abrir = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val conVoz = !atrasada && Avisos.conVoz(ctx) && !Ajustes.bloqueado
        Sistema.notificar(ctx, Avisos.TITULO, texto, abrir, id = t.id, canal = if (conVoz) Sistema.CANAL_CON_VOZ else Sistema.CANAL_AVISOS)
        if (!prueba) {
            Historial.agregar("assistant", "🔔 $texto", local = true)
            if (!Sistema.appVisible) Avisos.apuntar(t.texto)   // te lo repite cuando lo abras
        }
        // Con las notificaciones apagadas no habla solo, a menos que lo tengas abierto
        if (Sistema.appVisible || conVoz && Ajustes.notificaciones) Voz.decir(texto) { alTerminar() } else alTerminar()
    }

    // ================= Texto =================
    /** "a las 7 y media de la tarde" → próxima vez que sea esa hora */
    fun proxima(hh: Int, mm: Int, manana: Boolean = false): Long {
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, hh); c.set(Calendar.MINUTE, mm); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        if (manana || c.timeInMillis <= System.currentTimeMillis()) c.add(Calendar.DAY_OF_MONTH, 1)
        return c.timeInMillis
    }

    fun decirHora(ms: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        val hoy = Calendar.getInstance()
        val dia = if (c.get(Calendar.DAY_OF_YEAR) != hoy.get(Calendar.DAY_OF_YEAR)) " de mañana" else ""
        return "${c.get(Calendar.HOUR_OF_DAY)}:${"%02d".format(c.get(Calendar.MINUTE))}$dia"
    }
}

/** Lo que dice el despertador con resumen. Solo lo que de verdad hay. */
object Resumen {
    fun texto(ctx: Context): String {
        val ahora = Calendar.getInstance()
        val p = StringBuilder("Ya son las ${FechaVoz.decirHora(ahora.timeInMillis)}, buenos días.")
        if (Calendario.permiso(ctx)) {
            val ev = Calendario.eventosDeHoy()
            if (ev.isEmpty()) p.append(" Hoy no tienes eventos en tu calendario.")
            else p.append(" Hoy tienes ${ev.size} ${if (ev.size == 1) "evento" else "eventos"} en tu calendario: " +
                ev.joinToString(", ") { e -> if (e.todoElDia) "todo el día ${e.titulo}" else "a las ${FechaVoz.decirHora(e.inicio)} ${e.titulo}" } + ".")
        }
        val notas = Notas.todas()
        if (Notas.ilegibles) p.append(" ${Notas.NO_LEO}")
        else if (notas.isEmpty()) p.append(" No tienes notas guardadas.")
        else if (Ajustes.bloqueado || NotificacionesService.candado(ctx)) p.append(" Tienes ${notas.size} ${if (notas.size == 1) "nota guardada" else "notas guardadas"}. Desbloquea tu cel y te las leo.")      // cualquiera la oiría
        else p.append(" Tienes ${notas.size} ${if (notas.size == 1) "nota guardada" else "notas guardadas"}: " +
            notas.take(5).mapIndexed { i, n -> "${i + 1}, ${n.texto}" }.joinToString(". ") + ".")
        val msgs = NotificacionesService.noLeidos().size
        p.append(if (msgs == 0) " No tienes mensajes sin leer." else " Tienes $msgs ${if (msgs == 1) "mensaje" else "mensajes"} sin leer.")
        return p.toString()
    }
}

/** Suena una tarea programada, o la detiene desde la notificación */
class AlarmaReceiver : BroadcastReceiver() {
    companion object {
        const val SONAR = "mx.ultron.voz.SONAR"
        const val DETENER = "mx.ultron.voz.DETENER"
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        Ajustes.init(ctx)
        val id = intent.getIntExtra("id", -1)
        when (intent.action) {
            SONAR -> {
                // Con la app cerrada Android duerme a ULTRON en cuanto esto termina: espera a que acabe de hablar
                val espera = goAsync()
                var ya = false
                val soltar = { if (!ya) { ya = true; espera?.finish() } }
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(soltar, 25_000)
                Tareas.disparar(ctx, id, alTerminar = soltar)
            }
            DETENER -> ctx.getSystemService(NotificationManager::class.java).cancel(id)
        }
    }
}

/** Al prender el cel: reprograma tareas y prende ULTRON si así lo quieres */
class InicioReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        Ajustes.init(ctx)
        Tareas.reprogramar(ctx)
        Lugares.reprogramar(ctx)
        Vigia.alReiniciar(ctx)
        if (Ajustes.inicioAlPrender && Ajustes.segundoPlano) EscuchaService.iniciar(ctx, desdeAtras = true)
        // Anti-Robo: al volver a prender pide el PIN de ULTRON si estaba bloqueado, y revisa la SIM
        if (Ajustes.antiRobo) {
            AntiRoboService.iniciar(ctx)
            AntiRobo.revisarSim(ctx)
            if (Ajustes.bloqueado) AntiRobo.mostrarBloqueo(ctx)
        }
    }
}
