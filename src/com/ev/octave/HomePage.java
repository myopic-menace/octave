package com.ev.octave;

import android.graphics.Canvas;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The opening screen, and the only one with the art (the playing album's colors, {@link Art}). The playing album is a record that turns, with the title
 * beside it and the bar and buttons below, straight on the art; shuffle and recent albums follow. Ev put this together
 * in the Octave lab on 22 December 2026.
 */
final class HomePage extends Page {
    private static final int COVER = 148, RISE = 62;
    private final Art art;
    private final ScrollView scroll;
    private final LinearLayout body;
    private final LinearLayout head;
    private final TextView day;
    private final FrameLayout hero;
    private final LinearLayout card, words, shuffle, extra, worn;
    private final ImageView wornIcon;
    private final TextView wornName, wornSays;
    private final Covers.CoverView cover;
    private final TextView kicker, song, artist, at, length, shuffleCount, shuffleName, shuffleBelow;
    private final Ui.AuroraBar bar;
    private final Controls controls;
    private final FrameLayout noticeHolder;
    private float mix = 1;
    private android.animation.ValueAnimator turning;
    private String shown = "", noticed = "";

    HomePage(final MainActivity a) {
        super(a);
        setBackground(new Backdrop(true));
        art = new Art();
        scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        scroll.setClipToPadding(false);
        body = new LinearLayout(a) {
            private int version = -1;
            @Override protected void onLayout(boolean ch, int l, int t, int r, int b) {
                super.onLayout(ch, l, t, r, b);
                art.fit(getWidth(), HomePage.this.getHeight(), head.getBottom());
                if (version != art.version) { version = art.version; Frost.refresh(this); invalidate(); }
            }
            @Override protected void dispatchDraw(Canvas c) { art.draw(c, mix); super.dispatchDraw(c); }
        };
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        addView(scroll, new LayoutParams(-1, -1));

        head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout date = column(a);
        day = Ui.onArt(Ui.capsText(a, "", 11.5f, Ui.TEXT_ART, Ui.SEMI));
        date.addView(day);
        date.addView(Ui.onArt(title(a, "Listen")), under(6));
        head.addView(date, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView settings = icon(a, Ic.SLIDERS, Ui.TEXT, 46, "Settings", new Runnable() { @Override public void run() { Menus.settings(a); } });
        settings.setBackground(Frost.glass(settings, body, art, true));
        head.addView(settings);
        body.addView(head, new LinearLayout.LayoutParams(-1, -2));

        worn = new LinearLayout(a);
        worn.setGravity(Gravity.CENTER_VERTICAL);
        worn.setMinimumHeight(Ui.dp(44));
        worn.setPadding(Ui.dp(13), 0, Ui.dp(16), 0);
        worn.setBackground(Frost.glass(worn, body, art, false));
        wornIcon = new ImageView(a);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22));
        wl.rightMargin = Ui.dp(9);
        worn.addView(wornIcon, wl);
        wornName = line(Ui.text(a, "", 14.5f, Ui.TEXT, Ui.MED));
        worn.addView(wornName, new LinearLayout.LayoutParams(-2, -2, 1f));
        wornSays = Ui.tabular(line(Ui.text(a, "", 14.5f, Ui.MINT, Ui.MED)));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2);
        sl.leftMargin = Ui.dp(9);
        worn.addView(wornSays, sl);
        worn.setVisibility(GONE);
        tap(worn, new Runnable() { @Override public void run() { a.openHeadphones(); } });
        body.addView(worn, new LinearLayout.LayoutParams(-2, -2));

        hero = new FrameLayout(a);
        card = column(a);
        card.setPadding(0, Ui.dp(18), 0, Ui.dp(18));
        words = new LinearLayout(a);
        words.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout text = column(a);
        text.setMinimumHeight(Ui.dp(COVER - RISE - 18));
        kicker = Ui.fit(Ui.kicker(a, "Playing", false));
        song = Ui.text(a, "", 22, Ui.TEXT, Ui.SEMI);
        song.setMaxLines(2);
        song.setEllipsize(android.text.TextUtils.TruncateAt.END);
        artist = Ui.fit(Ui.text(a, "", 13.5f, Ui.TEXT_ART, Ui.REG));
        text.addView(kicker);
        text.addView(song, under(6));
        text.addView(artist, under(4));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.leftMargin = Ui.dp(COVER + 38);
        words.addView(text, tl);
        card.addView(words);
        bar = new Ui.AuroraBar(a).tight(0);
        card.addView(bar, under(20));
        LinearLayout times = new LinearLayout(a);
        at = Ui.tabular(Ui.text(a, "0:00", 13, Ui.TEXT_ART, Ui.REG));
        length = Ui.tabular(Ui.text(a, "0:00", 13, Ui.TEXT_ART, Ui.REG));
        times.addView(at, new LinearLayout.LayoutParams(0, -2, 1f));
        times.addView(length);
        card.addView(times, under(8));
        controls = new Controls(false);
        card.addView(controls, under(10));
        LayoutParams cl = new LayoutParams(-1, -2);
        cl.topMargin = Ui.dp(RISE);
        hero.addView(card, cl);
        cover = new Covers.CoverView(a, true, 12).standing().playing().watch(new Covers.CoverView.Watcher() { @Override public void cover(android.graphics.Bitmap b) { recolor(b); bar.setColors(Look.accents(b)); } });
        LayoutParams vl = new LayoutParams(Ui.dp(COVER), Ui.dp(COVER));
        vl.leftMargin = Ui.dp(20);
        hero.addView(cover, vl);
        Runnable open = new Runnable() { @Override public void run() { a.openPlayer(); } };
        tap(card, open);
        card.setOnTouchListener(null); // the whole card growing would move the cover and the controls apart
        cover.setOnClickListener(new OnClickListener() { @Override public void onClick(View v) { a.openPlayer(); } });
        cover.setOnTouchListener(new Swipe(a, null, null, cover));
        cover.setOnLongClickListener(new OnLongClickListener() { @Override public boolean onLongClick(View v) { return cover.holds(); } }); // held to stop the record, which is no tap
        cover.setHapticFeedbackEnabled(false);
        body.addView(hero, under(88));

        noticeHolder = new FrameLayout(a);
        noticeHolder.setVisibility(GONE);
        body.addView(noticeHolder, under(120));

        shuffle = new LinearLayout(a);
        shuffle.setGravity(Gravity.CENTER_VERTICAL);
        shuffle.setBackground(Frost.glass(shuffle, body, art, false));
        shuffle.setPadding(Ui.dp(18), Ui.dp(8), Ui.dp(18), Ui.dp(8));
        shuffle.setMinimumHeight(Ui.dp(54));
        ImageView mixed = new ImageView(a);
        mixed.setImageDrawable(new Ic(Ic.SHUFFLE, Ui.TEXT));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22));
        bl.rightMargin = Ui.dp(14);
        shuffle.addView(mixed, bl);
        LinearLayout st = column(a);
        st.addView(shuffleName = Ui.fit(Ui.text(a, "Shuffle everything", 17, Ui.TEXT, Ui.MED)));
        st.addView(shuffleBelow = Ui.fit(Ui.text(a, "", 13.5f, Ui.TEXT2, Ui.REG)), under(3));
        shuffle.addView(st, new LinearLayout.LayoutParams(0, -2, 1f));
        shuffleCount = line(Ui.text(a, "", 13.5f, Ui.TEXT2, Ui.REG));
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-2, -2);
        nl.leftMargin = Ui.dp(10);
        shuffle.addView(shuffleCount, nl);
        tap(shuffle, new Runnable() { @Override public void run() { a.playAll(a.store.apart.mix(library(), tracks()), -1, true); } });
        body.addView(shuffle, under(20));

        extra = column(a);
        body.addView(extra, new LinearLayout.LayoutParams(-1, -2));
    }

    @Override void room(int top, int bottom) {
        super.room(top, bottom);
        body.setPadding(Ui.dp(20), top + Ui.dp(14), Ui.dp(20), bottom + Ui.dp(20));
        android.content.res.Configuration now = getResources().getConfiguration();
        space();
        boolean wide = now.screenWidthDp >= 600;
        if (wide == (controls.getParent() == words)) return;
        ((LinearLayout) controls.getParent()).removeView(controls); // on a wide screen the buttons go beside the title
        if (wide) words.addView(controls, new LinearLayout.LayoutParams(Ui.dp(300), -2)); else card.addView(controls, under(10));
    }

    /** Open space above the record. A short screen gives it up, so the buttons stay above the bottom bar. The headphones stand in the middle of it. */
    private void space() {
        boolean on = worn.getVisibility() == VISIBLE;
        float gap = Math.max(16, Math.min(88, 88 - (760 - getResources().getConfiguration().screenHeightDp) * 0.375f));
        above(hero, Ui.dp(on ? Math.max(10, gap * 0.36f) : gap));
        above(worn, Ui.dp(Math.max(12, gap * 0.45f)));
    }

    private static void above(View v, int gap) {
        LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) v.getLayoutParams();
        if (p.topMargin != gap) { p.topMargin = gap; v.setLayoutParams(p); }
    }

    /** The headphones that are playing, if Octave can talk to them. */
    void headphones() {
        Headphones p = a.phones;
        boolean on = p.name() != null && hero.getVisibility() == VISIBLE;
        if (on != (worn.getVisibility() == VISIBLE)) { worn.setVisibility(on ? VISIBLE : GONE); space(); }
        if (!on) return;
        int icon = HeadphoneCard.icon(p.name());
        Ic now = (Ic) wornIcon.getDrawable();
        if (now == null || now.type != icon) wornIcon.setImageDrawable(new Ic(icon, Ui.TEXT));
        if (!p.name().contentEquals(wornName.getText())) wornName.setText(p.name());
        Headset h = p.headset();
        int battery = h == null ? Headset.UNKNOWN : h.battery();
        String says = p.state() == Headphones.ASK ? "Connect" : battery == Headset.UNKNOWN ? "" : battery + "%";
        wornSays.setVisibility(says.isEmpty() ? GONE : VISIBLE);
        wornSays.setText(says);
        worn.setContentDescription(p.name() + (says.isEmpty() ? "" : ", " + (battery == Headset.UNKNOWN ? "connect" : "battery " + says)) + ". Headphones");
    }

    /** Goes from the last album's colors to this one's. The small copy of a cover and the large one that follows look the same this soft. */
    private void recolor(android.graphics.Bitmap b) {
        if (b == null && player() != null && player().current() != null && !Covers.missing(player().current())) return; // still being read
        if (!art.cover(b)) return;
        Frost.refresh(body);
        if (turning != null) turning.cancel();
        if (!Fx.motion()) { mix = 1; body.invalidate(); return; }
        turning = android.animation.ValueAnimator.ofFloat(0, 1);
        turning.setDuration(Ui.SLIDE);
        turning.setInterpolator(Ui.floaty());
        turning.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() { @Override public void onAnimationUpdate(android.animation.ValueAnimator v) { mix = (Float) v.getAnimatedValue(); body.invalidate(); } });
        turning.start();
    }

    @Override void toTop() { scroll.smoothScrollTo(0, 0); }

    static String dayPart(Calendar c) {
        int h = c.get(Calendar.HOUR_OF_DAY);
        if (h < 5) { c = (Calendar) c.clone(); c.add(Calendar.DATE, -1); } // one in the morning still is the night of the day before
        return new SimpleDateFormat("EEEE", Locale.getDefault()).format(new Date(c.getTimeInMillis()))
            + (h < 5 ? " night" : h < 12 ? " morning" : h < 17 ? " afternoon" : h < 22 ? " evening" : " night");
    }

    /** Another page lies over this one: a record nobody sees need not turn. */
    void covered() { cover.turn(false); }

    @Override void refresh() {
        String d = dayPart(Calendar.getInstance());
        if (!d.equalsIgnoreCase(String.valueOf(day.getText()))) day.setText(d);
        PlayerService p = player();
        boolean ready = p != null && p.loaded(), songs = !tracks().isEmpty(), any = songs || p != null && song() != null; // a file from another app plays without any
        shuffle.setVisibility(songs ? VISIBLE : GONE);
        hero.setVisibility(any ? VISIBLE : GONE);
        headphones();
        showNotice(!ready || songs ? "" : Library.allowed(a) ? "none" : "ask");
        above(noticeHolder, Ui.dp(any ? 28 : 120));
        if (!songs) { extra.removeAllViews(); shown = ""; }
        if (!any) return;
        if (songs) {
            int all = tracks().size(), in = a.store.apart.mix(library(), tracks()).size();
            String n = Groups.count(in, "song") + (in == all ? "" : ", " + Groups.number(all - in) + " left out");
            shuffleCount.setText(n);
            shuffleBelow.setText(n);
            boolean fits = Ui.wants(shuffleName) + Ui.wants(shuffleCount) + Ui.dp(122) < getResources().getDisplayMetrics().widthPixels;
            shuffleCount.setVisibility(fits ? VISIBLE : GONE);
            shuffleBelow.setVisibility(fits ? GONE : VISIBLE);
        }
        Track t = song();
        String trouble = p.problem();
        kicker.setText(trouble != null ? "Stopped" : p.playing() ? "Playing" : t == null ? "Ready" : "Paused");
        kicker.setTextColor(trouble != null ? Ui.LOW : Ui.MINT_SOFT);
        song.setText(t == null ? "Pick a song" : t.title);
        artist.setText(trouble != null ? trouble : t == null ? "Or just press play" : t.artist);
        cover.show(t == null ? library().newest().get(0) : t);
        card.setContentDescription(t == null ? "Nothing is playing" : t.title + ", " + t.artist + ". Open the player");
        length.setText(t == null ? "0:00" : Groups.time(p.stoppedAt() == t ? t.durationMs : p.lengthMs()));
        controls.refresh();
        cover.turn(p.playing() && a.front() == this);
        tick();
        if (songs) shelves();
    }

    /** The song that plays; while the songs are still being read, the one Octave stopped at. */
    private Track song() {
        PlayerService p = player();
        return p == null ? null : p.stoppedAt() != null ? p.stoppedAt() : p.current();
    }

    @Override void tick() {
        Track t = song();
        boolean last = t != null && t == player().stoppedAt();
        long ms = t == null ? 0 : last ? player().stoppedMs() : player().positionMs();
        long all = t == null ? 0 : last ? t.durationMs : player().lengthMs();
        bar.setValue(all <= 0 ? 0 : (float) ms / all);
        Ui.setTextSteady(at, Groups.time(ms));
    }

    private void showNotice(String which) {
        if (which.equals(noticed)) return;
        noticed = which;
        noticeHolder.removeAllViews();
        noticeHolder.setVisibility(which.isEmpty() ? GONE : VISIBLE);
        if (which.isEmpty()) return;
        LinearLayout n;
        if (which.equals("ask")) {
            n = notice(a, "Let Octave see your music", "It plays the music files on this phone, and they never leave it. It goes online only to look for artwork, details and lyrics.",
                "Allow", new Runnable() { @Override public void run() { a.askForMusic(); } }, null);
        } else {
            n = notice(a, "No music here yet", "Copy some music files to this phone, into the Music folder for example. They show up here by themselves.", null, null, null);
        }
        n.setBackground(Frost.glass(n, body, art, false));
        ((TextView) n.getChildAt(1)).setTextColor(Ui.TEXT_FROST);
        noticeHolder.addView(n);
    }

    /** Rebuilt only when the albums on it change, so it keeps its place while a song plays. */
    private void shelves() {
        List<Groups.Group> albums = a.albums();
        List<Groups.Group> recent = Groups.albumsOf(library().find(player().store.played(false)), albums, 12);
        List<Groups.Group> added = Groups.albumsOf(library().newest(), albums, 12);
        StringBuilder key = new StringBuilder();
        for (Groups.Group g : recent) key.append(g.id).append(',');
        key.append('|');
        for (Groups.Group g : added) key.append(g.id).append(',').append(g.tracks.size());
        if (key.toString().equals(shown)) return;
        shown = key.toString();
        shelf(recent, added);
    }

    /** The newest music is on the shelf in place of what was played lately. */
    private boolean newest;

    /** One row of albums under two names: a tap on the other name puts its albums there. */
    private void shelf(final List<Groups.Group> recent, final List<Groups.Group> added) {
        extra.removeAllViews();
        LinearLayout names = new LinearLayout(a);
        int wide = 0;
        for (int i = recent.isEmpty() ? 1 : 0; i < 2; i++) {
            final boolean mine = i == 1, on = recent.isEmpty() || mine == newest;
            TextView t = Ui.fit(Ui.kicker(a, mine ? "Recently added" : "Recently played", false));
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setMinHeight(Ui.dp(44));
            if (names.getChildCount() > 0) t.setPadding(Ui.dp(22), 0, 0, 0);
            wide += Ui.wants(t) + t.getText().length() * 3;
            if (wide > getResources().getDisplayMetrics().widthPixels - Ui.dp(40)) { names.setOrientation(LinearLayout.VERTICAL); t.setPadding(0, 0, 0, 0); } // large letters
            t.setSelected(on);
            t.setTextColor(on ? Ui.MINT_SOFT : Ui.TEXT_ART);
            t.setAlpha(on ? 1f : 0.65f);
            if (!on) tap(t, new Runnable() { @Override public void run() {
                newest = mine;
                shelf(recent, added);
                ((LinearLayout) extra.getChildAt(0)).getChildAt(mine ? 1 : 0).performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS.getId(), null);
            } }); else t.setAccessibilityHeading(true);
            names.addView(t, new LinearLayout.LayoutParams(-2, -2));
        }
        extra.addView(names, under(14));
        List<Groups.Group> groups = recent.isEmpty() || newest ? added : recent;
        HorizontalScrollView sideways = new HorizontalScrollView(a);
        sideways.setHorizontalScrollBarEnabled(false);
        sideways.setOverScrollMode(OVER_SCROLL_NEVER);
        sideways.setClipToPadding(false);
        sideways.setPadding(Ui.dp(20), 0, Ui.dp(20), 0);
        LinearLayout row = new LinearLayout(a);
        for (final Groups.Group g : groups) {
            LinearLayout one = column(a);
            Covers.CoverView c = new Covers.CoverView(a, false, 12);
            c.show(g.tracks);
            one.addView(c, new LinearLayout.LayoutParams(Ui.dp(128), Ui.dp(128)));
            one.addView(line(Ui.text(a, g.name, 15, Ui.TEXT, Ui.MED)), under(10));
            one.addView(line(Ui.text(a, g.sub, 13.5f, Ui.TEXT_ART, Ui.REG)), under(3));
            one.setContentDescription(g.name + ", " + g.sub);
            tap(one, new Runnable() { @Override public void run() { a.open(g); } });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(128), -2);
            if (row.getChildCount() > 0) p.leftMargin = Ui.dp(16);
            row.addView(one, p);
        }
        sideways.addView(row);
        LinearLayout.LayoutParams p = under(6);
        p.leftMargin = p.rightMargin = -Ui.dp(20);
        extra.addView(sideways, p);
    }

    /** What rises in when the screen opens. */
    List<View> blocks() {
        List<View> out = new ArrayList<View>();
        for (int i = 0; i < body.getChildCount(); i++) if (body.getChildAt(i).getVisibility() == VISIBLE) out.add(body.getChildAt(i));
        return out;
    }
}
