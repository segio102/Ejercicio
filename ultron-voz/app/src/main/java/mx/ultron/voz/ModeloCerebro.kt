package mx.ultron.voz

import android.content.Context
import android.os.Build
import android.os.StatFs
import java.io.File

/**
 * Los cerebros que se pueden descargar. Los dos están en Hugging Face (la página oficial de LiteRT, el motor de Google),
 * se bajan sin cuenta y sin key. El link apunta a una versión fija y se revisa la huella (sha256) al terminar.
 */
enum class ModeloCerebro(val nombre: String, val quien: String, val url: String, val bytes: Long, val sha256: String,
                         /** Lo que además ocupa ya instalado (acomoda el modelo para tu procesador) */
                         val extra: Long, val para: String) {
    LISTO("LISTO", "Gemma 4 E2B, de Google",
        "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/c6a1202a829ddd234650c1adaebfa7215c935c8b/gemma-4-E2B-it.litertlm",
        2_481_831_936L, "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415", 800_000_000L,
        "El más inteligente, y el que menos memoria (RAM) gasta."),
    LIGERO("LIGERO", "LFM2.5 1.2B, de Liquid AI",
        "https://huggingface.co/litert-community/LFM2.5-1.2B-Instruct/resolve/c223e2e7893b9ff418d5bc01a6804379f2e4bc44/LFM2.5-1.2B-Instruct_int8_v0200.litertlm",
        1_248_985_088L, "1daff49ce91983f18e7f55eaa55e61e370ca960435d390dad2d962fb75bc8f30", 10_000_000L,
        "Solo si no te cabe el otro: se equivoca más y gasta más RAM.");

    /** Espacio libre que ocupa para descargarse y funcionar */
    val espacio get() = bytes + extra + 300_000_000L
    val pesa get() = decirPeso(bytes)

    companion object {
        const val ARCHIVO = "modelo_ultron.bin"

        fun decirPeso(b: Long) = if (b >= 1_000_000_000L) "%.1f GB".format(java.util.Locale.US, b / 1e9) else "${b / 1_000_000} MB"

        /** Android/data/mx.ultron.voz/files: se borra solo si desinstalas ULTRON */
        fun carpeta(ctx: Context): File = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        fun archivo(ctx: Context) = File(carpeta(ctx), ARCHIVO)
        /** En la memoria interna: el motor la abre directo (mmap) y ahí nunca falla */
        fun carpetaCache(ctx: Context) = File(ctx.noBackupFilesDir, "cerebro_cache")

        /** El que está descargado y completo, o null */
        fun instalado(ctx: Context): ModeloCerebro? { val n = archivo(ctx).length(); return values().firstOrNull { it.bytes == n } }

        fun libre(ctx: Context) = try { StatFs(carpeta(ctx).path).availableBytes } catch (_: Exception) { Long.MAX_VALUE }

        /** Medido: LISTO llega a 1.3 GB de RAM y casi todo lo puede soltar Android; LIGERO llega a 2.5 GB y la mitad no. LISTO siempre que quepa. */
        fun recomendado(ctx: Context) = if (libre(ctx) >= LISTO.espacio) LISTO else LIGERO

        /** El motor de Google solo existe para procesadores de 64 bits */
        fun sePuede() = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()
    }
}
