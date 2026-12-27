package com.ev.octave;

import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

/**
 * A finger on the playing cover or the small player: to the left for the next song, to the right for the one before, and
 * down to put the full player away. What moves follows the finger. The buttons do the same, for whoever can't swipe.
 */
final class Swipe implements View.OnTouchListener {
    private final MainActivity a;
    /** What goes along with the finger sideways. */
    private final View[] moves;
    /** What goes down with it; null when it can't be put away. */
    private final View page;
    /** What a short touch does besides; null for nothing. */
    private final View.OnTouchListener press;
    private final int slop;
    private float x, y;
    private boolean side, down, refused;
    private VelocityTracker speed;

    Swipe(MainActivity a, View page, View.OnTouchListener press, View... moves) {
        this.a = a;
        this.page = page;
        this.press = press;
        this.moves = moves;
        slop = ViewConfiguration.get(a).getScaledTouchSlop();
    }

    private void begin(MotionEvent e) {
        x = e.getRawX();
        y = e.getRawY();
        side = down = refused = false;
        if (speed != null) speed.recycle();
        speed = VelocityTracker.obtain();
        track(e);
    }

    /** For a view with buttons in it: the finger is on one of them, and true once it goes sideways, so that the view takes over. */
    boolean takes(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) begin(e);
        if (e.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN) refused = true;
        if (e.getActionMasked() != MotionEvent.ACTION_MOVE || refused) return false;
        track(e);
        float dx = Math.abs(e.getRawX() - x), dy = Math.abs(e.getRawY() - y);
        return dx > slop && dx > 1.2f * dy;
    }

    @Override public boolean onTouch(View v, MotionEvent e) {
        if (!side && !down && press != null) press.onTouch(v, e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                begin(e);
                return !v.isClickable(); // a view that can't be tapped has to say that it wants the rest
            case MotionEvent.ACTION_POINTER_DOWN:
                refused = true;
                rest();
                return side || down;
            case MotionEvent.ACTION_MOVE: {
                track(e);
                float dx = e.getRawX() - x, dy = e.getRawY() - y;
                if (!side && !down && !refused) {
                    if (Math.abs(dx) > slop && Math.abs(dx) > 1.2f * Math.abs(dy)) side = true;
                    else if (page != null && dy > slop && dy > 1.2f * Math.abs(dx)) down = true;
                    else if (Math.abs(dy) > slop) refused = true;
                    if (!side && !down) return false;
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    MotionEvent over = MotionEvent.obtain(e);
                    over.setAction(MotionEvent.ACTION_CANCEL);
                    if (press != null) press.onTouch(v, over);
                    if (v.isClickable()) v.onTouchEvent(over); // it is no tap any more
                    over.recycle();
                    x = e.getRawX();
                    y = e.getRawY();
                    return true;
                }
                if (refused || !Fx.motion()) return side || down;
                if (down) page.setTranslationY(Math.max(0, dy));
                else for (View m : moves) { m.animate().cancel(); m.setTranslationX(can(dx) ? dx : dx / 5); m.setAlpha(1f - 0.5f * Math.min(1, Math.abs(dx) / Math.max(1, v.getWidth()))); }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                if (!side && !down) return false;
                if (refused) return true;
                track(e);
                speed.computeCurrentVelocity(1000);
                float dx = e.getRawX() - x, dy = e.getRawY() - y, vx = speed.getXVelocity(), vy = speed.getYVelocity();
                if (down) { if (dy > Ui.dp(120) || dy > Ui.dp(24) && vy > Ui.dp(700)) a.closePlayer(); else rest(); }
                else if ((Math.abs(dx) > Math.min(Ui.dp(90), v.getWidth() / 3f) || Math.abs(dx) > Ui.dp(24) && vx * dx > 0 && Math.abs(vx) > Ui.dp(700)) && can(dx)) go(dx, v.getWidth());
                else rest();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                if (!side && !down) return false;
                rest();
                return true;
            default: return side || down;
        }
    }

    /** By where the finger is on the screen: the view under it moves along. */
    private void track(MotionEvent e) {
        MotionEvent raw = MotionEvent.obtain(e);
        raw.setLocation(e.getRawX(), e.getRawY());
        speed.addMovement(raw);
        raw.recycle();
    }

    /** There is a song on that side. */
    private boolean can(float dx) { return a.player != null && (dx < 0 ? a.player.queue.peekNext(false) != null : a.player.hasBefore()); }

    private void rest() {
        if (page != null) page.animate().translationY(0).setDuration(Ui.TAB).setInterpolator(Ui.floaty()).start();
        for (View m : moves) m.animate().translationX(0).alpha(1f).setDuration(Ui.TAB).setInterpolator(Ui.floaty()).start();
    }

    private void go(final float dx, int wide) {
        final PlayerService p = a.player;
        final PlayQueue.Item was = p.queue.current();
        if (!Fx.motion()) { change(p, dx); return; }
        final float out = Math.signum(dx) * wide;
        for (int i = 0; i < moves.length; i++) {
            final View m = moves[i];
            final boolean first = i == 0;
            m.animate().translationX(out).alpha(0f).setDuration(Ui.PRESS).setInterpolator(Ui.floaty()).withEndAction(new Runnable() { @Override public void run() {
                if (first && p.queue.current() == was && a.player == p) change(p, dx); // not twice when the song ended by itself in between
                m.setTranslationX(-out / 3);
                m.animate().translationX(0).alpha(1f).setStartDelay(60).setDuration(Ui.TAB).setInterpolator(Ui.floaty()).withEndAction(null).start();
            } }).setStartDelay(0).start();
        }
    }

    private static void change(PlayerService p, float dx) { if (dx < 0) p.next(); else p.before(); }
}
