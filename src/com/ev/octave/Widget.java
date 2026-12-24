package com.ev.octave;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.Bundle;
import android.util.Size;
import android.view.KeyEvent;
import android.view.View;
import android.widget.RemoteViews;

/**
 * The home screen widget: the record, the song, its bar and three buttons over the album's colors. Made lower it becomes
 * one row, made narrow a square. The player draws it while it runs; otherwise it shows the last song, paused.
 */
public final class Widget extends AppWidgetProvider {
    /** What was drawn last, so that moving the bar does not send the pictures again. */
    private static String drawn = "";
    private static Bitmap madeFrom, record, back;
    private static int[] colors;

    private static int[] ids(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        return m == null ? new int[0] : m.getAppWidgetIds(new ComponentName(c, Widget.class));
    }

    private static SharedPreferences saved(Context c) { return c.getSharedPreferences("widget", Context.MODE_PRIVATE); }

    /** The song, its cover or whether it plays may have changed. */
    static void show(Context c, Track t, Bitmap art, boolean playing, long at, long length) {
        int[] ids = ids(c);
        String now = (t == null ? "" : t.id + "|" + t.title + "|" + t.artist) + "|" + playing + "|" + System.identityHashCode(art) + "|" + ids.length;
        if (t != null) saved(c).edit().putLong("id", t.id).putString("title", t.title).putString("artist", t.artist).putLong("at", at).putLong("length", length).apply();
        if (ids.length == 0) return;
        if (now.equals(drawn)) { move(c, t, art, at, length); return; }
        drawn = now;
        for (int id : ids) draw(c, id, t == null ? null : t.title, t == null ? "" : t.artist, art, playing, t == null ? 0 : (float) at / Math.max(1, length));
    }

    /** The look changed, so nothing that was made before can be used again. */
    static synchronized void forget() { drawn = ""; madeFrom = record = back = null; }

    /** Only the bar. */
    static void move(Context c, Track t, Bitmap art, long at, long length) {
        int[] ids = ids(c);
        if (ids.length == 0 || t == null) return;
        dress(art);
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        for (int id : ids) {
            RemoteViews v = new RemoteViews(c.getPackageName(), layout(m, id));
            v.setImageViewBitmap(R.id.bar, bar(c, m, id, (float) at / Math.max(1, length)));
            m.partiallyUpdateAppWidget(id, v);
        }
    }

    /** Android asks after a restart, and when a widget is put on the home screen. The cover is read off the main thread. */
    @Override public void onUpdate(final Context c, AppWidgetManager m, final int[] ids) {
        drawn = ""; // the player, if it runs, draws all of it again at the next change
        Look.load(c);
        final PendingResult hold = goAsync();
        new Thread(new Runnable() { @Override public void run() {
            Bitmap art = null;
            SharedPreferences p = saved(c);
            long song = p.getLong("id", -1);
            boolean playing = PlayerService.playingNow;
            Opened.load(c);
            if (song != -1 && (Opened.is(song) || Library.allowed(c))) try { art = Covers.load(c, song, 512); }
            catch (java.io.IOException e) { /* no cover in this file */ }
            catch (RuntimeException e) { /* the storage is not ready yet; the plain record will do */ }
            synchronized (Widget.class) { for (int id : ids) draw(c, id, p.getString("title", null), p.getString("artist", ""), art, playing, (float) p.getLong("at", 0) / Math.max(1, p.getLong("length", 1))); }
            if (hold != null) hold.finish();
        } }).start();
    }

    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) { onUpdate(c, m, new int[]{id}); }

    private static int layout(AppWidgetManager m, int id) {
        Bundle o = m.getAppWidgetOptions(id);
        // in dp, for the phone held upright; 0 when the launcher doesn't say
        int w = o == null ? 0 : o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), h = o == null ? 0 : o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        return h > 0 && h < 160 ? R.layout.widget_row : w > 0 && w < 230 ? R.layout.widget_square : R.layout.widget_card;
    }

    /** How strongly the album's colors lie on the card, of 255. */
    private static final int WASH = 190;

    /** Prism draws Duskfall 2.1's card behind the widgets it shows, frosted, and says so. */
    private static boolean onCard(AppWidgetManager m, int id) {
        Bundle o = m.getAppWidgetOptions(id);
        return o != null && o.getBoolean("duskfall_glass", false);
    }

    private static synchronized void dress(Bitmap art) {
        if (record != null && art == madeFrom) return;
        madeFrom = art;
        record = Covers.picture(art, 280, Look.record);
        back = Art.card(Look.behind(art));
        colors = Look.accents(art);
    }

    private static synchronized void draw(Context c, int id, String title, String artist, Bitmap art, boolean playing, float part) {
        dress(art);
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        RemoteViews v = new RemoteViews(c.getPackageName(), layout(m, id));
        v.setImageViewBitmap(R.id.back, back);
        v.setInt(R.id.back, "setImageAlpha", WASH);
        boolean carded = onCard(m, id);
        v.setInt(android.R.id.background, "setBackgroundResource", carded ? R.drawable.widget_clear : R.drawable.widget_bg);
        v.setViewVisibility(R.id.edge, carded ? View.GONE : View.VISIBLE);
        v.setImageViewBitmap(R.id.record, record);
        v.setImageViewBitmap(R.id.bar, bar(c, m, id, part));
        boolean card = layout(m, id) == R.layout.widget_card;
        words(c, v, R.id.title, title == null ? "Octave" : title, card ? 17 : 16, true, 0xFFF4F6FA, room(c, m, id));
        words(c, v, R.id.artist, title == null ? "Tap play to shuffle your songs" : artist, card ? 13.5f : 13, false, 0xFFD5DBEA, room(c, m, id));
        v.setViewVisibility(R.id.bar, title == null ? View.INVISIBLE : View.VISIBLE);
        v.setImageViewResource(R.id.play, playing ? R.drawable.ic_pause : R.drawable.ic_play);
        v.setContentDescription(R.id.play, playing ? "Pause" : "Play");
        v.setOnClickPendingIntent(R.id.play, PlayerService.key(c, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        v.setOnClickPendingIntent(R.id.next, PlayerService.key(c, KeyEvent.KEYCODE_MEDIA_NEXT));
        v.setOnClickPendingIntent(R.id.previous, PlayerService.key(c, KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        Intent open = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        if (open != null) v.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_IMMUTABLE));
        m.updateAppWidget(id, v);
    }

    /** How wide the words and the bar can be, in pixels. */
    private static int room(Context c, AppWidgetManager m, int id) {
        Bundle o = m.getAppWidgetOptions(id);
        int w = o == null ? 0 : o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), kind = layout(m, id);
        if (w == 0) w = 340;
        return Math.max(60, Math.round(c.getResources().getDisplayMetrics().density * (w - (kind == R.layout.widget_square ? 40 : kind == R.layout.widget_row ? 190 : 140))));
    }

    /**
     * One line of Jost as a picture. A launcher builds a widget with a restricted context, which never loads an app's
     * own fonts, so a TextView would show the phone's letters whatever the layout asks for.
     */
    private static void words(Context c, RemoteViews v, int view, String s, float sp, boolean strong, int color, int wide) {
        Ui.loadFonts(c);
        android.util.DisplayMetrics d = c.getResources().getDisplayMetrics();
        android.text.TextPaint p = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(strong ? Ui.SEMI : Ui.REG);
        p.setColor(color);
        p.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, sp, d));
        String one = s.replace('\n', ' ');
        android.text.StaticLayout l = android.text.StaticLayout.Builder.obtain(one, 0, one.length(), p, wide).setMaxLines(1).setEllipsize(android.text.TextUtils.TruncateAt.END).build();
        Bitmap b = Bitmap.createBitmap(d, wide, Math.max(1, l.getHeight()), Bitmap.Config.ARGB_8888);
        l.draw(new Canvas(b));
        v.setImageViewBitmap(view, b);
        v.setContentDescription(view, s);
    }

    /** The bar as a picture, because a widget's own progress bar can't take the album's colors. */
    private static Bitmap bar(Context c, AppWidgetManager m, int id, float part) {
        float k = c.getResources().getDisplayMetrics().density;
        int wide = room(c, m, id), high = Math.round(k * 6);
        Bitmap b = Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888);
        Canvas x = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0x3DF4F6FA);
        x.drawRoundRect(0, 0, wide, high, high / 2f, high / 2f, p);
        part = Math.max(0, Math.min(1, part));
        if (part == 0) return b;
        p.setColor(0xFFFFFFFF);
        p.setShader(new LinearGradient(0, 0, wide, 0, colors, null, Shader.TileMode.CLAMP));
        x.drawRoundRect(0, 0, Math.max(high, wide * part), high, high / 2f, high / 2f, p);
        return b;
    }
}
