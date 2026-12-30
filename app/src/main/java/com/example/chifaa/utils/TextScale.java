package com.example.chifaa.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

/**
 * Taille du texte réglable dans l'application (cahier des charges, section 6 : accessibilité).
 * Trois niveaux, qui S'AJOUTENT au réglage du téléphone (fontScale système) :
 * normal ×1, grand ×1,15, très grand ×1,3. Tous les textes sont en sp : ils suivent.
 */
public final class TextScale {

    private TextScale() { }

    public static final float[] LEVELS = {1f, 1.15f, 1.3f};
    private static final String PREFS = "chifaa_display";
    private static final String KEY = "text_scale_level";

    public static int level(Context ctx) {
        int l = prefs(ctx).getInt(KEY, 0);
        return l >= 0 && l < LEVELS.length ? l : 0;
    }

    public static void setLevel(Context ctx, int level) {
        prefs(ctx).edit().putInt(KEY, Math.max(0, Math.min(LEVELS.length - 1, level))).apply();
    }

    /** Contexte avec la taille de texte choisie (appelé par ChifaaActivity.attachBaseContext). */
    public static Context wrap(Context base) {
        float factor = LEVELS[level(base)];
        if (factor == 1f) return base;
        Configuration c = new Configuration(base.getResources().getConfiguration());
        c.fontScale = c.fontScale * factor;
        return base.createConfigurationContext(c);
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
