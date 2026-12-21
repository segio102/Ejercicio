package mx.ultron.voz

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/** Aquí regresa Spotify después de "Conectar Spotify" (ultronvoz://spotify?code=…) */
class SpotifyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ajustes.init(this)
        val uri = intent?.data
        if (uri == null) { finish(); return }
        Spotify.terminarConexion(uri) { error ->
            Toast.makeText(this, error ?: "Spotify conectado ✓", Toast.LENGTH_LONG).show()
            startActivity(Intent(this, AjustesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            finish()
        }
    }
}
