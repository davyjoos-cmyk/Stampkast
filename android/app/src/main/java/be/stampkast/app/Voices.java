package be.stampkast.app;

import android.net.ConnectivityManager;
import android.os.Build;
import android.os.StatFs;
import android.util.Log;
import android.webkit.JavascriptInterface;

import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.GenerationConfig;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Tien natuurlijke stemmen die op het toestel zelf werken (Supertonic 3, via sherpa-onnx).
 * Het model komt een keer van Hugging Face, op een vaste versie, en elk bestand wordt nagekeken.
 */
class Voices {
    private static final String FROM = "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/cca5a0e6c96e1d2c720986bf7e75fcc81dee3ae4/";
    /** naam, grootte, sha-256 */
    private static final String[][] FILES = {
            {"tts.json", "8253", "42078d3aef1cd43ab43021f3c54f47d2d75ceb4e75f627f118890128b06a0d09"},
            {"unicode_indexer.bin", "262144", "8402ca48e5189a8950138580b0fff64db6f072f24ac07cd54ba8b2fbb9883b30"},
            {"voice.bin", "517168", "67d5209b0ee8ce6c74105ffbe12fe6a7628aea3b4ba2fcb308a4a67938a93ce8"},
            {"duration_predictor.int8.onnx", "3700147", "c3eb91414d5ff8a7a239b7fe9e34e7e2bf8a8140d8375ffb14718b1c639325db"},
            {"vocoder.int8.onnx", "25991073", "e923d60f53f95eb1ce235f1dc33ec56d9c057823c96fa6f8acf98f32b0da6152"},
            {"text_encoder.int8.onnx", "36416150", "c7befd5ea8c3119769e8a6c1486c4edc6a3bc8365c67621c881bbb774b9902ff"},
            {"vector_estimator.int8.onnx", "78400833", "20cd86fa5c6effedfda0e7cffe5b0569ca401c440a0c3a1d72bf39286c0db3fd"},
    };
    private final MainActivity app;
    private final File dir;
    private final ScheduledExecutorService work = Executors.newSingleThreadScheduledExecutor();
    private volatile boolean busy, stop;
    private OfflineTts tts;
    private ScheduledFuture<?> idle;

    Voices(MainActivity app) {
        this.app = app;
        dir = new File(app.getNoBackupFilesDir(), "stemmen");
    }

    private static boolean supported() {
        return Arrays.stream(Build.SUPPORTED_ABIS).anyMatch(a -> a.equals("arm64-v8a") || a.equals("armeabi-v7a") || a.equals("x86_64"));
    }

    private boolean complete() {
        for (String[] f : FILES) if (new File(dir, f[0]).length() != Long.parseLong(f[1])) return false;
        return true;
    }

    private void tell(String function, Object... kv) {
        try {
            JSONObject o = new JSONObject();
            for (int i = 0; i < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]);
            app.tellPage(function, o);
        } catch (JSONException ignored) {
        }
    }

    /** geen (kan niet op dit toestel), weg, bezig of klaar */
    @JavascriptInterface
    public String state() {
        return !supported() ? "geen" : busy ? "bezig" : complete() ? "klaar" : "weg";
    }

    @JavascriptInterface
    public boolean metered() {
        ConnectivityManager c = app.getSystemService(ConnectivityManager.class);
        return c != null && c.isActiveNetworkMetered();
    }

    @JavascriptInterface
    public void stop() {
        stop = true;
    }

    /** Haalt op wat nog ontbreekt. Een afgebroken bestand gaat verder waar het stopte. */
    @JavascriptInterface
    public void fetch() {
        if (busy || !supported()) return;
        busy = true;
        stop = false;
        new Thread(() -> {
            String bad = "";
            try {
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
                long all = 0, done = 0;
                for (String[] f : FILES) {
                    all += Long.parseLong(f[1]);
                    done += Math.max(new File(dir, f[0]).length(), new File(dir, f[0] + ".deel").length());
                }
                if (new StatFs(dir.getPath()).getAvailableBytes() < all - done + 60_000_000L) throw new IOException("plaats");
                done = 0;
                for (String[] f : FILES) {
                    if (new File(dir, f[0]).length() != Long.parseLong(f[1])) one(f, done, all);
                    done += Long.parseLong(f[1]);
                }
            } catch (IOException | GeneralSecurityException | RuntimeException e) {
                Log.w("Stampkast", "stemmen ophalen", e);
                bad = stop ? "stop" : "plaats".equals(e.getMessage()) ? "plaats" : "net";
            }
            busy = false;
            tell("stampStemKlaar", "ok", bad.isEmpty(), "waarom", bad);
        }, "stemmen").start();
    }

    private void one(String[] f, long before, long all) throws IOException, GeneralSecurityException {
        File part = new File(dir, f[0] + ".deel");
        long size = Long.parseLong(f[1]);
        for (int attempt = 0; ; attempt++) {
            try {
                long have = part.length();
                if (have > size) {
                    //noinspection ResultOfMethodCallIgnored
                    part.delete();
                    have = 0;
                }
                if (have < size) {
                    HttpURLConnection c = (HttpURLConnection) new URL(FROM + f[0]).openConnection();
                    c.setConnectTimeout(20000);
                    c.setReadTimeout(30000);
                    c.setRequestProperty("Accept-Encoding", "identity");
                    if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
                    int code = c.getResponseCode();
                    if (code != 200 && code != 206) throw new IOException("antwoord " + code);
                    if (code == 200) have = 0;
                    try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part, have > 0)) {
                        byte[] b = new byte[131072];
                        int last = -1;
                        for (int n; (n = in.read(b)) > 0; ) {
                            if (stop) throw new IOException("stop");
                            out.write(b, 0, n);
                            have += n;
                            int p = (int) ((before + have) * 100 / all);
                            if (p != last) tell("stampStemStand", "p", last = p);
                        }
                    } finally {
                        c.disconnect();
                    }
                }
                if (part.length() == size && f[2].equals(sha(part)) && part.renameTo(new File(dir, f[0]))) return;
                //noinspection ResultOfMethodCallIgnored
                part.delete();
                throw new IOException("bestand klopt niet: " + f[0]);
            } catch (IOException e) {
                if (stop || attempt >= 3) throw e;
                Log.w("Stampkast", "opnieuw proberen", e);
                try {
                    Thread.sleep(2000L << attempt);
                } catch (InterruptedException x) {
                    throw e;
                }
            }
        }
    }

    private static String sha(File f) throws IOException, GeneralSecurityException {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[131072];
            for (int n; (n = in.read(b)) > 0; ) d.update(b, 0, n);
        }
        StringBuilder s = new StringBuilder();
        for (byte x : d.digest()) s.append(String.format("%02x", x));
        return s.toString();
    }

    private String at(String name) {
        return new File(dir, name).getPath();
    }

    private OfflineTts engine() {
        if (tts == null) {
            OfflineTtsSupertonicModelConfig m = new OfflineTtsSupertonicModelConfig();
            m.setDurationPredictor(at("duration_predictor.int8.onnx"));
            m.setTextEncoder(at("text_encoder.int8.onnx"));
            m.setVectorEstimator(at("vector_estimator.int8.onnx"));
            m.setVocoder(at("vocoder.int8.onnx"));
            m.setTtsJson(at("tts.json"));
            m.setUnicodeIndexer(at("unicode_indexer.bin"));
            m.setVoiceStyle(at("voice.bin"));
            OfflineTtsConfig c = new OfflineTtsConfig();
            c.getModel().setSupertonic(m);
            c.getModel().setNumThreads(Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() / 2)));
            tts = new OfflineTts(null, c);
        }
        return tts;
    }

    /** Het geheugen van de stemmen komt vrij als ze even niet gebruikt worden. */
    private void release() {
        if (tts != null) tts.free();
        tts = null;
    }

    /** Spreekt een zin in een wav-bestand. De pagina haalt het op met StampSpeaker.take. */
    @JavascriptInterface
    public void say(String id, String text, int voice, float speed, int steps, String lang) {
        work.execute(() -> {
            if (idle != null) idle.cancel(false);
            boolean ok = false;
            try {
                if (complete()) {
                    GenerationConfig g = new GenerationConfig();
                    g.setSid(voice);
                    g.setSpeed(speed);
                    g.setNumSteps(steps);
                    g.setExtra(Collections.singletonMap("lang", lang));
                    GeneratedAudio a = engine().generateWithConfig(text, g);
                    if (a.getSamples().length > 0) {
                        write(app.voiceFile(id), a.getSamples(), a.getSampleRate());
                        ok = true;
                    }
                }
            } catch (Throwable e) { // ook een ontbrekende bibliotheek of te weinig geheugen: de pagina krijgt dan een nette melding
                Log.w("Stampkast", "natuurlijke stem", e);
                release();
            }
            tell("stampSpoken", "id", id, "ok", ok, "v", "");
            idle = work.schedule(this::release, 90, TimeUnit.SECONDS);
        });
    }

    private static void write(File f, float[] s, int rate) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(44 + s.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + s.length * 2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(s.length * 2);
        for (float v : s) b.putShort((short) Math.round(Math.max(-1f, Math.min(1f, v)) * 32767));
        try (OutputStream o = new FileOutputStream(f)) {
            o.write(b.array());
        }
    }

    @JavascriptInterface
    public void remove() {
        if (busy) return;
        work.execute(this::release);
        File[] l = dir.listFiles();
        //noinspection ResultOfMethodCallIgnored
        if (l != null) for (File f : l) f.delete();
    }

    void close() {
        stop = true;
        work.execute(this::release);
        work.shutdown();
    }
}
