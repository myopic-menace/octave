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
 * A song without words is looked up at LRCLIB ({@link Verses}); what comes back is shown with Save and Not these.
 */
final class LyricsView extends FrameLayout {
    private static final long HANDS_OFF_MS = 4000;
    private static final int SIDE = 4;
    private final MainActivity a;
    private final ListView list;
    /** In place of the words: what is going on, more about it, and a button. */
    private final ScrollView empty;
    private final TextView none, about, find;
    /** Under the words: what to do with those that were found, or what was done, with Undo. */
    private final LinearLayout ask, said;
    private final TextView saidText;
    /** Found online for the song on show, and not saved yet. */
    private Verses.Found found;
    /** Goes up with every song, so that a late answer for another one is left out. */
    private int turn;
    private final Runnable over = new Runnable() { @Override public void run() { said.setVisibility(GONE); fit(); } };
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
        empty = new ScrollView(a); // large letters on a small phone need more room than there is
        empty.setFillViewport(true);
        empty.setVerticalScrollBarEnabled(false);
        empty.setOverScrollMode(OVER_SCROLL_NEVER);
        empty.setNestedScrollingEnabled(true);
        empty.setVerticalFadingEdgeEnabled(true);
        empty.setFadingEdgeLength(Ui.dp(24));
        LinearLayout says = Page.column(a);
        says.setGravity(Gravity.CENTER);
        says.setPadding(Ui.dp(24), 0, Ui.dp(24), 0);
        empty.addView(says, new ScrollView.LayoutParams(-1, -2));
        empty.setVisibility(GONE);
        none = Ui.text(a, "", 17, Ui.TEXT_ART, Ui.REG);
        find = Ui.oneLine(Ui.primary(a, "Find lyrics"), 0.6f);
        about = Ui.text(a, "Sends the title, artist, album and length to LRCLIB, and nothing else.", 13.5f, Ui.TEXT_ART, Ui.REG);
        for (TextView t : new TextView[]{none, about}) { t.setGravity(Gravity.CENTER); t.setLineSpacing(Ui.dp(3), 1f); }
        says.addView(none, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, Ui.dp(54));
        p.topMargin = Ui.dp(20);
        says.addView(find, p);
        says.addView(about, Page.under(14));
        Page.tap(find, new Runnable() { @Override public void run() { search(); } });
        addView(empty, new LayoutParams(-1, -1));

        ask = new LinearLayout(a);
        TextView no = Ui.oneLine(Ui.outline(a, "Not these", Ui.TEXT), 0.6f), yes = Ui.oneLine(Ui.primary(a, "Save"), 0.6f);
        Page.tap(no, new Runnable() { @Override public void run() { Verses.without(LyricsView.this.a, song); set(null); found = null; none("This song has no lyrics.", true); fit(); } });
        Page.tap(yes, new Runnable() { @Override public void run() { save(); } });
        ask.addView(no, new LinearLayout.LayoutParams(0, Ui.dp(54), 1f));
        p = new LinearLayout.LayoutParams(0, Ui.dp(54), 1f);
        p.leftMargin = Ui.dp(12);
        ask.addView(yes, p);
        ask.setVisibility(GONE);
        addView(ask, new LayoutParams(-1, -2, Gravity.BOTTOM));

        said = new LinearLayout(a);
        said.setGravity(Gravity.CENTER_VERTICAL);
        said.setBackground(Ui.glass(Ui.R_CARD, 0xFF1F273B, Glass.OUTLINE)); // without a shadow, which this view would cut off
        said.setPadding(Ui.dp(20), 0, Ui.dp(8), 0);
        said.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        saidText = Ui.text(a, "", 15.5f, Ui.TEXT, Ui.REG);
        said.addView(saidText, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView undo = Ui.text(a, "Undo", 15.5f, Ui.MINT, Ui.SEMI);
        undo.setGravity(Gravity.CENTER);
        undo.setMinHeight(Ui.dp(54));
        undo.setPadding(Ui.dp(14), 0, Ui.dp(14), 0);
        Page.tap(undo, new Runnable() { @Override public void run() { undo(); } });
        said.addView(undo);
        said.setVisibility(GONE);
        addView(said, new LayoutParams(-1, -2, Gravity.BOTTOM));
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
        boolean same = t != null && song != null && song.key.equals(t.key); // the songs were read again; what is on show stays until it is known better
        song = t;
        if (same && (found != null || saving)) return;
        if (!same) {
            found = null;
            saving = false;
            set(null);
            empty.setVisibility(GONE);
            removeCallbacks(over);
            said.setVisibility(GONE);
            fit();
        }
        read();
    }

    /** What the song itself has; without any it is looked up. */
    private void read() {
        final int mine = ++turn;
        if (song == null || a.player == null) return;
        a.player.lyrics(song, new PlayerService.Words() { @Override public void found(Lyrics l) {
            if (mine != turn) return;
            if (l != null && words != null && l.text().equals(words.text())) return; // only read again
            set(l);
            if (l != null) empty.setVisibility(GONE);
            else if (!song.opened() && Verses.worth(a, song)) search();
            else none("This song has no lyrics.", !song.opened()); // nothing to save them in
            follow();
        } });
    }

    private void none(String s, boolean button) {
        none.setText(s);
        find.setVisibility(button ? VISIBLE : GONE);
        about.setVisibility(VISIBLE);
        empty.setVisibility(VISIBLE);
    }

    // ---------- Looking for words, and saving them ----------

    private void search() {
        final int mine = ++turn;
        none("Looking for the words", false);
        Verses.one(a, song, new Verses.Answer() { @Override public void answer(Verses.Found f, String trouble) {
            if (mine != turn) return;
            if (f == null) { none(trouble != null ? trouble : "LRCLIB has no lyrics for this song.", true); return; }
            found = f;
            empty.setVisibility(GONE);
            set(Lyrics.of(f.text));
            fit();
            follow();
        } });
    }

    private boolean saving;

    private void save() {
        final Verses.Found f = found;
        if (f == null) return;
        a.withFiles(new Runnable() { @Override public void run() {
            if (found != f) return;
            final String key = f.t.key;
            // Android may have given the song a new number since it was looked up
            Verses.Found now = new Verses.Found(song, f.text, f.first, f.timed, f.plain);
            saving = FileJob.words(a, now, new FileJob.Done() { @Override public void done(int changed, int failed, int untitled) {
                if (song == null || !song.key.equals(key)) return;
                saving = false;
                if (changed == 0) { found = f; fit(); Ui.toast(a, "Could not save the lyrics"); return; }
                say("Lyrics saved " + (Tags.can(song.type) ? "in" : "next to") + " the song");
            } });
            if (saving) { found = null; fit(); } else Ui.toast(a, "Octave is still changing other files");
        } });
    }

    private void say(String s) {
        saidText.setText(s);
        said.setVisibility(VISIBLE);
        removeCallbacks(over);
        postDelayed(over, 9000);
        fit();
    }

    private void undo() {
        final String key = song == null ? null : song.key;
        if (!FileJob.undo(a, FileJob.WORDS_LOG, new FileJob.Done() { @Override public void done(int changed, int failed, int untitled) {
            if (song == null || !song.key.equals(key)) return;
            if (changed == 0) { Ui.toast(a, "Could not undo it"); return; }
            Verses.without(a, song); // not again by itself
            read();
        } })) { Ui.toast(a, "Octave is still changing other files"); return; }
        removeCallbacks(over);
        over.run();
    }

    /** The words end above what stands at the bottom. */
    private void fit() {
        ask.setVisibility(found != null ? VISIBLE : GONE);
        int room = found != null || said.getVisibility() == VISIBLE ? Ui.dp(66) : 0;
        LayoutParams p = (LayoutParams) list.getLayoutParams();
        if (p.bottomMargin != room) { p.bottomMargin = room; list.setLayoutParams(p); }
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
        // reading along doesn't touch the phone, which would go dark
        setKeepScreenOn(words != null && a.player != null && a.player.playing());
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
