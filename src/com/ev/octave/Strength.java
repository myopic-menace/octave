package com.ev.octave;

import android.graphics.*;
import android.os.Bundle;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

/** One line under the ten sliders that turns the whole sound up or down, from nothing to twice as much. The middle is the sound as it is. */
abstract class Strength extends LinearLayout {
    static final int MOST = 200, STEP = 5;
    private int percent = 100;
    private final TextView number;
    private final Line line;

    Strength(MainActivity a) {
        super(a);
        setGravity(Gravity.CENTER_VERTICAL);
        TextView name = Page.line(Ui.text(a, "Strength", 15, Ui.TEXT, Ui.MED));
        name.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(name);
        line = new Line(a);
        addView(line, new LayoutParams(0, Ui.dp(48), 1f));
        number = Page.line(Ui.text(a, "200%", 15, Ui.TEXT2, Ui.REG));
        number.setGravity(Gravity.END);
        number.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        number.measure(0, 0);
        number.setMinWidth(number.getMeasuredWidth()); // the line keeps its length
        addView(number);
        show(100);
    }

    abstract void moved(int percent);

    void show(int now) {
        percent = now;
        String s = now + "%";
        Ui.setTextSteady(number, s);
        line.setContentDescription("Strength, " + now + " percent");
        line.invalidate();
    }

    private void to(int now) {
        now = Math.max(0, Math.min(MOST, now));
        if (now == percent) return;
        if (now == 100) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); // the middle can be felt
        show(now);
        moved(now);
    }

    private final class Line extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int slop;
        private float from;
        private boolean held;

        Line(MainActivity a) {
            super(a);
            slop = ViewConfiguration.get(a).getScaledTouchSlop();
            p.setStrokeCap(Paint.Cap.ROUND);
            setFocusable(true);
        }

        private float edge() { return Ui.dp(24); }
        private float x(int percent) { return edge() + (getWidth() - 2 * edge()) * percent / MOST; }

        @Override protected void onDraw(Canvas c) {
            float y = getHeight() / 2f, at = x(percent);
            p.setShader(null);
            p.setStrokeWidth(Ui.dp(6));
            p.setColor(0x2BFFFFFF);
            c.drawLine(x(0), y, x(MOST), y, p);
            p.setStrokeWidth(Ui.dp(2));
            p.setColor(0x66FFFFFF);
            c.drawLine(x(100), y - Ui.dp(8), x(100), y + Ui.dp(8), p);
            if (percent > 0) {
                p.setStrokeWidth(Ui.dp(6));
                p.setColor(0xFFFFFFFF);
                p.setShader(new LinearGradient(x(0), 0, x(MOST), 0, Ui.AURORA, Ui.AURORA_STOPS, Shader.TileMode.CLAMP));
                c.drawLine(x(0), y, at, y, p);
                p.setShader(null);
            }
            p.setColor(Ui.TEXT);
            c.drawCircle(at, y, Ui.dp(held ? 13 : 11), p);
        }

        private void follow(float x) { to(Math.round((x - edge()) / (getWidth() - 2 * edge()) * MOST / STEP) * STEP); }

        /** Only a finger that goes sideways or taps moves it, so that the page can be scrolled from here too. */
        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: from = e.getX(); return true;
                case MotionEvent.ACTION_MOVE:
                    if (!held && Math.abs(e.getX() - from) < slop) return true;
                    if (!held) { held = true; getParent().requestDisallowInterceptTouchEvent(true); }
                    follow(e.getX());
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP: follow(e.getX()); // and on
                case MotionEvent.ACTION_CANCEL: held = false; invalidate(); return true;
                default: return super.onTouchEvent(e);
            }
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo i) {
            super.onInitializeAccessibilityNodeInfo(i);
            i.setClassName("android.widget.SeekBar");
            i.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 0, MOST, percent));
            i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            i.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        }

        @Override public boolean performAccessibilityAction(int act, Bundle x) {
            if (act != AccessibilityNodeInfo.ACTION_SCROLL_FORWARD && act != AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) return super.performAccessibilityAction(act, x);
            to(percent + (act == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 2 * STEP : -2 * STEP));
            return true;
        }
    }
}
