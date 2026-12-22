package com.ev.octave;

import android.graphics.*;

/**
 * The colors of the playing album, softly blurred over the dark top of the opening screen. Octave has this in place of
 * the fan that Duskfall 2.0 gives other apps: Ev asked on 22 December 2026 for a background of its own. Like the fan it
 * is still, scrolls away with the page, and is gone at 520dp. Without a cover the top stays plain dark.
 *
 * It is worked out once for each cover, at one pixel for every 4dp, which is all that something this soft needs.
 * {@link Frost} cards are cut from a second copy without the fade: nothing is blurred live.
 */
final class Art {
    /** Where the fade starts and ends, and where a card stops being "over art". */
    static final int FADE_DP = 260, END_DP = 520;
    /** One pixel stands for this many dp. */
    static final int SMALL = 4;
    /** No part gets brighter than this (relative luminance), so the date over it keeps at least 4.5 to 1. */
    static final float BRIGHTEST = 0.11f;

    private int w = -1, screenH = -1;
    private float titleBottom;
    private Bitmap cover;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG), before = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    /** Counts up whenever the picture changes. */
    int version;
    BitmapShader blurred;

    /** Fits the art to the window; titleBottom is where the title ends, in pixels. Returns true if anything changed. */
    boolean fit(int width, int height, float titleBottom) {
        if (width <= 0 || height <= 0 || (width == w && height == screenH && Math.abs(titleBottom - this.titleBottom) < 1)) return false;
        w = width;
        screenH = height;
        this.titleBottom = titleBottom;
        before.setShader(null);
        make();
        return true;
    }

    /** Takes the colors of this cover, or none. Returns true if that is a change. */
    boolean cover(Bitmap b) {
        if (b == cover) return false;
        cover = b;
        if (w <= 0) return false;
        before.setShader(paint.getShader());
        make();
        return true;
    }

    /** Draws it from the canvas's top edge. mix 0..1 goes from the last cover's colors to this one's. */
    void draw(Canvas c, float mix) {
        if (mix < 1 && before.getShader() != null) { before.setAlpha(Math.round(255 * (1 - mix))); c.drawRect(0, 0, w, Ui.dp(END_DP), before); }
        if (paint.getShader() != null && mix > 0) { paint.setAlpha(Math.round(255 * mix)); c.drawRect(0, 0, w, Ui.dp(END_DP), paint); }
    }

    private void make() {
        version++;
        float k = 1f / (SMALL * Ui.density);
        int sw = Math.max(1, (int) Math.ceil(w * k)), sh = END_DP / SMALL;
        Bitmap b = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Backdrop back = new Backdrop(true);
        c.save();
        c.scale(k, k);
        back.setBounds(0, 0, w, Math.max(screenH, Ui.dp(END_DP)));
        back.draw(c);
        c.restore();
        int[] dark = new int[sw * sh];
        b.getPixels(dark, 0, sw, 0, 0, sw, sh);
        if (cover == null) {
            paint.setShader(null);
            blurred = shader(b);
            return;
        }
        // the cover fills the area with a margin, so its edges do not show as a frame
        float s = 1.3f * Math.max((float) sw / cover.getWidth(), (float) sh / cover.getHeight());
        Matrix m = new Matrix();
        m.setScale(s, s);
        m.postTranslate((sw - cover.getWidth() * s) / 2, (sh - cover.getHeight() * s) / 2);
        c.drawBitmap(cover, m, new Paint(Paint.FILTER_BITMAP_FLAG));
        int[] px = new int[sw * sh];
        b.getPixels(px, 0, sw, 0, 0, sw, sh);
        for (int r : new int[]{12, 12, 12}) px = box(box(px, sw, sh, r, true), sw, sh, r, false);
        saturate(px, 1.25f);
        int[] faded = new int[px.length];
        float dimTo = titleBottom / Ui.density + 60;
        for (int y = 0; y < sh; y++) {
            float at = (y + 0.5f) * SMALL;
            float dim = 0.6f + 0.4f * smooth(at / dimTo), there = 1 - smooth((at - FADE_DP) / (END_DP - FADE_DP));
            for (int x = 0; x < sw; x++) {
                int i = y * sw + x, one = calm(px[i], dim);
                px[i] = mix(dark[i], one, there);
                faded[i] = (Math.round(255 * there) << 24) | (one & 0xFFFFFF);
            }
        }
        Bitmap f = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        f.setPixels(faded, 0, sw, 0, 0, sw, sh);
        paint.setShader(grown(f));
        b.setPixels(px, 0, sw, 0, 0, sw, sh);
        blurred = shader(b);
    }

    private static BitmapShader shader(Bitmap b) { return new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP); }

    private static BitmapShader grown(Bitmap b) {
        BitmapShader s = shader(b);
        Matrix m = new Matrix();
        m.setScale(SMALL * Ui.density, SMALL * Ui.density);
        s.setLocalMatrix(m);
        return s;
    }

    private static float smooth(float t) { t = Math.max(0, Math.min(1, t)); return t * t * (3 - 2 * t); }

    /** Brings a color down to {@link #BRIGHTEST} at most, keeping its hue, then dims it. */
    static int calm(int color, float dim) {
        // eases toward the limit instead of stopping at it, which would leave flat patches with an edge around them
        float l = Ui.luminance(color), k = l > 0 ? (float) Math.pow(BRIGHTEST * (1 - Math.exp(-l / BRIGHTEST)) / l, 1 / 2.2) : 1f;
        k *= dim;
        return 0xFF000000 | (level(((color >> 16) & 255) * k) << 16) | (level(((color >> 8) & 255) * k) << 8) | level((color & 255) * k);
    }

    private static int mix(int a, int b, float t) {
        return 0xFF000000 | (level(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t) << 16)
            | (level(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t) << 8) | level((a & 255) * (1 - t) + (b & 255) * t);
    }

    static void saturate(int[] px, float s) {
        for (int i = 0; i < px.length; i++) {
            float r = (px[i] >> 16) & 255, g = (px[i] >> 8) & 255, b = px[i] & 255, l = 0.213f * r + 0.715f * g + 0.072f * b;
            px[i] = 0xFF000000 | (level(l + (r - l) * s) << 16) | (level(l + (g - l) * s) << 8) | level(l + (b - l) * s);
        }
    }

    static int level(float v) { return Math.max(0, Math.min(255, Math.round(v))); }

    static int[] box(int[] in, int w, int h, int r, boolean across) {
        int[] out = new int[in.length];
        int lines = across ? h : w, len = across ? w : h, step = across ? 1 : w, jump = across ? w : 1, n = 2 * r + 1;
        for (int l = 0; l < lines; l++) {
            int at = l * jump, sr = 0, sg = 0, sb = 0;
            for (int i = -r; i <= r; i++) { int p = in[at + step * Math.max(0, Math.min(len - 1, i))]; sr += (p >> 16) & 255; sg += (p >> 8) & 255; sb += p & 255; }
            for (int i = 0; i < len; i++) {
                out[at + step * i] = 0xFF000000 | ((sr + r) / n << 16) | ((sg + r) / n << 8) | (sb + r) / n;
                int a = in[at + step * Math.min(len - 1, i + r + 1)], z = in[at + step * Math.max(0, i - r)];
                sr += ((a >> 16) & 255) - ((z >> 16) & 255); sg += ((a >> 8) & 255) - ((z >> 8) & 255); sb += (a & 255) - (z & 255);
            }
        }
        return out;
    }
}
