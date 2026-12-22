package com.ev.octave;

import android.content.Context;
import android.graphics.*;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.Size;
import android.view.View;
import android.view.ViewOutlineProvider;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Album covers, read off the main thread and kept in memory, one per album in a small and a large size. */
final class Covers {
    private Covers() {}

    static final int SMALL = 192, LARGE = 800;
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>((int) Math.min(48 << 20, Runtime.getRuntime().maxMemory() / 6)) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    /** Albums without a cover, so they are not looked for again while scrolling. */
    private static final Set<Long> NONE = new HashSet<Long>();
    private static final ExecutorService IO = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static boolean missing(Track t) { return NONE.contains(t.albumId); }
    /** After the songs changed: a cover may have been added. */
    static void forgetMissing() { NONE.clear(); }

    /** The record that Home shows, as a picture for the widget. */
    static Bitmap record(Bitmap art, int px) {
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float mid = px / 2f;
        if (art != null) {
            BitmapShader s = new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            float k = (float) px / Math.min(art.getWidth(), art.getHeight());
            m.setScale(k, k);
            m.postTranslate((px - art.getWidth() * k) / 2, (px - art.getHeight() * k) / 2);
            s.setLocalMatrix(m);
            p.setShader(s);
        } else p.setColor(0xFF1A2542);
        c.drawCircle(mid, mid, mid, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(px / 110f);
        p.setColor(0x33FFFFFF);
        c.drawCircle(mid, mid, mid - px / 220f, p);
        if (art == null) for (float at = 0.4f; at < 0.98f; at += 0.09f) c.drawCircle(mid, mid, mid * at, p);
        p.setStyle(Paint.Style.FILL);
        if (art == null) { p.setColor(0xFF33518F); c.drawCircle(mid, mid, mid * 0.32f, p); }
        p.setColor(0xCCF4F6FA);
        c.drawCircle(mid, mid, px * 0.034f, p);
        p.setColor(0xFF04060D);
        c.drawCircle(mid, mid, px * 0.027f, p);
        return b;
    }

    /** A square cover with 12dp corners. Without one it shows a note on dusk blue. */
    static class CoverView extends View {
        private final boolean large;
        private final float rDp;
        private long album = -1;
        private Bitmap art;
        /** Told when the picture changes; null while there is none. */
        interface Watcher { void cover(Bitmap b); }
        private Watcher watcher;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), hole = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix m = new Matrix();
        private final RectF box = new RectF();
        private final Ic note = new Ic(Ic.MUSIC, Ui.TEXT2);

        CoverView(Context c, boolean large, float radiusDp) {
            super(c);
            this.large = large;
            rDp = radiusDp;
            line.setStyle(Paint.Style.STROKE);
            line.setColor(0x29FFFFFF);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        /** Stands out from what is behind it, as the standard's covers do. */
        CoverView standing() {
            setOutlineProvider(new ViewOutlineProvider() { @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dp(rDp)); } });
            setElevation(Ui.dp(14));
            return this;
        }

        private boolean disc, round, turning;
        /** Round, for artists. */
        void round(boolean on) { if (round != on) { round = on; invalidate(); } }
        /** True while the record is going round. */
        boolean spinning;
        private android.animation.ObjectAnimator turn;

        /** The cover as a record, with a hole in the middle. {@link #turn} spins it. */
        CoverView disc() {
            disc = true;
            setOutlineProvider(new ViewOutlineProvider() { @Override public void getOutline(View v, Outline o) { o.setOval(0, 0, v.getWidth(), v.getHeight()); } });
            return this;
        }

        /** Goes round once in 14 seconds while music plays, and stops where it is. The view is turned, never drawn again. */
        void turn(boolean on) { turning = on; spin(isShown() && getWindowVisibility() == VISIBLE); }

        @Override public void onVisibilityAggregated(boolean visible) { super.onVisibilityAggregated(visible); spin(visible); }
        @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); spin(false); }

        private void spin(boolean seen) {
            spinning = disc && turning && seen && Fx.motion();
            if (!spinning) { if (turn != null) turn.pause(); return; }
            if (turn == null) {
                turn = android.animation.ObjectAnimator.ofFloat(this, ROTATION, 0, 360);
                turn.setDuration(14000);
                turn.setInterpolator(new android.view.animation.LinearInterpolator());
                turn.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            }
            if (!turn.isStarted()) turn.start(); else if (turn.isPaused()) turn.resume();
        }

        CoverView watch(Watcher w) { watcher = w; return this; }

        void show(final Track t) {
            long want = t == null ? -1 : t.albumId;
            if (want == album && (art != null || t == null || NONE.contains(want))) return;
            boolean same = want == album;
            album = want;
            if (!same) set(null);
            if (t == null || NONE.contains(want)) return;
            final String key = want + (large ? "L" : "S");
            Bitmap got = CACHE.get(key);
            if (got != null) { set(got); return; }
            if (large) set(CACHE.get(want + "S")); // the small one until the large one is read
            final Context c = getContext().getApplicationContext();
            IO.execute(new Runnable() { @Override public void run() {
                Bitmap b = null;
                boolean none = false;
                int px = large ? LARGE : SMALL;
                try { b = c.getContentResolver().loadThumbnail(Library.uri(t.id), new Size(px, px), null); }
                catch (IOException e) { none = true; }
                catch (RuntimeException e) { android.util.Log.w("Octave", "Could not read a cover", e); }
                final Bitmap found = b;
                final boolean missing = none;
                MAIN.post(new Runnable() { @Override public void run() {
                    if (found != null) CACHE.put(key, found); else if (missing) NONE.add(t.albumId);
                    if (album == t.albumId && (found != null || missing)) set(found);
                } });
            } });
        }

        private void set(Bitmap b) { art = b; shader(); invalidate(); if (watcher != null) watcher.cover(b); }

        private void shader() {
            if (art == null || getWidth() == 0) { p.setShader(null); return; }
            BitmapShader s = new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float k = Math.max((float) getWidth() / art.getWidth(), (float) getHeight() / art.getHeight());
            m.setScale(k, k);
            m.postTranslate((getWidth() - art.getWidth() * k) / 2, (getHeight() - art.getHeight() * k) / 2);
            s.setLocalMatrix(m);
            p.setShader(s);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { shader(); }

        @Override protected void onDraw(Canvas c) {
            box.set(0, 0, getWidth(), getHeight());
            float r = disc || round ? getWidth() / 2f : Ui.dp(rDp), w = Math.max(1, Ui.dp(1));
            p.setColor(p.getShader() == null ? 0xFF1A2542 : 0xFFFFFFFF);
            c.drawRoundRect(box, r, r, p);
            if (art == null && disc) { // a plain record
                float mid = getWidth() / 2f;
                line.setStrokeWidth(w);
                for (float at = 0.4f; at < 0.98f; at += 0.09f) c.drawCircle(mid, mid, mid * at, line);
                hole.setColor(0xFF33518F);
                c.drawCircle(mid, mid, mid * 0.32f, hole);
            } else if (art == null) {
                int s = Math.round(getWidth() * 0.42f), at = (getWidth() - s) / 2;
                note.setBounds(at, at, at + s, at + s);
                note.draw(c);
            }
            box.inset(w / 2, w / 2);
            line.setStrokeWidth(w);
            c.drawRoundRect(box, r - w / 2, r - w / 2, line);
            if (!disc) return;
            float mid = getWidth() / 2f;
            hole.setColor(0xCCF4F6FA);
            c.drawCircle(mid, mid, getWidth() * 0.028f, hole);
            hole.setColor(0xFF04060D);
            c.drawCircle(mid, mid, getWidth() * 0.023f, hole);
        }
    }
}
