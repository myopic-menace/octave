package com.ev.octave;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** The bottom bar: Outline Glass, icons only. The marker slides to the new tab at one length and the icon lifts 3dp. */
final class NavBar extends LinearLayout {
    interface Pick { void tab(int i); }
    private static final int[] ICONS = {Ic.HOME, Ic.SONGS, Ic.SEARCH};
    static final String[] NAMES = {"Home", "Library", "Search"};

    private final Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int chosen = -1;
    private float at = -1;
    private ValueAnimator anim;

    NavBar(Context c, final Pick pick) {
        super(c);
        setBackground(new Glass(Glass.FLOAT, Ui.R_CARD));
        setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(8), Ui.dp(8));
        setWillNotDraw(false);
        for (int i = 0; i < ICONS.length; i++) {
            final int n = i;
            FrameLayout cell = new FrameLayout(c);
            ImageView iv = new ImageView(c);
            iv.setImageDrawable(new Ic(ICONS[i], Ui.TEXT_FROST));
            cell.addView(iv, new FrameLayout.LayoutParams(Ui.dp(22), Ui.dp(22), Gravity.CENTER));
            cell.setContentDescription(NAMES[i]);
            cell.setClickable(true);
            cell.setFocusable(true);
            cell.setOnClickListener(new OnClickListener() { @Override public void onClick(View v) { pick.tab(n); } });
            Ui.pressable(cell);
            addView(cell, new LayoutParams(0, -1, 1f));
        }
    }

    void choose(int i) {
        if (i == chosen) return;
        boolean first = chosen < 0;
        chosen = i;
        for (int k = 0; k < getChildCount(); k++) {
            ImageView iv = (ImageView) ((FrameLayout) getChildAt(k)).getChildAt(0);
            ((Ic) iv.getDrawable()).setColor(k == i ? Ui.MINT : Ui.TEXT_FROST);
            getChildAt(k).setSelected(k == i);
            float up = k == i ? -Ui.dp(3) : 0;
            if (first || !Fx.motion()) iv.setTranslationY(up);
            else iv.animate().translationY(up).setDuration(Ui.SLIDE).setInterpolator(Ui.floaty()).start();
        }
        if (anim != null) anim.cancel();
        if (first || at < 0 || !Fx.motion()) { at = -1; invalidate(); return; }
        anim = ValueAnimator.ofFloat(at, target());
        anim.setDuration(Ui.TAB);
        anim.setInterpolator(new android.view.animation.PathInterpolator(0.3f, 0.7f, 0.2f, 1f));
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() { @Override public void onAnimationUpdate(ValueAnimator a) { at = (Float) a.getAnimatedValue(); invalidate(); } });
        anim.start();
    }

    private float target() { View v = getChildAt(chosen); return v.getLeft() + (v.getWidth() - Ui.dp(20)) / 2f; }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { if (anim != null) anim.cancel(); at = -1; }

    @Override protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        if (chosen < 0) return;
        if (at < 0) at = target();
        float bottom = getHeight() - Ui.dp(8) - Ui.dp(2), h = Ui.dp(3), w = Ui.dp(20);
        mark.setShader(Ui.auroraShader(at, 0, at + w, 0));
        c.drawRoundRect(at, bottom - h, at + w, bottom, h / 2, h / 2, mark);
    }
}
