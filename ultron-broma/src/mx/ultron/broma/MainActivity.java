package mx.ultron.broma;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/**
 * Broma: dice "You aren't idiot jajajajaja" 3 veces y ya.
 * Sin permisos, sin segundo plano, sin auto-inicio. Atrás o salir de la app la cierra y calla.
 */
public class MainActivity extends Activity {
    static final String FRASE = "You aren't idiot jajajajaja";
    static final int VECES = 3;

    final Handler h = new Handler(Looper.getMainLooper());
    TextToSpeech tts;
    boolean ttsOk = false, iniciado = false, cerrada = false;
    int vez = 0;
    TextView texto;
    Button final_;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        int dp = (int) getResources().getDisplayMetrics().density;

        FrameLayout raiz = new FrameLayout(this);
        raiz.setBackgroundColor(Color.BLACK);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setPadding(24 * dp, 24 * dp, 24 * dp, 24 * dp);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        col.addView(logo, new LinearLayout.LayoutParams(160 * dp, 160 * dp));

        TextView nombre = new TextView(this);
        nombre.setText("ULTRON");
        nombre.setTextColor(Color.RED);
        nombre.setTextSize(28);
        nombre.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        nombre.setGravity(Gravity.CENTER);
        nombre.setPadding(0, 12 * dp, 0, 24 * dp);
        col.addView(nombre);

        texto = new TextView(this);
        texto.setText(FRASE);
        texto.setTextColor(Color.WHITE);
        texto.setTextSize(36);
        texto.setTypeface(Typeface.DEFAULT_BOLD);
        texto.setGravity(Gravity.CENTER);
        texto.setVisibility(View.INVISIBLE);
        col.addView(texto);

        final_ = new Button(this);
        final_.setText("Ya wey, era broma \uD83D\uDE02");
        final_.setTextSize(22);
        final_.setAllCaps(false);
        final_.setTextColor(Color.BLACK);
        final_.setBackgroundColor(Color.RED);
        final_.setPadding(24 * dp, 16 * dp, 24 * dp, 16 * dp);
        final_.setVisibility(View.GONE);
        final_.setOnClickListener(v -> cerrar());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = 32 * dp;
        col.addView(final_, lp);

        raiz.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // Botón de cerrar siempre visible
        Button x = new Button(this);
        x.setText("✕ Cerrar");
        x.setAllCaps(false);
        x.setTextColor(Color.WHITE);
        x.setBackgroundColor(0x55FFFFFF);
        x.setOnClickListener(v -> cerrar());
        FrameLayout.LayoutParams xp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        xp.setMargins(0, 16 * dp, 16 * dp, 0);
        raiz.addView(x, xp);

        setContentView(raiz);

        tts = new TextToSpeech(this, st -> {
            ttsOk = st == TextToSpeech.SUCCESS;
            if (ttsOk) {
                tts.setLanguage(Locale.US);
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) {}
                    @Override public void onDone(String id) { h.post(MainActivity.this::siguiente); }
                    @Override public void onError(String id) { h.post(MainActivity.this::siguiente); }
                });
            }
        });
        // Al segundo empieza (con o sin voz)
        h.postDelayed(this::empezar, 1000);
    }

    void empezar() {
        if (cerrada || iniciado) return;
        iniciado = true;
        decir();
    }

    void decir() {
        if (cerrada) return;
        vez++;
        texto.setVisibility(View.VISIBLE);
        if (ttsOk) tts.speak(FRASE, TextToSpeech.QUEUE_FLUSH, null, "v" + vez);
        else h.postDelayed(this::siguiente, 2500);   // sin voz: solo el texto
    }

    void siguiente() {
        if (cerrada) return;
        if (vez < VECES) h.postDelayed(this::decir, 1000);   // pausa de 1 segundo
        else final_.setVisibility(View.VISIBLE);              // ya fueron 3: se acabó
    }

    void cerrar() {
        callar();
        finish();
    }

    void callar() {
        cerrada = true;
        h.removeCallbacksAndMessages(null);
        if (tts != null) tts.stop();
    }

    // Si sale de la app (inicio, otra app, apaga pantalla): se calla y se cierra
    @Override protected void onStop() {
        super.onStop();
        callar();
        if (!isFinishing()) finish();
    }

    @Override protected void onDestroy() {
        callar();
        if (tts != null) tts.shutdown();
        super.onDestroy();
    }
}
