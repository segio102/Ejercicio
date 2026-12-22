package com.miajedrez.app;

import android.app.Activity;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.ValueCallback;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Mi Ajedrez dentro de una app de Android.
 * La página se sirve desde los archivos de la app (assets/www) con una dirección https
 * de mentira, para que Stockfish (Workers y .wasm) y los puzzles carguen igual que en la web.
 * No necesita internet.
 */
public class MainActivity extends Activity {
  private static final String HOST = "appassets.androidplatform.net";
  private static final int BG = 0xFF161512;
  private WebView web;

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    getWindow().setStatusBarColor(BG);
    getWindow().setNavigationBarColor(BG);
    web = new WebView(this);
    web.setBackgroundColor(BG);
    setContentView(web);

    WebSettings s = web.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);           // localStorage: partidas, puzzles, progreso
    s.setMediaPlaybackRequiresUserGesture(false);
    s.setAllowFileAccess(false);
    s.setAllowContentAccess(false);

    web.setWebViewClient(new WebViewClient() {
      @Override
      public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
        Uri u = req.getUrl();
        if (!HOST.equals(u.getHost())) return null;
        String path = u.getPath();
        if (path == null || path.equals("/") || path.isEmpty()) path = "/index.html";
        String type = mime(path);
        try {
          InputStream in = getAssets().open("www" + path);
          WebResourceResponse res = new WebResourceResponse(type, type.startsWith("application/wasm") ? null : "utf-8", in);
          Map<String, String> h = new HashMap<>();
          h.put("Access-Control-Allow-Origin", "*");
          h.put("Cache-Control", "no-cache");
          res.setResponseHeaders(h);
          return res;
        } catch (IOException e) {
          return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null, null);
        }
      }

      @Override
      public boolean shouldOverrideUrlLoading(WebView view, String url) {
        return !HOST.equals(Uri.parse(url).getHost());   // la app no sale a otras páginas
      }
    });

    if (state != null) web.restoreState(state);
    else web.loadUrl("https://" + HOST + "/index.html");
  }

  private static String mime(String p) {
    if (p.endsWith(".html")) return "text/html";
    if (p.endsWith(".js")) return "text/javascript";
    if (p.endsWith(".css")) return "text/css";
    if (p.endsWith(".json")) return "application/json";
    if (p.endsWith(".wasm")) return "application/wasm";
    if (p.endsWith(".png")) return "image/png";
    if (p.endsWith(".svg")) return "image/svg+xml";
    return "text/plain";
  }

  // Botón atrás: cierra el menú, luego regresa a Jugar, y desde ahí sale de la app.
  @Override
  public void onBackPressed() {
    String js = "(function(){var a=window.__ajedrez;if(!a)return 'x';"
        + "if(a.drawerOpen){a.closeDrawer();return 'h';}"
        + "if(a.currentView&&a.currentView!=='menu'){a.showView('home');return 'h';}"
        + "return 'x';})()";
    web.evaluateJavascript(js, new ValueCallback<String>() {
      @Override
      public void onReceiveValue(String r) {
        if (r == null || r.contains("x")) MainActivity.super.onBackPressed();
      }
    });
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    super.onSaveInstanceState(out);
    web.saveState(out);
  }

  @Override
  protected void onPause() { super.onPause(); web.onPause(); }

  @Override
  protected void onResume() { super.onResume(); web.onResume(); }
}
