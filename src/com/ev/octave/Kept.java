package com.ev.octave;

import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The switch that gives the equalizer's sound to the headphones, which then have it in every app. On the equalizer's page and in the headphones' sheet. */
final class Kept extends LinearLayout {
    private final MainActivity a;
    private final Sheet.Switch on;
    private final TextView says;

    /** One line that says more only when there is something to say, or when it was held. */
    private final boolean slim;
    private boolean held;

    Kept(final MainActivity a, final boolean slim) {
        super(a);
        this.a = a;
        this.slim = slim;
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(Ui.dp(slim ? 54 : 64));
        setPadding(0, Ui.dp(8), 0, Ui.dp(8));
        ImageView i = new ImageView(a);
        i.setImageDrawable(new Ic(Ic.OVER_EAR, Ui.TEXT));
        addView(i, new LayoutParams(Ui.dp(24), Ui.dp(24)));
        LinearLayout w = Page.column(a);
        w.addView(Ui.text(a, "Keep in the headphones", 16, Ui.TEXT, Ui.MED));
        says = Ui.text(a, "", 14, Ui.TEXT2, Ui.REG);
        w.addView(says, Page.under(1));
        LayoutParams wl = new LayoutParams(0, -2, 1f);
        wl.leftMargin = Ui.dp(14);
        wl.rightMargin = Ui.dp(12);
        addView(w, wl);
        on = new Sheet.Switch(a, false);
        addView(on, new LayoutParams(Ui.dp(54), Ui.dp(32)));
        setAccessibilityDelegate(new AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View v, AccessibilityNodeInfo i) { super.onInitializeAccessibilityNodeInfo(v, i); i.setClassName("android.widget.Switch"); i.setCheckable(true); i.setChecked(on.on); }
        });
        Page.tap(this, new Runnable() { @Override public void run() { performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); a.keepSound(!on.on); refresh(); } });
        if (slim) setOnLongClickListener(new OnLongClickListener() { @Override public boolean onLongClick(View v) { held = !held; refresh(); return true; } });
        refresh();
    }

    void refresh() {
        boolean can = a.canKeep();
        if ((getVisibility() == VISIBLE) != can) setVisibility(can ? VISIBLE : GONE);
        if (!can) return;
        if (on.on != a.player.keeps()) on.set(a.player.keeps());
        Ui.setTextSteady(says, a.keptSays());
        if (slim) says.setVisibility(held || !says.getText().toString().equals("On in every app") && !says.getText().toString().equals("The same sound in every app") ? VISIBLE : GONE);
    }
}
