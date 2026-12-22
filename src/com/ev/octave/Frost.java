package com.ev.octave;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewParent;

/**
 * {@link Glass}'s card for things standing on the art: its piece of the blurred art ({@link Art#blurred}) lies under the
 * same fill, sheen, faint outline and shadow. The card and the art scroll together, so a card keeps the same piece
 * wherever the page is.
 *
 * CARD   a card.
 * CIRCLE a round icon button, without the shadow.
 *
 * With Android's "Reduce blur effects" on, it is a solid #0E1424 panel, as the standard asks.
 */
final class Frost extends Drawable {
    static final int CARD = 0, CIRCLE = 1;
    static final int[] SHEEN = {0x24D6E2FF, 0x0AA0AAE6};
    /** Draws the shadow and the outline. */
    private final Glass frame;

    final int mode;
    final Art art;
    /** The view this is the background of, and the scrolling page it sits in: they say which piece of the art is behind it. */
    final View on, page;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    final RectF box = new RectF();
    final Matrix m = new Matrix();
    LinearGradient sheen;
    float r;

    private Frost(int mode, Art art, View on, View page) {
        this.mode = mode; this.art = art; this.on = on; this.page = page;
        frame = new Glass(mode == CIRCLE ? Glass.CIRCLE : Glass.CARD, Ui.R_CARD);
    }

    /** Frosted glass for a view on the art; page is the column the art is drawn on. */
    static Frost glass(View on, View page, Art art, boolean circle) { return new Frost(circle ? CIRCLE : CARD, art, on, page); }

    static boolean reduced(android.content.Context c) {
        try { return android.provider.Settings.Global.getInt(c.getContentResolver(), "disable_window_blurs", 0) == 1; }
        catch (RuntimeException e) { return false; }
    }

    /** A CSS linear-gradient at an angle across a box. */
    static LinearGradient slant(RectF b, float degrees, int[] colors, float[] at) {
        double a = Math.toRadians(degrees - 90);
        float dx = (float) Math.cos(a), dy = (float) Math.sin(a), len = (Math.abs(b.width() * dx) + Math.abs(b.height() * dy)) / 2;
        return new LinearGradient(b.centerX() - dx * len, b.centerY() - dy * len, b.centerX() + dx * len, b.centerY() + dy * len, colors, at, Shader.TileMode.CLAMP);
    }

    @Override protected void onBoundsChange(Rect b) {
        if (b.isEmpty()) return;
        box.set(b);
        r = mode == CIRCLE ? Math.min(box.width(), box.height()) / 2 : Math.min(Ui.dp(Ui.R_CARD), Math.min(box.width(), box.height()) / 2);
        sheen = slant(box, 145, SHEEN, null);
        frame.setBounds(b);
    }

    void fill(Canvas c, int color, Shader s) {
        p.setColor(s == null ? color : 0xFFFFFFFF);
        p.setShader(s);
        c.drawRoundRect(box, r, r, p);
    }

    @Override public void draw(Canvas c) {
        if (box.isEmpty()) return;
        if (mode == CARD) frame.shadow(c);
        if (art.blurred == null || reduced(on.getContext())) fill(c, Glass.RAISED, null);
        else {
            // where this view stands on the page, measured from the art's top edge
            float x = 0, y = 0;
            for (View v = on; v != page; ) {
                x += v.getLeft();
                y += v.getTop();
                ViewParent up = v.getParent();
                if (!(up instanceof View)) break;
                v = (View) up;
            }
            m.setScale(Art.SMALL * Ui.density, Art.SMALL * Ui.density);
            m.postTranslate(-x, -y);
            art.blurred.setLocalMatrix(m);
            fill(c, 0, art.blurred);
            fill(c, Glass.FROST, null);
        }
        fill(c, 0, sheen);
        p.setShader(null);
        frame.outline(c);
    }

    /** Redraws every piece of glass under a view, after the art or the page's top edge moved. */
    static void refresh(View v) {
        if (v == null) return;
        if (v.getBackground() instanceof Frost) v.getBackground().invalidateSelf();
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) refresh(((android.view.ViewGroup) v).getChildAt(i));
    }

    @Override public void getOutline(Outline o) {
        Rect b = getBounds();
        if (mode == CIRCLE) o.setOval(b); else o.setRoundRect(b, r);
        o.setAlpha(0f);     // glass throws no shadow
    }

    @Override public void setAlpha(int a) {}
    @Override public void setColorFilter(ColorFilter cf) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
