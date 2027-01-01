package com.ev.octave;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

/** What makes the playing song stand out in a list, as Everett picked it in the playing song lab: a card around its row and bars on its cover. */
final class Playing {
    private Playing() {}

    /** A raised card with an outline in the aurora colors. It reaches a little past the row's sides, into the list's margin, so that the cover stays in line with the others. */
    static final class Card extends Drawable {
        private static final float OUT = 12, IN = 4, LINE = 2, ROUND = 20;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();

        Card() { line.setStyle(Paint.Style.STROKE); }

        @Override protected void onBoundsChange(Rect b) {
            float half = Ui.dp(LINE) / 2f;
            box.set(b.left - Ui.dp(OUT) + half, b.top + Ui.dp(IN) + half, b.right + Ui.dp(OUT) - half, b.bottom - Ui.dp(IN) - half);
            fill.setShader(new LinearGradient(box.left, box.top, box.right, box.bottom, 0xFF2F3954, 0xFF1A2136, Shader.TileMode.CLAMP));
            line.setShader(new LinearGradient(box.left, 0, box.right, 0, Ui.AURORA, null, Shader.TileMode.CLAMP));
            line.setStrokeWidth(Ui.dp(LINE));
        }

        @Override public void draw(Canvas c) {
            float r = Ui.dp(ROUND);
            c.drawRoundRect(box, r, r, fill);
            c.drawRoundRect(box, r, r, line);
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Three bars over a darkened cover. They move while music plays and stand still where they are when it is paused. */
    static final class Bars extends View {
        /** 30 pictures a second look alive enough, and cost a quarter of what a 120 Hz screen would draw. */
        private static final int EVERY_MS = 33;
        private static final float[] TALL = {15, 22, 12};
        private static final int[] SWING_MS = {1800, 1300, 2200};
        /** Shared, so that the bars go on where they were when the list gives the song another row. */
        private static long at = 700;
        private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG), bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean playing, seen;
        /** True while they move. */
        boolean moving;
        /** Without the shade that they need on a cover. */
        boolean bare;
        private final Runnable next = new Runnable() { @Override public void run() { at = SystemClock.uptimeMillis(); invalidate(); postDelayed(this, EVERY_MS); } };

        Bars(Context c) {
            super(c);
            shade.setColor(0x94040814);
            bar.setColor(Ui.MINT);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void play(boolean on) { playing = on; move(); }

        @Override public void onVisibilityAggregated(boolean visible) { super.onVisibilityAggregated(visible); seen = visible; move(); }
        @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); seen = false; move(); }

        /** Looks again at every row's bars in there. */
        static void check(View v) {
            if (v instanceof Bars) ((Bars) v).move();
            if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) check(((ViewGroup) v).getChildAt(i));
        }

        private boolean covered() {
            for (ViewParent p = getParent(); p != null; p = p.getParent()) if (p instanceof Page) return ((Page) p).covered;
            return false;
        }

        private void move() {
            boolean on = playing && seen && !covered() && Fx.motion();
            if (on == moving) return;
            moving = on;
            removeCallbacks(next);
            if (on) next.run();
        }

        @Override protected void onDraw(Canvas c) {
            float r = Ui.dp(10), w = Ui.dp(4), gap = Ui.dp(3), x = (getWidth() - 3 * w - 2 * gap) / 2f, foot = getHeight() / 2f + Ui.dp(11);
            if (!bare) c.drawRoundRect(0, 0, getWidth(), getHeight(), r, r, shade);
            for (int i = 0; i < 3; i++) {
                double swing = 0.5 - 0.5 * Math.cos(2 * Math.PI * (at % SWING_MS[i]) / SWING_MS[i]);
                float h = Ui.dp(TALL[i]) * (float) (0.35 + 0.65 * swing);
                c.drawRoundRect(x, foot - h, x + w, foot, w / 2, w / 2, bar);
                x += w + gap;
            }
        }
    }
}
