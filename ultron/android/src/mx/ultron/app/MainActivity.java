package mx.ultron.app;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Locale;

public class MainActivity extends Activity {
    private WebView wv;
    private SpeechRecognizer sr;
    private TextToSpeech tts;
    private ValueCallback<Uri[]> archivoCb;
    private static final int REQ_MIC = 1, REQ_CAM = 2;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        wv = new WebView(this);
        wv.setBackgroundColor(0xFF000000);
        setContentView(wv);
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(true);
        wv.addJavascriptInterface(new Puente(), "AndroidVoz");
        wv.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                return manejar(url);
            }
        });
        wv.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest req) {
                runOnUiThread(new Runnable() { public void run() { req.grant(req.getResources()); } });
            }
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (archivoCb != null) archivoCb.onReceiveValue(null);
                archivoCb = cb;
                try {
                    startActivityForResult(new Intent(MediaStore.ACTION_IMAGE_CAPTURE), REQ_CAM);
                } catch (Exception e) {
                    archivoCb.onReceiveValue(null); archivoCb = null;
                }
                return true;
            }
        });
        tts = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
            public void onInit(int st) {
                if (st == TextToSpeech.SUCCESS) {
                    tts.setLanguage(new Locale("es", "MX"));
                    tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                        public void onStart(String id) {}
                        public void onDone(String id) { js("window.__ttsFin&&__ttsFin()"); }
                        public void onError(String id) { js("window.__ttsFin&&__ttsFin()"); }
                    });
                }
            }
        });
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
        wv.loadUrl("file:///android_asset/index.html");
    }

    private boolean manejar(String url) {
        if (url.startsWith("file:")) return false;
        if (url.startsWith("intent:")) {
            Intent i = null;
            try {
                i = Intent.parseUri(url, Intent.URI_INTENT_SCHEME);
                i.setSelector(null);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception e) {
                String fb = i != null ? i.getStringExtra("browser_fallback_url") : null;
                if (fb != null) abrirExterno(fb);
                else if (i != null && i.getPackage() != null)
                    abrirExterno("https://play.google.com/store/apps/details?id=" + i.getPackage());
            }
            return true;
        }
        abrirExterno(url);
        return true;
    }

    private void abrirExterno(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (ActivityNotFoundException e) { }
    }

    private void js(final String code) {
        wv.post(new Runnable() { public void run() { wv.evaluateJavascript(code, null); } });
    }

    private void srEvento(String tipo, String dato) {
        js("window.__srEvento&&__srEvento(" + JSONObject.quote(tipo) + "," + JSONObject.quote(dato == null ? "" : dato) + ")");
    }

    private static String primero(Bundle b) {
        ArrayList<String> l = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return (l != null && !l.isEmpty()) ? l.get(0) : "";
    }

    class Puente {
        @JavascriptInterface
        public void escuchar(final String lang) {
            runOnUiThread(new Runnable() { public void run() {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
                    srEvento("error", "not-allowed"); srEvento("end", ""); return;
                }
                if (sr == null) {
                    sr = SpeechRecognizer.createSpeechRecognizer(MainActivity.this);
                    sr.setRecognitionListener(new RecognitionListener() {
                        public void onReadyForSpeech(Bundle p) { srEvento("start", ""); }
                        public void onBeginningOfSpeech() {}
                        public void onRmsChanged(float r) {}
                        public void onBufferReceived(byte[] x) {}
                        public void onEndOfSpeech() {}
                        public void onError(int e) {
                            String c = (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) ? "no-speech"
                                : e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ? "not-allowed"
                                : (e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) ? "network" : "aborted";
                            srEvento("error", c); srEvento("end", "");
                        }
                        public void onResults(Bundle r) { srEvento("final", primero(r)); srEvento("end", ""); }
                        public void onPartialResults(Bundle r) { String t = primero(r); if (t.length() > 0) srEvento("parcial", t); }
                        public void onEvent(int t, Bundle p) {}
                    });
                }
                Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
                i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
                sr.startListening(i);
            }});
        }
        @JavascriptInterface
        public void parar() { runOnUiThread(new Runnable() { public void run() { if (sr != null) sr.stopListening(); } }); }
        @JavascriptInterface
        public void abortar() {
            runOnUiThread(new Runnable() { public void run() { if (sr != null) { sr.cancel(); srEvento("end", ""); } } });
        }
        @JavascriptInterface
        public void hablar(String texto, float tono, float vel) {
            if (tts == null) return;
            tts.setPitch(tono); tts.setSpeechRate(vel);
            Bundle p = new Bundle();
            tts.speak(texto, TextToSpeech.QUEUE_FLUSH, p, "ultron");
        }
        @JavascriptInterface
        public void callar() { if (tts != null) tts.stop(); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_CAM && archivoCb != null) { archivoCb.onReceiveValue(null); archivoCb = null; }
        super.onActivityResult(req, res, data);
    }

    @Override
    public void onBackPressed() {
        if (wv.canGoBack()) wv.goBack(); else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (sr != null) sr.destroy();
        if (tts != null) tts.shutdown();
        wv.destroy();
        super.onDestroy();
    }
}
