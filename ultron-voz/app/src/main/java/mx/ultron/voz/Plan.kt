package mx.ultron.voz

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.util.Base64
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * GRATIS y PRO (skill ultron-models). Solo hay dos planes.
 * GRATIS: 10 preguntas, 100 comandos y 5 audios al día, con anuncios, espera de 6 segundos, sin código, internet en vivo, fotos ni memoria. Los 3 cerebros Normales del cel, sí.
 * PRO: todo ilimitado, sin anuncios y al instante. Es gratis para quien mete SU key de Gemini o de Groq y sirve (skill ultron-pro-por-key).
 * El código de PRO está dormido: solo cuenta con COBRAR_PRO. Aquí solo está su huella, nunca el código.
 * El silencio, las llamadas y el Anti-Robo no cuentan ni se frenan.
 */
object Plan {
    const val PREGUNTAS = 10
    const val COMANDOS = 100
    const val AUDIOS = 5
    const val EXTRAS = 2
    private const val CADA = 5
    /** Apagado: no se cobra nada. Se prende hasta que Sergio ponga la IA para todos. */
    const val COBRAR_PRO = false
    private const val O_METE = "o mete tu key de Gemini o de Groq y te damos PRO gratis."
    const val MENSAJE_KEY = "Mete tu key de Gemini o de Groq y te damos PRO gratis, porque la key la pones tú"
    const val SE_REVISA = "Se revisa cuando haya internet"
    /** Solo se enseña con COBRAR_PRO */
    const val PRECIO = "$49 al mes"
    const val ES_PRO = "Eso es PRO, we."
    const val PENSANDO = "ULTRON está pensando..."
    /** Los 5 a 8 segundos de GRATIS. Se cambia en las pruebas. */
    @JvmField var retraso = 6000L

    private const val SAL = "irSsywGomfw+0Y1yut2LEA=="
    private const val HUELLA = "JZzbJp2xQIvD+Z7UJij9rfqHbYZSZ+3cOBr/3s5koCQ="
    private const val VUELTAS = 310_000
    /** Donde se guarda, cifrado, para enseñárselo al servidor PRO */
    const val LLAVE = "plan_pro"

    private fun p() = Ajustes.ctx.getSharedPreferences("plan", Context.MODE_PRIVATE)

    // ================= PRO =================
    /** Dormido mientras no se cobre: quien lo tenía puesto usa su key. No se le borra. */
    val conCodigo: Boolean get() = COBRAR_PRO && p().getBoolean("pro", false)
    val pro: Boolean get() = conCodigo || porKey
    val nombre get() = if (pro) "PRO" else "GRATIS"

    private fun limpio(c: String) = c.lowercase(Locale.ROOT).filter { it in 'a'..'z' || it in '0'..'9' }
    private fun esEl(c: String): Boolean {
        val k = limpio(c)
        if (k.length !in 8..40 || k.none { it.isDigit() } || k.none { it.isLetter() }) return false
        val h = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(k.toCharArray(), Base64.decode(SAL, Base64.NO_WRAP), VUELTAS, 256)).encoded
        return MessageDigest.isEqual(h, Base64.decode(HUELLA, Base64.NO_WRAP))
    }
    /** true = ya eres PRO. Tarda medio segundo a propósito: así no se puede adivinar probando. */
    fun activar(codigo: String): Boolean {
        if (!COBRAR_PRO || !esEl(codigo)) return false
        p().edit().putBoolean("pro", true).commit()
        Llaves.guardar(LLAVE, "codigo-pro:" + limpio(codigo))
        Skills.main.post { Historial.repintar() }
        return true
    }

    // ================= PRO por tu key de Gemini o de Groq =================
    // Se guarda la huella de la key que ya sirvió, nunca la key. Si la guardada es otra o ya no está, no hay PRO.
    // La huella va cifrada junto a las keys (Llaves), con la llave de este cel: copiarla o escribirla a mano en los archivos no da PRO.
    const val VALIDADA = "plan_validada"
    const val VALIDADA_GROQ = "plan_validada_groq"
    private const val NINGUNA = "ninguna-validada"
    private class Vista(val key: String, val huella: String, val es: Boolean)
    private class Revision(val key: String, val sirve: Boolean, val hora: Long)
    /** Cada key que da PRO va por su lado, con su huella y su revisión: lo que pase con una no toca a la otra */
    private class DaPro(val nombre: String, val id: String, val sal: String, val key: () -> String, val valida: () -> Boolean?) {
        @Volatile var vista: Vista? = null
        @Volatile var ultima: Revision? = null
        @Volatile var revisando = ""
        val candado = Any()
        /** ¿La key guardada ahorita es la que ya se validó? Se pregunta a cada rato: la huella solo se saca una vez. */
        val vale: Boolean get() {
            val k = key()
            if (k.isEmpty()) return false
            val h = Llaves.de(id).ifEmpty { if (id == VALIDADA) mudar(k) else NINGUNA }
            vista?.let { if (it.key == k && it.huella == h) return it.es }
            return (huella(k, sal) == h).also { vista = Vista(k, h, it) }
        }
        val mala: Boolean get() = ultima.let { it != null && !it.sirve && it.key == key() }
        val porRevisar: Boolean get() = !conCodigo && key().isNotEmpty() && !vale && !mala
    }
    private val GEMINI = DaPro("Gemini", VALIDADA, "ultron", { Llaves.de(Gemini.ID) }, { Gemini.valida() })
    private val GROQ = DaPro("Groq", VALIDADA_GROQ, "ultron-groq", { GroqTurbo.key }, { GroqTurbo.valida() })
    private val DAN = listOf(GEMINI, GROQ)
    /** Dos keys a la vez: "PRO activado" se dice una sola vez */
    private val apunta = Any()
    /** La pantalla del plan y la tarjeta KEYS se vuelven a pintar */
    @JvmField var alCambiar: (() -> Unit)? = null
    @JvmField var alCambiarKeys: (() -> Unit)? = null

    /** Con una que sirva basta */
    val porKey: Boolean get() = DAN.any { it.vale }
    /** "Gemini", "Groq" o "Gemini y de Groq": las que te dan PRO */
    val conCuales: String get() = DAN.filter { it.vale }.joinToString(" y de ") { it.nombre }
    fun daPro(nombre: String) = DAN.any { it.nombre == nombre }
    /** Lo que dice abajo de esa key en Ajustes. "" = nada */
    fun estado(nombre: String): String {
        val f = DAN.firstOrNull { it.nombre == nombre }
        return when {
            f == null || conCodigo -> ""
            f.key().isEmpty() -> if (porKey) "" else MENSAJE_KEY
            f.vale -> "PRO activado"
            f.mala -> "Esa key no sirve"
            else -> SE_REVISA
        }
    }
    /** Las que tienes guardadas y todavía no dan PRO, con su porqué */
    fun pendientes(): List<String> = DAN.filter { it.key().isNotEmpty() && !it.vale }
        .map { if (it.mala) "Tu key de ${it.nombre} no sirve. Pega otra en Ajustes." else "Ya tienes guardada tu key de ${it.nombre}. $SE_REVISA." }

    private fun huella(k: String, sal: String = "ultron") = Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest("$sal|$k".toByteArray()), Base64.NO_WRAP)
    /** En la 7.6 la huella de Gemini iba sin cifrar. Se pasa una sola vez y ya eres PRO sin revisar otra vez; después, esos archivos ya no cuentan. */
    private fun mudar(k: String): String = synchronized(Llaves) {
        Llaves.de(VALIDADA).ifEmpty {
            val sal = p().getString("key_sal", null)
            (if (sal != null && p().getString("key_huella", null) == huella(k, sal)) huella(k) else NINGUNA).also { validada(VALIDADA, it) }
        }
    }
    private fun validada(id: String, h: String) { if (Llaves.aparte(id, h) && id == VALIDADA) p().edit().remove("key_huella").remove("key_sal").commit() }
    /** Hay una key y todavía no se sabe si sirve */
    val porRevisar: Boolean get() = DAN.any { it.porRevisar }

    /** Le pregunta a Google, o a Groq. Fuera del hilo principal. true = PRO, false = no sirve, null = no se pudo saber. */
    fun revisaKey(): Boolean? = revisa(GEMINI)
    fun revisaGroq(): Boolean? = revisa(GROQ)
    private fun revisa(f: DaPro): Boolean? { synchronized(f.candado) {
        val k = f.key()
        if (k.isEmpty()) return null
        // Se acaba de revisar esa misma
        f.ultima?.let { if (it.key == k && it.sirve == f.vale && android.os.SystemClock.elapsedRealtime() - it.hora < 15_000) return it.sirve }
        val r = f.valida() ?: return null
        if (f.key() != k) return null      // la cambiaste mientras tanto
        synchronized(apunta) {
            val era = pro
            validada(f.id, if (r) huella(k, f.sal) else NINGUNA)
            f.ultima = Revision(k, r, android.os.SystemClock.elapsedRealtime())
            if (!era && pro) di("PRO activado: tu key de ${f.nombre} sirve.")
        }
        cambio()
        return r
    } }

    /** Al abrir: la key que ya tenías (de otra versión, o puesta sin internet) se revisa sola. Si ya sirvió, no hace nada. Se puede llamar cuando sea. */
    fun revisarKey(ctx: Context) { for (f in DAN) if (f.porRevisar) revisarla(ctx, f) }
    private fun revisarla(ctx: Context, f: DaPro) {
        val k = f.key()
        if (f.revisando == k) return
        f.revisando = k
        Skills.hilo.execute {
            try { if (hayInternet(ctx)) revisa(f) } finally { if (f.revisando == k) f.revisando = "" }
            if (f.porRevisar) vigilar()
        }
    }

    /** No había internet: en cuanto regrese, se revisa. Una vez por minuto y máximo 5; luego, hasta que vuelvas a abrir. */
    private var vigia: android.net.ConnectivityManager.NetworkCallback? = null
    private var intento = 0L
    private var van = 0
    @Synchronized private fun vigilar() {
        if (vigia != null) return
        intento = 0; van = 0
        val v = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(red: android.net.Network, c: android.net.NetworkCapabilities) {
                if (!porRevisar || van >= 5) { yaNoVigiles(); return }
                val ya = android.os.SystemClock.elapsedRealtime()
                if (!c.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) || intento > 0 && ya - intento < 60_000) return
                intento = ya; van++
                revisarKey(Ajustes.ctx)
            }
        }
        try { redes().registerDefaultNetworkCallback(v); vigia = v } catch (_: Exception) { }
    }
    @Synchronized private fun yaNoVigiles() { vigia?.let { try { redes().unregisterNetworkCallback(it) } catch (_: Exception) { } }; vigia = null }
    private fun redes() = Ajustes.ctx.getSystemService(android.net.ConnectivityManager::class.java)

    /** Las de Gemini las llama Llaves; las de Groq, GroqTurbo. Aquí no se borra nada más: ni avance, ni cerebros, ni módulos. */
    internal fun keyPuesta() { synchronized(Llaves) { if (Llaves.de(VALIDADA).isEmpty()) validada(VALIDADA, NINGUNA) }; puesta(GEMINI) }
    internal fun keyQuitada() { quitada(GEMINI) }
    internal fun groqPuesta() { puesta(GROQ) }
    internal fun groqQuitada() { quitada(GROQ) }
    private fun puesta(f: DaPro) { f.vale; cambio(); Skills.main.post { revisarKey(Ajustes.ctx) } }      // f.vale: deja apuntado en vista si esta ya valía
    private fun quitada(f: DaPro) {
        val h = Llaves.de(f.id)
        val daba = f.vista?.es ?: (h.isNotEmpty() && h != NINGUNA)
        if (h.isNotEmpty()) validada(f.id, NINGUNA) else if (f === GEMINI) p().edit().remove("key_huella").remove("key_sal").commit()
        f.vista = null; f.ultima = null
        if (daba && !pro) di("Quitaste tu key de ${f.nombre}: volviste a GRATIS. No se borró nada.")
        cambio()
    }
    private fun di(t: String) { Skills.main.post { if (Sistema.appVisible) android.widget.Toast.makeText(Ajustes.ctx, t, android.widget.Toast.LENGTH_LONG).show() } }
    private fun cambio() { Skills.main.post { Historial.repintar(); alCambiar?.invoke(); alCambiarKeys?.invoke() } }

    fun codigoParaServidor() = Llaves.de(LLAVE).removePrefix("codigo-pro:")

    // ================= Lo de hoy =================
    private fun hoy() = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    private fun n(k: String): Int { if (p().getString("dia", "") != hoy()) p().edit().putString("dia", hoy()).remove("preguntas").remove("comandos").remove("audios").remove("extras").apply(); return p().getInt(k, 0) }
    private fun mas(k: String) { val x = n(k) + 1; p().edit().putInt(k, x).apply() }
    val preguntas get() = n("preguntas")
    val comandos get() = n("comandos")
    val audios get() = n("audios")
    val extras get() = n("extras")
    val quedan get() = (PREGUNTAS + extras - preguntas).coerceAtLeast(0)

    /** Contestó el cerebro rentado. El del cel no gasta preguntas. */
    fun contesto() {
        if (pro) return
        mas("preguntas")
        val van = p().getInt("para_anuncio", 0) + 1
        p().edit().putInt("para_anuncio", van).apply()
    }
    /** null = se puede. Si no, por qué. */
    fun freno(q: Cerebro.Pide): String? = when {
        q == Cerebro.Pide.BUSCAR && !Modulos.vivo -> if (pro) Modulos.FALTA_VIVO else "$ES_PRO Buscar en internet en vivo no viene en GRATIS."
        pro -> null
        q == Cerebro.Pide.CODIGO -> "$ES_PRO El código no viene en GRATIS."
        else -> null
    }
    val sinPreguntas get() = !pro && quedan == 0
    fun yaNoHay() = if (extras < EXTRAS) "Ya usaste tus preguntas de hoy. Ve un anuncio y te doy una más, $O_METE" else "Ya usaste tus preguntas de hoy. Mañana tienes $PREGUNTAS más, $O_METE"

    /** Lo que nunca se frena: callarlo, llamar, apagar una alarma, el Anti-Robo y tu plan */
    private val LIBRE = Regex("^(?:(?:oye|ultron|por favor) )*(?:callate|silencio|calla|para|parale|alto|basta|detente|ya no hables|deja de (?:hablar|sonar|escuchar)|duermete|apagate|apaga te|desactivate|" +
        "llama|llamar|llamale|marca|marcar|marcale|haz(?:me)? una llamada|cuelga|contesta|apaga|apagala|quita la alarma|bloquea|desbloquea|" +
        "(?:(?:activa|activar|prende|prender|enciende|pon|configura|configurar|configurame|desactiva|desactivar|quita) (?:el |mi )?)?anti ?rr?obo|" +
        "mi plan|plan|codigo|activa(?:r|me)? pro|quiero (?:ser )?pro|cuantas preguntas)\\b.*")
    /** Cuenta un comando: botón, voz, buscar. false = ya se acabaron los de hoy. */
    fun comando(c: String = ""): Boolean {
        if (pro || c.matches(LIBRE)) return true
        if (comandos >= COMANDOS) return false
        mas("comandos")
        return true
    }
    const val SIN_COMANDOS = "Ya usaste tus 100 comandos de hoy. Mañana tienes otros 100, $O_METE"

    /** ¿Lo dice con la voz de Fish? Al sexto audio del día sigue la voz del celular. */
    val hayAudio get() = pro || audios < AUDIOS
    fun audio() { if (!pro) mas("audios") }

    // ================= Anuncios (los propios, mientras no haya cuenta de AdMob) =================
    private var abierto = false
    private var espero = false
    private var viendo = false
    /** 1 al abrir */
    fun alAbrir(a: Activity) {
        // Tu key se está revisando: a lo mejor ya eres PRO, así que esta vez no hay anuncio
        if (porRevisar) { revisarKey(a); if (!espero && hayInternet(a)) { espero = true; return } }
        if (abierto || pro || !Ajustes.manualVisto || !Ajustes.modulosVistos || Ajustes.bloqueado) return
        abierto = true; anuncio(a, false)
    }
    /** 1 cada 5 preguntas, cuando ya acabó de hablar */
    fun tocaAnuncio(a: Activity) {
        if (pro || p().getInt("para_anuncio", 0) < CADA || Historial.pensando || Voz.hablando || !Sistema.appVisible) return
        p().edit().putInt("para_anuncio", 0).apply()
        anuncio(a, false)
    }
    fun anuncio(a: Activity, premio: Boolean) { if (!viendo) a.startActivity(Intent(a, AnuncioActivity::class.java).putExtra("premio", premio)) }
    internal fun viendo(si: Boolean) { viendo = si }
    /** Viste uno completo: una pregunta más, hasta 2 al día */
    fun premio(): Boolean { if (pro || extras >= EXTRAS) return false; mas("extras"); Servidor.anuncio(); return true }

    // ================= Por voz o escrito =================
    private val VER = Regex("^(?:(?:oye|ultron|por favor) )*(?:(?:abre|muestra|muestrame|ver|cual es|que es) )?(?:(?:mi|el|tu) )?plan(?: pro| gratis)?$|^(?:(?:oye|ultron) )*(?:quiero (?:ser )?pro|pasame a pro|gratis o pro|que es pro|codigo pro)$|^(?:(?:oye|ultron) )*activa(?:r|me)? (?:(?:el|mi|plan|modo) )*pro\\b.{0,30}$")
    private val CUANTAS = Regex("^(?:(?:oye|ultron) )*(?:cuantas (?:preguntas|comandos|audios)|cuantos (?:comandos|audios)|que) (?:me quedan|tengo|llevo)(?: hoy)?$")
    const val LISTO_PRO = "Listo, ya eres PRO. Todo ilimitado."
    /** null = no era de esto */
    fun orden(ctx: Context, c: String): String? {
        if (c.matches(VER)) { abrir(ctx); return if (pro) "Tienes PRO: todo ilimitado." else "Tienes GRATIS. Mete tu key de Gemini o de Groq y te damos PRO gratis." }
        if (c.matches(CUANTAS)) return if (pro) "Tienes PRO: ilimitado." else "Hoy te quedan $quedan preguntas, ${(COMANDOS - comandos).coerceAtLeast(0)} comandos y ${(AUDIOS - audios).coerceAtLeast(0)} audios."
        return null
    }

    // ================= El código, dicho o escrito en el chat =================
    private val DICE = Regex("\\bcodigo (?:(?:de|del|para|plan|ser|el) )*pro\\b|\\bactiva(?:r|me|lo)? (?:(?:el|mi|plan|modo|ultron) )*pro\\b|\\b(?:mi|el|este) codigo es\\b")
    /** "Código" y luego unas palabras: puede ser el tuyo, o tu código postal */
    private val TAL_VEZ = Regex("^(?:(?:oye|ultron) )*(?:mi |el )?codigo(?= \\S+(?: \\S+){0,2}$)")
    private val SOBRA = setOf("es", "con", "el", "la", "mi", "y", "de", "oye", "ultron", "por", "favor", "porfa")
    /** ¿Está dando el código de PRO? "Hazme un código" es otra cosa. */
    private fun loDa(c: String, t: String) = DICE.containsMatchIn(c) && !Nvidia.haz(t)
    private fun puedeSer(k: String) = k.length in 8..40 && k.count { it.isDigit() } > 1 && k.count { it.isLetter() } > 2

    /** Lo que en esa frase podría ser el código: una palabra, o varias si lo dictaste. Vacío = nada. */
    private fun posibles(c: String, t: String): List<String> {
        val r = LinkedHashSet<String>()
        val palabras = t.split(Regex("\\s+")).filter { "/" !in it && "@" !in it }.map { limpio(it) }.filter { it.isNotEmpty() }
        palabras.filterTo(r) { puedeSer(it) }
        val cola = ((DICE.find(c) ?: TAL_VEZ.find(c))?.takeIf { !Nvidia.haz(t) }?.let { limpias(c.substring(it.range.last + 1)) } ?: palabras.takeIf { it.size <= 3 }.orEmpty()).filter { it !in SOBRA }
        for (n in listOf(cola.size, 2, 3)) if (n in 2..cola.size) cola.take(n).joinToString("").let { if (puedeSer(it)) r.add(it) }
        return r.take(5)
    }
    private fun limpias(c: String) = c.split(" ").map { limpio(it) }.filter { it.isNotEmpty() }

    private val KEY_GEMINI = Regex("(?<![\\w-])(?:AIza|AQ\\.)[\\w.-]{29,}[\\w-]")
    /**
     * Revisa si ahí viene el código. Lo hace en otro hilo, porque la huella tarda a propósito. false = no hay nada que revisar.
     * El código nunca queda escrito en el chat ni se le manda a ningún cerebro. [sigue] = no era el código, era otra cosa.
     */
    fun revisar(c: String, t: String, sigue: () -> Unit): Boolean {
        // Pegaste tu key de Gemini en el chat: queda tapada y no se le manda a ningún cerebro. Solo se guarda si venía sola y no tenías otra.
        KEY_GEMINI.find(t)?.let {
            val resto = t.replace(KEY_GEMINI, " ").trim()
            Historial.agregar("user", Llaves.tapar(t), local = true)
            Comandos.responder(when {
                "nvapi-" in t || resto.split(Regex("\\s+")).size > 8 || Nvidia.haz(resto) -> "Tu mensaje trae una key y no se la paso a ninguna IA. Quítala y mándalo otra vez."
                it.value == Llaves.de(Gemini.ID) -> if (GEMINI.vale) "Esa key ya está guardada y tienes PRO." else { revisarKey(Ajustes.ctx); "Esa key ya está guardada. La estoy revisando." }
                Gemini.hay -> "Ya tienes una key de Gemini. Para cambiarla, pégala en Ajustes, en KEYS."
                else -> Llaves.guardar(Gemini.ID, it.value) ?: run { Llaves.olvidaCopia(Ajustes.ctx, it.value); "Listo. Guardé tu key de Gemini." + if (pro) "" else " Si sirve, te doy PRO." }
            })
            return true
        }
        // La de otro servicio: tampoco se queda escrita ni se le manda a nadie
        if (Llaves.OTRAS.containsMatchIn(t)) {
            Historial.agregar("user", Llaves.tapar(t), local = true)
            Comandos.responder("Tu mensaje trae una key y no se la paso a ninguna IA. Para usarla, pégala en Ajustes, en KEYS.")
            return true
        }
        val l = posibles(c, t)
        if (l.isEmpty()) return false
        fun di(r: String) { Historial.agregar("user", "••••••••", local = true); Comandos.responder(r) }
        if (conCodigo) { if (codigoParaServidor() !in l) return false; di("Ya tienes PRO: todo ilimitado."); return true }
        Historial.pensando = true
        Skills.hilo.execute {
            val bien = l.any { if (COBRAR_PRO) activar(it) else esEl(it) }
            Skills.main.post {
                Historial.pensando = false
                if (!COBRAR_PRO && (bien || loDa(c, t))) di(if (pro) "Ya tienes PRO: todo ilimitado." else "El código de PRO ya no se usa. $MENSAJE_KEY.")
                else if (bien) di(LISTO_PRO + if (Modulos.faltaEscoger) " Escoge qué instalar en Ajustes, en Módulos." else "") else if (loDa(c, t)) di("Ese código no es.") else sigue()
            }
        }
        return true
    }
    fun abrir(ctx: Context) { Sistema.abrir(ctx, Intent(ctx, PlanActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), "Plan", avisar = false) }
}
