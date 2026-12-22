package mx.ultron.voz

import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.provider.Settings
import android.provider.Telephony
import org.json.JSONObject

/**
 * Qué apps puede abrir ULTRON. Lo que no está en la lista, NO se abre: dice "No tengo permiso para esa app, Sergio".
 * Se cambia en Ajustes > APPS PERMITIDAS (o aquí abajo). ULTRON nunca la cambia por voz.
 */
object UltronAppPermissions {
    // YO, SERGIO, ELIJO QUÉ APPS PUEDE ABRIR ULTRON.
    // true = puede, false = no puede. Si no está en la lista, NO puede.
    val allowedApps = mutableMapOf(
        "whatsapp" to true,
        "spotify" to true,
        "youtube" to true,
        "chrome" to true,
        "camara" to true,
        "galeria" to true,
        "llamadas" to true,
        "mensajes" to true,
        "instagram" to false,
        "tiktok" to false,
        "facebook" to false,
        "banco" to false,         // NUNCA abrir apps de banco
        "configuracion" to false  // NUNCA abrir ajustes solo
    )

    /** Estas no se pueden prender ni en Ajustes */
    val NUNCA = setOf("banco", "configuracion")

    private const val CHROME = "com.android.chrome"
    private val PAQUETES = mapOf(
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "spotify" to listOf("com.spotify.music"),
        "youtube" to listOf("com.google.android.youtube"),
        "chrome" to listOf(CHROME),
        "camara" to listOf("com.sec.android.app.camera", "com.google.android.GoogleCamera", "com.android.camera", "com.android.camera2", "com.motorola.camera3"),
        "galeria" to listOf("com.sec.android.gallery3d", "com.google.android.apps.photos", "com.miui.gallery"),
        "llamadas" to listOf("com.samsung.android.dialer", "com.google.android.dialer", "com.android.dialer", "com.android.server.telecom"),
        "mensajes" to listOf("com.samsung.android.messaging", "com.google.android.apps.messaging", "com.android.mms"),
        "instagram" to listOf("com.instagram.android", "com.instagram.lite"),
        "tiktok" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go"),
        "facebook" to listOf("com.facebook.katana", "com.facebook.lite"),
        "configuracion" to listOf("com.android.settings", "com.samsung.android.app.settings.bixby"))

    /** Cómo les dices tú */
    private val DICHOS = listOf(
        "camara" to "camara", "galeria" to "galeria", "fotos" to "galeria", "chrome" to "chrome", "navegador" to "chrome",
        "mensajes" to "mensajes", "sms" to "mensajes", "llamadas" to "llamadas", "telefono" to "llamadas",
        "facebook" to "facebook", "face" to "facebook", "feis" to "facebook",
        "configuracion" to "configuracion", "configuraciones" to "configuracion", "ajustes" to "configuracion",
        "banco" to "banco", "app del banco" to "banco", "banca" to "banco")

    private val BANCO = Regex("\\b(banco|bancos|bank|banking|banca|bancomer|bancoppel|bbva|banamex|citibanamex|citi|santander|supermovil|banorte|" +
        "hsbc|scotiabank|scotia|inbursa|banregio|afirme|banbajio|bajionet|nubank|nu|klar|stori)\\b|bbva|bancomer|banamex|banorte|bancoppel|scotiabank|santander|nubank|com\\.nu\\.")

    /** Apps que tú agregaste en Ajustes: paquete -> nombre */
    private val extras = LinkedHashMap<String, String>()
    private var cargado = false

    private fun cargar() {
        if (cargado) return
        cargado = true
        try {
            val j = JSONObject(Ajustes.appsPermitidas)
            j.optJSONObject("switches")?.let { s -> for (k in s.keys()) if (k in allowedApps) allowedApps[k] = s.getBoolean(k) }
            j.optJSONObject("extras")?.let { s -> for (k in s.keys()) extras[k] = s.getString(k) }
        } catch (_: Exception) { }
    }

    private fun guardar() {
        val s = JSONObject(); for ((k, v) in allowedApps) s.put(k, v)
        val e = JSONObject(); for ((k, v) in extras) e.put(k, v)
        Ajustes.appsPermitidas = JSONObject().put("switches", s).put("extras", e).toString()
    }

    // ================= ¿Puede? =================
    fun canOpen(appName: String): Boolean {
        cargar()
        val n = normalizar(appName)
        if (n in NUNCA) return false
        return allowedApps[n] == true || extras.values.any { normalizar(it) == n }
    }

    private fun etiqueta(ctx: Context, pkg: String) =
        try { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { "" }

    fun esBanco(ctx: Context, pkg: String): Boolean =
        BANCO.containsMatchIn(normalizar(etiqueta(ctx, pkg))) || BANCO.containsMatchIn(pkg.lowercase())

    /** Por paquete, no por nombre: una app no puede colarse llamándose "WhatsApp" */
    fun canOpenPackage(ctx: Context, pkg: String): Boolean {
        cargar()
        if (pkg == ctx.packageName) return true
        val clave = PAQUETES.entries.firstOrNull { pkg in it.value }?.key
        if (clave != null) return canOpen(clave)
        return pkg in extras && !esBanco(ctx, pkg)
    }

    /** Lo mismo para cualquier Intent. Lo que no se sabe qué abre, no se abre. */
    fun canOpen(ctx: Context, i: Intent): Boolean {
        (i.component?.packageName ?: i.`package`)?.let { return canOpenPackage(ctx, it) }
        return when (i.action) {
            Intent.ACTION_DIAL, Intent.ACTION_CALL -> canOpen("llamadas")
            MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA -> canOpen("camara")
            Intent.ACTION_VIEW -> {
                if (i.scheme != "https" && i.scheme != "http") return false
                i.setPackage(CHROME)   // sin esto un link de TikTok abriría TikTok
                canOpen("chrome")
            }
            else -> false
        }
    }

    fun negado() = "No tengo permiso para esa app, ${Ajustes.miNombre.ifEmpty { "Sergio" }}."

    private fun negado(clave: String?) =
        if (clave == "spotify") "No tengo permiso para abrir Spotify, actívalo en Ajustes" else negado()

    /** true = adelante. false = ya dijo que no tiene permiso. */
    fun deja(app: String): Boolean = canOpen(app).also { if (!it) Comandos.responder(negado(app)) }
    fun dejaPaquete(ctx: Context, pkg: String): Boolean = canOpenPackage(ctx, pkg).also { if (!it) Comandos.responder(negado(PAQUETES.entries.firstOrNull { e -> pkg in e.value }?.key)) }

    // ================= "abre la galería", "abre el banco" =================
    /** La app de la lista que dijiste, o null */
    fun claveDicha(dicho: String): String? {
        val n = normalizar(dicho).replace(Regex("^(la |el |los |las |mi |mis |app de |aplicacion de )+"), "").trim()
        DICHOS.firstOrNull { it.first == n }?.let { return it.second }
        return n.takeIf { it in allowedApps } ?: if (n.split(" ").size <= 4 && BANCO.containsMatchIn(n)) "banco" else null
    }

    /** Cómo se abre esa app en este cel. null si no está. */
    fun intentDe(ctx: Context, clave: String): Intent? {
        val pm = ctx.packageManager
        if (clave == "llamadas") return Intent(Intent.ACTION_DIAL)
        if (clave == "mensajes") Telephony.Sms.getDefaultSmsPackage(ctx)?.takeIf { canOpenPackage(ctx, it) }
            ?.let { pm.getLaunchIntentForPackage(it) }?.let { return it }
        PAQUETES[clave]?.firstNotNullOfOrNull { pm.getLaunchIntentForPackage(it) }?.let { return it }
        return if (clave == "camara") Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA) else null
    }

    // ================= Ajustes =================
    fun poner(clave: String, si: Boolean) { cargar(); if (clave !in NUNCA && clave in allowedApps) { allowedApps[clave] = si; guardar() } }
    fun agregadas(): Map<String, String> { cargar(); return extras.toMap() }
    fun quitar(pkg: String) { cargar(); extras.remove(pkg); guardar() }

    /** false si es de banco o Configuración: esas nunca */
    fun agregar(ctx: Context, pkg: String): Boolean {
        cargar()
        if (esBanco(ctx, pkg) || PAQUETES.values.any { pkg in it }) return false
        extras[pkg] = etiqueta(ctx, pkg).ifEmpty { pkg }
        guardar()
        return true
    }

    /** Las instaladas que se pueden agregar: (paquete, nombre) */
    fun porAgregar(ctx: Context): List<Pair<String, String>> {
        cargar()
        val pm = ctx.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }.distinctBy { it.first }
            .filter { (p, _) -> p != ctx.packageName && p !in extras && PAQUETES.values.none { p in it } && !esBanco(ctx, p) }
            .sortedBy { normalizar(it.second) }
    }
}
