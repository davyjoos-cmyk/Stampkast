package be.stampkast.app;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.util.Base64;
import android.util.Log;
import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Laat de spraakmotor van Android een zin naar een bestand spreken, zodat de pagina er een sample van maakt. */
class Speech {
    private static final String LANGS = "nl en fr de";
    private final MainActivity app;
    private TextToSpeech tts;
    private boolean ready;

    Speech(MainActivity app) {
        this.app = app;
    }

    private void tell(String id, boolean ok, Object value) {
        try {
            app.tellPage("stampSpoken", new JSONObject().put("id", id).put("ok", ok).put("v", value));
        } catch (JSONException ignored) {
        }
    }

    private File file(String id) {
        return new File(app.getCacheDir(), "stem-" + id.replaceAll("[^0-9]", "") + ".wav");
    }

    /** Start de spraakmotor en stuurt de lijst met stemmen terug. */
    @JavascriptInterface
    public void voices(String id) {
        app.runOnUiThread(() -> {
            if (tts != null) tts.shutdown();
            ready = false;
            tts = new TextToSpeech(app, status -> app.runOnUiThread(() -> {
                ready = status == TextToSpeech.SUCCESS;
                if (ready) listen();
                tell(id, ready, ready ? list() : new JSONArray());
            }));
        });
    }

    private void listen() {
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String id) {
            }

            @Override
            public void onDone(String id) {
                tell(id, true, "");
            }

            @Override
            public void onError(String id) {
                tell(id, false, "");
            }

            @Override
            public void onError(String id, int code) {
                Log.w("Stampkast", "stem fout " + code);
                tell(id, false, "");
            }
        });
    }

    private JSONArray list() {
        JSONArray out = new JSONArray();
        try {
            Set<Voice> all = tts.getVoices();
            List<Voice> l = new ArrayList<>();
            if (all != null) for (Voice v : all) {
                boolean missing = v.getFeatures() != null && v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED);
                if (!missing && LANGS.contains(v.getLocale().getLanguage()) && v.getLocale().getLanguage().length() == 2) l.add(v);
            }
            Collections.sort(l, (a, b) -> {
                int c = rank(a) - rank(b);
                return c != 0 ? c : a.getName().compareTo(b.getName());
            });
            Locale nl = new Locale("nl", "BE");
            java.util.Map<String, Integer> count = new java.util.HashMap<>();
            for (Voice v : l) {
                String n = v.getLocale().getDisplayName(nl);
                int k = count.merge(n, 1, Integer::sum);
                out.put(new JSONArray().put(v.getName()).put(n.substring(0, 1).toUpperCase(nl) + n.substring(1) + ", stem " + k
                        + (v.isNetworkConnectionRequired() ? " (internet nodig)" : "")));
            }
        } catch (RuntimeException e) {
            Log.w("Stampkast", "stemmen", e);
        }
        return out;
    }

    /** Vlaams eerst, dan Nederlands, dan de rest. Stemmen die internet nodig hebben, achteraan. */
    private static int rank(Voice v) {
        Locale l = v.getLocale();
        int r = l.getLanguage().equals("nl") ? (l.getCountry().equals("BE") ? 0 : 1) : 2 + LANGS.indexOf(l.getLanguage());
        return r * 2 + (v.isNetworkConnectionRequired() ? 1 : 0);
    }

    @JavascriptInterface
    public void say(String id, String text, String voice, float rate, float pitch) {
        app.runOnUiThread(() -> {
            if (!ready || text.length() > TextToSpeech.getMaxSpeechInputLength()) {
                tell(id, false, "");
                return;
            }
            try {
                Set<Voice> all = tts.getVoices();
                if (all != null) for (Voice v : all) if (v.getName().equals(voice)) tts.setVoice(v);
                tts.setSpeechRate(rate);
                tts.setPitch(pitch);
                if (tts.synthesizeToFile(text, new Bundle(), file(id), id) != TextToSpeech.SUCCESS) tell(id, false, "");
            } catch (RuntimeException e) {
                Log.w("Stampkast", "stem", e);
                tell(id, false, "");
            }
        });
    }

    /** Geeft het gesproken bestand een keer terug als base64 en ruimt het op. */
    @JavascriptInterface
    public String take(String id) {
        File f = file(id);
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int n = 0;
            for (int k; n < b.length && (k = in.read(b, n, b.length - n)) > 0; ) n += k;
            return Base64.encodeToString(b, 0, n, Base64.NO_WRAP);
        } catch (IOException e) {
            Log.w("Stampkast", "stem lezen", e);
            return "";
        } finally {
            f.delete();
        }
    }

    @JavascriptInterface
    public void install() {
        app.runOnUiThread(() -> {
            for (String a : new String[]{"com.android.settings.TTS_SETTINGS", TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA}) {
                try {
                    app.startActivity(new Intent(a));
                    return;
                } catch (ActivityNotFoundException | SecurityException ignored) {
                }
            }
        });
    }

    void close() {
        if (tts != null) tts.shutdown();
        tts = null;
        ready = false;
    }
}
