package mx.ultron.voz

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Outline
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import java.io.File

/** Las imágenes y los videos dentro del chat, y el loto mientras se hacen */
class ChatMedia(private val a: Activity) {
    /** Un pedazo de un mensaje. [entero] = al código no le falta el final. */
    data class Parte(val texto: String, val codigo: Boolean, val lengua: String = "", val entero: Boolean = true)

    companion object {
        const val PEDIR_FOTO = 42
        const val PEDIR_ALMACEN = 43
        private const val RENGLONES = 60
        private val CERCA = Regex("```([\\w+#.-]*)[ \\t]*\\n?([\\s\\S]*?)(```|$)")

        /** Parte un mensaje en texto y códigos */
        fun partes(t: String): List<Parte> {
            val r = ArrayList<Parte>()
            var i = 0
            for (m in CERCA.findAll(t)) {
                t.substring(i, m.range.first).trim().let { if (it.isNotEmpty()) r.add(Parte(it, false)) }
                m.groupValues[2].trim('\n').let { if (it.isNotBlank()) r.add(Parte(it, true, m.groupValues[1], m.groupValues[3].isNotEmpty())) }
                i = m.range.last + 1
            }
            if (i < t.length) t.substring(i).trim().let { if (it.isNotEmpty()) r.add(Parte(it, false)) }
            return r
        }
        private val chicas = LruCache<String, Bitmap>(8)
    }

    private val dp = a.resources.displayMetrics.density
    private val ancho = a.resources.displayMetrics.widthPixels - (24 * dp).toInt()
    private fun px(x: Int) = (x * dp).toInt()

    internal fun redondear(v: View) {
        v.outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, 18 * dp) }
        v.clipToOutline = true
    }
    internal fun texto(t: String, color: String, tam: Float) = TextView(a).apply { text = t; setTextColor(Color.parseColor(color)); textSize = tam }
    internal fun boton(t: String, hacer: () -> Unit) = Button(a).apply {
        text = t; setTextColor(Color.WHITE); textSize = 14f; isAllCaps = false
        backgroundTintList = ColorStateList.valueOf(Color.parseColor("#550000"))
        setOnClickListener { hacer() }
    }

    val diseno = DisenoVista(a, this)

    /** [ultimo] = es el último diseño del chat: ese se ve en vivo */
    fun tarjeta(m: Mensaje, ultimo: Boolean = false): View {
        if (SkillDiseno.esDiseno(m.media)) return diseno.tarjeta(m, ultimo)
        val f = Skills.archivo(m.media)
        val video = m.media.endsWith(".mp4")
        val mia = m.rol == "user"
        val caja = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(if (mia) ancho * 55 / 100 else ancho, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(8); gravity = if (mia) Gravity.START else Gravity.END }
        }
        val w = if (mia) ancho * 55 / 100 else ancho
        if (!f.exists()) {
            caja.addView(texto(if (mia) "🖼 Foto" else "La imagen ya no está en el chat. Búscala en tu Galería, carpeta ULTRON.", "#CCCCCC", 14f).apply { setBackgroundColor(Color.parseColor("#CC0A0000")); setPadding(px(8), px(6), px(8), px(6)) })
            return caja
        }
        val marco = FrameLayout(a).apply { setBackgroundColor(Color.parseColor("#0A0000")); redondear(this) }
        val img = ImageView(a).apply { scaleType = ImageView.ScaleType.FIT_CENTER; contentDescription = if (video) "Video: ${m.texto}" else m.texto.ifEmpty { "Tu foto" } }
        marco.addView(img, FrameLayout.LayoutParams(-1, -1))
        caja.addView(marco, LinearLayout.LayoutParams(-1, alto(f, video, w)))
        poner(img, f, video, w)
        if (video) {
            marco.addView(texto("▶", "#FFFFFF", 34f).apply {
                gravity = Gravity.CENTER
                background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(Color.parseColor("#CCB00000")) }
            }, FrameLayout.LayoutParams(px(72), px(72), Gravity.CENTER))
            marco.contentDescription = "Reproducir video"
            marco.setOnClickListener { verVideo(f) }
        } else marco.setOnClickListener { verImagen(f) }
        if (m.texto.isNotEmpty()) caja.addView(texto(m.texto, "#DDDDDD", 13f).apply { setBackgroundColor(Color.parseColor("#CC0A0000")); setPadding(px(8), px(6), px(8), px(6)); maxLines = 3 })
        if (!mia && (video || Build.VERSION.SDK_INT < 29)) caja.addView(LinearLayout(a).apply {
            if (video) addView(boton("▶ Play") { verVideo(f) }, LinearLayout.LayoutParams(0, px(48), 1f))
            addView(boton("Guardar") { guardar(f, video) }, LinearLayout.LayoutParams(0, px(48), 1f))
        })
        return caja
    }

    private fun alto(f: File, video: Boolean, w: Int): Int {
        if (video) return w * 5 / 4
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        return if (o.outWidth <= 0) w / 2 else (w.toLong() * o.outHeight / o.outWidth).toInt().coerceIn(w / 3, w * 3 / 2)
    }

    private fun poner(v: ImageView, f: File, video: Boolean, w: Int) {
        val clave = "${f.name}@$w"
        chicas[clave]?.let { v.setImageBitmap(it); return }
        Skills.hilo.execute {
            val b = try { if (video) cuadro(f, w) else abrir(f, w) } catch (e: Throwable) { null } ?: return@execute
            chicas.put(clave, b)
            Skills.main.post { v.setImageBitmap(b) }
        }
    }

    private fun abrir(f: File, w: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        o.inJustDecodeBounds = false
        o.inSampleSize = maxOf(1, Integer.highestOneBit(maxOf(1, o.outWidth / w)))
        return BitmapFactory.decodeFile(f.path, o)
    }

    private fun cuadro(f: File, w: Int): Bitmap? {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(f.path)
            val b = r.getFrameAtTime(500_000) ?: return null
            val k = w / b.width.toFloat()
            return if (k < 1) Bitmap.createScaledBitmap(b, w, maxOf(1, (b.height * k).toInt()), true) else b
        } finally { r.release() }
    }

    private var falta: Pair<File, Boolean>? = null
    /** Ya contestaste el permiso (Android 8 y 9): guarda la que habías picado */
    fun conPermiso() { val x = falta ?: return; falta = null; if (Galeria.puedeGuardar(a)) guardar(x.first, x.second) }

    private fun guardar(f: File, video: Boolean) {
        if (!Galeria.puedeGuardar(a)) { falta = f to video; a.requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), PEDIR_ALMACEN); return }
        val c = a.applicationContext
        Skills.hilo.execute {
            val bien = Galeria.guardar(c, f, video)
            Skills.main.post { Toast.makeText(c, if (!bien) "No se pudo guardar" else if (video) "Está en tu Galería, en ULTRON > Videos" else "Está en tu Galería, en ULTRON", Toast.LENGTH_LONG).show() }
        }
    }

    internal fun pantalla(v: View, alCerrar: () -> Unit = {}) = Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen).apply {
        setContentView(FrameLayout(a).apply {
            setBackgroundColor(Color.BLACK)
            addView(v, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
            addView(boton("✕") { dismiss() }.apply { contentDescription = "Cerrar" }, FrameLayout.LayoutParams(px(56), px(56), Gravity.TOP or Gravity.END).apply { setMargins(0, px(24), px(8), 0) })
        })
        setOnDismissListener { alCerrar() }
        show()
    }

    private fun verImagen(f: File) {
        val v = ImageView(a).apply { scaleType = ImageView.ScaleType.FIT_CENTER; contentDescription = "Imagen" }
        poner(v, f, false, a.resources.displayMetrics.widthPixels)
        val d = pantalla(v)
        v.setOnClickListener { d.dismiss() }
    }

    /** Mientras suena el video, ULTRON se calla y no escucha: si no, se oiría a sí mismo */
    private fun verVideo(f: File) {
        Voz.parar()
        EscuchaService.instancia?.pausar()
        val v = VideoView(a)
        val marco = FrameLayout(a).apply { addView(v, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER)) }
        val d = pantalla(marco) { v.stopPlayback(); EscuchaService.instancia?.reanudar() }
        v.setMediaController(MediaController(a).apply { setAnchorView(v) })
        v.setOnErrorListener { _, _, _ -> Toast.makeText(a, "Tu celular no pudo abrir ese video. Búscalo en tu Galería.", Toast.LENGTH_LONG).show(); d.dismiss(); true }
        v.setOnPreparedListener { it.isLooping = true }
        v.setVideoPath(f.path)
        v.start()
    }

    // ================= Mientras se hace =================
    private val dicho = texto("", "#FFD700", 17f).apply { gravity = Gravity.CENTER; setPadding(px(12), px(10), px(12), px(4)) }
    private val espera by lazy {
        LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(ancho, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(8) }
            setBackgroundResource(R.drawable.tarjeta)
            addView(EntradaView(a, esperando = true).apply { redondear(this); contentDescription = "Loto en llamas" }, LinearLayout.LayoutParams(-1, px(230)))
            addView(dicho)
            addView(boton("Cancelar") { Skills.cancelar() }, LinearLayout.LayoutParams(-2, px(48)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = px(8) })
        }
    }
    /** El principio de un código, en letra de máquina. Se recorre de lado. */
    internal fun muestra(t: String, renglones: Int = RENGLONES): View {
        val corto = t.lines().take(renglones).joinToString("\n").take(6000)
        return android.widget.HorizontalScrollView(a).apply {
            setBackgroundColor(Color.parseColor("#0A0000")); redondear(this)
            addView(texto(corto + if (corto.length < t.length) "\n…" else "", "#FFD0D0", 13f).apply { typeface = android.graphics.Typeface.MONOSPACE; setPadding(px(12), px(10), px(12), px(10)); setTextIsSelectable(true); maxWidth = ancho * 3 })
        }
    }

    /** Un código: letra de máquina, se recorre de lado, y sus botones Copiar y Guardar como archivo */
    fun codigo(t: String, guardar: (() -> Unit)? = null): View = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(8) }
        // En el chat se ve el principio; Copiar se lleva todo
        val renglones = t.lines().size
        addView(muestra(t), LinearLayout.LayoutParams(-1, -2))
        DisenoVista.seVe(t)?.let { tipo -> addView(boton("Ver") { diseno.ver(tipo, t) }, LinearLayout.LayoutParams(-1, px(48))) }
        addView(boton("Copiar" + if (renglones > RENGLONES || t.length > 6000) " todo ($renglones renglones)" else "") {
            a.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("código", t))
            Toast.makeText(a, "Copiado", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(-1, px(48)))
        if (guardar != null) addView(boton("Guardar como archivo", guardar).apply { backgroundTintList = ColorStateList.valueOf(Color.parseColor("#B00000")) }, LinearLayout.LayoutParams(-1, px(48)))
    }

    /** Siempre es la misma tarjeta: el loto no vuelve a empezar cada vez que se pinta el chat */
    fun esperando(t: String): View { dicho.text = t; (espera.parent as? ViewGroup)?.removeView(espera); return espera }
}
