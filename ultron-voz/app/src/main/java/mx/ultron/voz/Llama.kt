package mx.ultron.voz

/** Puente a llama.cpp (nativo/cerebro7b.cpp). Todo desde un solo hilo, menos [parar]. */
internal object Llama {
    interface Oye {
        /** Va leyendo lo que escribiste (en tokens) */
        fun leyendo(va: Int, de: Int)
        /** Un pedacito de la respuesta. Puede traer una letra a medias, por eso son bytes. */
        fun trozo(b: ByteArray)
    }
    const val ACABO = 0
    const val SE_LLENO = 1
    const val PARADO = 2
    const val NO_CABE = -1

    /** 0 = no pudo */
    external fun cargar(ruta: String, contexto: Int, hilos: Int): Long
    external fun cuenta(h: Long, texto: ByteArray): Int
    external fun pensar(h: Long, texto: ByteArray, maximo: Int, temperatura: Float, oye: Oye): Int
    external fun parar(h: Long)
    external fun cerrar(h: Long)
}
