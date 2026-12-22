package com.ev.octave;

import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

/**
 * The words of the playing song, large, in place of the record. With times, the line being sung is white and stays in
 * view, the others are dimmed and the further ones soft, and a tap on a line goes there. Without times all of them are
 * white. Scrolling by hand makes every line sharp for a few seconds and stops the following.
 */
final class LyricsView extends FrameLayout {
    private static final long HANDS_OFF_MS = 4000;
    private static final int SIDE = 4;
    private final MainActivity a;
    private final ListView list;
    private final TextView none;
    private Track song;
    private Lyrics words;
    private int now = -1;
    private long touched = -HANDS_OFF_MS;
    private boolean sharp;

    private final BaseAdapter lines = new BaseAdapter() {
        @Override public int getCount() { return words == null ? 0 : words.lines.size(); }
        @Override public Object getItem(int i) { return words.lines.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(final int i, View old, ViewGroup parent) {
            TextView v = old instanceof TextView ? (TextView) old : Ui.text(a, "", 27, Ui.TEXT, Ui.MED);
            final Lyrics.Line line = words.lines.get(i);
            v.setText(line.text);
            v.setLineSpacing(Ui.dp(2), 1f);
            int gap = Ui.dp(line.text.isEmpty() ? 2 : 8);
            v.setPadding(Ui.dp(SIDE), gap, Ui.dp(SIDE), gap);
            v.setTypeface(words.timed && i == now ? Ui.SEMI : Ui.MED);
            v.setTextColor(!words.timed || i == now ? Ui.TEXT : 0xB3CBD3E8);
            if (Build.VERSION.SDK_INT >= 31) {
                boolean soft = words.timed && !sharp && Math.abs(i - Math.max(0, now)) > 1;
                float r = Ui.dp(2.2f);
                v.setRenderEffect(soft ? RenderEffect.createBlurEffect(r, r, Shader.TileMode.DECAL) : null);
            }
            if (words.timed) Page.tap(v, new Runnable() { @Override public void run() {
                if (a.player == null || a.player.current() != song) return;
                touched = -HANDS_OFF_MS;
                a.player.seek(line.ms);
                follow();
            } });
            else { v.setOnClickListener(null); v.setClickable(false); }
            return v;
        }
    };

    LyricsView(MainActivity a) {
        super(a);
        this.a = a;
        list = new ListView(a) {
            @Override public boolean dispatchTouchEvent(MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_MOVE) hand();
                return super.dispatchTouchEvent(e);
            }
        };
        list.setDivider(null);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.setVerticalScrollBarEnabled(false);
        list.setOverScrollMode(OVER_SCROLL_NEVER);
        list.setVerticalFadingEdgeEnabled(true);
        list.setFadingEdgeLength(Ui.dp(36));
        list.setNestedScrollingEnabled(true); // on a small screen the page around it scrolls too
        list.setClipToPadding(false);
        list.setAdapter(lines);
        addView(list, new LayoutParams(-1, -1));
        none = Ui.text(a, "This song has no lyrics saved in its file.", 17, Ui.TEXT_ART, Ui.REG);
        none.setGravity(Gravity.CENTER);
        none.setPadding(Ui.dp(30), 0, Ui.dp(30), 0);
        none.setVisibility(GONE);
        addView(none, new LayoutParams(-1, -1));
    }

    /** Ui opens the clipping of the views around for their shadows; the words have to stay in their own place. */
    @Override protected void dispatchDraw(android.graphics.Canvas c) {
        int k = c.save();
        c.clipRect(0, 0, getWidth(), getHeight());
        super.dispatchDraw(c);
        c.restoreToCount(k);
    }

    /** Never as high as the words: the page would grow with the room added below. */
    @Override protected void onMeasure(int w, int h) {
        super.onMeasure(w, MeasureSpec.getMode(h) == MeasureSpec.EXACTLY ? h : MeasureSpec.makeMeasureSpec(Ui.dp(210), MeasureSpec.EXACTLY));
    }

    /** Room above and below, so that the first and the last lines can stand where the others do. */
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        post(new Runnable() { @Override public void run() {
            boolean timed = words != null && words.timed;
            list.setPadding(0, timed ? getHeight() / 3 : Ui.dp(12), 0, timed ? getHeight() / 2 : Ui.dp(12));
            now = -1;
            follow();
        } });
    }

    private void hand() {
        touched = SystemClock.uptimeMillis();
        if (!sharp && words != null && words.timed) { sharp = true; lines.notifyDataSetChanged(); }
    }

    void show(final Track t) {
        if (t == song) return;
        song = t;
        set(null);
        none.setVisibility(GONE);
        if (t != null && a.player != null) a.player.lyrics(t, new PlayerService.Words() { @Override public void found(Lyrics l) {
            if (song != t) return;
            set(l);
            none.setVisibility(l == null ? VISIBLE : GONE);
            follow();
        } });
    }

    private void set(Lyrics l) {
        words = l;
        now = -1;
        sharp = false;
        touched = -HANDS_OFF_MS;
        boolean timed = l != null && l.timed;
        list.setPadding(0, timed ? getHeight() / 3 : Ui.dp(12), 0, timed ? getHeight() / 2 : Ui.dp(12));
        lines.notifyDataSetChanged();
        list.setSelection(0);
    }

    /** Lights the line for this moment, and brings it into view unless a finger was there just now. */
    void follow() {
        if (words == null || !words.timed || a.player == null || a.player.current() != song) return;
        int at = words.at(a.player.positionMs());
        while (at > 0 && words.lines.get(at).text.isEmpty()) at--; // a pause keeps the last line lit
        boolean away = SystemClock.uptimeMillis() - touched < HANDS_OFF_MS;
        if (at == now && away == sharp) return;
        boolean first = now < 0;
        now = at;
        sharp = away;
        lines.notifyDataSetChanged();
        if (away) return;
        int place = 0, to = Math.max(0, at);
        if (first || !Fx.motion()) list.setSelectionFromTop(to, place); else list.smoothScrollToPositionFromTop(to, place, 450);
    }
}
