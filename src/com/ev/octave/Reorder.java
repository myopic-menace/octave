package com.ev.octave;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import java.util.WeakHashMap;

/**
 * A list whose rows can be dragged to another place: by the handle at their end at once, or by holding the row. The row
 * follows the finger, the others make room, and near the top or the foot the list scrolls. Rows without a handle stay
 * where they are, and nothing goes above them. The adapter's item ids are the keys. All of it goes through the touch
 * events of the list itself, because a row can scroll away and be used again while it is being dragged. A row with a handle
 * can also be swiped away to either side.
 */
final class Reorder extends ListView {
    interface Moved {
        /** Puts the row with this key right behind the other one, and tells the adapter. */
        void moved(long key, long after);
        /** Takes the row with this key away, and tells the adapter. */
        void gone(long key);
    }

    private static final String GRIP = "grip";
    private static final long NONE = Long.MIN_VALUE;
    private static final int MAKE_ROOM_MS = 160, LAND_MS = 140;
    private Moved moved;
    /** What is being dragged, where it was, where it would go, and what it would come after. */
    private long key = NONE, after = NONE;
    private int from, target;
    /** The dragged row, drawn on top of the list; its own place stays empty. */
    private View held;
    private float top, grab, y;
    private int finger;
    private boolean down;
    /** Let go of, and on its way to its place. */
    private boolean landing;
    private long landsAt, liftedAt, edgeAt, frameAt;
    private float landFrom;
    /** Which row each view showed last, so that one that is used again doesn't slide in from elsewhere. */
    private final WeakHashMap<View, Long> shown = new WeakHashMap<View, Long>();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();

    Reorder(Context c) {
        super(c);
        fill.setColor(0xFF2F3954);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Ui.dp(1));
        line.setColor(0x40FFFFFF);
    }

    void onMoved(Moved m) { moved = m; }
    boolean dragging() { return key != NONE && !landing; }

    /** Gives a new row its handle. */
    static void grip(LinearLayout row) {
        ImageView g = new ImageView(row.getContext());
        g.setTag(GRIP);
        g.setImageDrawable(new Ic(Ic.GRIP, Ui.TEXT2));
        int p = Ui.dp(11);
        g.setPadding(p, p, p, p);
        g.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); // a screen reader has the row's own actions
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(44));
        l.rightMargin = -Ui.dp(11);
        row.addView(g, l);
    }

    /** Whether this row can be moved. Said each time the row is filled. */
    void movable(View row, boolean can) {
        row.findViewWithTag(GRIP).setVisibility(can ? VISIBLE : GONE);
        row.setOnLongClickListener(!can ? null : new OnLongClickListener() { @Override public boolean onLongClick(View v) { return hold(v); } });
        row.setLongClickable(can);
        row.setAccessibilityDelegate(!can ? null : new Steps());
    }
    private static boolean canMove(View row) { View g = row.findViewWithTag(GRIP); return g != null && g.getVisibility() == VISIBLE && row.getVisibility() == VISIBLE; }

    /** Up and down by one, for a screen reader. */
    private final class Steps extends AccessibilityDelegate {
        private static final int UP = 0x01000001, DOWN = 0x01000002, OUT = 0x01000003;
        @Override public void onInitializeAccessibilityNodeInfo(View v, AccessibilityNodeInfo i) {
            super.onInitializeAccessibilityNodeInfo(v, i);
            int at = place(v);
            if (at > first()) i.addAction(new AccessibilityNodeInfo.AccessibilityAction(UP, "Move up"));
            if (at >= 0 && at < count() - 1) i.addAction(new AccessibilityNodeInfo.AccessibilityAction(DOWN, "Move down"));
            if (at >= first()) i.addAction(new AccessibilityNodeInfo.AccessibilityAction(OUT, "Take out of the queue"));
        }
        @Override public boolean performAccessibilityAction(View v, int what, android.os.Bundle b) {
            if (what == OUT) { int i = place(v); if (i < first() || moved == null) return false; moved.gone(id(i)); return true; }
            if (what != UP && what != DOWN) return super.performAccessibilityAction(v, what, b);
            int at = place(v), next = what == UP ? at - 2 : at + 1;
            if (at < 0 || moved == null || next < first() - 1 || next < 0 || next >= count()) return false;
            moved.moved(id(at), id(next));
            return true;
        }
        private int place(View v) { int at = v.getParent() == Reorder.this ? getPositionForView(v) : -1; return at < count() ? at : -1; }
    }

    /** Without the empty row that a sheet puts at the foot. */
    private int count() { return getAdapter() == null ? 0 : getCount() - getFooterViewsCount(); }
    private long id(int at) { return getAdapter().getItemId(at); }
    private int find(long k) { for (int i = 0; i < count(); i++) if (id(i) == k) return i; return -1; }
    /** The first place that something can be moved to: below the playing song. */
    private int first() { return 1; }

    // ---------- The finger ----------

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        int what = e.getActionMasked();
        if (what == MotionEvent.ACTION_DOWN) {
            if (key != NONE) end();
            if (swiped != null) { if (leaving) { leave(); layoutChildren(); } else settle(false); } // the next one can go at once
            finger = e.getPointerId(0);
            y = downY = e.getY();
            downX = e.getX();
            sideways = true;
            if (speed != null) speed.recycle();
            speed = VelocityTracker.obtain();
            down = true;
            View row = under(e.getX(), y);
            if (row != null && lift(row)) { performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); return true; }
            return super.dispatchTouchEvent(e);
        }
        if (speed != null) speed.addMovement(e);
        int i = e.findPointerIndex(finger);
        if (i >= 0) y = e.getY(i);
        boolean up = what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL || what == MotionEvent.ACTION_POINTER_UP && e.getPointerId(e.getActionIndex()) == finger;
        if (up) down = false;
        if (!dragging()) {
            if (i >= 0 && key == NONE && swipe(e.getX(i), what, up)) return true;
            return super.dispatchTouchEvent(e) || key != NONE;
        }
        if (up) { if (what == MotionEvent.ACTION_CANCEL) end(); else drop(); }
        else if (what == MotionEvent.ACTION_MOVE) follow();
        return true;
    }

    // ---------- Swiping a row away ----------

    private float downX, downY;
    private VelocityTracker speed;
    /** Whether this finger can still become a swipe; not once it went up or down. */
    private boolean sideways;
    private View swiped;
    private long swipedKey;
    /** Let go of far enough out, and on its way off the list. */
    private boolean leaving;

    /** True once the finger belongs to a row that goes with it. */
    private boolean swipe(float x, int what, boolean up) {
        float dx = x - downX, dy = y - downY;
        int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        if (swiped == null) {
            if (!sideways || what != MotionEvent.ACTION_MOVE) return false;
            if (Math.abs(dy) > slop) { sideways = false; return false; }
            if (Math.abs(dx) < slop * 1.5f || Math.abs(dx) < 2 * Math.abs(dy)) return false;
            sideways = false;
            View row = null;
            for (int i = 0; i < getChildCount(); i++) { View r = getChildAt(i); if (downY >= r.getTop() && downY < r.getBottom() && canMove(r)) row = r; }
            int at = row == null ? -1 : getPositionForView(row);
            if (moved == null || at < first() || at >= count()) return false;
            long now = SystemClock.uptimeMillis();
            MotionEvent stop = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0, 0, 0);
            super.dispatchTouchEvent(stop); // no tap and no hold comes of it
            stop.recycle();
            getParent().requestDisallowInterceptTouchEvent(true);
            swiped = row;
            swipedKey = id(at);
            leaving = false;
            still(row);
        }
        if (leaving) return true;
        if (!up) { swiped.setTranslationX(dx); swiped.setAlpha(1 - 0.7f * Math.min(1, Math.abs(dx) / getWidth())); return true; }
        float fast = 0;
        if (speed != null) { speed.computeCurrentVelocity(1000); fast = speed.getXVelocity(finger); }
        boolean out = what != MotionEvent.ACTION_CANCEL && (Math.abs(dx) > getWidth() * 0.35f || Math.abs(fast) > Ui.dp(700) && fast * dx > 0 && Math.abs(dx) > Ui.dp(40));
        if (!out) { settle(true); return true; }
        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
        leaving = true;
        if (!Fx.motion()) { leave(); return true; }
        swiped.animate().translationX(dx < 0 ? -getWidth() : getWidth()).alpha(0).setDuration(LAND_MS).start();
        postDelayed(left, LAND_MS);
        return true;
    }

    private final Runnable left = new Runnable() { @Override public void run() { leave(); } };
    private void leave() {
        if (swiped == null || !leaving) return;
        long k = swipedKey;
        settle(false);
        if (find(k) >= first()) moved.gone(k); // not when it plays by now
    }

    /** The swiped row is where it was. */
    private void settle(boolean slowly) {
        View v = swiped;
        swiped = null;
        leaving = false;
        removeCallbacks(left);
        v.animate().cancel();
        if (slowly && Fx.motion()) v.animate().translationX(0).alpha(1).setDuration(LAND_MS).start();
        else { v.setTranslationX(0); v.setAlpha(1); }
    }

    /** The row whose handle is there. */
    private View under(float x, float y) {
        for (int i = 0; i < getChildCount(); i++) {
            View r = getChildAt(i);
            if (y >= r.getTop() && y < r.getBottom() && canMove(r) && x >= r.getLeft() + r.findViewWithTag(GRIP).getLeft()) return r;
        }
        return null;
    }

    /** A row was held. Without a finger on the list there is nothing to follow, as when a screen reader does it. */
    private boolean hold(View row) {
        if (!down || key != NONE || !lift(row)) return false;
        long now = SystemClock.uptimeMillis();
        MotionEvent stop = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0, 0, 0);
        super.dispatchTouchEvent(stop); // the row lets go of the finger, so that no tap comes of it
        stop.recycle();
        getParent().requestDisallowInterceptTouchEvent(true);
        return true;
    }

    private boolean lift(View row) {
        int at = row.getParent() == this ? getPositionForView(row) : -1;
        if (moved == null || at < first() || at >= count() || count() <= first() + 1) return false;
        getParent().requestDisallowInterceptTouchEvent(true); // the sheet stays open when the finger goes down
        smoothScrollBy(0, 0); // stands still
        key = id(at);
        from = target = at;
        after = id(at - 1);
        landing = false;
        top = row.getTop();
        grab = y - top;
        held = getAdapter().getView(at, null, this);
        ((Ic) ((ImageView) held.findViewWithTag(GRIP)).getDrawable()).setColor(Ui.MINT);
        held.measure(MeasureSpec.makeMeasureSpec(row.getWidth(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(row.getHeight(), MeasureSpec.EXACTLY));
        held.layout(0, 0, row.getWidth(), row.getHeight());
        liftedAt = SystemClock.uptimeMillis();
        edgeAt = 0;
        shown.clear();
        arrange(true);
        wake();
        return true;
    }

    /** The row goes where the finger is, and the others make room. */
    private void follow() {
        int lowest = getHeight() - held.getHeight() / 2, highest = -held.getHeight() / 2;
        top = Math.max(highest, Math.min(lowest, y - grab));
        float middle = top + held.getHeight() / 2f;
        int to = -1;
        for (int i = 0; i < getChildCount(); i++) {
            int at = getFirstVisiblePosition() + i;
            if (at < first() || at >= count()) continue;
            if (to < 0 || middle >= getChildAt(i).getTop()) to = at;
        }
        if (to >= 0 && to != target) {
            target = to;
            after = id(to > from ? to : to - 1);
            performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            arrange(false);
        }
        wake();
        invalidate();
    }

    /** Every row on screen goes up or down by one, or back to its own place. */
    private void arrange(boolean atOnce) {
        int by = held.getHeight() + getDividerHeight();
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            int at = getFirstVisiblePosition() + i;
            if (at >= count()) continue;
            long now = id(at);
            Long was = shown.put(v, now);
            v.setTransitionAlpha(now == key ? 0 : 1);
            float want = at > from && at <= target ? -by : at < from && at >= target ? by : 0;
            still(v);
            if (atOnce || was == null || was != now || !Fx.motion()) v.setTranslationY(want);
            else if (v.getTranslationY() != want) v.animate().translationY(want).setDuration(MAKE_ROOM_MS).start();
        }
    }

    /** Also ends the swelling of a row that was just pressed. */
    private static void still(View v) { v.animate().cancel(); v.setScaleX(1); v.setScaleY(1); }

    private void drop() {
        follow();
        landing = true;
        if (target != from) moved.moved(key, after);
        from = target = find(key);
        if (from < 0) { end(); return; }
        landFrom = top;
        landsAt = SystemClock.uptimeMillis() + (Fx.motion() ? LAND_MS : 0);
        wake();
        arrange(true); // and again once the new order is laid out, before anything is drawn
    }

    /** All rows are where they belong. */
    private void end() { 
        key = NONE;
        held = null;
        landing = false;
        removeCallbacks(frame);
        awake = false;
        shown.clear();
        for (int i = 0; i < getChildCount(); i++) { View v = getChildAt(i); still(v); v.setTranslationY(0); v.setTransitionAlpha(1); }
        invalidate();
    }

    private boolean awake;
    private void wake() { if (!awake) { awake = true; postOnAnimation(frame); } }

    /** Once for each picture, only while something moves by itself: the row being lifted or landing, and the list near its edges. */
    private final Runnable frame = new Runnable() { @Override public void run() {
        awake = false;
        if (key == NONE) return;
        long now = SystemClock.uptimeMillis();
        boolean more = landing || now - liftedAt < 120;
        if (landing) {
            if (now >= landsAt) { end(); return; }
            float left = (landsAt - now) / (float) LAND_MS;
            View place = from - getFirstVisiblePosition() < 0 ? null : getChildAt(from - getFirstVisiblePosition());
            if (place != null) top = place.getTop() + (landFrom - place.getTop()) * left * left;
        } else more |= scroll(now);
        frameAt = now;
        invalidate();
        if (more) wake();
    } };

    /** The nearer to the edge, and the longer there, the faster. Returns false where there is nothing to scroll. */
    private boolean scroll(long now) {
        float zone = held.getHeight() * 0.8f, foot = getHeight() - getPaddingBottom(), deep = 0;
        if (y < zone) deep = (y - zone) / zone; else if (y > foot - zone) deep = (y - foot + zone) / zone;
        deep = Math.max(-1, Math.min(1, deep));
        if (deep == 0 || !canScrollList(deep < 0 ? -1 : 1) ) { edgeAt = 0; return false; }
        if (now - liftedAt < 250) return true; // not at once, when a row at the edge is picked up
        if (edgeAt == 0) { edgeAt = frameAt = now; return true; }
        float speed = Ui.dp(300 + 700 * Math.min(4, (now - edgeAt) / 1000f));
        int by = Math.round(deep * speed * Math.min(50, now - frameAt) / 1000f);
        if (by == 0) by = deep < 0 ? -1 : 1;
        scrollListBy(by);
        arrange(false);
        follow();
        return true;
    }

    /** The queue can change under the finger, when a song ends. The row stays in the hand, unless it is the one that plays now. */
    @Override protected void layoutChildren() {
        super.layoutChildren();
        if (swiped != null && (swiped.getParent() != this || getPositionForView(swiped) != find(swipedKey) || find(swipedKey) < first())) { if (leaving) leave(); else settle(false); } // other songs are there now
        if (key == NONE) return;
        int at = find(key);
        if (at < first()) { end(); return; }
        boolean same = at == from;
        from = at;
        if (landing) { target = at; arrange(true); return; }
        target = Math.max(first(), Math.min(count() - 1, same ? target : at));
        after = id(target > from ? target : target - 1);
        arrange(true);
        follow();
    }

    @Override protected void onDetachedFromWindow() { if (key != NONE) end(); if (swiped != null) { if (leaving) leave(); else settle(false); } if (speed != null) { speed.recycle(); speed = null; } down = false; super.onDetachedFromWindow(); }

    @Override protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        if (held == null) return;
        float up = !Fx.motion() ? 1 : Math.min(1, (SystemClock.uptimeMillis() - liftedAt) / 120f), r = Ui.dp(20);
        if (landing) up = Math.min(up, Math.max(0, (landsAt - SystemClock.uptimeMillis()) / (float) LAND_MS));
        c.save();
        c.translate(getPaddingLeft(), top);
        box.set(-Ui.dp(12), Ui.dp(3), held.getWidth() + Ui.dp(12), held.getHeight() - Ui.dp(3));
        fill.setAlpha(Math.round(255 * up));
        fill.setShadowLayer(Ui.dp(12), 0, Ui.dp(5), Math.round(130 * up) << 24);
        line.setAlpha(Math.round(64 * up));
        c.drawRoundRect(box, r, r, fill);
        c.drawRoundRect(box, r, r, line);
        held.draw(c);
        c.restore();
    }
}
