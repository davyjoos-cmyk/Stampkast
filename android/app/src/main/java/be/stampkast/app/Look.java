package be.stampkast.app;

import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.webkit.JavascriptInterface;

/** Laat de statusbalk en het opstartscherm de kleur van de gekozen stijl volgen. */
class Look {
    private final MainActivity app;
    private final SharedPreferences prefs;

    Look(MainActivity app) {
        this.app = app;
        prefs = app.getSharedPreferences("look", 0);
    }

    /** De kleur van vorige keer, zodat de app niet licht opflitst voor de pagina er staat. */
    void restore(View web) {
        int c = prefs.getInt("bar", 0);
        if (c != 0) apply(web, c, prefs.getBoolean("dark", false));
    }

    @JavascriptInterface
    public void bar(String color, boolean dark) {
        int c;
        try {
            c = Color.parseColor(color);
        } catch (IllegalArgumentException | StringIndexOutOfBoundsException e) {
            return;
        }
        if (c == prefs.getInt("bar", 0) && dark == prefs.getBoolean("dark", false)) return;
        prefs.edit().putInt("bar", c).putBoolean("dark", dark).apply();
        app.runOnUiThread(() -> apply(app.web(), c, dark));
    }

    private void apply(View web, int c, boolean dark) {
        app.getWindow().setStatusBarColor(c);
        app.getWindow().setBackgroundDrawable(new ColorDrawable(c));
        web.setBackgroundColor(c);
        View v = app.getWindow().getDecorView();
        int f = v.getSystemUiVisibility();
        v.setSystemUiVisibility(dark ? f & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : f | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
    }
}
