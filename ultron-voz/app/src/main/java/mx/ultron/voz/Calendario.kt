package mx.ultron.voz

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import android.util.Log
import java.text.Normalizer
import java.util.Calendar
import java.util.TimeZone

/** Horas y números dichos ("7 y media de la tarde", "10 minutos"). Sin Android: se prueba en la compu. */
object Horas {
    private val NUMEROS = mapOf(
        "un" to 1, "una" to 1, "uno" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4, "cinco" to 5, "seis" to 6,
        "siete" to 7, "ocho" to 8, "nueve" to 9, "diez" to 10, "once" to 11, "doce" to 12, "quince" to 15,
        "veinte" to 20, "treinta" to 30, "cuarenta" to 40, "cuarenta y cinco" to 45, "sesenta" to 60, "noventa" to 90
    )

    fun numero(s: String): Int? = s.trim().toIntOrNull() ?: NUMEROS[s.trim()]

    /** (hora 0-23, minutos, ¿dijo mañana/tarde/noche/am/pm?) */
    fun horaConPeriodo(s: String): Triple<Int, Int, Boolean>? {
        val t = s.replace(Regex("\\b(a m|am)\\b"), "de la manana").replace(Regex("\\b(p m|pm)\\b"), "de la tarde")
        val m = Regex("^(\\d{1,2}|[a-z]+)(?:[: ](\\d{2}))?(?:\\s+y\\s+(media|cuarto|\\d{1,2}|[a-z]+))?(?:\\s+(?:de la|en la|por la)\\s+(manana|tarde|noche|madrugada))?").find(t)
            ?: return null
        var hh = numero(m.groupValues[1]) ?: return null
        val mm = m.groupValues[2].toIntOrNull() ?: when (val y = m.groupValues[3]) {
            "" -> 0; "media" -> 30; "cuarto" -> 15; else -> numero(y) ?: 0
        }
        if (hh !in 0..23 || mm !in 0..59) return null
        when (m.groupValues[4]) {
            "tarde", "noche" -> if (hh in 1..11) hh += 12
            "manana", "madrugada" -> if (hh == 12) hh = 0
        }
        return Triple(hh, mm, m.groupValues[4].isNotEmpty())
    }

    fun horaDe(s: String): Pair<Int, Int>? = horaConPeriodo(s)?.let { it.first to it.second }

    /** "10 minutos", "una hora", "media hora", "30 segundos", "1 hora y 20 minutos" → segundos */
    fun segundosDe(s: String): Int? {
        if (Regex("^media hora").containsMatchIn(s)) return 1800
        if (Regex("^medio minuto").containsMatchIn(s)) return 30
        var total = 0
        val r = Regex("(\\d+|[a-z]+(?: y cinco)?)\\s+(horas?|hrs?|minutos?|mins?|segundos?)\\b")
        for (m in r.findAll(s)) {
            val n = numero(m.groupValues[1]) ?: continue
            total += n * when { m.groupValues[2].startsWith("h") -> 3600; m.groupValues[2].startsWith("m") -> 60; else -> 1 }
        }
        return total.takeIf { it > 0 }
    }
}

/**
 * Entiende "tarea de mate mañana a las 5", "dentista el viernes a las 4", "llamar a Pedro en 10 minutos".
 * Nunca inventa: si no dijiste día u hora, queda en null y ULTRON te pregunta.
 */
object FechaVoz {
    class Plan(val titulo: String, val dia: Calendar?, val hh: Int?, val mm: Int, val exacto: Long?) {
        val tieneHora get() = exacto != null || hh != null
        /** Cuándo empieza, o null si falta la hora */
        fun inicio(ahora: Long = System.currentTimeMillis()): Long? {
            exacto?.let { return it }
            val h = hh ?: return null
            val c = (dia?.clone() as? Calendar) ?: Calendar.getInstance().apply { timeInMillis = ahora; limpiar(this) }
            c.set(Calendar.HOUR_OF_DAY, h); c.set(Calendar.MINUTE, mm)
            if (c.timeInMillis <= ahora) {
                if (dia == null) c.add(Calendar.DAY_OF_MONTH, 1)          // "a las 5" y ya pasaron: mañana
                else if (diaSemana) c.add(Calendar.DAY_OF_MONTH, 7)       // "el viernes" que ya pasó hoy: el otro
            }
            return c.timeInMillis
        }
        var diaSemana = false
    }

    private val DIAS = mapOf("domingo" to Calendar.SUNDAY, "lunes" to Calendar.MONDAY, "martes" to Calendar.TUESDAY,
        "miercoles" to Calendar.WEDNESDAY, "jueves" to Calendar.THURSDAY, "viernes" to Calendar.FRIDAY, "sabado" to Calendar.SATURDAY)
    private val MESES = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto",
        "septiembre", "octubre", "noviembre", "diciembre")
    private val DIA_TXT = DIAS.keys.joinToString("|")
    private val MES_TXT = MESES.joinToString("|")

    private val EN = Regex("\\b(en|dentro de)\\s+((\\d+|[a-z]+)\\s+(horas?|hrs?|minutos?|mins?)(\\s+y\\s+(\\d+|[a-z]+)\\s+(?:minutos?|mins?))?|media hora)\\b")
    private val HORA = Regex("\\b(a las|a la|para las|para la|como a las|como a la|tipo)\\s+((\\d{1,2}|[a-z]+)([: ]\\d{2})?(\\s+y\\s+(media|cuarto|\\d{1,2}|[a-z]+))?(\\s+(de la|en la|por la)\\s+(manana|tarde|noche|madrugada)|\\s+(am|pm|a m|p m))?)")
    private val MEDIODIA = Regex("\\b(al|a)\\s+(mediodia|medio dia|medianoche|media noche)\\b")
    private val DIA = Regex("\\b(pasado manana|hoy|manana|(?:el |este |para el |el proximo |el siguiente )?($DIA_TXT)(?: que viene| proximo)?|(?:el |para el )?(\\d{1,2}) de ($MES_TXT)|el (?:dia )?(\\d{1,2}))\\b")

    fun limpiar(c: Calendar) { c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0) }

    /** Solo el día ("hoy", "mañana", "el viernes", "el 25 de diciembre"); null si el texto no es SOLO un día */
    fun soloDia(texto: String, ahora: Long = System.currentTimeMillis()): Calendar? {
        val c = normalizar(texto)
        val m = DIA.find(c) ?: return null
        if (m.value != c) return null
        return dia(m, ahora).first
    }

    private fun dia(m: MatchResult, ahora: Long): Pair<Calendar, Boolean> {
        val c = Calendar.getInstance().apply { timeInMillis = ahora; limpiar(this) }
        val g = m.groupValues
        var semana = false
        when {
            g[1] == "pasado manana" -> c.add(Calendar.DAY_OF_MONTH, 2)
            g[1] == "hoy" -> {}
            g[1] == "manana" -> c.add(Calendar.DAY_OF_MONTH, 1)
            g[2].isNotEmpty() -> {
                val quiere = DIAS[g[2]]!!
                var d = (quiere - c.get(Calendar.DAY_OF_WEEK) + 7) % 7
                if (d == 0 && (g[1].contains("proximo") || g[1].contains("que viene") || g[1].contains("siguiente"))) d = 7
                c.add(Calendar.DAY_OF_MONTH, d); semana = true
            }
            g[3].isNotEmpty() -> {
                c.set(Calendar.MONTH, MESES.indexOf(g[4])); c.set(Calendar.DAY_OF_MONTH, g[3].toInt().coerceIn(1, 31))
                if (c.timeInMillis < ahora - 86_400_000L) c.add(Calendar.YEAR, 1)
            }
            g[5].isNotEmpty() -> {
                c.set(Calendar.DAY_OF_MONTH, g[5].toInt().coerceIn(1, 31))
                if (c.timeInMillis < ahora - 86_400_000L) c.add(Calendar.MONTH, 1)
            }
        }
        return c to semana
    }

    /** Separa el título del cuándo. Las horas sin "de la tarde" de 1 a 7 son de la tarde ("a las 5" = 17:00). */
    fun entender(original: String, ahora: Long = System.currentTimeMillis()): Plan {
        var c = normalizar(original)
        val quitar = ArrayList<String>()
        var exacto: Long? = null
        var hh: Int? = null; var mm = 0
        EN.find(c)?.let { m -> Horas.segundosDe(m.groupValues[2])?.let { s -> exacto = ahora + s * 1000L; quitar.add(m.value) } }
        if (exacto == null) {
            MEDIODIA.find(c)?.let { m -> hh = if (m.groupValues[2].startsWith("medio")) 12 else 0; quitar.add(m.value) }
            if (hh == null) for (m in HORA.findAll(c)) {
                val h = Horas.horaConPeriodo(m.groupValues[2]) ?: continue
                hh = if (!h.third && h.first in 1..7) h.first + 12 else h.first
                mm = h.second
                quitar.add(m.value); break
            }
        }
        for (q in quitar) c = c.replace(q, " ")
        var diaCal: Calendar? = null; var semana = false
        if (exacto == null) DIA.find(c)?.let { m -> val (d, s) = dia(m, ahora); diaCal = d; semana = s; quitar.add(m.value) }
        val p = Plan(quitarFrases(original, quitar), diaCal, hh, mm, exacto)
        p.diaSemana = semana
        return p
    }

    /** Quita del texto original (con acentos) las frases de fecha/hora */
    private fun quitarFrases(t: String, frases: List<String>): String {
        val palabras = Normalizer.normalize(t.trim(), Normalizer.Form.NFC).split(Regex("\\s+")).filter { it.isNotEmpty() }.toMutableList()
        for (f in frases) {
            val fuera = f.trim().split(" ").filter { it.isNotEmpty() }
            if (fuera.isEmpty()) continue
            val normales = palabras.map { normalizar(it) }
            val i = (0..normales.size - fuera.size).firstOrNull { normales.subList(it, it + fuera.size) == fuera } ?: continue
            repeat(fuera.size) { palabras.removeAt(i) }
        }
        val vacias = setOf("que", "de", "para", "el", "la", "", "a", "y", "en")
        while (palabras.isNotEmpty() && normalizar(palabras.first()) in vacias) palabras.removeAt(0)
        while (palabras.isNotEmpty() && normalizar(palabras.last()) in vacias) palabras.removeAt(palabras.size - 1)
        return palabras.joinToString(" ").trim().trimEnd('.', ',', '?', '!')
    }

    // ================= Cómo se dice / cómo se ve =================
    private fun hoyMas(dias: Int, ahora: Long) = Calendar.getInstance().apply { timeInMillis = ahora; limpiar(this); add(Calendar.DAY_OF_MONTH, dias) }.timeInMillis

    private val NOMBRE_DIA = arrayOf("", "domingo", "lunes", "martes", "miércoles", "jueves", "viernes", "sábado")
    private val CORTO_DIA = arrayOf("", "Dom", "Lun", "Mar", "Mié", "Jue", "Vie", "Sáb")
    private val CORTO_MES = arrayOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

    /** "hoy", "mañana", "el viernes", "el 25 de diciembre" */
    fun decirDia(ms: Long, ahora: Long = System.currentTimeMillis()): String {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        return when {
            ms < hoyMas(0, ahora) -> "el ${c.get(Calendar.DAY_OF_MONTH)} de ${MESES[c.get(Calendar.MONTH)]}"
            ms < hoyMas(1, ahora) -> "hoy"
            ms < hoyMas(2, ahora) -> "mañana"
            ms < hoyMas(7, ahora) -> "el " + NOMBRE_DIA[c.get(Calendar.DAY_OF_WEEK)]
            else -> "el ${c.get(Calendar.DAY_OF_MONTH)} de ${MESES[c.get(Calendar.MONTH)]}"
        }
    }

    /** "5", "5:30", "8 de la mañana", "9 de la noche" */
    fun decirHora(ms: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        val h = c.get(Calendar.HOUR_OF_DAY); val m = c.get(Calendar.MINUTE)
        val h12 = if (h % 12 == 0) 12 else h % 12
        val base = if (m == 0) "$h12" else "$h12:${"%02d".format(m)}"
        return base + when { h == 12 && m == 0 -> " del mediodía"; h <= 7 -> " de la mañana"; h >= 20 -> " de la noche"; else -> "" }
    }

    fun decirCuando(ms: Long, ahora: Long = System.currentTimeMillis()) = decirDia(ms, ahora) + " a las " + decirHora(ms)

    /** Para la burbuja: "Mañana 5:00 PM" */
    fun corto(ms: Long, todoElDia: Boolean = false, ahora: Long = System.currentTimeMillis()): String {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        val dia = when {
            ms >= hoyMas(0, ahora) && ms < hoyMas(1, ahora) -> "Hoy"
            ms >= hoyMas(1, ahora) && ms < hoyMas(2, ahora) -> "Mañana"
            else -> "${CORTO_DIA[c.get(Calendar.DAY_OF_WEEK)]} ${c.get(Calendar.DAY_OF_MONTH)} ${CORTO_MES[c.get(Calendar.MONTH)]}"
        }
        if (todoElDia) return "$dia (todo el día)"
        val h = c.get(Calendar.HOUR_OF_DAY)
        return "$dia ${if (h % 12 == 0) 12 else h % 12}:${"%02d".format(c.get(Calendar.MINUTE))} ${if (h < 12) "AM" else "PM"}"
    }
}

/**
 * Calendario del cel con CalendarContract (oficial de Android). Nada de Google Calendar API,
 * nada de cuenta ni internet: ULTRON solo escribe/lee en el calendario que ya tienes en el cel.
 */
object Calendario {
    class Evento(val id: Long, val titulo: String, val inicio: Long, val fin: Long, val descripcion: String,
                 val ubicacion: String, val todoElDia: Boolean = false)

    const val SIN_PERMISO = "Prende Calendario en Ajustes para que te ponga eventos."
    const val SIN_CALENDARIO = "No tienes calendario en tu cel."
    private val ctx get() = Ajustes.ctx

    fun permiso(c: Context = ctx) =
        c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
        c.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** El calendario principal; si no hay, el primero donde se pueda escribir. null = no hay ninguno. */
    private fun calendarioId(): Long? {
        if (!permiso()) return null
        return try {
            ctx.contentResolver.query(CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.IS_PRIMARY, CalendarContract.Calendars.VISIBLE),
                "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?", arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString()), null
            )?.use { cur ->
                var primero: Long? = null; var visible: Long? = null
                while (cur.moveToNext()) {
                    val id = cur.getLong(0)
                    if (cur.getInt(1) == 1) return id
                    if (primero == null) primero = id
                    if (visible == null && cur.getInt(2) == 1) visible = id
                }
                visible ?: primero
            }
        } catch (e: Exception) { Log.e("ULTRON", "calendario", e); null }
    }

    /** Crea el evento. recordatorioMin < 0 = sin aviso del calendario. Devuelve el id o null. */
    fun agregarEvento(titulo: String, inicio: Long, fin: Long, descripcion: String = "", recordatorioMin: Int = 15): Long? {
        val cal = calendarioId() ?: return null
        return try {
            val v = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, cal)
                put(CalendarContract.Events.TITLE, titulo)
                put(CalendarContract.Events.DESCRIPTION, descripcion)
                put(CalendarContract.Events.DTSTART, inicio)
                put(CalendarContract.Events.DTEND, fin)
                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                put(CalendarContract.Events.HAS_ALARM, if (recordatorioMin >= 0) 1 else 0)
            }
            val id = ctx.contentResolver.insert(CalendarContract.Events.CONTENT_URI, v)?.let { ContentUris.parseId(it) } ?: return null
            if (recordatorioMin >= 0) ctx.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, ContentValues().apply {
                put(CalendarContract.Reminders.EVENT_ID, id)
                put(CalendarContract.Reminders.MINUTES, recordatorioMin)
                put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
            })
            id
        } catch (e: Exception) { Log.e("ULTRON", "agregar evento", e); null }
    }

    /** Eventos (incluye los que se repiten) entre dos horas, ordenados */
    fun entre(desde: Long, hasta: Long): List<Evento> {
        if (!permiso()) return emptyList()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, desde); ContentUris.appendId(it, hasta)
        }.build()
        val out = ArrayList<Evento>()
        try {
            ctx.contentResolver.query(uri, arrayOf(CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.DESCRIPTION,
                CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.ALL_DAY),
                null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) {
                    val todo = c.getInt(6) == 1
                    var ini = c.getLong(2); var fin = c.getLong(3)
                    if (todo) { // los de todo el día vienen en UTC: pásalos a tu día
                        val off = TimeZone.getDefault().getOffset(ini)
                        ini -= off; fin -= off
                    }
                    out.add(Evento(c.getLong(0), c.getString(1) ?: "(sin título)", ini, fin, c.getString(4) ?: "", c.getString(5) ?: "", todo))
                }
            }
        } catch (e: Exception) { Log.e("ULTRON", "leer calendario", e) }
        return out.filter { it.fin > desde || it.inicio >= desde }.sortedBy { it.inicio }
    }

    fun eventosDe(fecha: Long): List<Evento> {
        val c = Calendar.getInstance().apply { timeInMillis = fecha; FechaVoz.limpiar(this) }
        val ini = c.timeInMillis
        c.add(Calendar.DAY_OF_MONTH, 1)
        return entre(ini, c.timeInMillis - 1).filter { it.inicio < c.timeInMillis }
    }
    fun eventosDeHoy() = eventosDe(System.currentTimeMillis())
    fun eventosDeManana() = eventosDe(System.currentTimeMillis() + 86_400_000L)

    /** Por título ("dentista" encuentra "Cita con el dentista"), de hace 12 h a un año */
    fun buscarEvento(nombre: String): List<Evento> {
        val n = normalizar(nombre)
        if (n.isEmpty()) return emptyList()
        val ahora = System.currentTimeMillis()
        return entre(ahora - 12 * 3_600_000L, ahora + 366 * 86_400_000L).filter { normalizar(it.titulo).contains(n) }
    }

    /** El que sigue (o el de hoy que todavía no termina) */
    fun proximoEvento(): Evento? {
        val ahora = System.currentTimeMillis()
        return entre(ahora, ahora + 366 * 86_400_000L).firstOrNull { it.inicio >= ahora || it.fin > ahora }
    }

    /** Solo se llama después de que dijiste "sí" */
    fun borrarEvento(id: Long): Boolean = try {
        permiso() && ctx.contentResolver.delete(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id), null, null) > 0
    } catch (e: Exception) { Log.e("ULTRON", "borrar evento", e); false }

    /** Abre la app de Calendario del cel en esa fecha */
    fun abrirEn(c: Context, ms: Long) {
        val i = Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").also { ContentUris.appendId(it, ms) }.build())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { c.startActivity(i) } catch (_: Exception) {
            try { c.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (_: Exception) { Comandos.responder("No encontré la app de Calendario.") }
        }
    }
}
