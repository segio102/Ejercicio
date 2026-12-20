package mx.ultron.voz;

import android.Manifest;
import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class UltronService extends AccessibilityService implements TextToSpeech.OnInitListener {

    // nombre que dices -> paquete
    private static final Map<String, String> APPS = new LinkedHashMap<>();
    private static final Map<String, String> NOMBRES = new LinkedHashMap<>();
    static {
        app("WhatsApp", "com.whatsapp", "whatsapp", "whats", "wasap", "guasap");
        app("YouTube", "com.google.android.youtube", "youtube", "you tube", "yutub");
        app("Spotify", "com.spotify.music", "spotify", "musica");
        app("Canva", "com.canva.editor", "canva", "kanva", "canba");
        app("Duolingo", "com.duolingo", "duolingo", "duo lingo", "dulingo");
        app("Claude", "com.anthropic.claude", "claude", "clod", "cloud");
        app("Notas", "com.samsung.android.app.notes", "notas", "nota", "samsung notes");
        app("Reloj", "com.sec.android.app.clockpackage", "reloj", "alarma", "alarmas");
        app("Call of Duty", "com.activision.callofduty.shooter", "call of duty", "cal of duty", "calof", "cod");
    }
    private static void app(String nombre, String paquete, String... dichos) {
        for (String d : dichos) APPS.put(d, paquete);
        NOMBRES.put(paquete, nombre);
    }

    private static final Pattern DESPERTAR = Pattern.compile("\\b(ultron|ultra|ultro|altron|hultron)\\b[\\s,.:]*(.*)");
    private static final Pattern ABRIR = Pattern.compile("^(abre|abrir|abreme|inicia|lanza|pon|ponme|entra a|entra en)\\s+(.+)");
    private static final Pattern PICAR = Pattern.compile("^(pica|picale|toca|tocale|presiona|oprime|aprieta|dale clic a|dale click a|dale a|dale|da clic en|clic en|click en)\\s+(a\\s+|en\\s+|el\\s+|la\\s+|los\\s+|las\\s+)?(.+)");

    private final Handler h = new Handler(Looper.getMainLooper());
    private SpeechRecognizer sr;
    private TextToSpeech tts;
    private boolean ttsListo = false, hablando = false, activo = false, esperandoComando = false;
    private long limiteComando = 0;

    private final Runnable escucharR = new Runnable() { public void run() { escuchar(); } };

    // ================= Ciclo de vida =================
    @Override
    protected void onServiceConnected() {
        activo = true;
        tts = new TextToSpeech(this, this);
        reiniciar(1000);
    }

    @Override
    public void onInit(int status) {
        if (status != TextToSpeech.SUCCESS) return;
        tts.setLanguage(new Locale("es", "MX"));
        tts.setPitch(0.85f);
        tts.setSpeechRate(0.95f);
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            public void onStart(String id) { }
            public void onDone(String id) { terminoDeHablar(); }
            public void onError(String id) { terminoDeHablar(); }
        });
        ttsListo = true;
        decir("Ultron en línea.");
    }

    private void terminoDeHablar() {
        h.post(new Runnable() { public void run() { hablando = false; reiniciar(300); } });
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }
    @Override public void onInterrupt() { if (tts != null) tts.stop(); }

    @Override
    public boolean onUnbind(Intent intent) { apagar(); return super.onUnbind(intent); }
    @Override
    public void onDestroy() { apagar(); super.onDestroy(); }

    private void apagar() {
        activo = false;
        h.removeCallbacksAndMessages(null);
        if (sr != null) { sr.destroy(); sr = null; }
        if (tts != null) { tts.shutdown(); tts = null; }
    }

    // ================= Voz: escuchar =================
    private void reiniciar(long ms) {
        h.removeCallbacks(escucharR);
        if (activo) h.postDelayed(escucharR, ms);
    }

    private void escuchar() {
        if (!activo || hablando) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            reiniciar(5000);
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { reiniciar(10000); return; }
        if (sr == null) {
            sr = SpeechRecognizer.createSpeechRecognizer(this);
            sr.setRecognitionListener(new RecognitionListener() {
                public void onReadyForSpeech(Bundle p) { }
                public void onBeginningOfSpeech() { }
                public void onRmsChanged(float r) { }
                public void onBufferReceived(byte[] b) { }
                public void onEndOfSpeech() { }
                public void onPartialResults(Bundle r) { }
                public void onEvent(int t, Bundle p) { }
                public void onError(int e) {
                    long espera = 250;
                    if (e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                        espera = 1000;
                        sr.destroy(); sr = null;
                    } else if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) espera = 5000;
                    else if (e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) espera = 3000;
                    reiniciar(espera);
                }
                public void onResults(Bundle r) {
                    ArrayList<String> lista = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (lista != null && !lista.isEmpty()) procesar(lista);
                    if (!hablando) reiniciar(200);
                }
            });
        }
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX");
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        try { sr.startListening(i); } catch (Exception ex) { reiniciar(1000); }
    }

    private void procesar(List<String> alternativas) {
        for (String alt : alternativas) {
            Matcher m = DESPERTAR.matcher(normalizar(alt));
            if (m.find()) {
                String comando = m.group(2).trim();
                // texto original después de "ultron" (con acentos y mayúsculas, para "escribe")
                String original = alt.replaceFirst("(?i)^.*?\\b(ultr[oó]n|ultra|ultro|altr[oó]n|hultr[oó]n)\\b[\\s,.:]*", "").trim();
                if (comando.isEmpty()) {
                    esperandoComando = true;
                    limiteComando = System.currentTimeMillis() + 8000;
                    decir("¿Sí?");
                } else {
                    esperandoComando = false;
                    ejecutar(comando, original);
                }
                return;
            }
        }
        if (esperandoComando && System.currentTimeMillis() < limiteComando) {
            esperandoComando = false;
            String alt = alternativas.get(0);
            ejecutar(normalizar(alt), alt.trim());
        }
    }

    // ================= Comandos =================
    private void ejecutar(String c, String original) {
        Matcher m;
        if ((m = ABRIR.matcher(c)).find()) { abrirApp(m.group(2)); return; }
        if ((m = PICAR.matcher(c)).find()) { picar(m.group(3)); return; }
        if (c.matches("^(escribe|escribir|escribeme)\\s+.+")) {
            escribir(original.replaceFirst("(?i)^\\s*escrib\\S*\\s+", ""));
            return;
        }
        if (c.matches(".*\\b(lee|leeme|que dice|que hay en)\\b.*")) { leerPantalla(); return; }
        if (c.matches("^(atras|regresa|regresar|vuelve)\\b.*")) { performGlobalAction(GLOBAL_ACTION_BACK); decir("Atrás."); return; }
        if (c.matches("^(inicio|home|pantalla de inicio|pantalla principal|sal|salir)\\b.*")) { performGlobalAction(GLOBAL_ACTION_HOME); decir("Inicio."); return; }
        if (c.matches(".*\\b(recientes|apps abiertas)\\b.*")) { performGlobalAction(GLOBAL_ACTION_RECENTS); return; }
        if (c.matches(".*\\bnotificaciones\\b.*")) { performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS); return; }
        if (c.matches("^(baja|bajale|desliza abajo|scroll abajo|mas abajo)\\b.*")) { desplazar(true); return; }
        if (c.matches("^(sube|subele|desliza arriba|scroll arriba|mas arriba)\\b.*")) { desplazar(false); return; }
        if (c.matches(".*\\b(que hora|la hora)\\b.*")) { decirHora(); return; }
        if (c.matches("^(silencio|callate|detente|para|alto)\\b.*")) { if (tts != null) tts.stop(); hablando = false; reiniciar(300); return; }
        if (c.matches("^(hola|que onda|buenos dias|buenas tardes|buenas noches)\\b.*")) { decir("Aquí estoy. ¿Cuál es la orden?"); return; }
        // "Ultron WhatsApp" sin verbo
        String pkg = buscarApp(c);
        if (pkg != null) { abrirApp(c); return; }
        decir("No entendí la orden: " + original);
    }

    private String buscarApp(String nombre) {
        for (Map.Entry<String, String> e : APPS.entrySet())
            if (nombre.matches(".*\\b" + Pattern.quote(e.getKey()) + "\\b.*")) return e.getValue();
        return null;
    }

    private void abrirApp(String nombre) {
        String pkg = buscarApp(nombre);
        if (pkg == null) { decir("No conozco la app " + nombre + "."); return; }
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) { decir(NOMBRES.get(pkg) + " no está instalada."); return; }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        startActivity(i);
        decir("Abriendo " + NOMBRES.get(pkg) + ".");
    }

    // ================= Leer y picar la pantalla =================
    private List<AccessibilityNodeInfo> nodosVisibles() {
        List<AccessibilityNodeInfo> todos = new ArrayList<>();
        List<AccessibilityNodeInfo> raices = new ArrayList<>();
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo r = w.getRoot();
                if (r != null && !getPackageName().contentEquals(String.valueOf(r.getPackageName()))) raices.add(r);
            }
        } catch (Exception ignored) { }
        if (raices.isEmpty()) {
            AccessibilityNodeInfo r = getRootInActiveWindow();
            if (r != null) raices.add(r);
        }
        for (AccessibilityNodeInfo r : raices) recorrer(r, todos, 0);
        return todos;
    }

    private void recorrer(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out, int prof) {
        if (n == null || prof > 40) return;
        if (n.isVisibleToUser()) out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) recorrer(n.getChild(i), out, prof + 1);
    }

    private static String textoDe(AccessibilityNodeInfo n) {
        CharSequence t = n.getText();
        if (t == null || t.length() == 0) t = n.getContentDescription();
        return t == null ? "" : t.toString().trim();
    }

    private void picar(String objetivo) {
        objetivo = objetivo.replaceAll("^(boton|el boton|la opcion|opcion)\\s+", "").trim();
        AccessibilityNodeInfo mejor = null;
        int mejorPuntos = 0;
        for (AccessibilityNodeInfo n : nodosVisibles()) {
            String t = normalizar(textoDe(n));
            if (t.isEmpty()) continue;
            int puntos = 0;
            if (t.equals(objetivo)) puntos = 100;
            else if (t.startsWith(objetivo)) puntos = 70;
            else if (t.matches(".*\\b" + Pattern.quote(objetivo) + "\\b.*")) puntos = 50;
            else if (t.contains(objetivo)) puntos = 30;
            if (puntos > 0 && t.length() < 60) puntos += 5;   // preferir botones cortos
            if (puntos > mejorPuntos) { mejorPuntos = puntos; mejor = n; }
        }
        if (mejor == null) { decir("No encuentro " + objetivo + " en la pantalla."); return; }

        AccessibilityNodeInfo n = mejor;
        while (n != null && !n.isClickable()) n = n.getParent();
        boolean ok = n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        if (!ok) {
            Rect r = new Rect();
            mejor.getBoundsInScreen(r);
            ok = tocar(r.centerX(), r.centerY());
        }
        decir(ok ? "Listo." : "No pude picar " + objetivo + ".");
    }

    private boolean tocar(int x, int y) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || x <= 0 || y <= 0) return false;
        Path p = new Path();
        p.moveTo(x, y);
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 60)).build();
        return dispatchGesture(g, null, null);
    }

    private void escribir(String texto) {
        AccessibilityNodeInfo campo = null;
        AccessibilityNodeInfo raiz = getRootInActiveWindow();
        if (raiz != null) campo = raiz.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (campo == null || !campo.isEditable()) {
            campo = null;
            for (AccessibilityNodeInfo n : nodosVisibles()) if (n.isEditable()) { campo = n; break; }
        }
        if (campo == null) { decir("No veo dónde escribir."); return; }
        campo.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, texto);
        boolean ok = campo.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        decir(ok ? "Escrito." : "No pude escribir ahí.");
    }

    private void leerPantalla() {
        LinkedHashSet<String> textos = new LinkedHashSet<>();
        AccessibilityNodeInfo raiz = getRootInActiveWindow();
        List<AccessibilityNodeInfo> lista = new ArrayList<>();
        if (raiz != null) recorrer(raiz, lista, 0);
        int largo = 0;
        for (AccessibilityNodeInfo n : lista) {
            String t = textoDe(n);
            if (t.length() > 1 && textos.add(t)) {
                largo += t.length();
                if (largo > 450 || textos.size() >= 25) break;
            }
        }
        if (textos.isEmpty()) { decir("No hay texto que leer en la pantalla."); return; }
        StringBuilder sb = new StringBuilder("En pantalla: ");
        for (String t : textos) sb.append(t).append(". ");
        decir(sb.toString());
    }

    private void desplazar(boolean abajo) {
        AccessibilityNodeInfo mejor = null;
        int area = 0;
        Rect r = new Rect();
        for (AccessibilityNodeInfo n : nodosVisibles()) {
            if (!n.isScrollable()) continue;
            n.getBoundsInScreen(r);
            int a = r.width() * r.height();
            if (a > area) { area = a; mejor = n; }
        }
        if (mejor == null) { decir("No hay nada que deslizar."); return; }
        mejor.performAction(abajo ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
    }

    // ================= Voz: hablar =================
    private void decirHora() {
        Calendar c = Calendar.getInstance();
        int h12 = c.get(Calendar.HOUR) == 0 ? 12 : c.get(Calendar.HOUR);
        int min = c.get(Calendar.MINUTE);
        decir((h12 == 1 ? "Es la una" : "Son las " + h12) + (min == 0 ? " en punto." : " con " + min + "."));
    }

    private void decir(String texto) {
        if (tts == null || !ttsListo) return;
        hablando = true;
        h.removeCallbacks(escucharR);
        if (sr != null) sr.cancel();          // no escucharse a sí mismo
        tts.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "ultron" + System.nanoTime());
    }

    private static String normalizar(String s) {
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return n.replaceAll("[¿?¡!.,;:\"]", " ").replaceAll("\\s+", " ").trim();
    }
}
