package mx.ultron.voz

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.math.BigInteger
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager

/** Protobuf mínimo: lo que ocupa Android TV Remote, sin librería */
class Pb {
    private val o = ByteArrayOutputStream()
    private fun varint(v: Long) { var x = v; while (x and 0x7FL.inv() != 0L) { o.write((x.toInt() and 0x7F) or 0x80); x = x ushr 7 }; o.write(x.toInt()) }
    fun num(campo: Int, v: Int) = apply { varint((campo shl 3).toLong()); varint(v.toLong()) }
    fun bytes(campo: Int, b: ByteArray) = apply { varint(((campo shl 3) or 2).toLong()); varint(b.size.toLong()); o.write(b) }
    fun txt(campo: Int, t: String) = bytes(campo, t.toByteArray())
    fun msg(campo: Int, m: Pb) = bytes(campo, m.listo())
    fun listo(): ByteArray = o.toByteArray()
    /** Con el tamaño adelante, como viaja por la red */
    fun conTamano(): ByteArray { val b = listo(); val p = Pb(); p.varint(b.size.toLong()); p.o.write(b); return p.listo() }

    companion object {
        /** campo → último valor: Long o ByteArray */
        fun leer(b: ByteArray): Map<Int, Any> {
            val r = HashMap<Int, Any>(); var i = 0
            fun v(): Long { var x = 0L; var s = 0; while (true) { val c = b[i++].toInt(); x = x or ((c and 0x7F).toLong() shl s); if (c and 0x80 == 0) return x; s += 7; require(s < 64) } }
            while (i < b.size) {
                val k = v().toInt(); val campo = k ushr 3
                when (k and 7) {
                    0 -> r[campo] = v()
                    1 -> i += 8
                    2 -> { val n = v().toInt(); require(n >= 0 && n <= b.size - i); r[campo] = b.copyOfRange(i, i + n); i += n }
                    5 -> i += 4
                    else -> throw IllegalArgumentException("protobuf")
                }
            }
            return r
        }
        fun recibir(e: InputStream): ByteArray {
            var n = 0; var s = 0
            while (true) { val c = e.read(); if (c < 0) throw EOFException(); n = n or ((c and 0x7F) shl s); if (c and 0x80 == 0) break; s += 7; if (s > 21) throw EOFException() }
            if (n > 1_000_000) throw EOFException()
            val b = ByteArray(n); var i = 0
            while (i < n) { val k = e.read(b, i, n - i); if (k < 0) throw EOFException(); i += k }
            return b
        }
    }
}
fun Map<Int, Any>.sub(campo: Int): Map<Int, Any>? = (this[campo] as? ByteArray)?.let { Pb.leer(it) }
fun Map<Int, Any>.num(campo: Int): Int = (this[campo] as? Long)?.toInt() ?: 0
fun Map<Int, Any>.txt(campo: Int): String = (this[campo] as? ByteArray)?.let { String(it) } ?: ""

/** La identidad de ULTRON ante la TV: una llave RSA y su certificado, hechos en el cel. La TV la recuerda al emparejar. */
class TvIdentidad(val llave: PrivateKey, val cert: X509Certificate) {
    companion object {
        private fun der(tag: Int, vararg p: ByteArray): ByteArray {
            val n = p.sumOf { it.size }; val o = ByteArrayOutputStream(); o.write(tag)
            when { n < 128 -> o.write(n); n < 256 -> { o.write(0x81); o.write(n) }; else -> { o.write(0x82); o.write(n shr 8); o.write(n and 255) } }
            p.forEach { o.write(it) }; return o.toByteArray()
        }
        fun nueva(): TvIdentidad {
            val k = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val alg = der(0x30, byteArrayOf(6, 9, 0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 1, 1, 0x0B), byteArrayOf(5, 0))      // SHA256withRSA
            val nombre = der(0x30, der(0x31, der(0x30, byteArrayOf(6, 3, 0x55, 4, 3), der(0x0C, "ULTRON".toByteArray()))))
            val f = SimpleDateFormat("yyyyMMddHHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            val ya = System.currentTimeMillis()
            // Desde un día antes: el reloj de la TV puede andar atrasado. RFC 5280: UTCTime hasta 2049.
            fun fecha(ms: Long) = der(0x17, f.format(Date(ms)).drop(2).toByteArray())
            val tbs = der(0x30, der(0xA0, byteArrayOf(2, 1, 2)), der(2, BigInteger(64, SecureRandom()).setBit(62).toByteArray()), alg, nombre,
                der(0x30, fecha(ya - 86_400_000L), fecha(ya + 15 * 365 * 86_400_000L)), nombre, k.public.encoded)
            val firma = Signature.getInstance("SHA256withRSA").apply { initSign(k.private); update(tbs) }.sign()
            return TvIdentidad(k.private, leerCert(der(0x30, tbs, alg, der(3, byteArrayOf(0), firma))))
        }
        private fun leerCert(b: ByteArray) = CertificateFactory.getInstance("X.509").generateCertificate(b.inputStream()) as X509Certificate
        fun de(llave: ByteArray, cert: ByteArray) = TvIdentidad(KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(llave)), leerCert(cert))
    }
}

object TvRed {
    const val PUERTO = 6466
    const val PUERTO_CODIGO = 6467

    /** La TV trae certificado propio, sin autoridad: se compara con el que se guardó al emparejar ([ControlTv]) */
    private object Acepta : X509TrustManager {
        override fun checkClientTrusted(c: Array<out X509Certificate>?, a: String?) {}
        override fun checkServerTrusted(c: Array<out X509Certificate>?, a: String?) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
    /** Siempre manda el certificado, aunque la TV pida autoridades que no conocemos */
    private class Yo(val y: TvIdentidad) : X509ExtendedKeyManager() {
        private fun elige(t: Array<out String>?) = if (t == null || t.any { "RSA" in it }) "ultron" else null
        override fun chooseClientAlias(t: Array<out String>?, i: Array<out Principal>?, s: Socket?) = elige(t)
        override fun chooseEngineClientAlias(t: Array<out String>?, i: Array<out Principal>?, e: SSLEngine?) = elige(t)
        override fun getClientAliases(t: String?, i: Array<out Principal>?) = arrayOf("ultron")
        override fun getServerAliases(t: String?, i: Array<out Principal>?): Array<String>? = null
        override fun chooseServerAlias(t: String?, i: Array<out Principal>?, s: Socket?): String? = null
        override fun getCertificateChain(a: String?) = arrayOf(y.cert)
        override fun getPrivateKey(a: String?) = y.llave
    }

    /** Pone el candado sobre [s], ya conectado */
    fun candado(s: Socket, ip: String, puerto: Int, y: TvIdentidad): SSLSocket {
        val c = SSLContext.getInstance("TLS").apply { init(arrayOf(Yo(y)), arrayOf(Acepta), SecureRandom()) }
        return (c.socketFactory.createSocket(s, ip, puerto, true) as SSLSocket).apply { useClientMode = true; startHandshake() }
    }
    fun certDe(s: SSLSocket) = s.session.peerCertificates[0] as X509Certificate
    fun huella(c: X509Certificate) = MessageDigest.getInstance("SHA-256").digest(c.encoded).joinToString("") { "%02x".format(it) }

    private val MAC = Regex("(?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}")
    /** El certificado de la TV dice "atvremote/…/Nombre/AA:BB:CC:DD:EE:FF" */
    fun nombreYMac(c: X509Certificate): Pair<String, String> {
        val s = c.subjectX500Principal.name
        val cn = Regex("(?:^|,)CN=((?:\\\\.|[^,\\\\])*)").find(s)?.groupValues?.get(1)?.replace(Regex("\\\\(.)"), "$1").orEmpty()
        val p = cn.split("/")
        return (if (p.size > 2) p[p.size - 2] else "") to (MAC.find(cn)?.value ?: MAC.find(s)?.value ?: "")
    }

    private fun BigInteger.pelon() = toByteArray().let { if (it[0].toInt() == 0) it.copyOfRange(1, it.size) else it }
    /** null = el código no es el de esta TV */
    fun secreto(yo: X509Certificate, tv: X509Certificate, codigo: String): ByteArray? {
        val b = codigo.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val m = MessageDigest.getInstance("SHA-256")
        for (c in listOf(yo, tv)) (c.publicKey as RSAPublicKey).let { m.update(it.modulus.pelon()); m.update(it.publicExponent.pelon()) }
        m.update(b, 1, 2)
        return m.digest().takeIf { it[0] == b[0] }
    }

    // ----- Mensajes del emparejamiento -----
    private fun sobre() = Pb().num(1, 2).num(2, 200)
    private fun hex() = Pb().num(1, 3).num(2, 6)
    /** Hasta que la TV enseña el código */
    fun pedirCodigo(s: SSLSocket) {
        val o = s.outputStream
        fun manda(p: Pb) { o.write(p.conTamano()); o.flush() }
        manda(sobre().msg(10, Pb().txt(1, "atvremote").txt(2, "ULTRON")))
        while (true) {
            val m = Pb.leer(Pb.recibir(s.inputStream))
            if (m.num(2) != 200) throw java.io.IOException("estado ${m.num(2)}")
            when {
                11 in m -> manda(sobre().msg(20, Pb().msg(1, hex()).num(3, 1)))
                20 in m -> manda(sobre().msg(30, Pb().msg(1, hex()).num(2, 1)))
                31 in m -> return
                else -> throw java.io.IOException("mensaje raro")
            }
        }
    }
    fun mandarSecreto(s: SSLSocket, secreto: ByteArray) {
        s.outputStream.write(sobre().msg(40, Pb().bytes(1, secreto)).conTamano()); s.outputStream.flush()
        val m = Pb.leer(Pb.recibir(s.inputStream))
        if (m.num(2) != 200 || 41 !in m) throw java.io.IOException("estado ${m.num(2)}")
    }
}
