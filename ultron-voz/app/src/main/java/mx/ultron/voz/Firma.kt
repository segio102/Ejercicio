package mx.ultron.voz

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** La firma de Sergio: con ella se sabe si este APK y los módulos son los suyos. Aquí solo va la parte pública; la que firma nunca está en la app ni en GitHub. */
object Firma {
    /** SHA-256 del certificado de Sergio */
    const val HUELLA = "e888b57044c7f5efb59bd6aeb8c5e27de004d7e52bf75321e2f17e03f153d5ed"
    private const val PUBLICA = "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEArrCQnz9Om1svOnor+X/sP2YkWhVGDsD7Cduee/zHTFsiSExSDa4dEL+BdxhfuE/BYHHoz5Do42bFMiMaoOBclWnQvWZKWumpozq1XazafXkWTBfmAje4jxOOhFCGWs9vsPEHDfNlxPW32yPR2FWt" +
        "CQo3d4whOPigWF0vbMiGWvbzh9IKbE+0mH5qTQiWVHzc5nNFF5L5D+GZVG8dJSXCK7ct/ICf03z58NT4GBPsqeGVMQvZyaWA+2Y9gQHIJpRh9znwB1c0eBfV4uav5Ja/ZcKPLN3VLBQrtEf0IIuzSUmr5DmJ7gd0o2d2qAvjPSuflZdsnbhEdyIhslGpZM5LwQIDAQAB"

    /** SOLO PRUEBAS: ahí el APK no viene firmado. En la app siempre es null. */
    @JvmField var prueba: Boolean? = null
    @Volatile private var es: Boolean? = null

    /** ¿Este APK lo firmó Sergio? Se revisa una vez. Sin firma, o con más de una, no es el original. */
    fun original(ctx: Context): Boolean = prueba ?: es ?: try { suya(ctx).also { es = it } } catch (e: Exception) { Log.w("ULTRON", "firma: ${e.javaClass.simpleName}"); false }

    @Suppress("DEPRECATION")
    private fun suya(ctx: Context): Boolean {
        val p = ctx.packageManager
        val l = if (Build.VERSION.SDK_INT >= 28) p.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
            else p.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNATURES).signatures
        return l?.size == 1 && hex(MessageDigest.getInstance("SHA-256").digest(l[0].toByteArray())) == HUELLA
    }

    /** ¿Sergio firmó este texto? */
    fun valida(texto: ByteArray, firma: ByteArray): Boolean = try {
        Signature.getInstance("SHA256withRSA").run {
            initVerify(KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(PUBLICA))))
            update(texto); verify(firma)
        }
    } catch (_: Exception) { false }

    internal fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
}
