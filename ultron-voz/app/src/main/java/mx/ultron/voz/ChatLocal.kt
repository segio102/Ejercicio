package mx.ultron.voz

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper

/** El chat con el cerebro local. Vive aparte de la pantalla: si te sales, sigue contestando y lo guarda. Hilo principal. */
object ChatLocal {
    private val main = Handler(Looper.getMainLooper())
    var oyente: (() -> Unit)? = null
    /** Lo que lleva escrito, o null si no está contestando */
    var parcial: String? = null
        private set
    /** "Leyendo tu mensaje… 40%", "Escribiendo…" */
    var estado = ""
        private set
    /** Aviso de calor o de poca memoria */
    var aviso = ""
        private set
    private var porCalor = false
    /** La pregunta la hiciste con la voz: la respuesta también se dice */
    private var enVoz = false

    /** La pantalla del chat, para preguntarte cosas de tus archivos */
    interface Pantalla {
        /** Te pregunta el nombre (o usa [nombre]) y lo guarda */
        fun guardar(p: ChatMedia.Parte, pedido: String, nombre: String?)
        /** Para que escojas un archivo que no guardó ULTRON. false = no se pudo. */
        fun escoger(): Boolean
    }
    var pantalla: Pantalla? = null
    /** Está buscando tu archivo */
    private var abriendo = false
    /** Lo que pediste, mientras escoges el archivo */
    private var pide: String? = null

    private fun avisar() { oyente?.invoke() }
    private fun nota(ctx: Context, t: String) = HistorialLocal.agregar(ctx, "assistant", t, local = true)

    /** Abre el chat local. Sin cerebro no deja entrar. */
    fun abrir(ctx: Context, pregunta: String? = null): Int {
        if (!Cerebro7B.instalado(ctx)) return Sistema.NO_ABRIO
        val i = Intent(ctx, ChatLocalActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (pregunta != null) i.putExtra("pregunta", pregunta)
        return Sistema.abrir(ctx, i, "ULTRON CODE", avisar = false)
    }

    /** Al entrar: lo va prendiendo */
    fun entrar(ctx: Context) {
        Cerebro7B.enChat = true
        if (Ajustes.pensando7B && !Cerebro7B.trabajando) {
            Ajustes.pensando7B = false
            nota(ctx, "La última vez, Android cerró ULTRON durante una respuesta. Cierra otras apps antes de preguntar.")
        }
        if (Cerebro7B.trabajando) { avisar(); return }
        if (Cerebro7B.estado != Cerebro7B.Estado.LISTO) { estado = "Iniciando ULTRON CODE…"; aviso = Cerebro7B.pocaMemoria(ctx) ?: "" } else estado = ""
        Cerebro7B.iniciar(ctx) { e -> if (!Cerebro7B.trabajando) { estado = e ?: ""; avisar() } }
        avisar()
    }

    fun salir() { Cerebro7B.enChat = false }

    fun mandar(ctx: Context, t: String) {
        if (parcial != null || abriendo) return
        val c = ctx.applicationContext
        Negocio.comando(c, t)?.let { if (it.isNotEmpty()) decir(c, t, it); return }
        if (Archivos.pideGuardar(t)) {
            val (p, pedido) = ultimoCodigo(c) ?: return decir(c, t, "No hay código para guardar. Pide uno primero.")
            pantalla?.guardar(p, pedido, Archivos.nombreEn(t))
            return
        }
        val a = Archivos.pideAbrir(t)
        if (a != null) buscar(c, t, a) else pensar(c, t, t)
    }

    /** [t] es lo que lee el cerebro, con todo y archivo. [dicho] es lo que tú escribiste. */
    private fun pensar(c: Context, t: String, dicho: String) {
        if (Cerebro7B.muyPesado(dicho, Cerebro7B.activo(c) ?: return)) { HistorialLocal.agregar(c, "user", dicho, local = true); nota(c, Cerebro7B.noAguanta(c)); if (enVoz) Voz.decir(Cerebro7B.noAguanta(c)); enVoz = false; avisar(); return }
        if (Calor.nivel(c) == Calor.Nivel.MUCHO) { HistorialLocal.agregar(c, "user", dicho, local = true); nota(c, Calor.alto(c).replace("Proceso detenido: el", "No disponible: el")); avisar(); return }
        HistorialLocal.agregar(c, "user", t)
        parcial = ""; estado = "Leyendo tu mensaje…"; porCalor = false
        Ajustes.pensando7B = true
        main.postDelayed(termometro, 5000)
        avisar()
        val l = HistorialLocal.paraCerebro(c)
        // Con un archivo abierto, lo de antes estorba: ocupa el espacio para volver a escribirlo completo
        val archivo = l.indexOfLast { it.rol == "user" && Archivos.deArchivo(it.texto) != null }
        Cerebro7B.preguntar(c, l, if (l.size - archivo <= 5) maxOf(archivo, 0) else 0, object : Cerebro7B.Oye {
            override fun leyendo(pct: Int) { if (parcial != null) { estado = "Leyendo tu mensaje… $pct%"; avisar() } }
            override fun escribiendo(texto: String, rapidez: Double) { if (parcial != null) { parcial = texto; estado = "Escribiendo…" + if (rapidez > 0) " %.1f tokens por segundo".format(java.util.Locale.US, rapidez) else ""; avisar() } }
            override fun fin(como: Cerebro7B.Fin, texto: String) = acabo(c, como, texto)
        })
    }

    // ================= Tus archivos =================
    /** Contesta ULTRON, sin gastar el cerebro */
    private fun decir(c: Context, t: String, r: String) { HistorialLocal.agregar(c, "user", t, local = true); nota(c, r); avisar() }

    private fun buscar(c: Context, t: String, a: Archivos.Pedido) {
        abriendo = true; estado = "Abriendo tu archivo…"; avisar()
        Skills.hilo.execute {
            val r = runCatching { a.nombre?.let { Archivos.buscar(c, it) } }
            main.post {
                abriendo = false; estado = ""
                val f = r.getOrNull()
                when {
                    f != null -> conArchivo(c, t, f)
                    r.exceptionOrNull() is Archivos.NoSePudo -> decir(c, t, r.exceptionOrNull()!!.message!!)
                    else -> {      // Android no deja ver los de otras apps: ese lo escoges tú
                        pide = t
                        if (a.nombre != null) android.widget.Toast.makeText(c, "No encontré ${a.nombre}. Selecciónalo tú.", android.widget.Toast.LENGTH_LONG).show()
                        if (pantalla?.escoger() != true) { pide = null; decir(c, t, "No encontré ese archivo.") } else avisar()
                    }
                }
            }
        }
    }

    /** Escogiste un archivo, o null si te saliste sin escoger */
    fun escogido(ctx: Context, u: android.net.Uri?) {
        val c = ctx.applicationContext
        val t = pide ?: "Abre mi archivo"
        pide = null
        if (u == null) { decir(c, t, "No se abrió ningún archivo."); return }
        if (parcial != null) return
        abriendo = true
        Skills.hilo.execute {
            val r = runCatching { Archivos.leer(c, u) }
            main.post { abriendo = false; r.fold({ conArchivo(c, t, it) }, { decir(c, t, it.message ?: "No se pudo abrir el archivo.") }) }
        }
    }

    private fun conArchivo(c: Context, t: String, a: Archivos.Abierto) {
        if (parcial != null) return
        if (!Archivos.cabe(a, t, Cerebro7B.activo(c) ?: return)) { decir(c, t, Archivos.noCabe(a)); return }
        val todo = Archivos.pegar(t, a)
        if (Archivos.pideAbrir(t)?.hacer == true) { pensar(c, todo, t); return }
        HistorialLocal.agregar(c, "user", todo)
        HistorialLocal.agregar(c, "assistant", "${a.nombre} abierto. ¿Qué cambio necesitas?")
        avisar()
    }

    /** El último código que te dio y lo que le habías pedido */
    private fun ultimoCodigo(c: Context): Pair<ChatMedia.Parte, String>? {
        Nvidia.ultimoCodigo(c)?.let { return it }
        val l = HistorialLocal.todos(c)
        for (i in l.indices.reversed()) if (l[i].rol != "user") {
            val p = ChatMedia.partes(l[i].texto).filter { it.codigo }.maxByOrNull { it.texto.length } ?: continue
            return p to (l.take(i).lastOrNull { it.rol == "user" }?.texto ?: "")
        }
        return null
    }

    /** Ya quedó: te avisa en el chat */
    fun guardado(c: Context, nombre: String) { nota(c, Archivos.yaQuedo(nombre) + "."); avisar() }

    /** "Guárdalo como juego.py", con la voz */
    private fun guardarConVoz(ctx: Context, t: String, p: ChatMedia.Parte, pedido: String) {
        val c = ctx.applicationContext
        if (!Galeria.puedeGuardar(c)) { Comandos.responder("Falta el permiso de almacenamiento. Toca Guardar como archivo en ULTRON CODE."); return }
        val n = Archivos.nombreEn(t) ?: Archivos.sugerido(pedido, p.lengua, p.texto)
        fun ya() = Skills.hilo.execute {
            val r = Archivos.guardar(c, n, p.texto)
            main.post { if (r != null) guardado(c, r); Comandos.responder(if (r != null) Archivos.yaQuedo(r) + "." else "No se pudo guardar.") }
        }
        Skills.hilo.execute { val hay = Archivos.repetido(c, n); main.post { if (hay == null) ya() else Comandos.preguntar("Ya existe $hay. ¿Lo reemplazo?", "Sin cambios.") { ya() } } }
    }

    /** No hay otro cerebro para contestar lo que preguntaste con la voz: lo contesta este, y te lo dice */
    fun preguntar(ctx: Context, t: String): Boolean {
        if (!Cerebro7B.instalado(ctx) || parcial != null || abrir(ctx, t) != Sistema.ABIERTA) return false
        enVoz = true
        return true
    }

    /**
     * Una pregunta suelta para ULTRON CODE, sin pasar por su chat (el rescate). Cuida el calor y la RAM igual.
     * Contesta en el hilo principal: lo que dijo, o null y por qué no.
     */
    fun deUna(ctx: Context, t: String, listo: (String?, String?) -> Unit) {
        val c = ctx.applicationContext
        val no = when {
            parcial != null -> "ULTRON CODE está ocupado con otra respuesta"
            Cerebro7B.muyPesado(t, Cerebro7B.activo(c) ?: Qwen.Q7) -> "la tarea supera la capacidad de ULTRON CODE"
            Calor.nivel(c) == Calor.Nivel.MUCHO -> "tu celular está muy caliente para ULTRON CODE"
            else -> null
        }
        if (no != null) { listo(null, no); return }
        parcial = ""; estado = "Respondiendo en el otro chat…"; porCalor = false
        Ajustes.pensando7B = true
        main.postDelayed(termometro, 5000)
        avisar()
        Cerebro7B.preguntar(c, listOf(Mensaje("user", t, false)), oye = object : Cerebro7B.Oye {
            override fun leyendo(pct: Int) { }
            override fun escribiendo(texto: String, rapidez: Double) { }      // esta respuesta sale en el chat de ULTRON, no aquí
            override fun fin(como: Cerebro7B.Fin, texto: String) {
                parcial = null; estado = ""
                Ajustes.pensando7B = false
                main.removeCallbacks(termometro)
                avisar()
                if (texto.isNotEmpty() && (como == Cerebro7B.Fin.ACABO || como == Cerebro7B.Fin.SE_LLENO)) listo(texto, null)
                else listo(null, if (porCalor) "ULTRON CODE se detuvo por temperatura" else if (como == Cerebro7B.Fin.PARADO) "detuviste ULTRON CODE" else "ULTRON CODE falló")
            }
        })
    }

    fun parar() { enVoz = false; Cerebro7B.parar(); estado = "Parando…"; avisar() }

    private fun acabo(c: Context, como: Cerebro7B.Fin, texto: String) {
        parcial = null; estado = ""
        Ajustes.pensando7B = false
        main.removeCallbacks(termometro)
        if (texto.isNotEmpty()) HistorialLocal.agregar(c, "assistant", DisenoKit.completarMensaje(texto))
        if (enVoz && como == Cerebro7B.Fin.ACABO) Voz.decir(if ("```" in texto) "El código está listo." else texto.take(600))
        enVoz = false
        when (como) {
            Cerebro7B.Fin.ACABO -> if (texto.isEmpty()) nota(c, "No se generó respuesta. Reformula la pregunta.")
            Cerebro7B.Fin.SE_LLENO -> nota(c, "La respuesta llegó al límite de espacio. Di \"sigue\" para continuar.")
            Cerebro7B.Fin.PARADO -> if (porCalor) nota(c, Calor.alto(c))
            Cerebro7B.Fin.MUY_LARGO -> nota(c, Cerebro7B.noAguanta(c))
            Cerebro7B.Fin.SIN_RAM -> nota(c, "Proceso detenido: iba a superar ${"%.1f".format(java.util.Locale.US, (Cerebro7B.activo(c) ?: Qwen.Q7).ramMaxima / 1e9).removeSuffix(".0")} GB de RAM. Cierra otras apps y pregunta de nuevo.")
            Cerebro7B.Fin.FALLO -> nota(c, "Ocurrió un error. Cierra otras apps e intenta de nuevo.")
        }
        if (como == Cerebro7B.Fin.ACABO && texto.isNotEmpty()) Skills.avisar(c, "Respuesta de ULTRON lista", texto.take(120))
        avisar()
    }

    /** Mientras piensa, cada 5 segundos ve qué tan caliente está el cel */
    private val termometro = object : Runnable {
        override fun run() {
            val c = Ajustes.ctx
            when (Calor.nivel(c)) {
                Calor.Nivel.MUCHO -> if (!porCalor) { porCalor = true; aviso = Calor.aviso(c); Cerebro7B.parar(); Voz.decir(Calor.aviso(c)) }
                Calor.Nivel.CALIENTE -> { val ya = aviso.contains("calentando"); aviso = Calor.aviso(c); if (!ya) Voz.decir(aviso) }
                Calor.Nivel.BIEN -> if (aviso.contains("calentando")) aviso = ""
            }
            avisar()
            main.postDelayed(this, 5000)
        }
    }

    // ================= Con la voz =================
    private const val YO = "^(?:oye )?(?:ultron )?(?:por favor )?(?:quiero )?"
    private const val QWEN = "(?:qwen|cuen|kwen|quen|qüen)"
    private const val FIN = "(?: (?:por favor|porfa|compa|jefe|ultron|otra vez))*$"
    private val BAJA = Regex("$YO(?:baja|bajar|bajame|descarga|descargar|descargame|instala|instalar) (?:(?:el|tu|mi|al|un) )?(?:cerebro (?:local|$QWEN|7b|siete b)(?: 7b| siete b| $QWEN)*|$QWEN(?: 7b| siete b)?)$FIN")
    // Skill ultron-gama-baja
    private const val BAJAR = "(?:baja|bajar|bajame|descarga|descargar|descargame|instala|instalar|ponme|pon|quiero)"
    private const val USAR = "(?:usa|usar|cambia|cambiate|pasa|pasate|activa|prende)"
    private val LIGERO = Regex("$YO($BAJAR|$USAR) (?:(?:a|al|el|tu|mi|un|de) )*(?:cerebro )?(?:local )?(?:ligero|(?:$QWEN )?(?:tres b|3b|uno punto cinco|1 5b))$FIN")
    private val COMPLETO = Regex("$YO($BAJAR|$USAR) (?:(?:a|al|el|tu|mi|un|de) )*(?:cerebro (?:local )?completo|(?:cerebro )?(?:$QWEN )?(?:7b|siete b))$FIN")
    private val MEDIANO = Regex("$YO($BAJAR|$USAR) (?:(?:a|al|el|tu|mi|un|de) )*(?:cerebro (?:local )?(?:mediano|de en ?medio|del medio)|(?:cerebro )?(?:$QWEN )?(?:3 )?(?:4b|cuatro b))$FIN")
    private val GAMA_BAJA = Regex("$YO(?:(?:activa|prende|pon|ponte|usa|entra) )?(?:(?:el|en|al) )?(?:(?:modo|skill|ultron) )*(?:(?:para|de) )?gama baja$FIN")
    private val NO_GAMA_BAJA = Regex("$YO(?:(?:quita|apaga|desactiva|sal de|salte de|sal del) (?:el )?modo gama baja|(?:(?:activa|prende|pon|ponte en|usa) )?(?:el )?modo gama alta)$FIN")
    private const val CODE = "ultron (?:code|cod|kode|kod|coud|cold)"
    private val BAJA_CODE = Regex("$YO(?:baja|bajar|bajame|descarga|descargar|descargame|instala|instalar) (?:(?:a|al|el) )?$CODE$FIN")
    private val ABRE_CODE = Regex("$YO(?:abre|abrir|usa|usar|pon|ponte|cambia|cambiate|pasa|pasate|entra) (?:(?:a|al|en|el|modo|con) )*$CODE$FIN|^(?:oye )?(?:ultron )?(?:code|kode)$")
    private val A_ULTRON = Regex("$YO(?:usa|cambia a|pasa a|regresa a|vuelve a|regresame a) ultron$")
    private val ABRE = Regex("$YO(?:abre|abrir|usa|usar|pon|ponte|cambia|cambiate|pasa|pasate|entra) (?:(?:a|al|en|el|tu|mi|modo|ultron|con) )*(cerebro local|$QWEN(?: 7b| siete b)?|cerebro $QWEN|ultron local|chat local|local)$FIN")
    private val ONLINE = Regex("$YO(?:usa|usar|cambia|cambiate|pasa|pasate|ponte|pon|regresa) (?:(?:a|al|en|el|modo|cerebro|ultron) )*(?:online|en linea|onlain)$FIN")
    private val CODIGO = Regex("$YO(?:haz|hazme|crea|creame|escribe|escribeme|programa|programame|genera|generame) (?:un |una |el |la )?(?:codigo|script|funcion|programita|macro) .{3,}$")
    private val NO_CODIGO = Regex("\\bcodigo (?:postal|qr|de barras|penal|civil)\\b")

    /** El ligero que ya tengas, o el que le toca a tu RAM */
    private fun elLigero(ctx: Context) = Qwen.values().lastOrNull { it.ligero && it.instalado(ctx) } ?: Qwen.Q15

    /** "Modo gama baja": ve cuánta RAM hay y pone el ligero. Con más de 4 GB pregunta, porque ese cel aguanta uno mejor. */
    private fun modoGamaBaja(ctx: Context) {
        val q = elLigero(ctx)
        if (q.instalado(ctx)) { Cerebro7B.usar(q); Comandos.responder(Cerebro7B.puesto(ctx, q)); return }
        if (Cerebro7B.recomendado(ctx).ligero || bajando(ctx)) { poner(ctx, q, bajarlo = true); return }
        Comandos.preguntar("Tu celular tiene ${Cerebro7B.gb(ctx)} GB y puede usar el ${Cerebro7B.recomendado(ctx).apodo}. ¿Descargo el ligero de todos modos? Pesa ${q.pesa}.", "Sin cambios.") { poner(ctx, q, bajarlo = true) }
    }

    private fun bajando(ctx: Context) = Descarga7B.paso(ctx) in listOf(Descarga7B.Paso.BAJANDO, Descarga7B.Paso.ESPERANDO, Descarga7B.Paso.REVISANDO)

    /** Usa [q], o lo baja si no está. Primero revisa la RAM. */
    private fun poner(ctx: Context, q: Qwen, bajarlo: Boolean) {
        Comandos.responder(when {
            q.instalado(ctx) -> { val era = Cerebro7B.activo(ctx) == q; Cerebro7B.usar(q); if (era) "El cerebro ${q.apodo} ya está en uso." else "Cerebro ${q.apodo} activado." }
            bajando(ctx) && Descarga7B.cual() == q -> "La descarga está en curso: ${Descarga7B.pct(ctx)} por ciento."
            !bajarlo -> Cerebro7B.porQueNo(ctx, q) ?: "El cerebro ${q.apodo} no está instalado. Di: baja el cerebro ${q.apodo}."
            else -> Descarga7B.empezar(ctx, q) ?: ((if (Cerebro7B.gamaBaja(ctx) && q.ligero) Tono.di("Tu celular tiene ${Cerebro7B.gb(ctx)} GB de RAM. El cerebro adecuado es el ligero. ", "Compa, vi que tu cel tiene ${Cerebro7B.gb(ctx)}GB, te bajo el cerebro ligero para que no se trabe. ") else "") +
                (if (Descarga7B.enDatos(ctx)) "La descarga inicia al conectarte a WiFi. Pesa ${q.pesa}." else "Descargando el cerebro ${q.apodo}. Pesa ${q.pesa}."))
        })
    }

    /** true = era de esto */
    fun comando(ctx: Context, c: String, original: String): Boolean {
        if (SinCode.comando(ctx, c, original)) return true
        if (Nvidia.haceArchivo(ctx, original)) return false
        val usuario = { Historial.agregar("user", original, local = true) }
        val hay = Cerebro7B.instalado(ctx)
        val m = ABRE.find(c)
        val pideLigero = LIGERO.find(c); val pideCompleto = COMPLETO.find(c); val pideMediano = MEDIANO.find(c)
        val codigo = if (Archivos.pideGuardar(original) && !NO_CODIGO.containsMatchIn(c)) ultimoCodigo(ctx) else null
        when {
            codigo != null -> { usuario(); guardarConVoz(ctx, original, codigo.first, codigo.second) }
            Archivos.esDeArchivos(original) -> {
                usuario()
                if (abrir(ctx, original) == Sistema.ABIERTA) Comandos.responder(if (Archivos.pideAbrir(original) != null) "Abriendo el archivo en ULTRON CODE." else "Generando el código en ULTRON CODE.")
                else if (!hay) Comandos.responder("${Cerebro7B.PRIMERO}.")
            }
            c.matches(GAMA_BAJA) -> { usuario(); modoGamaBaja(ctx) }
            c.matches(NO_GAMA_BAJA) -> { usuario(); poner(ctx, Qwen.Q7, bajarlo = false) }
            pideLigero != null -> { usuario(); poner(ctx, elLigero(ctx), pideLigero.groupValues[1].matches(Regex(BAJAR))) }
            pideMediano != null -> { usuario(); poner(ctx, Qwen.Q4, pideMediano.groupValues[1].matches(Regex(BAJAR))) }
            pideCompleto != null -> { usuario(); poner(ctx, Qwen.Q7, pideCompleto.groupValues[1].matches(Regex(BAJAR))) }
            c.matches(BAJA) || c.matches(BAJA_CODE) -> {
                usuario()
                if (hay) Comandos.responder("ULTRON CODE ya está instalado. Di: usa ULTRON CODE.")
                else poner(ctx, if (Descarga7B.bajado(ctx) > 0) Descarga7B.cual() else Cerebro7B.recomendado(ctx), bajarlo = true)
            }
            c.matches(ABRE_CODE) -> { usuario(); Comandos.responder(if (abrir(ctx) == Sistema.ABIERTA) "Activado ULTRON CODE. Modo sin internet." else "${Cerebro7B.PRIMERO}.") }
            m != null -> {
                if (hay) { usuario(); if (abrir(ctx) == Sistema.ABIERTA) Comandos.responder("Activado ULTRON CODE. Modo sin internet.") }
                // "Cerebro local" también es el chico, el que contesta por voz: si ese está, es ese
                else if (m.groupValues[1].let { it == "cerebro local" || it == "local" } && (UltronBrainLocal.disponible(ctx) || Ajustes.groqActivo)) return false
                else { usuario(); Comandos.responder("${Cerebro7B.PRIMERO}.") }
            }
            c.matches(ONLINE) || c.matches(A_ULTRON) -> { usuario(); Comandos.responder(Cerebro.usarGroq(ctx)) }
            hay && !Nvidia.oGroq(ctx) && c.matches(CODIGO) && !NO_CODIGO.containsMatchIn(c) -> { usuario(); if (abrir(ctx, original) == Sistema.ABIERTA) Comandos.responder("Generando el código en ULTRON CODE.") }
            else -> return false
        }
        return true
    }
}
