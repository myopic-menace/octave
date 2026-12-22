package com.ev.octave;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;

/**
 * The two looks Ev can choose in Settings, for Home, the full player, the small player's bar and the widget: the playing
 * cover as a turning record or as a square with soft corners, and the album's colors or the aurora ones everywhere.
 */
final class Look {
    private Look() {}

    static boolean record = true, aurora;
    private static Bitmap sky;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("look", Context.MODE_PRIVATE); }

    /** Called wherever something of Octave can start: the screens, the player and the widget. */
    static void load(Context c) {
        SharedPreferences p = prefs(c);
        record = p.getBoolean("record", true);
        aurora = p.getBoolean("aurora", false);
    }

    static void set(Context c, boolean asRecord, boolean inAurora) {
        record = asRecord;
        aurora = inAurora;
        prefs(c).edit().putBoolean("record", asRecord).putBoolean("aurora", inAurora).apply();
    }

    /** What the blurred background is made from. */
    static Bitmap behind(Bitmap cover) { return aurora ? sky() : cover; }

    /** The progress bar's colors. */
    static int[] accents(Bitmap cover) { return aurora ? Ui.AURORA : Art.accents(cover); }

    /** Teal, blue and violet side by side, slanted. They are deeper than the accents, because Art darkens what it is given. */
    static synchronized Bitmap sky() {
        if (sky != null) return sky;
        sky = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Paint p = new Paint();
        p.setShader(new LinearGradient(0, 8, 64, 56, new int[]{0xFF1F958B, 0xFF3C4CC0, 0xFF8449AE}, new float[]{0.05f, 0.5f, 0.95f}, Shader.TileMode.CLAMP));
        new Canvas(sky).drawRect(0, 0, 64, 64, p);
        return sky;
    }
}
