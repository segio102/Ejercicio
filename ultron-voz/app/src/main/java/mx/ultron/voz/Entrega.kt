package mx.ultron.voz

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.text.InputType
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * "DAME EL ARCHIVO": entrega el código completo, lo guarda en Descargas/ULTRON y deja un link azul que lo abre.
 * También "guárdalo como juego.py" y "abre mi archivo juego.py y arréglalo".
 */
object Entrega {
    const val PEDIR_ARCHIVO = 44
    private const val NO_HAY = "No hay ningún código todavía. Di: crea un archivo juego.py."
    private const val NO_SE_GUARDO = "No se pudo guardar el archivo. El código completo está arriba: toca Guardar como archivo."

    fun link(nombre: String) = "[Abrir $nombre](${Enlaces.ARCHIVO}${Uri.encode(nombre).replace("(", "%28").replace(")", "%29")})"
    private val CON_LINK = Regex(Regex.escape(Enlaces.ARCHIVO) + "([^\\s()<>]+)")

    // ================= Lo que pides =================
    private const val HOLA = "^(?:(?:oye|ultron|por favor|porfa|ahora|ok|si) )*(?:(?:me )?(?:puedes|podrias) )?"
    private const val DA = "(?:(?:me |ya )*(?:da|das|dame|damelo|dar|darme|pasa|pasas|pasame|pasamelo|pasar|pasarme|manda|mandas|mandame|mandamelo|mandar|mandarme|envia|enviame|enviamelo|entrega|entregame|entregamelo|comparte|comparteme|compartelo|" +
        "descarga|descargame|descargalo|baja|bajame|bajalo|quiero|necesito|ocupo|donde esta|donde quedo))"
    private const val TIPO = "(p y|py|python|html|js|javascript|css|json|txt|java|kt|kotlin|sql|csv|svg|xml|php|sh|md)"
    private const val EL = "(?:(?:todo|el|ese|este|mi|tu|en|como|un(?= $TIPO)) )*"
    private const val FIN = "(?: (?:completo|entero|otra vez|de nuevo|por favor|porfa|ultron|ya|aqui))*$"
    private val DAME = Regex("$HOLA$DA $EL(?:(?:archivo|documento|script)(?: completo)?(?: (?:de|del|en|llamado|como|el|un|que hiciste|que me hiciste))*(?: (?:xarchivox|$TIPO|([a-z0-9_-]{2,30})))?|xarchivox|$TIPO)$FIN")
    /** "Dame el código" solo es el último si hay uno. Con más palabras ("dame el código de un juego") es para hacerlo. */
    private val EL_CODIGO = Regex("$HOLA$DA (?:(?:todo|el|ese|este) )+codigo$FIN")
    private val EN_ARCHIVO = Regex("\\b(?:archivo|(?:en|un|el) (?:un )?$TIPO)\\b")
    private val DA_ALGO = Regex("$HOLA$DA .*")
    private val EXTENSION = mapOf("p y" to "py", "python" to "py", "javascript" to "js", "kotlin" to "kt")

    private fun marcado(t: String) = normalizar(Archivos.conMarca(t))
    private class Dame(val nombre: String?, val ext: String?, val palabra: String?)
    private fun pideDame(t: String): Dame? {
        if (t.length > 160 || '\n' in t.trim()) return null
        val n = marcado(t)
        if (n.matches(EL_CODIGO)) return Dame(null, null, null)
        val m = DAME.find(n) ?: return null
        val ext = listOf(2, 3, 5).map { m.groupValues.getOrElse(it) { "" } }.firstOrNull { it.isNotEmpty() }?.let { EXTENSION[it] ?: it }
        return Dame(Archivos.nombreEn(t), ext, m.groupValues.getOrElse(4) { "" }.ifEmpty { null })
    }

    /** ¿Lo que conteste el cerebro va en un archivo? */
    fun pideArchivo(t: String) = Archivos.pideCrear(t) || Archivos.pideAbrir(t)?.hacer == true || (t.length < 600 && marcado(t).let { EN_ARCHIVO.containsMatchIn(it) && (Nvidia.haz(t) || it.matches(DA_ALGO)) })

    /** true = era de archivos y aquí se atiende */
    fun comando(ctx: Context, t: String): Boolean {
        val c = ctx.applicationContext
        if (Archivos.pideGuardar(t)) ultimo()?.let { u -> usuario(t); guardarConVoz(c, t, u); return true }
        pideDame(t)?.let { return dame(c, t, it) }
        val a = Archivos.pideAbrir(t) ?: return false
        if (!Plan.pro) { usuario(t); Comandos.responder("${Plan.ES_PRO} Abrir archivos no viene en GRATIS."); return true }
        abrir(c, t, a)
        return true
    }
    private fun usuario(t: String) = Historial.agregar("user", t, local = true)

    // ================= El último código =================
    private class Codigo(val parte: ChatMedia.Parte, val pedido: String, val nombre: String?)
    private fun codigos(): Sequence<Codigo> {
        val l = Historial.todos()
        return l.indices.reversed().asSequence().filter { l[it].rol == "assistant" && l[it].media.isEmpty() }.mapNotNull { i ->
            val p = ChatMedia.partes(l[i].texto).filter { it.codigo && !Archivos.esComando(it) }.maxByOrNull { it.texto.length } ?: return@mapNotNull null
            Codigo(p, l.take(i).lastOrNull { it.rol == "user" }?.texto ?: "", CON_LINK.find(l[i].texto)?.let { Uri.decode(it.groupValues[1]) })
        }
    }
    private fun ultimo() = codigos().firstOrNull()
    private fun comoSeLlama(u: Codigo) = u.nombre ?: Archivos.sugerido(u.pedido, u.parte.lengua, u.parte.texto)

    // ================= "Dame el archivo" =================
    private fun dame(c: Context, t: String, d: Dame): Boolean {
        val l = codigos().take(12).toList()
        val ext = d.nombre?.substringAfterLast('.') ?: d.ext
        // El del chat: el que se llama así, o el más nuevo de ese tipo
        val deAqui = if (d.nombre != null) l.firstOrNull { comoSeLlama(it).equals(d.nombre, ignoreCase = true) } else l.firstOrNull { ext == null || comoSeLlama(it).endsWith(".$ext", ignoreCase = true) }
        val palabra = d.palabra
        if (deAqui != null && palabra == null) { usuario(t); entregar(c, deAqui.parte, comoSeLlama(deAqui)); return true }
        if (d.nombre == null && l.isEmpty() && palabra == null && ext == null) { usuario(t); Comandos.responder(NO_HAY); return true }
        // "Dame el código" sin nada antes, o uno que quizá está guardado
        Historial.pensando = true
        Skills.hilo.execute {
            val a = try { if (d.nombre != null || palabra != null) Archivos.buscar(c, d.nombre ?: palabra!!) else Archivos.masNuevo(c, ext!!) } catch (e: Exception) { null }
            Skills.main.post {
                Historial.pensando = false
                val u = if (palabra != null) l.firstOrNull { palabra in normalizar(it.pedido) } else deAqui
                when {
                    a != null -> { usuario(t); entregar(c, ChatMedia.Parte(a.codigo, true, a.nombre.substringAfterLast('.', "")), a.nombre) }
                    u != null -> { usuario(t); entregar(c, u.parte, comoSeLlama(u)) }
                    // "Dame el archivo juego.py" y no existe: se hace
                    d.nombre != null -> Cerebro.preguntar(c, t)
                    else -> { usuario(t); Comandos.responder(if (palabra != null) "No tengo un archivo de $palabra. Di: crea un archivo $palabra.py, o: abre mi archivo $palabra, para escogerlo." else NO_HAY) }
                }
            }
        }
        return true
    }

    /** Guarda sin pisar nada: si ya hay otro distinto con ese nombre, queda como juego-2.py. Fuera del hilo principal. null = no se pudo. */
    private fun asegurar(c: Context, nombre: String, codigo: String): String? {
        if (!Galeria.puedeGuardar(c)) return null
        return try {
            val hay = Archivos.repetido(c, nombre) ?: return Archivos.guardar(c, nombre, codigo)
            if (try { Archivos.buscar(c, hay)?.codigo } catch (_: Archivos.NoSePudo) { null } == codigo.replace("\r\n", "\n").trim('\n')) hay
            else Archivos.guardar(c, Archivos.otroNombre(c, nombre), codigo)
        } catch (e: Exception) { Log.e("ULTRON", "Entrega: ${e.javaClass.simpleName}"); null }
    }
    private fun donde(n: String) = "${link(n)}\nEstá completo en Descargas, carpeta ULTRON."

    private fun entregar(c: Context, p: ChatMedia.Parte, nombre: String) {
        Skills.hilo.execute {
            val r = asegurar(c, nombre, p.texto)
            Skills.main.post {
                Historial.agregar("assistant", "```${p.lengua}\n${p.texto}\n```\n${if (r != null) donde(r) else NO_SE_GUARDO}", local = true)
                Rescate.decir(if (r != null) "Listo. ${Archivos.yaQuedo(r)}." else "El código está completo en el chat, pero no se pudo guardar.")
            }
        }
    }

    /** Pediste un archivo y el cerebro ya contestó: se guarda y sale su link */
    fun alContestar(ctx: Context, t: String, r: String) {
        val c = ctx.applicationContext
        val p = ChatMedia.partes(r).filter { it.codigo && !Archivos.esComando(it) }.maxByOrNull { it.texto.length }
        if (p == null || !p.entero) {
            // A medias no se guarda
            Historial.agregar("assistant", if (p == null) r else "$r\n```\nEl código llegó cortado. Di: complétalo.")
            Rescate.decir(if (p == null) "El código está listo." else "El código llegó cortado. Di: complétalo.")
            return
        }
        Skills.hilo.execute {
            val dicho = Archivos.nombreEn(t)
            val n = asegurar(c, dicho ?: Archivos.sugerido(t, p.lengua, p.texto), p.texto)
            Skills.main.post {
                Historial.agregar("assistant", "$r\n\n" + if (n != null) donde(n) else NO_SE_GUARDO)
                Rescate.decir(if (n != null) "Listo. ${Archivos.yaQuedo(n)}." else "El código está listo, pero no se pudo guardar el archivo.")
            }
        }
    }

    // ================= "Guárdalo como juego.py" =================
    private fun guardarConVoz(c: Context, t: String, u: Codigo) {
        if (!Galeria.puedeGuardar(c)) { Comandos.responder("Falta el permiso de almacenamiento. Toca Guardar como archivo."); return }
        val n = Archivos.nombreEn(t) ?: comoSeLlama(u)
        fun ya() = Skills.hilo.execute {
            val r = Archivos.guardar(c, n, u.parte.texto)
            Skills.main.post { if (r != null) guardado(r) else Comandos.responder(Fallas.NO_GUARDO) }
        }
        Skills.hilo.execute { val hay = Archivos.repetido(c, n); Skills.main.post { if (hay == null) ya() else Comandos.preguntar("Ya existe $hay. ¿Lo reemplazo?", "Sin cambios.") { ya() } } }
    }
    private fun guardado(r: String) { Historial.agregar("assistant", "${Archivos.yaQuedo(r)}.\n${link(r)}", local = true); Rescate.decir("${Archivos.yaQuedo(r)}.") }

    // ================= "Abre mi archivo juego.py y arréglalo" =================
    /** Lo que pediste mientras escoges el archivo */
    private var pide: String? = null

    private fun abrir(c: Context, t: String, a: Archivos.Pedido) {
        Historial.pensando = true
        Skills.hilo.execute {
            val r = runCatching { a.nombre?.let { Archivos.buscar(c, it) } }
            Skills.main.post {
                Historial.pensando = false
                val f = r.getOrNull()
                when {
                    f != null -> conArchivo(c, t, f)
                    r.exceptionOrNull() is Archivos.NoSePudo -> { usuario(t); Comandos.responder(r.exceptionOrNull()!!.message!!) }
                    // Android no deja ver los de otras apps: ese lo escoges tú
                    escoger(t) -> if (a.nombre != null) Toast.makeText(c, "No encontré ${a.nombre}. Selecciónalo tú.", Toast.LENGTH_LONG).show()
                    else -> { usuario(t); Comandos.responder(if (a.nombre != null) "No encontré ${a.nombre}. Abre ULTRON y pídelo otra vez para escogerlo." else "Abre ULTRON y pídelo otra vez para escoger el archivo.") }
                }
            }
        }
    }

    private fun conArchivo(c: Context, t: String, a: Archivos.Abierto) {
        if (a.codigo.length > Nvidia.LARGO - 4000) { usuario(t); Comandos.responder("${a.nombre} tiene ${a.codigo.lines().size} líneas y es demasiado largo. Pega aquí solo la parte que falla."); return }
        if (Archivos.pideAbrir(t)?.hacer == true) { Cerebro.preguntar(c, t, Archivos.paraElCerebro(Archivos.pegar(t, a))); return }
        usuario(t)
        val r = "```${a.nombre.substringAfterLast('.', "")}\n${a.codigo}\n```\n¿Qué cambio necesitas en ${a.nombre}?"
        GroqTurbo.recordar(t, r)      // "agrégale un botón" ya sabe a qué
        Historial.agregar("assistant", r)
        Rescate.decir("${a.nombre} abierto. ¿Qué cambio necesitas?")
    }

    /** La pantalla del chat, si la estás viendo */
    var pantalla: Activity? = null

    /** El selector de archivos de Android: ULTRON solo ve el que escoges */
    private fun escoger(t: String): Boolean {
        val a = pantalla ?: return false
        val abre = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download"))
        for (i in listOf(abre, Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"))) try {
            @Suppress("DEPRECATION")
            a.startActivityForResult(i, PEDIR_ARCHIVO)
            pide = t
            return true
        } catch (_: ActivityNotFoundException) { }
        return false
    }

    /** Escogiste un archivo, o null si te saliste sin escoger */
    fun escogido(ctx: Context, u: Uri?) {
        val c = ctx.applicationContext
        val t = pide ?: "Abre mi archivo"
        pide = null
        if (u == null) { usuario(t); Comandos.responder("No se abrió ningún archivo."); return }
        Skills.hilo.execute {
            val r = runCatching { Archivos.leer(c, u) }
            Skills.main.post { r.fold({ conArchivo(c, t, it) }, { usuario(t); Comandos.responder(it.message ?: "No se pudo abrir el archivo. Prueba con otro.") }) }
        }
    }

    // ================= El link azul =================
    /** Tocaste "Abrir juego.py" */
    fun tocar(ctx: Context, nombre: String) {
        val c = ctx.applicationContext
        Skills.hilo.execute {
            val u = Archivos.donde(c, nombre)
            val a = u?.let { try { Archivos.leer(c, it, nombre) } catch (_: Exception) { null } }
            Skills.main.post {
                val act = ctx as? Activity
                if (act == null || act.isFinishing) return@post
                if (u == null || a == null) { Toast.makeText(c, "$nombre ya no está en Descargas.", Toast.LENGTH_LONG).show(); return@post }
                AlertDialog.Builder(act).setTitle(nombre).setItems(arrayOf("Abrir", "Ver el código", "Compartir", "Copiar todo")) { _, i ->
                    when (i) { 0 -> conOtraApp(act, u, a); 1 -> ver(act, a); 2 -> compartir(act, u, a); else -> copiar(act, a) }
                }.setNegativeButton("Cerrar", null).show()
            }
        }
    }

    private fun tipos(nombre: String) = listOfNotNull(android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(nombre.substringAfterLast('.').lowercase()), "text/plain").distinct()

    private fun conOtraApp(a: Activity, u: Uri, x: Archivos.Abierto) {
        // Android 8 y 9 no dejan pasarle a otra app un archivo así: se ve aquí
        if (Build.VERSION.SDK_INT >= 29) for (t in tipos(x.nombre)) try {
            a.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, t).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            return
        } catch (_: ActivityNotFoundException) { }
        ver(a, x)
    }

    private fun ver(a: Activity, x: Archivos.Abierto) {
        val dp = a.resources.displayMetrics.density
        val t = TextView(a).apply { text = x.codigo; textSize = 13f; typeface = android.graphics.Typeface.MONOSPACE; setTextIsSelectable(true); setPadding((16 * dp).toInt(), (8 * dp).toInt(), (16 * dp).toInt(), (8 * dp).toInt()) }
        AlertDialog.Builder(a).setTitle(x.nombre).setView(android.widget.ScrollView(a).apply { addView(t) }).setPositiveButton("Copiar todo") { _, _ -> copiar(a, x) }.setNegativeButton("Cerrar", null).show()
    }

    private fun compartir(a: Activity, u: Uri, x: Archivos.Abierto) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TITLE, x.nombre)
        if (Build.VERSION.SDK_INT >= 29) { i.setType(tipos(x.nombre).first()).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); i.clipData = ClipData.newRawUri(x.nombre, u) }
        else i.putExtra(Intent.EXTRA_TEXT, x.codigo)
        try { a.startActivity(Intent.createChooser(i, "Compartir ${x.nombre}")) } catch (_: ActivityNotFoundException) { Toast.makeText(a, "No hay app para compartirlo.", Toast.LENGTH_LONG).show() }
    }

    private fun copiar(a: Activity, x: Archivos.Abierto) {
        a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(x.nombre, x.codigo))
        Toast.makeText(a, "Copiado completo", Toast.LENGTH_SHORT).show()
    }

    // ================= El botón "Guardar como archivo" =================
    /** "¿Cómo se llama?", con los nombres de siempre a un toque */
    fun guardar(a: Activity, media: ChatMedia, p: ChatMedia.Parte, pedido: String) {
        fun px(x: Int) = (x * a.resources.displayMetrics.density).toInt()
        val campo = EditText(a).apply {
            id = R.id.nombreArchivo; setSingleLine(); textSize = 18f; imeOptions = EditorInfo.IME_ACTION_DONE
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setText(Archivos.sugerido(pedido, p.lengua, p.texto)); setSelection(text.length)
        }
        val fila = LinearLayout(a)
        for (n in listOf("juego.py", "juego.html", "pagina.html")) fila.addView(media.boton(n) { campo.setText(n); campo.setSelection(n.length) }.apply { textSize = 13f; setPadding(0, 0, 0, 0) }, LinearLayout.LayoutParams(0, px(48), 1f))
        val caja = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL; setPadding(px(20), px(8), px(20), 0)
            addView(campo); addView(fila)
            if (!p.entero) addView(media.texto("Importante: el código está incompleto.", "#FFB74D", 14f))
        }
        val d = AlertDialog.Builder(a).setTitle("¿Cómo se llama?").setView(caja).setPositiveButton("Guardar", null).setNegativeButton("Cancelar", null).create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val n = Archivos.limpiar(campo.text.toString(), Archivos.extension(p.lengua, p.texto))
                if (n == null) Toast.makeText(a, "Escribe un nombre.", Toast.LENGTH_SHORT).show() else { d.dismiss(); revisar(a, n, p.texto) }
            }
        }
        d.show()
    }

    /** Lo que ibas a guardar cuando te pidió el permiso (solo Android 8 y 9) */
    private var falta: Pair<String, String>? = null

    /** Si ya tienes uno con ese nombre, te pregunta antes de cambiarlo */
    private fun revisar(a: Activity, n: String, codigo: String) {
        if (!Galeria.puedeGuardar(a)) { falta = n to codigo; a.requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), ChatMedia.PEDIR_ALMACEN); return }
        val c = a.applicationContext
        Skills.hilo.execute {
            val hay = Archivos.repetido(c, n)
            Skills.main.post {
                if (a.isFinishing) return@post
                if (hay == null) escribir(c, n, codigo, false)
                else AlertDialog.Builder(a).setTitle("Ya existe $hay").setItems(arrayOf("Reemplazar", "Guardar como copia", "Cancelar")) { _, i -> if (i < 2) escribir(c, hay, codigo, i == 1) }.show()
            }
        }
    }
    private fun escribir(c: Context, n: String, codigo: String, aparte: Boolean) = Skills.hilo.execute {
        val r = Archivos.guardar(c, if (aparte) Archivos.otroNombre(c, n) else n, codigo)
        Skills.main.post { if (r != null) guardado(r) else Toast.makeText(c, Fallas.NO_GUARDO, Toast.LENGTH_LONG).show() }
    }
    /** Ya contestaste el permiso */
    fun conPermiso(a: Activity) {
        val (n, codigo) = falta ?: return
        falta = null
        if (Galeria.puedeGuardar(a)) revisar(a, n, codigo) else Toast.makeText(a, "Sin ese permiso no se puede guardar.", Toast.LENGTH_LONG).show()
    }
}
