package mx.ultron.voz;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

public class MainActivity extends Activity {

    private TextView estado;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        estado = (TextView) findViewById(R.id.estado);

        ((Button) findViewById(R.id.btnAccesibilidad)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        });
        ((Button) findViewById(R.id.btnMic)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pedirMicrofono();
            }
        });
        pedirMicrofono();
    }

    @Override
    protected void onResume() {
        super.onResume();
        actualizarEstado();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        actualizarEstado();
    }

    private void pedirMicrofono() {
        if (!tieneMicrofono())
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
        else
            actualizarEstado();
    }

    private boolean tieneMicrofono() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean servicioActivo() {
        String activos = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return activos != null && activos.contains(getPackageName() + "/");
    }

    private void actualizarEstado() {
        String mic = tieneMicrofono() ? "✓ Micrófono permitido" : "✗ Falta permiso de micrófono";
        String acc = servicioActivo() ? "✓ Servicio de accesibilidad activo" : "✗ Servicio de accesibilidad apagado";
        String fin = (tieneMicrofono() && servicioActivo())
                ? "\n\nUltron está escuchando. Di “Ultron” y tu comando."
                : "\n\nActiva lo que falta con los botones.";
        estado.setText(mic + "\n" + acc + fin);
    }
}
