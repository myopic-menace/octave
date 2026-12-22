package com.ev.octave;

import android.graphics.*;

/**
 * The colors of the playing album, softly blurred over the dark top of the opening screen. Octave has this in place of
 * the fan that Duskfall 2.0 gives other apps: Ev asked on 22 December 2026 for a background of its own. He set it up
 * in the Octave lab the same day: strength 92%, softness 82%, reaching to the bottom of the screen. Like the fan it is
 * still and scrolls away with the page. Without a cover the screen stays plain dark.
 *
 * It is worked out once for each cover, at one pixel for every 4dp, which is all that something this soft needs.
 * {@link Frost} cards are cut from a second copy without the fade: nothing is blurred live.
 */
final class Art {
    /** It fades from this part of the screen's height to the bottom edge. */
    static final float FADE_FROM = 0.45f;
    static final float STRENGTH = 0.92f, LIGHT = 1f;
    /** Three box blurs of this radius, in small pixels, are close to a gaussian of 80dp. */
    static final int SOFT = 19;
    /** Before the blur the cover fills the width and this much of the height, in dp, around a middle at 284dp. */
    static final int TALL = 608, MIDDLE = 284;
    /** One pixel stands for this many dp. */
    static final int SMALL = 4;
    /** No part gets brighter than this (relative luminance), so the date over it keeps at least 4.5 to 1. */
    static final float BRIGHTEST = 0.11f;

    /** The fade, as parts of the screen's height. */
    private final float fadeFrom, fadeTo;
    Art() { this(FADE_FROM, 1f); }
    Art(float fadeFrom, float fadeTo) { this.fadeFrom = fadeFrom; this.fadeTo = fadeTo; }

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
        b = Look.behind(b);
        if (b == cover) return false;
        cover = b;
        if (w <= 0) return false;
        before.setShader(paint.getShader());
        make();
        return true;
    }

    /** Draws it from the canvas's top edge. mix 0..1 goes from the last cover's colors to this one's. */
    void draw(Canvas c, float mix) {
        if (mix < 1 && before.getShader() != null) { before.setAlpha(Math.round(255 * (1 - mix))); c.drawRect(0, 0, w, screenH, before); }
        if (paint.getShader() != null && mix > 0) { paint.setAlpha(Math.round(255 * mix)); c.drawRect(0, 0, w, screenH, paint); }
    }

    private void make() {
        version++;
        float k = 1f / (SMALL * Ui.density);
        int sw = Math.max(1, (int) Math.ceil(w * k)), sh = Math.max(1, (int) Math.ceil(screenH * k));
        Bitmap b = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Backdrop back = new Backdrop(true);
        c.save();
        c.scale(k, k);
        back.setBounds(0, 0, w, screenH);
        back.draw(c);
        c.restore();
        int[] dark = new int[sw * sh];
        b.getPixels(dark, 0, sw, 0, 0, sw, sh);
        if (cover == null) {
            paint.setShader(null);
            blurred = shader(b);
            return;
        }
        float s = Math.max(1.05f * sw / cover.getWidth(), (float) TALL / SMALL / cover.getHeight());
        Matrix m = new Matrix();
        m.setScale(s, s);
        m.postTranslate((sw - cover.getWidth() * s) / 2, (float) MIDDLE / SMALL - cover.getHeight() * s / 2);
        c.drawBitmap(cover, m, new Paint(Paint.FILTER_BITMAP_FLAG));
        int[] px = new int[sw * sh];
        b.getPixels(px, 0, sw, 0, 0, sw, sh);
        for (int r : new int[]{SOFT, SOFT, SOFT}) px = box(box(px, sw, sh, r, true), sw, sh, r, false);
        saturate(px, 1.3f);
        int[] faded = new int[px.length];
        float dimTo = titleBottom / Ui.density + 60;
        for (int y = 0; y < sh; y++) {
            float at = (y + 0.5f) * SMALL;
            float dim = LIGHT * (0.7f + 0.3f * smooth(at / dimTo)), end = fadeTo * sh * SMALL, from = fadeFrom * sh * SMALL;
            float there = STRENGTH * (1 - smooth((at - from) / (end - from)));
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

    /**
     * Two light colors for the progress bar: the strongest bright color of the cover, and the next one that is clearly
     * different. Without a cover, or with a gray one, they are the accents.
     */
    static int[] accents(Bitmap cover) {
        if (cover == null) return new int[]{Ui.BLUE, Ui.MINT};
        int n = 24;
        int[] px = new int[n * n];
        Bitmap s = Bitmap.createScaledBitmap(cover, n, n, true);
        s.getPixels(px, 0, n, 0, 0, n, n);
        return accents(px);
    }

    static int[] accents(int[] px) {
        float[] weight = new float[12], hsv = new float[3];
        float[][] sum = new float[12][3];
        for (int p : px) {
            Color.colorToHSV(p, hsv);
            if (hsv[1] < 0.18f || hsv[2] < 0.12f) continue;
            int at = (int) (hsv[0] / 30) % 12;
            float much = hsv[1] * hsv[2] * hsv[2] * hsv[2]; // a small lamp says more than a large dark wall
            weight[at] += much;
            sum[at][0] += much * ((p >> 16) & 255); sum[at][1] += much * ((p >> 8) & 255); sum[at][2] += much * (p & 255);
        }
        int first = 0, second = -1;
        for (int i = 1; i < 12; i++) if (weight[i] > weight[first]) first = i;
        if (weight[first] < px.length * 0.002f) return new int[]{0xFFF0F2F5, 0xFFC0CCE0};
        for (int i = 0; i < 12; i++) {
            int apart = Math.min(Math.abs(i - first), 12 - Math.abs(i - first));
            if (apart > 0 && weight[i] > weight[first] * 0.12f && (second < 0 || weight[i] > weight[second])) second = i;
        }
        int a = light(sum[first], weight[first], 0), b = second < 0 ? light(sum[first], weight[first], 28) : light(sum[second], weight[second], 0);
        return new int[]{a, b};
    }

    /** The mean color made light enough to read on any background here, turned by some degrees of hue. */
    private static int light(float[] sum, float weight, float turn) {
        float[] hsv = new float[3];
        Color.RGBToHSV(level(sum[0] / weight), level(sum[1] / weight), level(sum[2] / weight), hsv);
        hsv[0] = (hsv[0] + turn) % 360;
        hsv[1] = Math.min(0.5f, hsv[1]);
        hsv[2] = 0.97f;
        int c = Color.HSVToColor(hsv);
        while (Ui.luminance(c) < 0.45f && hsv[1] > 0.05f) { hsv[1] -= 0.04f; c = Color.HSVToColor(hsv); }
        return c;
    }

    /** The cover's colors without a fade, small, for the widget to stretch. White text stays readable on them. */
    static Bitmap card(Bitmap cover) {
        int n = 48, h = 24;
        Bitmap b = Bitmap.createBitmap(n, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF1B2A52);
        if (cover != null) c.drawBitmap(cover, new Rect(0, cover.getHeight() / 5, cover.getWidth(), cover.getHeight() * 4 / 5), new Rect(0, 0, n, h), new Paint(Paint.FILTER_BITMAP_FLAG));
        int[] px = new int[n * h];
        b.getPixels(px, 0, n, 0, 0, n, h);
        for (int i = 0; i < 3; i++) px = box(box(px, n, h, 5, true), n, h, 3, false);
        saturate(px, 1.3f);
        for (int i = 0; i < px.length; i++) px[i] = calm(px[i], 0.9f);
        b.setPixels(px, 0, n, 0, 0, n, h);
        return b;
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
