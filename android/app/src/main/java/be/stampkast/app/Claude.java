package be.stampkast.app;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.text.InputType;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.widget.EditText;
import android.widget.FrameLayout;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Stuurt vragen naar de Claude API met de sleutel van de gebruiker.
 * De sleutel wordt in een venster van Android ingevuld, staat versleuteld op het toestel en gaat
 * alleen naar api.anthropic.com. De pagina kan vragen of er een sleutel is, maar krijgt hem nooit te zien.
 */
class Claude {
    private static final String SERVER = "https://api.anthropic.com/v1/messages";
    private static final String VERSION = "2026-10-21";
    private static final String ALIAS = "claude-sleutel", STORE = "AndroidKeyStore", CIPHER = "AES/GCM/NoPadding";
    private static final int MAX_ASK = 200_000, MAX_ANSWER = 2_000_000;

    private final MainActivity app;
    private final SharedPreferences prefs;
    private AlertDialog open;
    private String busy;
    private HttpURLConnection line;

    Claude(MainActivity app) {
        this.app = app;
        prefs = app.getSharedPreferences("claude", 0);
    }

    @JavascriptInterface
    public boolean hasKey() {
        return prefs.contains("sleutel");
    }

    /** Toont het venster om de sleutel in te vullen. */
    @JavascriptInterface
    public void askKey() {
        app.runOnUiThread(() -> {
            if (open != null && open.isShowing()) return;
            EditText field = new EditText(app);
            field.setHint("sk-ant-...");
            field.setSingleLine();
            field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            FrameLayout box = new FrameLayout(app);
            int side = Math.round(20 * app.getResources().getDisplayMetrics().density);
            box.setPadding(side, side / 2, side, 0);
            box.addView(field);
            open = new AlertDialog.Builder(app)
                    .setTitle("Je Claude-sleutel")
                    .setMessage("Plak hier de sleutel van platform.claude.com. Hij blijft versleuteld op dit toestel.")
                    .setView(box)
                    .setPositiveButton("Bewaar", null)
                    .setNegativeButton("Annuleer", null)
                    .create();
            // Geen schermafdruk van de sleutel.
            open.getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
            open.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            open.show();
            field.requestFocus();
            open.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String key = field.getText().toString().trim();
                if (!key.matches("sk-ant-[\\x21-\\x7e]{10,500}")) {
                    field.setError("Een sleutel begint met sk-ant- en heeft geen spaties");
                    return;
                }
                boolean ok = save(key);
                open.dismiss();
                keyNews(ok ? "ja" : "fout");
            });
        });
    }

    @JavascriptInterface
    public void forgetKey() {
        app.runOnUiThread(() -> new AlertDialog.Builder(app)
                .setMessage("De sleutel van dit toestel wissen?")
                .setPositiveButton("Wis", (d, w) -> {
                    wipe();
                    keyNews("weg");
                })
                .setNegativeButton("Annuleer", null)
                .show());
    }

    private void keyNews(String s) {
        try {
            app.tellPage("stampClaudeKey", new JSONObject().put("s", s));
        } catch (JSONException ignored) {
        }
    }

    private void wipe() {
        prefs.edit().clear().apply();
        try {
            KeyStore ks = KeyStore.getInstance(STORE);
            ks.load(null);
            ks.deleteEntry(ALIAS);
        } catch (GeneralSecurityException | IOException ignored) {
        }
    }

    private static SecretKey lock(boolean make) throws GeneralSecurityException, IOException {
        KeyStore ks = KeyStore.getInstance(STORE);
        ks.load(null);
        SecretKey k = (SecretKey) ks.getKey(ALIAS, null);
        if (k != null || !make) return k;
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
        g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return g.generateKey();
    }

    private boolean save(String key) {
        try {
            Cipher c = Cipher.getInstance(CIPHER);
            c.init(Cipher.ENCRYPT_MODE, lock(true));
            byte[] text = c.doFinal(key.getBytes(StandardCharsets.UTF_8));
            return prefs.edit().putString("iv", Base64.encodeToString(c.getIV(), Base64.NO_WRAP))
                    .putString("sleutel", Base64.encodeToString(text, Base64.NO_WRAP)).commit();
        } catch (GeneralSecurityException | IOException | RuntimeException e) {
            Log.w("Stampkast", "sleutel bewaren: " + e.getClass().getSimpleName());
            return false;
        }
    }

    private String key() {
        try {
            SecretKey k = lock(false);
            String iv = prefs.getString("iv", null), text = prefs.getString("sleutel", null);
            if (k == null || iv == null || text == null) return null;
            Cipher c = Cipher.getInstance(CIPHER);
            c.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)));
            return new String(c.doFinal(Base64.decode(text, Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IOException | RuntimeException e) {
            Log.w("Stampkast", "sleutel lezen: " + e.getClass().getSimpleName());
            return null;
        }
    }

    /** Stuurt een vraag. Het antwoord komt bij stampClaudeDone: status 0 is geen verbinding, 1 is geen sleutel. */
    @JavascriptInterface
    public boolean ask(String id, String body) {
        synchronized (this) {
            if (busy != null || body.length() > MAX_ASK) return false;
            busy = id;
        }
        new Thread(() -> {
            int status = 0;
            String answer = "";
            String key = key();
            if (key == null) {
                status = 1;
                if (hasKey()) {
                    wipe();
                    keyNews("stuk");
                }
            } else {
                HttpURLConnection c = null;
                try {
                    c = (HttpURLConnection) new URL(SERVER).openConnection();
                    c.setInstanceFollowRedirects(false);
                    c.setConnectTimeout(20_000);
                    c.setReadTimeout(240_000);
                    c.setRequestMethod("POST");
                    c.setDoOutput(true);
                    c.setRequestProperty("content-type", "application/json");
                    c.setRequestProperty("anthropic-version", VERSION);
                    c.setRequestProperty("x-api-key", key);
                    synchronized (this) {
                        if (!id.equals(busy)) return;
                        line = c;
                    }
                    byte[] b = body.getBytes(StandardCharsets.UTF_8);
                    c.setFixedLengthStreamingMode(b.length);
                    try (OutputStream o = c.getOutputStream()) {
                        o.write(b);
                    }
                    int code = c.getResponseCode();
                    try (InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream()) {
                        answer = in == null ? "" : read(in);
                    }
                    status = code;
                } catch (IOException | RuntimeException e) {
                    Log.w("Stampkast", "claude: " + e.getClass().getSimpleName());
                } finally {
                    if (c != null) c.disconnect();
                }
            }
            synchronized (this) {
                if (!id.equals(busy)) return; // gestopt
                busy = null;
                line = null;
            }
            try {
                app.tellPage("stampClaudeDone", new JSONObject().put("id", id).put("status", status).put("body", answer));
            } catch (JSONException ignored) {
            }
        }).start();
        return true;
    }

    @JavascriptInterface
    public void stop() {
        HttpURLConnection c;
        synchronized (this) {
            c = line;
            busy = null;
            line = null;
        }
        if (c != null) new Thread(c::disconnect).start();
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        for (int n; (n = in.read(b)) > 0; ) {
            if (o.size() + n > MAX_ANSWER) throw new IOException("te lang");
            o.write(b, 0, n);
        }
        return new String(o.toByteArray(), StandardCharsets.UTF_8);
    }
}
