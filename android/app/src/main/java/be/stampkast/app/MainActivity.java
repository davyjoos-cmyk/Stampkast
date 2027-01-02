package be.stampkast.app;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.webkit.WebViewAssetLoader;

/** Toont de Stampkast-pagina uit de app zelf. Alleen updates en Claude gebruiken internet. */
public class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";
    private static final String START = "https://" + HOST + "/assets/www/index.html";
    private static final int ASK_FILE = 1, ASK_MIC = 2;
    static final int ASK_FOLDER = 4, ASK_SHARE = 5, ASK_SHARE_NEW = 6;

    private WebView web;
    private Backup backup;
    private Speech speech;
    private Share share;
    private Voices voices;
    private ValueCallback<Uri[]> fileResult;
    private PermissionRequest micRequest;
    /** De weergave is gecrasht: de pagina start dan opnieuw in de gewone stijl. */
    private static boolean crashed;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);

        web = new WebView(this);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setBackgroundColor(getColor(R.color.munt));
        setContentView(web);
        Look look = new Look(this);
        look.restore(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setTextZoom(100);

        WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return loader.shouldInterceptRequest(r.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (HOST.equals(r.getUrl().getHost())) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl()));
                } catch (ActivityNotFoundException ignored) {
                }
                return true;
            }

            @Override
            public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                crashed = d.didCrash();
                recreate();
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest r) {
                runOnUiThread(() -> askMic(r));
            }

            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                return chooseFile(cb, p);
            }
        });
        web.addJavascriptInterface(new Files(this), "StampAndroid");
        web.addJavascriptInterface(new Updater(this), "StampUpdater");
        backup = new Backup(this);
        web.addJavascriptInterface(backup, "StampBackup");
        speech = new Speech(this);
        web.addJavascriptInterface(speech, "StampSpeaker");
        voices = new Voices(this);
        web.addJavascriptInterface(voices, "StampVoices");
        web.addJavascriptInterface(new Claude(this), "StampClaude");
        share = new Share(this);
        web.addJavascriptInterface(share, "StampShare");
        web.addJavascriptInterface(look, "StampLook");
        web.loadUrl(crashed ? START + "?stuk=1" : START);
        crashed = false;
    }

    /** Hier komt een gesproken zin terecht, tot de pagina hem ophaalt. */
    java.io.File voiceFile(String id) {
        return new java.io.File(getCacheDir(), "stem-" + id.replaceAll("[^0-9]", "") + ".wav");
    }

    View web() {
        return web;
    }

    /** Roept een functie in de pagina aan. */
    void tellPage(String function, org.json.JSONObject o) {
        runOnUiThread(() -> web.evaluateJavascript("window." + function + "&&" + function + "(" + o + ")", null));
    }

    private void askMic(PermissionRequest r) {
        boolean audio = HOST.equals(r.getOrigin().getHost());
        for (String x : r.getResources()) audio &= PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(x);
        if (!audio) {
            r.deny();
        } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            r.grant(r.getResources());
        } else {
            if (micRequest != null) micRequest.deny();
            micRequest = r;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, ASK_MIC);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        super.onRequestPermissionsResult(code, names, results);
        if (code != ASK_MIC || micRequest == null) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) micRequest.grant(micRequest.getResources());
        else micRequest.deny();
        micRequest = null;
    }

    private boolean chooseFile(ValueCallback<Uri[]> cb, WebChromeClient.FileChooserParams p) {
        if (fileResult != null) fileResult.onReceiveValue(null);
        fileResult = cb;
        boolean audio = false, zip = false, json = false;
        for (String t : p.getAcceptTypes()) {
            audio |= t.contains("audio");
            zip |= t.contains("zip");
            json |= t.contains("json");
        }
        // Projecten zijn json: niet elke bestandsapp herkent dat type, dus dan alles tonen.
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType(audio && !zip && !json ? "audio/*" : "*/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.getMode() == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE);
        // Losse sporen van een nummer komen vaak in een zip.
        if (zip && !json) i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "application/zip", "application/x-zip-compressed", "application/octet-stream"});
        try {
            startActivityForResult(i, ASK_FILE);
            return true;
        } catch (ActivityNotFoundException e) {
            fileResult = null;
            return false;
        }
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == ASK_FOLDER) backup.picked(result == RESULT_OK && data != null ? data.getData() : null);
        if (code == ASK_SHARE || code == ASK_SHARE_NEW) share.picked(result == RESULT_OK && data != null ? data.getData() : null, code == ASK_SHARE_NEW);
        if (code != ASK_FILE || fileResult == null) return;
        Uri[] picked = null;
        if (result == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                picked = new Uri[data.getClipData().getItemCount()];
                for (int k = 0; k < picked.length; k++) picked[k] = data.getClipData().getItemAt(k).getUri();
            } else if (data.getData() != null) {
                picked = new Uri[]{data.getData()};
            }
        }
        fileResult.onReceiveValue(picked);
        fileResult = null;
    }

    /** Verbergt de systeembalken terwijl je op de grote pads speelt. */
    @SuppressWarnings("deprecation")
    void immersive(boolean on) {
        View d = getWindow().getDecorView();
        int bars = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION;
        int v = d.getSystemUiVisibility();
        d.setSystemUiVisibility(on ? v | bars : v & ~bars);
        // Veeg vanaf de rand niet per ongeluk terug tijdens het spelen (Android staat een beperkte hoogte toe).
        if (Build.VERSION.SDK_INT >= 29) {
            web.setSystemGestureExclusionRects(on
                    ? java.util.Collections.singletonList(new android.graphics.Rect(0, 0, web.getWidth(), web.getHeight()))
                    : java.util.Collections.emptyList());
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        web.evaluateJavascript("!!(window.stampBack&&stampBack())", done -> {
            if (!"true".equals(done)) moveTaskToBack(true);
        });
    }

    @Override
    protected void onDestroy() {
        speech.close();
        voices.close();
        share.close();
        web.destroy();
        super.onDestroy();
    }
}
