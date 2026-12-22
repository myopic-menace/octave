package com.ev.octave;

import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** The full player: a big cover, the time you can drag, every control, the queue and the sleep timer. */
final class PlayerPage extends Page {
    private final LinearLayout body, halves, rest;
    private final FrameLayout stage;
    private final Covers.CoverView cover;
    private final TextView song, artist, at, length, sleep;
    private final ImageView heart;
    private final SeekBar seek;
    private final Controls controls;
    private final LyricsView words;
    private final Art art = new Art(0.2f, 0.62f);
    private final TextView lyrics;
    private boolean dragging;

    PlayerPage(final MainActivity a) {
        super(a);
        setBackground(new Backdrop());
        setClickable(true);
        ScrollView scroll = new ScrollView(a); // large text or a small screen can need more than one screenful
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        scroll.setFillViewport(true);
        body = column(a);
        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        ImageView down = icon(a, Ic.DOWN, Ui.TEXT, 46, "Close the player", new Runnable() { @Override public void run() { a.back(); } });
        down.setBackground(Ui.glassCircle());
        bar.addView(down);
        TextView h = line(Ui.h2(a, "Now playing", 14.5f));
        h.setGravity(Gravity.CENTER);
        bar.addView(h, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView more = icon(a, Ic.MORE, Ui.TEXT, 46, "More for this song", new Runnable() { @Override public void run() {
            Track t = player() == null ? null : player().current();
            if (t != null) Menus.song(a, t, null, -1);
        } });
        more.setBackground(Ui.glassCircle());
        bar.addView(more);
        body.addView(bar);

        cover = new Covers.CoverView(a, true, 16).standing().playing().watch(new Covers.CoverView.Watcher() { @Override public void cover(android.graphics.Bitmap b) { color(b); } });
        stage = new FrameLayout(a);
        stage.addView(cover, new LayoutParams(-2, -2, Gravity.CENTER));
        words = new LyricsView(a);
        words.setVisibility(GONE);
        stage.addView(words, new LayoutParams(-1, -1));
        halves = column(a);
        halves.addView(stage);
        rest = column(a);
        rest.setGravity(Gravity.CENTER_VERTICAL);
        halves.addView(rest);
        body.addView(halves, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout names = new LinearLayout(a);
        names.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout words = column(a);
        song = Ui.text(a, "", 24, Ui.TEXT, Ui.SEMI);
        song.setMaxLines(2);
        song.setEllipsize(android.text.TextUtils.TruncateAt.END);
        artist = line(Ui.text(a, "", 15, Ui.TEXT2, Ui.REG));
        words.addView(song);
        words.addView(artist, under(5));
        names.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        heart = heart();
        names.addView(heart);
        rest.addView(names, under(28));

        seek = new SeekBar(a);
        color(null);
        seek.setPadding(Ui.dp(13), 0, Ui.dp(13), 0);
        seek.setContentDescription("Place in the song");
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) {
                if (!user) return;
                Ui.setTextSteady(at, Groups.time(v));
                if (!dragging && player() != null) player().seek(v); // a key or a screen reader moved it
            }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; s.getThumb().setAlpha(255); }
            @Override public void onStopTrackingTouch(SeekBar s) { dragging = false; s.getThumb().setAlpha(0); if (player() != null) player().seek(s.getProgress()); }
        });
        LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(-1, Ui.dp(44));
        kl.topMargin = Ui.dp(10);
        kl.leftMargin = kl.rightMargin = -Ui.dp(13);
        rest.addView(seek, kl);
        LinearLayout times = new LinearLayout(a);
        at = Ui.tabular(Ui.text(a, "0:00", 13, Ui.TEXT2, Ui.REG));
        length = Ui.tabular(Ui.text(a, "0:00", 13, Ui.TEXT2, Ui.REG));
        times.addView(at, new LinearLayout.LayoutParams(0, -2, 1f));
        times.addView(length);
        rest.addView(times);

        controls = new Controls(true);
        rest.addView(controls, under(14));

        LinearLayout foot = new LinearLayout(a);
        foot.setBackground(Frost.bar()); // the same glass as the bar under the other screens
        foot.setPadding(Ui.dp(6), Ui.dp(4), Ui.dp(6), Ui.dp(4));
        tool(foot, Ic.LIST, "Up next", new Runnable() { @Override public void run() { Menus.queue(a); } });
        lyrics = tool(foot, Ic.MIC, "Lyrics", new Runnable() { @Override public void run() { a.lyrics = !a.lyrics; refresh(); } });
        tool(foot, Ic.TUNE, "Equalizer", new Runnable() { @Override public void run() { a.openEqualizer(); } });
        sleep = tool(foot, Ic.CLOCK, "Timer", new Runnable() { @Override public void run() { Menus.sleep(a); } });
        rest.addView(foot, under(24));
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        addView(scroll, new LayoutParams(-1, -1));
    }

    /** The bar takes the album's colors. Its handle shows only while it is dragged. */
    private void color(android.graphics.Bitmap b) {
        if (seek == null) return;
        if (art.cover(b)) invalidate();
        Ui.styleSlider(seek, Look.accents(b));
        seek.getThumb().setAlpha(dragging ? 255 : 0);
    }

    /** An icon over a word. Four of them share one bar. */
    private TextView tool(LinearLayout foot, int icon, String name, Runnable r) {
        LinearLayout l = column(a);
        l.setGravity(Gravity.CENTER);
        l.setMinimumHeight(Ui.dp(58));
        l.setPadding(Ui.dp(2), Ui.dp(6), Ui.dp(2), Ui.dp(6));
        ImageView iv = new ImageView(a);
        iv.setImageDrawable(new Ic(icon, Ui.TEXT_FROST));
        l.addView(iv, new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22)));
        TextView label = Ui.text(a, name, 12.5f, Ui.TEXT_FROST, Ui.MED);
        label.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Math.round(label.getLineHeight() * 1.1f));
        p.topMargin = Ui.dp(5);
        l.addView(Ui.oneLine(label, 0.6f), p);
        tap(l, r);
        l.setContentDescription(name);
        foot.addView(l, new LinearLayout.LayoutParams(0, -2, 1f));
        return label;
    }

    private static void mark(TextView label, int color, String said) {
        label.setTextColor(color);
        View l = (View) label.getParent();
        ((Ic) ((ImageView) ((LinearLayout) l).getChildAt(0)).getDrawable()).setColor(color);
        if (!said.contentEquals(String.valueOf(l.getContentDescription()))) l.setContentDescription(said);
    }

    /** With the words on show the album's colors come through at the top, as on Home. */
    @Override protected void dispatchDraw(android.graphics.Canvas c) {
        if (a.lyrics) { art.fit(getWidth(), getHeight(), top + Ui.dp(60)); art.draw(c, 1); }
        super.dispatchDraw(c);
    }

    @Override void room(int top, int bottom) {
        super.room(top, bottom);
        boolean wide = wide();
        body.setPadding(Ui.dp(20), top + Ui.dp(wide ? 6 : 14), Ui.dp(20), bottom + Ui.dp(wide ? 6 : 20));
        halves.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        LinearLayout.LayoutParams s = wide && a.lyrics ? new LinearLayout.LayoutParams(0, -1, 1f) : wide ? new LinearLayout.LayoutParams(-2, -1) : new LinearLayout.LayoutParams(-1, 0, 1f);
        if (wide) s.rightMargin = Ui.dp(32); else s.topMargin = Ui.dp(24);
        stage.setLayoutParams(s);
        rest.setLayoutParams(wide ? new LinearLayout.LayoutParams(0, -1, 1f) : new LinearLayout.LayoutParams(-1, -2));
        int[] gaps = wide ? new int[]{0, 2, 0, 2, 12} : new int[]{28, 10, 0, 14, 24};
        for (int i = 0; i < gaps.length; i++) ((LinearLayout.LayoutParams) rest.getChildAt(i).getLayoutParams()).topMargin = Ui.dp(gaps[i]);
    }

    /** Sideways on a phone: the cover goes beside everything else. */
    private boolean wide() {
        android.content.res.Configuration c = getResources().getConfiguration();
        return c.screenWidthDp > c.screenHeightDp && c.screenWidthDp >= 560;
    }

    /** The cover is as large as fits, and gives way first when the screen is short or the text is large. */
    @Override protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w) - Ui.dp(40), height = MeasureSpec.getSize(h);
        boolean wide = wide();
        int side = wide ? Math.min(width * 2 / 5, height - body.getPaddingTop() - body.getPaddingBottom() - Ui.dp(46 + 28)) : Math.min(width - Ui.dp(16), Math.round(height * 0.42f));
        cover(Math.max(Ui.dp(140), side));
        super.onMeasure(w, h);
        int over = body.getMeasuredHeight() - height;
        if (wide || over <= 0 || side <= Ui.dp(140)) return;
        cover(Math.max(Ui.dp(140), side - over));
        super.onMeasure(w, h);
    }

    private void cover(int side) {
        android.view.ViewGroup.LayoutParams p = cover.getLayoutParams();
        if (p.width == side) return;
        p.width = p.height = side;
        cover.requestLayout();
    }

    @Override void refresh() {
        PlayerService p = player();
        Track t = p == null ? null : p.current();
        if (t == null) { a.closePlayer(); return; }
        cover.show(t);
        song.setText(t.title);
        String trouble = p.problem();
        artist.setText(trouble != null ? trouble : t.artist + (t.album.equals("Unknown album") ? "" : ", " + t.album));
        artist.setTextColor(trouble != null ? Ui.LOW : Ui.TEXT2);
        seek.setMax((int) Math.max(1, t.durationMs));
        length.setText(Groups.time(t.durationMs));
        refreshHeart(heart);
        controls.refresh();
        if ((words.getVisibility() == VISIBLE) != a.lyrics) {
            words.setVisibility(a.lyrics ? VISIBLE : GONE);
            cover.setVisibility(a.lyrics ? GONE : VISIBLE);
            stage.setMinimumHeight(a.lyrics ? Ui.dp(210) : 0);
            room(top, bottom);
            invalidate();
        }
        mark(lyrics, a.lyrics ? Ui.MINT : Ui.TEXT_FROST, a.lyrics ? "Lyrics, on. Shows the cover again" : "Lyrics");
        if (a.lyrics) words.show(t);
        cover.turn(p.playing() && !a.lyrics);
        tick();
    }

    @Override void tick() {
        if (player() == null) return;
        String s = player().sleepText(), brief = s == null ? "Timer" : s.replaceAll(" minutes? left", " min").replace("After this song", "Song end");
        if (!brief.contentEquals(sleep.getText())) sleep.setText(brief);
        mark(sleep, s == null ? Ui.TEXT_FROST : Ui.MINT, s == null ? "Sleep timer" : "Sleep timer, " + s);
        if (a.lyrics) words.follow();
        if (dragging) return;
        long ms = player().positionMs();
        seek.setProgress((int) ms);
        Ui.setTextSteady(at, Groups.time(ms));
    }
}
