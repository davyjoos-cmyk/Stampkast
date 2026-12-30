package be.stampkast.app;

import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract.Document;
import android.util.Base64;
import android.util.Log;
import android.webkit.JavascriptInterface;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Een gedeeld bestand waarmee gsm en tablet gelijk blijven, bijvoorbeeld in een map van Google Drive.
 * Het is een zip met stampkast.json (alle lijsten) en per sample een bestand in s/.
 * De app raakt alleen het bestand aan dat de gebruiker zelf aanwees. Samenvoegen gebeurt in de pagina.
 */
class Share {
    private static final String INDEX = "stampkast.json", TITLE = "Stampkast gedeeld.zip";
    private static final int CHUNK = 384 * 1024;

    private final MainActivity app;
    private final SharedPreferences prefs;
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    /** De laatste versie die dit toestel las of schreef, en de versie die in de maak is. */
    private final File now, next, load;
    private ZipOutputStream out;
    private boolean entry;
    private ZipFile reading;
    private InputStream part;
    private String partId;

    Share(MainActivity app) {
        this.app = app;
        prefs = app.getSharedPreferences("gedeeld", 0);
        now = new File(app.getNoBackupFilesDir(), "gedeeld.zip");
        next = new File(app.getNoBackupFilesDir(), "gedeeld-nieuw.zip");
        load = new File(app.getNoBackupFilesDir(), "gedeeld-ophalen.zip");
    }

    void close() {
        work.shutdown();
    }

    // ---------- het bestand kiezen ----------

    /** Naam van het gedeelde bestand, of leeg als delen uit staat. */
    @JavascriptInterface
    public String name() {
        return prefs.getString("uri", null) == null ? "" : prefs.getString("naam", TITLE);
    }

    @JavascriptInterface
    public void create() {
        ask(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").putExtra(Intent.EXTRA_TITLE, TITLE), MainActivity.ASK_SHARE_NEW);
    }

    @JavascriptInterface
    public void pick() {
        ask(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), MainActivity.ASK_SHARE);
    }

    private void ask(Intent i, int code) {
        i.addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        app.runOnUiThread(() -> {
            try {
                app.startActivityForResult(i, code);
            } catch (ActivityNotFoundException e) {
                tell("stampDeelBestand", "ok", false, "waarom", "venster");
            }
        });
    }

    void picked(Uri u, boolean fresh) {
        if (u == null) {
            tell("stampDeelBestand", "ok", false, "waarom", "gestopt");
            return;
        }
        try {
            off();
            app.getContentResolver().takePersistableUriPermission(u,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            prefs.edit().putString("uri", u.toString()).apply();
            work.execute(() -> {
                String n = TITLE;
                try (Cursor c = app.getContentResolver().query(u, new String[]{Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
                    if (c != null && c.moveToFirst() && c.getString(0) != null) n = c.getString(0);
                } catch (RuntimeException e) {
                    Log.w("Stampkast", "naam gedeeld bestand", e);
                }
                prefs.edit().putString("naam", n).apply();
                tell("stampDeelBestand", "ok", true, "nieuw", fresh);
            });
        } catch (RuntimeException e) {
            Log.e("Stampkast", "gedeeld bestand", e);
            tell("stampDeelBestand", "ok", false, "waarom", "recht");
        }
    }

    /** Stopt met delen. Het bestand in Drive blijft staan. */
    @JavascriptInterface
    public void off() {
        String s = prefs.getString("uri", null);
        if (s != null) {
            try {
                app.getContentResolver().releasePersistableUriPermission(Uri.parse(s),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (SecurityException ignored) {
            }
        }
        prefs.edit().clear().apply();
        work.execute(() -> {
            synchronized (this) {
                closeReading();
                abort();
                now.delete();
                load.delete();
            }
        });
    }

    /** Betaal je op dit moment voor je verbinding, zoals bij mobiele data? */
    @JavascriptInterface
    public boolean metered() {
        ConnectivityManager c = app.getSystemService(ConnectivityManager.class);
        return c != null && c.isActiveNetworkMetered();
    }

    /** Grootte van de laatst bekende versie, als tekst want JavaScript krijgt geen long. */
    @JavascriptInterface
    public String size() {
        return String.valueOf(now.length());
    }

    // ---------- lezen ----------

    /** Haalt het bestand op als het veranderd is. Antwoordt via stampDeelOp. */
    @JavascriptInterface
    public void pull(boolean force) {
        work.execute(() -> {
            try {
                fetch(force);
            } catch (SecurityException e) {
                fail("stampDeelOp", "recht", e);
            } catch (FileNotFoundException e) {
                fail("stampDeelOp", "weg", e);
            } catch (IOException | RuntimeException e) {
                fail("stampDeelOp", "net", e);
            }
        });
    }

    private void fetch(boolean force) throws IOException {
        Uri u = uri();
        ContentResolver r = app.getContentResolver();
        try {
            r.refresh(u, null, null);
        } catch (RuntimeException e) {
            Log.w("Stampkast", "verversen", e);
        }
        String mark = mark(u);
        if (!force && now.exists() && !mark.isEmpty() && mark.equals(prefs.getString("gezien", ""))) {
            tell("stampDeelOp", "ok", true, "zelfde", true);
            return;
        }
        for (int turn = 0; ; turn++) {
            try (InputStream in = r.openInputStream(u); OutputStream o = new FileOutputStream(load)) {
                if (in == null) throw new FileNotFoundException("leeg antwoord");
                copy(in, o);
            }
            long size = size(u);
            if (load.length() == 0 && size <= 0) {
                prefs.edit().putString("gezien", mark).apply();
                tell("stampDeelOp", "ok", true, "leeg", true);
                return;
            }
            boolean ours = ours(load);
            if (!ours && load.length() > 0) {
                load.delete();
                tell("stampDeelOp", "ok", false, "waarom", "vreemd");
                return;
            }
            if (whole(load)) break;
            // Een half bestand: het ophalen viel weg, of het andere toestel stopte tijdens het bewaren.
            if (turn < 2) {
                pause(1500);
                continue;
            }
            if (size > 0 && size != load.length()) throw new IOException("half opgehaald: " + load.length() + " van " + size);
            Log.w("Stampkast", "gedeeld bestand is beschadigd en wordt opnieuw gemaakt");
            prefs.edit().putString("gezien", mark).apply();
            tell("stampDeelOp", "ok", true, "leeg", true);
            return;
        }
        synchronized (this) {
            closeReading();
            if (!load.renameTo(now)) throw new IOException("hernoemen");
        }
        prefs.edit().putString("gezien", mark).apply();
        tell("stampDeelOp", "ok", true, "leeg", false);
    }

    /** Een bestand van Stampkast begint altijd met de lijst. */
    private static boolean ours(File f) throws IOException {
        byte[] b = new byte[30 + INDEX.length()];
        try (InputStream in = new FileInputStream(f)) {
            int n = 0, k;
            while (n < b.length && (k = in.read(b, n, b.length - n)) > 0) n += k;
            return n == b.length && b[0] == 'P' && b[1] == 'K'
                    && new String(b, 30, INDEX.length(), StandardCharsets.US_ASCII).equals(INDEX);
        }
    }

    private static boolean whole(File f) throws IOException {
        try (ZipFile z = new ZipFile(f)) {
            return z.getEntry(INDEX) != null;
        } catch (ZipException e) {
            return false;
        }
    }

    /** De lijst uit de laatst bekende versie. */
    @JavascriptInterface
    public synchronized String index() {
        try (InputStream in = zip().getInputStream(zip().getEntry(INDEX))) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            copy(in, b);
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException e) {
            Log.e("Stampkast", "lijst lezen", e);
            return "";
        }
    }

    /** Volgende stuk van een sample in base64. Leeg is het einde, een uitroepteken is een fout. */
    @JavascriptInterface
    public synchronized String sample(String id, boolean first) {
        try {
            if (first) {
                if (part != null) part.close();
                part = null;
                ZipEntry e = zip().getEntry("s/" + id);
                if (e == null) return "!";
                part = zip().getInputStream(e);
                partId = id;
            }
            if (part == null || !id.equals(partId)) return "!";
            byte[] b = new byte[CHUNK];
            int n = 0, k;
            while (n < CHUNK && (k = part.read(b, n, CHUNK - n)) > 0) n += k;
            if (n == 0) {
                part.close();
                part = null;
                return "";
            }
            return Base64.encodeToString(b, 0, n, Base64.NO_WRAP);
        } catch (IOException | RuntimeException e) {
            Log.e("Stampkast", "sample lezen", e);
            return "!";
        }
    }

    // ---------- schrijven ----------

    @JavascriptInterface
    public synchronized boolean begin(String index) {
        abort();
        try {
            out = new ZipOutputStream(new FileOutputStream(next));
            out.setLevel(5);
            out.putNextEntry(new ZipEntry(INDEX));
            out.write(index.getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
            return true;
        } catch (IOException | RuntimeException e) {
            Log.e("Stampkast", "delen begin", e);
            abort();
            return false;
        }
    }

    /** Neemt een sample over uit de vorige versie. Onwaar als hij daar niet in staat. */
    @JavascriptInterface
    public synchronized boolean keep(String id) {
        if (out == null || !now.exists()) return false;
        try {
            ZipEntry e = zip().getEntry("s/" + id);
            if (e == null) return false;
            out.putNextEntry(new ZipEntry("s/" + id));
            try (InputStream in = zip().getInputStream(e)) {
                copy(in, out);
            }
            out.closeEntry();
            return true;
        } catch (IOException | RuntimeException e) {
            Log.e("Stampkast", "sample overnemen", e);
            abort();
            return false;
        }
    }

    @JavascriptInterface
    public synchronized boolean put(String id, String base64, boolean last) {
        if (out == null) return false;
        try {
            if (!entry) {
                out.putNextEntry(new ZipEntry("s/" + id));
                entry = true;
            }
            out.write(Base64.decode(base64, Base64.DEFAULT));
            if (last) {
                out.closeEntry();
                entry = false;
            }
            return true;
        } catch (IOException | RuntimeException e) {
            Log.e("Stampkast", "sample schrijven", e);
            abort();
            return false;
        }
    }

    @JavascriptInterface
    public synchronized void abort() {
        if (out != null) {
            try {
                out.close();
            } catch (IOException | RuntimeException ignored) {
            }
        }
        out = null;
        entry = false;
        next.delete();
    }

    /** Zet de nieuwe versie in het gedeelde bestand. Antwoordt via stampDeelWeg. */
    @JavascriptInterface
    public synchronized void commit() {
        if (out == null) {
            tell("stampDeelWeg", "ok", false, "waarom", "toestel");
            return;
        }
        try {
            out.close();
            out = null;
        } catch (IOException | RuntimeException e) {
            abort();
            fail("stampDeelWeg", "toestel", e);
            return;
        }
        work.execute(() -> {
            try {
                store();
            } catch (SecurityException e) {
                fail("stampDeelWeg", "recht", e);
            } catch (FileNotFoundException e) {
                fail("stampDeelWeg", "weg", e);
            } catch (IOException | RuntimeException e) {
                fail("stampDeelWeg", "net", e);
            }
        });
    }

    private void store() throws IOException {
        Uri u = uri();
        ContentResolver r = app.getContentResolver();
        String seen = prefs.getString("gezien", ""), mark = mark(u);
        if (!seen.isEmpty() && !mark.isEmpty() && !mark.equals(seen)) {
            // Het andere toestel was sneller: eerst opnieuw samenvoegen.
            tell("stampDeelWeg", "ok", false, "opnieuw", true);
            return;
        }
        OutputStream o = null;
        FileNotFoundException gone = null;
        for (String mode : new String[]{"wt", "rwt"}) {
            try {
                o = r.openOutputStream(u, mode);
                if (o != null) break;
            } catch (FileNotFoundException e) {
                gone = e;
            } catch (IllegalArgumentException | UnsupportedOperationException e) {
                Log.w("Stampkast", "schrijven met " + mode, e);
            }
        }
        if (o == null && gone != null) throw gone;
        if (o == null) throw new IOException("niet schrijfbaar");
        prefs.edit().remove("gezien").apply();
        try (OutputStream w = o; InputStream in = new FileInputStream(next)) {
            copy(in, w);
        }
        synchronized (this) {
            closeReading();
            if (!next.renameTo(now)) throw new IOException("hernoemen");
        }
        prefs.edit().putString("gezien", mark(u)).apply();
        tell("stampDeelWeg", "ok", true, "opnieuw", false);
    }

    // ---------- hulp ----------

    private Uri uri() throws FileNotFoundException {
        String s = prefs.getString("uri", null);
        if (s == null) throw new FileNotFoundException("geen bestand gekozen");
        return Uri.parse(s);
    }

    /** Tijd en grootte: verandert dit niet, dan is het bestand hetzelfde. Leeg als Drive geen tijd geeft. */
    private String mark(Uri u) {
        try (Cursor c = app.getContentResolver().query(u, new String[]{Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE}, null, null, null)) {
            if (c == null || !c.moveToFirst()) return "";
            int t = c.getColumnIndex(Document.COLUMN_LAST_MODIFIED), s = c.getColumnIndex(Document.COLUMN_SIZE);
            if (t < 0 || c.isNull(t)) return "";
            return c.getLong(t) + ":" + (s < 0 || c.isNull(s) ? "" : c.getLong(s));
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    private long size(Uri u) {
        try (ParcelFileDescriptor f = app.getContentResolver().openFileDescriptor(u, "r")) {
            return f == null ? -1 : f.getStatSize();
        } catch (IOException | RuntimeException e) {
            return -1;
        }
    }

    private ZipFile zip() throws IOException {
        if (reading == null) reading = new ZipFile(now);
        return reading;
    }

    private void closeReading() {
        try {
            if (part != null) part.close();
            if (reading != null) reading.close();
        } catch (IOException ignored) {
        }
        part = null;
        reading = null;
    }

    private static void copy(InputStream in, OutputStream o) throws IOException {
        byte[] b = new byte[65536];
        int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void fail(String function, String why, Exception e) {
        Log.e("Stampkast", "delen: " + why, e);
        tell(function, "ok", false, "waarom", why);
    }

    private void tell(String function, String k1, Object v1, String k2, Object v2) {
        try {
            app.tellPage(function, new JSONObject().put(k1, v1).put(k2, v2));
        } catch (JSONException ignored) {
        }
    }
}
