package mx.ultron.voz

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.util.Log

/**
 * Contactos reales del celular (READ_CONTACTS) + la lista manual de Ajustes.
 * Busca por nombre, apodo o parte del nombre, sin importar mayúsculas ni acentos.
 * NUNCA inventa números: si no lo encuentra, devuelve lista vacía.
 */
object Contactos {
    data class Contacto(val id: String, val nombre: String, val numero: String)

    fun permiso(ctx: Context = Ajustes.ctx) =
        ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** Número listo para wa.me: solo dígitos, 10 dígitos de México → 52… */
    fun numeroWhats(num: String): String {
        var d = num.filter { it.isDigit() }
        if (num.trim().startsWith("00")) d = d.removePrefix("00")
        return if (d.length == 10) "52$d" else d
    }

    /** Todos los que se llamen así. 0 = no está, 1 = úsalo directo, 2+ = pregunta cuál. */
    fun buscar(dicho: String): List<Contacto> {
        val n = limpiarDicho(dicho)
        if (n.isEmpty()) return emptyList()
        // 1) La lista manual de Ajustes manda (ahí tú pusiste el número exacto)
        Ajustes.buscarContacto(n)?.let { return listOf(Contacto("manual:${it.first}", it.first, it.second)) }
        // 2) Contactos del celular
        if (!permiso()) return emptyList()
        return try { mejores(n, leerTodos()) } catch (e: Exception) { Log.e("ULTRON", "Contactos falló", e); emptyList() }
    }

    fun limpiarDicho(dicho: String) = normalizar(dicho).replace(Regex("^(a |mi |a mi |al |con )+"), "").trim()

    /** Contactos con teléfono: id -> (nombre, número, apodos) */
    private class Fila(val id: String, val nombre: String, var numero: String, var principal: Boolean, val apodos: MutableList<String> = ArrayList())

    private fun leerTodos(): List<Fila> {
        val cr = Ajustes.ctx.contentResolver
        val filas = LinkedHashMap<String, Fila>()
        cr.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.CONTACT_ID, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY,
                ContactsContract.CommonDataKinds.Phone.TYPE),
            null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val nombre = c.getString(1) ?: continue
                val num = c.getString(2) ?: continue
                if (num.count { it.isDigit() } < 7) continue
                val principal = c.getInt(3) != 0 || c.getInt(4) == ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                val f = filas[id]
                if (f == null) filas[id] = Fila(id, nombre, num, principal)
                else if (principal && !f.principal) { f.numero = num; f.principal = true }
            }
        }
        // Apodos
        cr.query(ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data.CONTACT_ID, ContactsContract.CommonDataKinds.Nickname.NAME),
            ContactsContract.Data.MIMETYPE + "=?", arrayOf(ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE), null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val apodo = c.getString(1) ?: continue
                filas[id]?.apodos?.add(apodo)
            }
        }
        return filas.values.toList()
    }

    private fun mejores(n: String, todos: List<Fila>): List<Contacto> {
        val porNivel = sortedMapOf<Int, MutableList<Fila>>(compareByDescending { it })
        for (f in todos) {
            val nivel = (listOf(f.nombre) + f.apodos).maxOf { nivel(n, normalizar(it)) }
            if (nivel > 0) porNivel.getOrPut(nivel) { ArrayList() }.add(f)
        }
        val top = porNivel.values.firstOrNull() ?: return emptyList()
        // Mismo nombre y mismo número = es el mismo (contacto duplicado en Google y SIM)
        return top.map { Contacto(it.id, it.nombre, numeroWhats(it.numero)) }
            .distinctBy { normalizar(it.nombre) + "|" + it.numero.takeLast(10) }
    }

    /** 4 = igual, 3 = todas tus palabras son palabras del nombre, 2 = empiezan igual, 1 = está dentro del nombre */
    fun nivel(dicho: String, nombre: String): Int {
        if (nombre.isEmpty()) return 0
        if (dicho == nombre) return 4
        val pd = dicho.split(" ")
        val pn = nombre.split(" ")
        if (pd.all { it in pn }) return 3
        if (pd.all { d -> pn.any { it.startsWith(d) } } && dicho.length >= 3) return 2
        if (dicho.length >= 3 && nombre.contains(dicho)) return 1
        return 0
    }

    /** "¿Cuál? ¿Pedro García o Pedro López?" → lo que contestaste ("García", "el segundo", "Pedro López") */
    fun elegir(respuesta: String, opciones: List<Contacto>): Contacto? {
        val r = normalizar(respuesta)
        val ordinal = mapOf("primero" to 0, "primer" to 0, "1" to 0, "uno" to 0, "segundo" to 1, "2" to 1, "dos" to 1,
            "tercero" to 2, "3" to 2, "tres" to 2, "cuarto" to 3, "4" to 3)
        Regex("\\b(primero|primer|segundo|tercero|cuarto|1|2|3|4|uno|dos|tres)\\b").find(r)?.let { m ->
            val i = ordinal[m.value]!!
            if (i < opciones.size && (r.split(" ").size <= 3 || r.contains("el "))) return opciones[i]
        }
        if (Regex("\\b(ultimo|ultima)\\b").containsMatchIn(r)) return opciones.last()
        val palabras = r.split(" ").filter { it.length >= 2 && it !in setOf("a", "el", "la", "de", "del", "con", "es", "ese", "esa", "al", "mi") }
        if (palabras.isEmpty()) return null
        val puntos = opciones.map { o -> val pn = normalizar(o.nombre).split(" "); palabras.count { p -> pn.any { it == p || (p.length >= 3 && it.startsWith(p)) } } }
        val max = puntos.maxOrNull() ?: 0
        if (max == 0) return null
        val ganadores = opciones.indices.filter { puntos[it] == max }
        // Si empatan, gana el que no tiene palabras de sobra ("Pedro" contra "Pedro García" y "Pedro López")
        return if (ganadores.size == 1) opciones[ganadores[0]] else null
    }
}
