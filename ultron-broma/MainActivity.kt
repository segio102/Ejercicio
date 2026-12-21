package com.broma.ultron

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private val frase = "You aren't idiot jajajajaja"
    private val veces = 3
    private var tts: TextToSpeech? = null
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var texto: TextView
    private lateinit var boton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        texto = findViewById(R.id.texto)
        boton = findViewById(R.id.boton)

        // Botón siempre visible: cierra la app en cualquier momento
        boton.setOnClickListener { finish() }

        tts = TextToSpeech(this, this)
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            mostrarFinal()
            return
        }
        tts?.language = Locale.US
        tts?.setPitch(0.6f)       // voz grave estilo robot
        tts?.setSpeechRate(0.9f)
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) {
                if (id == "frase_$veces") handler.post { mostrarFinal() }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { handler.post { mostrarFinal() } }
        })

        // Espera 1 segundo y empieza
        handler.postDelayed({ hablar() }, 1000)
    }

    private fun hablar() {
        texto.text = frase
        texto.visibility = View.VISIBLE
        for (i in 1..veces) {
            tts?.speak(frase, TextToSpeech.QUEUE_ADD, null, "frase_$i")
            if (i < veces) tts?.playSilentUtterance(1000, TextToSpeech.QUEUE_ADD, "pausa_$i")
        }
    }

    private fun mostrarFinal() {
        if (isFinishing) return
        boton.text = "Ya wey, era broma 😂"
        boton.textSize = 26f
    }

    // Si sale de la app (atrás, home, cerrar), se calla
    override fun onStop() {
        super.onStop()
        tts?.stop()
        handler.removeCallbacksAndMessages(null)
        finish()
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
