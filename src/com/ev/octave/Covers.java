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
    /** Songs without a cover, so they are not looked for again while scrolling. */
    private static final Set<Long> NONE = new HashSet<Long>();
    private static final ExecutorService IO = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static boolean missing(Track t) { return t != null && NONE.contains(t.id); }
    /** Songs of one album share their cover. Where a song names no album, Android makes one of its folder, and then each song has its own. */
    static long key(Track t) { return t.opened() ? t.id : t.album.equals("Unknown album") || t.album.equals(Groups.folderName(t.folder)) && !(t.number > 0) ? -10 - t.id : t.ownAlbum(); }

    /** Off the main thread. Android's own small picture; where it has none, maybe from before there was one, what the song itself holds. */
    static Bitmap load(Context c, long song, int px) throws IOException {
        IOException none;
        // it has none of a file that another app opened
        if (Opened.is(song)) none = new IOException("No cover in this file");
        else try { return c.getContentResolver().loadThumbnail(Library.uri(song), new Size(px, px), null); } catch (IOException e) { none = e; }
        android.media.MediaMetadataRetriever m = new android.media.MediaMetadataRetriever();
        try {
            m.setDataSource(c, Library.uri(song));
            byte[] b = m.getEmbeddedPicture();
            if (b == null) throw none;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(b, 0, b.length, o);
            o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, Math.min(o.outWidth, o.outHeight) / px)));
            o.inJustDecodeBounds = false;
            Bitmap p = BitmapFactory.decodeByteArray(b, 0, b.length, o);
            if (p == null) throw none;
            return p;
        } catch (RuntimeException e) { throw none; }
        finally { try { m.release(); } catch (Exception e) { /* nothing to do about it */ } }
    }
    /** The songs changed: pictures may have been added or replaced. */
    static void forget() { NONE.clear(); CACHE.evictAll(); age++; }
    /** Goes up each time, so that a cover already on screen is read again too. */
    private static volatile int age;

    /** The cover as Home shows it, a record or a square with soft corners, as a picture for the widget and Settings. */
    static Bitmap picture(Bitmap art, int px, boolean record) {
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
        float r = record ? mid : px * SOFT;
        c.drawRoundRect(0, 0, px, px, r, r, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(px / 110f);
        p.setColor(0x33FFFFFF);
        float in = px / 220f;
        c.drawRoundRect(in, in, px - in, px - in, r - in, r - in, p);
        if (!record) {
            if (art == null) { Ic note = new Ic(Ic.MUSIC, Ui.TEXT2); note.setBounds(px * 29 / 100, px * 29 / 100, px * 71 / 100, px * 71 / 100); note.draw(c); }
            return b;
        }
        if (art == null) for (float at = 0.4f; at < 0.98f; at += 0.09f) c.drawCircle(mid, mid, mid * at, p);
        p.setStyle(Paint.Style.FILL);
        if (art == null) { p.setColor(0xFF33518F); c.drawCircle(mid, mid, mid * 0.32f, p); }
        p.setColor(0xCCF4F6FA);
        c.drawCircle(mid, mid, px * 0.034f, p);
        p.setColor(0xFF04060D);
        c.drawCircle(mid, mid, px * 0.027f, p);
        return b;
    }

    /** The corners of the square cover, as a part of its width. */
    static final float SOFT = 0.11f;

    /** Four covers of a playlist in one square; a single one while its songs are from fewer albums, and a note while it is empty. */
    static View of(Context c, java.util.List<Track> songs, int sizeDp) {
        java.util.List<Track> four = new java.util.ArrayList<Track>();
        Set<Long> had = new HashSet<Long>();
        for (int i = 0; i < songs.size() && four.size() < 4; i++) if (!missing(songs.get(i)) && had.add(key(songs.get(i)))) four.add(songs.get(i));
        if (four.size() < 4) {
            CoverView one = new CoverView(c, false, 10);
            if (!songs.isEmpty()) one.show(songs);
            return one;
        }
        android.widget.FrameLayout f = new android.widget.FrameLayout(c);
        f.setOutlineProvider(new ViewOutlineProvider() { @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dp(10)); } });
        f.setClipToOutline(true);
        int half = (Ui.dp(sizeDp) + 1) / 2;
        for (int i = 0; i < 4; i++) {
            CoverView v = new CoverView(c, false, 0);
            v.show(four.get(i));
            f.addView(v, new android.widget.FrameLayout.LayoutParams(half, half, (i < 2 ? android.view.Gravity.TOP : android.view.Gravity.BOTTOM) | (i % 2 == 0 ? android.view.Gravity.LEFT : android.view.Gravity.RIGHT)));
        }
        return f;
    }

    /** A square cover with 12dp corners. Without one it shows a note on dusk blue. */
    static class CoverView extends View {
        private final boolean large;
        private final float rDp;
        /** Read by the loading threads too. */
        private volatile long album = -1;
        private int shownAge = -1;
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
            setOutlineProvider(new ViewOutlineProvider() { @Override public void getOutline(View v, Outline o) { if (disc) o.setOval(0, 0, v.getWidth(), v.getHeight()); else o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius()); } });
            setElevation(Ui.dp(14));
            return this;
        }

        private boolean playing, disc, round, turning;
        private float radius() { return playing ? getWidth() * SOFT : Ui.dp(rDp); }
        /** Round, for artists. */
        void round(boolean on) { if (round != on) { round = on; invalidate(); } }
        /** True while the record is going round. */
        boolean spinning;
        private android.animation.ObjectAnimator turn;

        /** The playing cover: a record with a hole in the middle, which {@link #turn} spins, or a square ({@link Look}). */
        CoverView playing() { playing = true; disc = Look.record; return this; }

        /** Takes the look that was just chosen. */
        void restyle() {
            if (playing && disc != Look.record) {
                disc = Look.record;
                if (turn != null) turn.cancel();
                turn = null;
                setRotation(0);
                invalidateOutline();
                invalidate();
                spin(isShown() && getWindowVisibility() == VISIBLE);
            }
            if (watcher != null) watcher.cover(art);
        }

        /** Goes round once in 14 seconds while music plays, and stops where it is. The view is turned, never drawn again. */
        void turn(boolean on) { turning = on; spin(isShown() && getWindowVisibility() == VISIBLE); }

        @Override public void onVisibilityAggregated(boolean visible) { super.onVisibilityAggregated(visible); spin(visible); }
        @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); spin(false); }

        /** A finger on the record holds it still, also while it is swiped; it goes on from there once it is let go. */
        private boolean held;
        @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
            int what = e.getActionMasked();
            if (playing && (what == android.view.MotionEvent.ACTION_DOWN || what == android.view.MotionEvent.ACTION_UP || what == android.view.MotionEvent.ACTION_CANCEL)) {
                held = what == android.view.MotionEvent.ACTION_DOWN;
                spin(isShown() && getWindowVisibility() == VISIBLE);
            }
            return super.dispatchTouchEvent(e);
        }

        /** It is a record under a finger. */
        boolean holds() { return disc && held; }

        private void spin(boolean seen) {
            if (!seen) held = false;
            spinning = disc && turning && seen && !held && Fx.motion();
            if (!spinning) { if (turn != null) turn.pause(); return; }
            if (turn == null) {
                turn = android.animation.ObjectAnimator.ofFloat(this, ROTATION, 0, 360);
                turn.setDuration(14000);
                turn.setInterpolator(new android.view.animation.LinearInterpolator());
                turn.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                // so slow a turn looks the same at 60 pictures a second as at 120, for half the work, as long as music plays
                if (android.os.Build.VERSION.SDK_INT >= 35 && getRequestedFrameRate() != 60) setRequestedFrameRate(60);
            }
            if (!turn.isStarted()) turn.start(); else if (turn.isPaused()) turn.resume();
        }

        CoverView watch(Watcher w) { watcher = w; return this; }

        /** An album: the first of its songs that has a picture. */
        void show(java.util.List<Track> album) {
            Track t = album.get(0);
            for (int i = 0; i < album.size() && i < 6; i++) if (!missing(album.get(i))) { t = album.get(i); break; }
            show(t);
            more = missing(t) ? null : album;
        }
        private java.util.List<Track> more;

        void show(final Track t) {
            more = null;
            final long want = t == null ? -1 : key(t);
            if (want == album && shownAge == age && (art != null || t == null || NONE.contains(t.id))) return;
            boolean same = want == album;
            album = want;
            final int now = shownAge = age;
            final String key = want + (large ? "L" : "S");
            Bitmap got = t == null ? null : CACHE.get(key);
            if (got == null && (!same || missing(t))) set(null);
            if (t == null || got == null && missing(t)) return;
            if (got != null) { set(got); return; }
            if (large && art == null) set(CACHE.get(want + "S")); // the small one until the large one is read
            final Context c = getContext().getApplicationContext();
            IO.execute(new Runnable() { @Override public void run() {
                if (album != want) return; // the row shows another one by now; a fast scroll would leave hundreds waiting
                Bitmap b = CACHE.get(key);
                boolean none = false;
                int px = large ? LARGE : SMALL;
                if (b == null) try { b = load(c, t.id, px); }
                catch (IOException e) { none = true; }
                catch (RuntimeException e) { android.util.Log.w("Octave", "Could not read a cover", e); }
                final Bitmap found = b;
                final boolean missing = none;
                MAIN.post(new Runnable() { @Override public void run() {
                    if (now != age && shownAge != now) return; // the songs changed meanwhile, and it was asked for again
                    if (now != age) { /* maybe an old picture: shown, but not kept */ }
                    else if (found != null) CACHE.put(key, found); else if (missing) NONE.add(t.id);
                    if (found == null && missing && now == age && more != null && album == want && CACHE.get(key) == null) { show(more); return; } // the next song of the album may have one
                    if (album == want && (found != null || missing)) set(found != null ? found : CACHE.get(key)); // another song of the album may have one
                } });
            } });
        }

        /** A picture that is in no song yet; null shows that there is none. */
        void picture(Bitmap b) { album = -2; set(b); }

        private void set(Bitmap b) {
            if (b != null && art != null && (b == art || b.sameAs(art))) return; // read again, and still the same
            art = b;
            shader();
            invalidate();
            if (watcher != null) watcher.cover(b);
        }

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
            float r = disc || round ? getWidth() / 2f : radius(), w = Math.max(1, Ui.dp(1));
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
