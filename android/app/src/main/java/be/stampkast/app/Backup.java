package be.stampkast.app;

import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.util.Log;
import android.webkit.JavascriptInterface;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Schrijft reservekopieen in een map die de gebruiker zelf koos, en houdt de laatste vijf. */
class Backup {
    private static final int KEEP = 5;
    private static final String NAME = "stampkast-reserve-\\d{4}-\\d{2}-\\d{2}-\\d{4}\\.json";
    private final MainActivity app;
    private final SharedPreferences prefs;
    private Writer out;
    private Uri file;

    Backup(MainActivity app) {
        this.app = app;
        prefs = app.getSharedPreferences("reserve", 0);
    }

    private Uri tree() {
        String s = prefs.getString("map", null);
        return s == null ? null : Uri.parse(s);
    }

    private static Uri root(Uri tree) {
        return DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
    }

    /** Naam van de gekozen map, of leeg als het uit staat. */
    @JavascriptInterface
    public String folder() {
        return tree() == null ? "" : prefs.getString("naam", "gekozen map");
    }

    /** Tijdstip van de laatste geslaagde kopie. Als tekst, want JavaScript krijgt geen long. */
    @JavascriptInterface
    public String last() {
        return String.valueOf(prefs.getLong("laatste", 0));
    }

    @JavascriptInterface
    public void pick() {
        app.runOnUiThread(() -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                    .putExtra(DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri(
                            "com.android.externalstorage.documents", "primary:Download/Stampkast"))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            try {
                app.startActivityForResult(i, MainActivity.ASK_FOLDER);
            } catch (ActivityNotFoundException e) {
                tell(false);
            }
        });
    }

    void picked(Uri u) {
        if (u == null) {
            tell(false);
            return;
        }
        try {
            off();
            ContentResolver r = app.getContentResolver();
            r.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            String name = "gekozen map";
            try (Cursor c = r.query(root(u), new String[]{Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst() && c.getString(0) != null) name = c.getString(0);
            }
            prefs.edit().putString("map", u.toString()).putString("naam", name).apply();
            tell(true);
        } catch (RuntimeException e) {
            Log.e("Stampkast", "map", e);
            tell(false);
        }
    }

    private void tell(boolean ok) {
        try {
            app.tellPage("stampFolder", new JSONObject().put("ok", ok));
        } catch (JSONException ignored) {
        }
    }

    /** Stopt met kopieen maken. Bestaande kopieen blijven staan. */
    @JavascriptInterface
    public void off() {
        Uri t = tree();
        if (t != null) {
            try {
                app.getContentResolver().releasePersistableUriPermission(t,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (SecurityException ignored) {
            }
        }
        prefs.edit().remove("map").remove("naam").apply();
    }

    @JavascriptInterface
    public synchronized boolean begin() {
        abort();
        Uri t = tree();
        if (t == null) return false;
        try {
            String n = "stampkast-reserve-" + new SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.ROOT).format(new Date()) + ".json";
            for (String[] f : list(t)) if (f[0].equals(n)) delete(t, f[1]);
            file = DocumentsContract.createDocument(app.getContentResolver(), root(t), "application/json", n);
            if (file == null) return false;
            OutputStream o = app.getContentResolver().openOutputStream(file);
            if (o == null) return false;
            out = new OutputStreamWriter(o, StandardCharsets.UTF_8);
            return true;
        } catch (IOException | RuntimeException e) {
            Log.e("Stampkast", "reserve begin", e);
            abort();
            return false;
        }
    }

    @JavascriptInterface
    public synchronized boolean chunk(String s) {
        try {
            if (out == null) return false;
            out.write(s);
            return true;
        } catch (IOException | RuntimeException e) {
            Log.e("Stampkast", "reserve", e);
            return false;
        }
    }

    @JavascriptInterface
    public synchronized boolean finish() {
        if (out == null) return false;
        try {
            out.close();
            out = null;
            file = null;
            prefs.edit().putLong("laatste", System.currentTimeMillis()).apply();
            prune();
            return true;
        } catch (IOException | RuntimeException e) {
            Log.e("Stampkast", "reserve einde", e);
            abort();
            return false;
        }
    }

    @JavascriptInterface
    public synchronized void abort() {
        try {
            if (out != null) out.close();
        } catch (IOException ignored) {
        }
        out = null;
        try {
            if (file != null) DocumentsContract.deleteDocument(app.getContentResolver(), file);
        } catch (IOException | RuntimeException ignored) {
        }
        file = null;
    }

    /** Alleen bestanden die deze klasse zelf maakte: naam en id. */
    private List<String[]> list(Uri t) {
        List<String[]> l = new ArrayList<>();
        Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(t, DocumentsContract.getTreeDocumentId(t));
        try (Cursor c = app.getContentResolver().query(kids,
                new String[]{Document.COLUMN_DISPLAY_NAME, Document.COLUMN_DOCUMENT_ID}, null, null, null)) {
            while (c != null && c.moveToNext()) {
                String n = c.getString(0);
                if (n != null && n.matches(NAME)) l.add(new String[]{n, c.getString(1)});
            }
        }
        return l;
    }

    private void delete(Uri t, String id) throws IOException {
        DocumentsContract.deleteDocument(app.getContentResolver(), DocumentsContract.buildDocumentUriUsingTree(t, id));
    }

    private void prune() {
        try {
            Uri t = tree();
            if (t == null) return;
            List<String[]> l = list(t);
            Collections.sort(l, (a, b) -> b[0].compareTo(a[0]));
            for (int i = KEEP; i < l.size(); i++) delete(t, l.get(i)[1]);
        } catch (IOException | RuntimeException e) {
            Log.w("Stampkast", "oude kopieen opruimen", e);
        }
    }
}
