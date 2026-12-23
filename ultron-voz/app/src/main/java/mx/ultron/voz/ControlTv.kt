package mx.ultron.voz

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import org.json.JSONObject
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket

/**
 * CONTROL DE TV: Vios y cualquier Android TV / Google TV, por WiFi, con el protocolo Android TV Remote v2.
 * Sin infrarrojo, sin cuenta y sin internet: todo va del cel a la TV por tu red.
 * Los avisos regresan en el hilo principal. null = salió bien; si no, el texto de qué pasó.
 */
object ControlTv {
    data class Tv(val nombre: String, val ip: String, val mac: String = "", val huella: String = "")

    const val NO_HAY = "No se encontró TV Vios. Verifique que el celular y la TV estén en la misma red WiFi y que la TV esté encendida."
    const val CON_CONTROL = "Encienda la TV con el control físico para el primer emparejamiento."
    const val SIN_TV = "No hay una TV emparejada. Abra Ajustes > TV y toque Buscar TV."
    private const val OTRA_VEZ = "La TV ya no reconoce a ULTRON. Abra Ajustes > TV y empareje de nuevo."
    private const val NO_ENCENDIO = "La TV no respondió por WiFi. Encienda la TV con el control físico."

    // Teclas de Android
    const val ENCENDIDO = 26; const val SUBE_VOL = 24; const val BAJA_VOL = 25; const val SILENCIO = 164
    const val SUBE_CANAL = 166; const val BAJA_CANAL = 167; const val INICIO = 3; const val ATRAS = 4; const val OK = 23
    const val ARRIBA = 19; const val ABAJO = 20; const val IZQUIERDA = 21; const val DERECHA = 22; const val ENTRAR = 66; const val BORRAR = 67
    val APPS = mapOf("YouTube" to "com.google.android.youtube.tv", "Netflix" to "com.netflix.ninja")

    private val main = Handler(Looper.getMainLooper())
    private val hilo = Executors.newSingleThreadExecutor()
    private var puerto = TvRed.PUERTO
    private var puertoCodigo = TvRed.PUERTO_CODIGO
    /** Cuánto se espera a que la TV despierte */
    private var espera = 15_000L

    // ================= La TV guardada =================
    var tv: Tv?
        get() = Ajustes.tv.takeIf { it.isNotEmpty() }?.let { t -> try { JSONObject(t).run { Tv(getString("nombre"), getString("ip"), optString("mac"), optString("huella")) } } catch (_: Exception) { null } }
        private set(t) { Ajustes.tv = if (t == null) "" else JSONObject().put("nombre", t.nombre).put("ip", t.ip).put("mac", t.mac).put("huella", t.huella).toString() }

    fun olvidar() { tv = null; hilo.execute { cerrar() } }

    private var yo: TvIdentidad? = null
    /** La misma siempre: si cambia, la TV pide código otra vez. Se guarda cifrada. */
    private fun identidad(): TvIdentidad = yo ?: run {
        val g = Llaves.de("tv_identidad").split("|")
        val y = if (g.size == 2) try { TvIdentidad.de(Base64.decode(g[0], 0), Base64.decode(g[1], 0)) } catch (_: Exception) { null } else null
        (y ?: TvIdentidad.nueva().also { n ->
            if (!Llaves.secreto("tv_identidad", Base64.encodeToString(n.llave.encoded, Base64.NO_WRAP) + "|" + Base64.encodeToString(n.cert.encoded, Base64.NO_WRAP))) throw IOException("sin almacén")
        }).also { yo = it }
    }

    // ================= Red =================
    private fun wifi(ctx: Context): Network? {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        return cm.allNetworks.firstOrNull { cm.getNetworkCapabilities(it)?.run { hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !hasTransport(NetworkCapabilities.TRANSPORT_VPN) } == true }
    }
    /** Por el WiFi aunque los datos móviles o una VPN sean la red principal */
    private fun conectar(ctx: Context, ip: String, p: Int, ms: Int): Socket {
        val s = wifi(ctx)?.socketFactory?.createSocket() ?: Socket()
        try { s.connect(InetSocketAddress(ip, p), ms); s.soTimeout = 10_000; s.tcpNoDelay = true; return s } catch (e: Exception) { s.close(); throw e }
    }

    // ================= Buscar =================
    private var busqueda = 0
    fun dejarDeBuscar() { busqueda++ }

    /** [una] por cada TV; [fin] al acabar, con cuántas hubo */
    fun buscar(ctx: Context, una: (Tv) -> Unit, fin: (Int) -> Unit) {
        val c = ctx.applicationContext; val v = ++busqueda
        Thread {
            val vistas = LinkedHashSet<String>()
            fun hay(t: Tv) { main.post { if (v == busqueda && vistas.add(t.ip)) una(t) } }
            anunciadas(c, 6000) { hay(it) }
            val listo = CountDownLatch(1); var n = 0
            main.post { n = vistas.size; listo.countDown() }; listo.await()
            if (n == 0 && v == busqueda) recorrer(c) { hay(it) }      // hay módems que no dejan pasar los anuncios
            main.post { if (v == busqueda) fin(vistas.size) }
        }.start()
    }

    /** Las que se anuncian en la red (mDNS). Bloquea [ms]. */
    private fun anunciadas(c: Context, ms: Long, una: (Tv) -> Unit) {
        val nsd = c.getSystemService(NsdManager::class.java) ?: return
        val candado = try { c.getSystemService(WifiManager::class.java)?.createMulticastLock("ultron_tv")?.apply { setReferenceCounted(false); acquire() } } catch (_: Exception) { null }
        val cola = java.util.concurrent.LinkedBlockingQueue<NsdServiceInfo>()
        val oye = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(s: NsdServiceInfo) { cola.add(s) }
            override fun onServiceLost(s: NsdServiceInfo) {}
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, e: Int) { Log.w("ULTRON", "Buscar TV: $e") }
            override fun onStopDiscoveryFailed(t: String, e: Int) {}
        }
        try {
            nsd.discoverServices("_androidtvremote2._tcp", NsdManager.PROTOCOL_DNS_SD, oye)
            val fin = System.currentTimeMillis() + ms
            while (true) {
                val queda = fin - System.currentTimeMillis()
                val s = (if (queda > 0) cola.poll(queda, TimeUnit.MILLISECONDS) else null) ?: break
                // Android resuelve de una en una
                val ya = CountDownLatch(1)
                @Suppress("DEPRECATION")
                nsd.resolveService(s, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(i: NsdServiceInfo, e: Int) { ya.countDown() }
                    override fun onServiceResolved(i: NsdServiceInfo) { (i.host as? Inet4Address)?.hostAddress?.let { una(Tv(i.serviceName, it)) }; ya.countDown() }
                })
                ya.await(3, TimeUnit.SECONDS)
            }
        } catch (e: Exception) { Log.w("ULTRON", "Buscar TV: ${e.javaClass.simpleName}") }
        finally { try { nsd.stopServiceDiscovery(oye) } catch (_: Exception) { }; try { candado?.release() } catch (_: Exception) { } }
    }

    /** Toca el puerto de Android TV en cada equipo de tu red */
    private fun recorrer(c: Context, una: (Tv) -> Unit) {
        val cm = c.getSystemService(ConnectivityManager::class.java)
        val mia = wifi(c)?.let { cm.getLinkProperties(it) }?.linkAddresses?.firstOrNull { it.address is Inet4Address }?.address?.hostAddress ?: return
        val base = mia.substringBeforeLast(".")
        val varios = Executors.newFixedThreadPool(48)
        for (i in 1..254) varios.execute {
            val ip = "$base.$i"
            if (ip != mia) try {
                conectar(c, ip, puertoCodigo, 900).use { s ->
                    val (nombre, mac) = TvRed.candado(s, ip, puertoCodigo, identidadSegura()).use { TvRed.nombreYMac(TvRed.certDe(it)) }
                    una(Tv(nombre.ifEmpty { "Android TV ($ip)" }, ip, mac))
                }
            } catch (_: Exception) { }
        }
        varios.shutdown(); varios.awaitTermination(12, TimeUnit.SECONDS); varios.shutdownNow()
    }
    @Synchronized private fun identidadSegura() = identidad()

    // ================= Emparejar (una sola vez) =================
    private var deCodigo: SSLSocket? = null
    private var laNueva: Tv? = null

    /** null = la TV ya enseña el código */
    fun emparejar(ctx: Context, t: Tv, listo: (String?) -> Unit) = enHilo(listo) {
        cerrarCodigo()
        val c = ctx.applicationContext
        val s = try { TvRed.candado(conectar(c, t.ip, puertoCodigo, 5000), t.ip, puertoCodigo, identidadSegura()) } catch (e: Exception) { nota(e); return@enHilo CON_CONTROL }
        try {
            TvRed.pedirCodigo(s)
            val (_, mac) = TvRed.nombreYMac(TvRed.certDe(s))
            deCodigo = s; laNueva = t.copy(mac = mac.ifEmpty { t.mac }); null
        } catch (e: Exception) { nota(e); s.cerrar(); "La TV no mostró el código. Intente de nuevo." }
    }

    /** null = emparejada y guardada */
    fun codigo(texto: String, listo: (String?) -> Unit) = enHilo(listo) {
        val k = texto.uppercase().filter { it.isLetterOrDigit() }.replace('O', '0').replace('I', '1')
        val s = deCodigo; val t = laNueva
        if (!k.matches(Regex("[0-9A-F]{6}"))) return@enHilo "El código tiene 6 caracteres: números del 0 al 9 y letras de la A a la F."
        if (s == null || t == null) return@enHilo "El código venció. Toque Buscar TV para obtener otro."
        val secreto = TvRed.secreto(identidadSegura().cert, TvRed.certDe(s), k) ?: return@enHilo "El código no coincide. Revise el que muestra la TV."
        try { TvRed.mandarSecreto(s, secreto); cerrar(); tv = t.copy(huella = ""); null }
        catch (e: Exception) { nota(e); "El código venció. Toque Buscar TV para obtener otro." }
        finally { cerrarCodigo() }
    }
    fun cancelarCodigo() = hilo.execute { cerrarCodigo() }
    private fun cerrarCodigo() { deCodigo?.cerrar(); deCodigo = null; laNueva = null }

    // ================= La conexión =================
    private class NoReconoce : IOException()

    private class Linea(val s: SSLSocket) {
        @Volatile var viva = true
        @Volatile var encendida = false
        @Volatile var campoAbierto = false
        @Volatile var ime = 0
        @Volatile var campo = 0
        @Volatile var algo = false
        val lista = CountDownLatch(1)
        fun manda(p: Pb) = synchronized(this) { s.outputStream.write(p.conTamano()); s.outputStream.flush() }

        fun oir() = Thread {
            try {
                s.soTimeout = 20_000                 // la TV saluda cada 5 segundos: si calla, ya no está
                while (viva) entro(Pb.leer(Pb.recibir(s.inputStream)))
            } catch (e: Exception) { nota(e) }
            viva = false; s.cerrar(); lista.countDown(); avisar()
        }.start()

        private fun entro(m: Map<Int, Any>) {
            algo = true
            when {
                1 in m -> manda(Pb().msg(1, Pb().num(1, FUNCIONES and (m.sub(1)?.num(1) ?: 0)).msg(2, Pb().num(3, 1).txt(4, "1").txt(5, "atvremote").txt(6, "1.0.0"))))
                2 in m -> manda(Pb().msg(2, Pb().num(1, FUNCIONES)))
                8 in m -> manda(Pb().msg(9, Pb().num(1, m.sub(8)!!.num(1))))
                20 in m -> { val k = m.sub(20)!!; k.sub(1)?.num(1)?.let { if (it != 0) ime = it }; k.sub(2).let { campoAbierto = it != null; if (it != null) campo = it.num(1) } }
                21 in m -> { val k = m.sub(21)!!; if (ime == 0) ime = k.num(1); if (campo == 0) campo = k.num(2); campoAbierto = true }
                22 in m -> m.sub(22)?.sub(2)?.let { campo = it.num(1); campoAbierto = true }
                40 in m -> { encendida = m.sub(40)!!.num(1) != 0; lista.countDown(); avisar() }
            }
        }
    }
    /** ping, teclas, teclado, encendido, volumen y abrir apps */
    private const val FUNCIONES = 1 or 2 or 4 or 32 or 64 or 512
    @Volatile private var linea: Linea? = null
    private var ultima = 0L

    /** La pantalla del control se repinta con esto */
    var alCambiar: (() -> Unit)? = null
    private fun avisar() { main.post { alCambiar?.invoke() } }
    /** null = sin conexión */
    val encendida: Boolean? get() = linea?.takeIf { it.viva }?.encendida

    private fun abrirLinea(c: Context, t: Tv, ms: Int): Linea {
        val p = conectar(c, t.ip, puerto, ms)
        val s = try { TvRed.candado(p, t.ip, puerto, identidadSegura()) } catch (e: Exception) { p.close(); throw if (e is SSLException) NoReconoce() else e }
        val h = TvRed.huella(TvRed.certDe(s))
        if (t.huella.isNotEmpty() && t.huella != h) { s.cerrar(); throw NoReconoce() }
        val l = Linea(s); l.oir()
        val bien = l.lista.await(6, TimeUnit.SECONDS)
        // Con TLS 1.3 el "no te conozco" llega ya conectado: cierra sin decir nada
        if (!bien || !l.viva) { l.viva = false; s.cerrar(); throw if (!l.algo && bien) NoReconoce() else IOException("sin saludo") }
        if (t.huella.isEmpty() && tv?.ip == t.ip) tv = t.copy(huella = h)
        linea = l; avisar()
        return l
    }

    private fun conectada(c: Context, ms: Int = 4000): Linea {
        linea?.takeIf { it.viva }?.let { return it }
        val t = tv ?: throw IOException("sin TV")
        try { return abrirLinea(c, t, ms) } catch (e: NoReconoce) { throw e } catch (e: Exception) { nota(e) }
        // El módem le pudo cambiar la dirección: se busca por su nombre
        var otra: Tv? = null
        anunciadas(c, 3500) { if (it.nombre == t.nombre && it.ip != t.ip) otra = it }
        val nueva = t.copy(ip = otra?.ip ?: throw IOException("no está"))
        val l = abrirLinea(c, nueva, ms)
        tv = nueva.copy(huella = TvRed.huella(TvRed.certDe(l.s)))
        return l
    }
    private fun cerrar() { linea?.let { it.viva = false; it.s.cerrar() }; linea = null; avisar() }

    /** Deja de estar conectado 2 minutos después de lo último que pediste */
    private val soltar = Runnable { if (alCambiar == null) hilo.execute { cerrar() } }
    fun soltarLuego() { main.removeCallbacks(soltar); main.postDelayed(soltar, 120_000) }

    /** Hace [que] ya conectado */
    private fun con(ctx: Context, listo: (String?) -> Unit, que: (Linea) -> String?) {
        if (tv == null) { listo(SIN_TV); return }
        ultima = android.os.SystemClock.elapsedRealtime(); soltarLuego()
        enHilo(listo) {
            try {
                val l = conectada(ctx.applicationContext)
                try { que(l) } catch (e: IOException) { nota(e); cerrar(); que(conectada(ctx.applicationContext)) }      // se había caído: una vez más
            } catch (_: NoReconoce) { cerrar(); OTRA_VEZ }
            catch (e: Exception) { nota(e); cerrar(); "La TV no responde. Verifique que esté encendida y en la misma red WiFi que el celular." }
        }
    }

    fun conectarse(ctx: Context, listo: (String?) -> Unit) = con(ctx, listo) { null }
    fun tecla(ctx: Context, k: Int, veces: Int = 1, listo: (String?) -> Unit) = con(ctx, listo) { l -> repeat(veces) { if (it > 0) Thread.sleep(80); l.pulsa(k) }; null }
    private fun Linea.pulsa(k: Int) = manda(Pb().msg(10, Pb().num(1, k).num(2, 3)))
    fun app(ctx: Context, paquete: String, listo: (String?) -> Unit) = con(ctx, listo) { it.manda(Pb().msg(90, Pb().txt(1, "market://launch?id=$paquete"))); null }

    /** El texto entra donde esté el cursor en la TV */
    fun escribir(ctx: Context, t: String, listo: (String?) -> Unit) = con(ctx, listo) { l ->
        if (!l.campoAbierto) return@con "Abra primero el campo de búsqueda en la TV y repita el texto."
        l.manda(Pb().msg(21, Pb().num(1, l.ime).num(2, l.campo).msg(3, Pb().num(1, 1).msg(2, Pb().num(1, t.length).num(2, t.length).txt(3, t))))); null
    }

    /** La tecla de encendido es la misma para prender y apagar: primero se ve cómo está. [ya] = ya estaba así. */
    fun encender(ctx: Context, si: Boolean, listo: (String?, Boolean) -> Unit) {
        val t = tv ?: return listo(SIN_TV, false)
        var ya = false
        soltarLuego(); ultima = android.os.SystemClock.elapsedRealtime()
        enHilo({ listo(it, ya) }) {
            val c = ctx.applicationContext
            fun pulsar(l: Linea): String? { if (l.encendida == si) ya = true else l.pulsa(ENCENDIDO); return null }
            try { return@enHilo pulsar(conectada(c)) } catch (_: NoReconoce) { cerrar(); return@enHilo OTRA_VEZ } catch (e: Exception) { nota(e); cerrar() }
            if (!si) return@enHilo "La TV no responde. Es posible que ya esté apagada."
            if (t.mac.isEmpty()) return@enHilo NO_ENCENDIO
            val fin = System.currentTimeMillis() + espera
            while (System.currentTimeMillis() < fin) {
                despertar(c, t.mac)
                try { val l = abrirLinea(c, tv ?: t, 1500); if (!l.encendida) l.pulsa(ENCENDIDO); return@enHilo null }
                catch (_: NoReconoce) { return@enHilo OTRA_VEZ } catch (_: Exception) { Thread.sleep(700) }
            }
            NO_ENCENDIO
        }
    }

    /** Wake-on-LAN: 6 bytes FF y la MAC 16 veces */
    fun paquete(mac: String): ByteArray { val m = mac.split(":").map { it.toInt(16).toByte() }.toByteArray(); return ByteArray(6) { -1 } + ByteArray(96) { m[it % 6] } }
    private fun despertar(c: Context, mac: String) {
        try {
            DatagramSocket().use { s ->
                s.broadcast = true; wifi(c)?.bindSocket(s)
                val b = paquete(mac); val red = tv?.ip?.substringBeforeLast(".")?.plus(".255")
                for (a in listOfNotNull("255.255.255.255", red)) try { s.send(DatagramPacket(b, b.size, InetAddress.getByName(a), 9)) } catch (_: Exception) { }
            }
        } catch (e: Exception) { nota(e) }
    }

    private fun enHilo(listo: (String?) -> Unit, que: () -> String?) = hilo.execute {
        val r = try { que() } catch (e: Exception) { nota(e); "No se pudo completar la acción en la TV." }
        main.post { listo(r) }
    }
    private fun nota(e: Exception) { Log.w("ULTRON", "TV: ${e.javaClass.simpleName}") }
    private fun Socket.cerrar() { try { close() } catch (_: Exception) { } }

    // ================= Lo que dices =================
    private const val LA_TV = "(?:la |mi )?(?:tv|t v|tele|teve|tivi|television|televisor|pantalla vios|vios)"
    private const val EN_TV = "(?: (?:de|a|en) (?:$LA_TV|el televisor))"
    private const val VEZ = "(?: (?:a |en )?(\\d{1,2})(?: veces| puntos| niveles)?)?"
    private const val DALE = "(?:(?:ve |ir |regresa |presiona |pulsa |dale )?(?:a |al |el |la |para |hacia |boton (?:de )?)?)"
    private val PRENDE = Regex("^(?:enciende|encender|prende|prender|enciendeme|prendeme) $LA_TV$")
    private val APAGA = Regex("^(?:apaga|apagar|apagame) $LA_TV$")
    private val VOL = Regex("^(sube|subele|subir|aumenta|baja|bajale|bajar|reduce) (?:el |al )?(?:volumen|sonido)$EN_TV?$VEZ$EN_TV?$")
    private val MUDO = Regex("^(?:silencio|silencia|silenciar|mute|pon en silencio|quita el silencio|quitale el silencio|quita el sonido|quitale el sonido)(?: $LA_TV|$EN_TV)?$")
    private val CANAL = Regex("^(sube|subele|siguiente|baja|bajale|anterior) (?:el |de |al )?canal$EN_TV?$|^canal (siguiente|anterior|arriba|abajo)$EN_TV?$|^cambia (?:de |el )?canal$EN_TV?$")
    private val MUEVE = Regex("^$DALE(?:flecha (?:a la |hacia |para |de |de la )?)?(inicio|home|menu principal|atras|ok|okey|okay|aceptar|seleccionar|enter|arriba|abajo|izquierda|derecha)($EN_TV)?$")
    private val APP = Regex("^(?:abre|abreme|abrir|pon|ponme|inicia|lanza) (?:la app de |el |la )?(youtube|you tube|yutub|netflix|netflis|net flix)$EN_TV$")
    private val CONTROL = Regex("^(?:abre |abreme |muestra |muestrame |abrir )?(?:el )?control(?: remoto)?$EN_TV$|^(?:abre|abreme) el control remoto$")
    private val BUSCA = Regex("^(?:busca|buscar|empareja|conecta|vincula)(?: a)? $LA_TV$")
    private val ESCRIBE = Regex("^(?:.{0,12}?\\bultron\\b[,:]?\\s+)?(?:por favor\\s+)?(?:escribe|escribir|busca)\\s+en\\s+(?:la\\s+|mi\\s+)?(?:tv|t\\.\\s?v\\.?|tele|tel[eé]visi[oó]n|televisor)\\b\\s*[:,]?\\s*(.+)$", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val ESCRIBE_2 = Regex("^(?:.{0,12}?\\bultron\\b[,:]?\\s+)?(?:escribe|escribir)\\s+(.+?)\\s+en\\s+(?:la\\s+|mi\\s+)?(?:tv|tele|televisi[oó]n|televisor)\\.?$", RegexOption.IGNORE_CASE)

    /** Un minuto después de lo último, "atrás" u "ok" solos siguen siendo para la TV */
    private fun enEso() = alCambiar != null || ultima > 0 && android.os.SystemClock.elapsedRealtime() - ultima < 60_000

    /** null = no era de esto. [c] sin acentos; [original] para el texto que se escribe. */
    fun comando(ctx: Context, c: String, original: String): (() -> Unit)? {
        val di = { t: String -> Comandos.responder(t) }
        fun tras(bien: String): (String?) -> Unit = { di(it ?: bien) }
        val si = tv != null
        fun solo(que: () -> Unit): () -> Unit = if (si) que else ({ di(SIN_TV) })
        if (c.matches(PRENDE)) return solo { encender(ctx, true) { e, ya -> di(e ?: if (ya) "La TV ya está encendida." else "Encendiendo la TV.") } }
        if (c.matches(APAGA)) return solo { encender(ctx, false) { e, ya -> di(e ?: if (ya) "La TV ya está apagada." else "Apagando la TV.") } }
        val dijoTv = Regex("$EN_TV\\b").containsMatchIn(c) || Regex("\\b$LA_TV$").containsMatchIn(c)
        VOL.find(c)?.let { m ->
            if (!si && !dijoTv) return null
            val sube = m.groupValues[1].let { it.startsWith("sub") || it == "aumenta" }
            return solo { tecla(ctx, if (sube) SUBE_VOL else BAJA_VOL, (m.groupValues[2].toIntOrNull() ?: 1).coerceIn(1, 30), tras(if (sube) "Volumen de la TV aumentado." else "Volumen de la TV reducido.")) }
        }
        if (c == "silencio" && Voz.hablando) return null          // calla a ULTRON, no a la TV
        if (c.matches(MUDO)) return if (si || dijoTv) solo { tecla(ctx, SILENCIO, listo = tras("Listo.")) } else null
        CANAL.find(c)?.let { m ->
            if (!si && !dijoTv) return null
            val baja = (m.groupValues[1] + m.groupValues[2]).let { it.startsWith("baj") || it == "anterior" || it == "abajo" }
            return solo { tecla(ctx, if (baja) BAJA_CANAL else SUBE_CANAL, listo = tras(if (baja) "Canal anterior." else "Canal siguiente.")) }
        }
        APP.find(c)?.let { m ->
            val n = if (m.groupValues[1].startsWith("n")) "Netflix" else "YouTube"
            return solo { app(ctx, APPS.getValue(n), tras("Abriendo $n en la TV.")) }
        }
        (ESCRIBE.find(original.trim()) ?: ESCRIBE_2.find(original.trim()))?.let { m -> val t = m.groupValues[1].trim(); return solo { escribir(ctx, t, tras("Texto enviado a la TV.")) } }
        if (c.matches(CONTROL) || c.matches(BUSCA)) return {
            val i = Intent(ctx, TvActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("buscar", c.matches(BUSCA) || !si)
            if (Sistema.abrir(ctx, i, "Control de TV") == Sistema.ABIERTA) di(if (si && !c.matches(BUSCA)) "Control de TV abierto." else "Buscando TV en la red WiFi.")
        }
        MUEVE.find(c)?.let { m ->
            val q = m.groupValues[1]; val claro = m.groupValues[2].isNotEmpty() || "flecha" in c || q in listOf("inicio", "izquierda", "derecha")
            if (m.groupValues[2].isEmpty() && (!si || !claro && !enEso())) return null
            val (k, t) = when (q) {
                "inicio", "home", "menu principal" -> INICIO to "Inicio de la TV."
                "atras" -> ATRAS to "Atrás."; "arriba" -> ARRIBA to "Arriba."; "abajo" -> ABAJO to "Abajo."
                "izquierda" -> IZQUIERDA to "Izquierda."; "derecha" -> DERECHA to "Derecha."; else -> OK to "OK."
            }
            return solo { tecla(ctx, k, listo = tras(t)) }
        }
        return null
    }
}
