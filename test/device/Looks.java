package com.ev.octave;

import android.graphics.*;
import android.text.Layout;
import android.view.*;
import android.widget.*;
import java.util.*;

/**
 * Looks at a screen the way a person would and names what is wrong with it: words that are cut off, broken in the middle,
 * lie over something else, sit too close to an edge or are hard to read, buttons too small for a finger, and lists whose end
 * stays behind the bars at the bottom. ScreensTest.shot calls it for every picture that any test takes.
 */
final class Looks {
    private Looks() {}
    /** What was found, once each, with the first picture that shows it. */
    static final Map<String, String> FOUND = new LinkedHashMap<String, String>();
    /** Names of songs, albums and such may be shortened with dots; the app's own words may not. */
    static final Set<String> NAMES = new HashSet<String>();

    private static final class Ink { TextView v; Rect r = new Rect(); String line; }

    static void at(MainActivity a, Bitmap shot, String name) {
        View root = Sheet.current != null ? Sheet.current.panel : a.front();
        look(a, root, shot, name);
        boolean whole = a.front() instanceof WorkPage || a.front() instanceof PlayerPage || a.front() instanceof EqualizerPage; // over the bars too
        if (Sheet.current == null) {
            View low = null;
            for (int i = 0; i < a.screen.getChildCount(); i++) { View v = a.screen.getChildAt(i); if (!whole && v.isShown() && (v instanceof MainActivity.MiniPlayer || v instanceof Picks || v instanceof Picks.Note || v instanceof NavBar)) { look(a, v, shot, name); if (low == null || top(v) < top(low)) low = v; } }
            boolean under = root.getParent() != null && low != null;
            end(root, under ? top(low) : root instanceof WorkPage && ((WorkPage) root).go.isShown() ? top(((WorkPage) root).go) : a.screen.getHeight(), name);
        } else end(root, a.getWindow().getDecorView().getHeight(), name);
    }
    static void found(String name, String what) { if (!FOUND.containsKey(what)) FOUND.put(what, name); }
    private static int top(View v) { int[] p = new int[2]; v.getLocationInWindow(p); return p[1]; }
    private static Rect box(View v) { int[] p = new int[2]; v.getLocationInWindow(p); return new Rect(p[0], p[1], p[0] + v.getWidth(), p[1] + v.getHeight()); }
    private static boolean scrolls(Object v) { return v instanceof ScrollView || v instanceof HorizontalScrollView || v instanceof AbsListView; }

    private static void look(MainActivity a, View root, Bitmap shot, String name) {
        List<View> leaves = new ArrayList<View>(); leaves(root, leaves);
        List<Ink> all = new ArrayList<Ink>();
        List<Rect> over = new ArrayList<Rect>(); floating(root, over); if (Sheet.current == null && root == a.front() && !(root instanceof WorkPage || root instanceof PlayerPage || root instanceof EqualizerPage)) for (int i = 0; i < a.screen.getChildCount(); i++) if (!(a.screen.getChildAt(i) instanceof FrameLayout)) floating(a.screen.getChildAt(i), over);
        int wide = a.getWindow().getDecorView().getWidth();
        for (View v : leaves) if (v instanceof TextView && !(v instanceof EditText) && ((TextView) v).length() > 0) for (Ink k : ink((TextView) v)) { // what is typed moves along in its field
            TextView t = (TextView) v; String said = "\"" + k.line + "\"";
            // cut off by its own box or by one around it that doesn't scroll
            Rect room = box(v); boolean moves = false, sideways = false; View card = v.getBackground() != null ? v : null;
            for (ViewParent p = v.getParent(); p instanceof View && p != root.getParent(); p = p.getParent()) {
                if (scrolls(p)) { moves = true; if (p instanceof HorizontalScrollView) sideways = true; }
                if (!moves && ((ViewGroup) p).getClipChildren()) room.intersect(box((View) p));
                if (card == null && ((View) p).getBackground() != null && p != root) card = (View) p;
            }
            if (k.r.left < room.left - 1 || k.r.right > room.right + Ui.dp(3) || k.r.top < room.top - 2 || k.r.bottom > room.bottom + 2) found(name, "cut off: " + said + " " + k.r + " in " + room);
            Rect seen = new Rect(); if (!v.getGlobalVisibleRect(seen)) continue;
            if (!sideways && (k.r.left < Ui.dp(12) || k.r.right > wide - Ui.dp(12))) found(name, "close to the side of the screen: " + said + " " + k.r);
            if (card != null && !sideways && !(card.getBackground() instanceof Playing.Card)) { Rect c = box(card); int gap = Math.min(k.r.left - c.left, c.right - k.r.right); if (gap < Ui.dp(6) && c.width() < wide) found(name, "close to the edge of its box: " + said + " " + Math.round(gap / Ui.density) + "dp"); }
            if (!k.r.intersect(seen)) continue;
            boolean behind = false; if (moves) for (Rect o : over) behind |= Rect.intersects(o, k.r);
            if (behind || moves && inside(v, LyricsView.class)) continue; // lyrics fade out at both ends
            all.add(k);
            if (t.getTextSize() < 11 * Ui.density) found(name, "tiny letters: " + said);
            if (shot != null && k.r.height() > 4 && t.getPaint().getShader() == null) {
                float c = contrast(shot, k.r, t.getCurrentTextColor() | 0xFF000000, t); if (c < 3f && faint(v) > .7f && v.isEnabled()) found(name, "hard to read: " + said + " " + Math.round(c * 10) / 10f + " " + k.r);
            }
        }
        for (View v : leaves) if (v instanceof TextView && ((TextView) v).length() > 0) words(name, (TextView) v);
        for (int i = 0; i < all.size(); i++) {
            Ink x = all.get(i);
            for (int j = i + 1; j < all.size(); j++) { Ink y = all.get(j); if (x.v != y.v) meet(name, x, y.r, "\"" + y.line + "\""); }
            for (View v : leaves) if (v != x.v && !(v instanceof TextView) && (v instanceof ImageView || v instanceof SeekBar || v instanceof Sheet.Switch || v instanceof Covers.CoverView)) {
                Rect r = box(v), seen = new Rect(); if (!v.getGlobalVisibleRect(seen) || !r.intersect(seen)) continue;
                r.left += v.getPaddingLeft(); r.right -= v.getPaddingRight(); r.top += v.getPaddingTop(); r.bottom -= v.getPaddingBottom();
                if (moves(x.v) != moves(v)) continue; // one goes on behind the other
                meet(name, x, r, v.getClass().getSimpleName() + (v.getContentDescription() == null ? "" : " " + v.getContentDescription()));
            }
        }
        buttons(root, name);
    }
    private static float faint(View v) { float f = v.getAlpha(); for (ViewParent p = v.getParent(); p instanceof View; p = p.getParent()) f *= ((View) p).getAlpha(); return f; }

    private static boolean inside(View v, Class<?> c) { for (ViewParent p = v.getParent(); p != null; p = p.getParent()) if (c.isInstance(p)) return true; return false; }
    private static void meet(String name, Ink x, Rect r, String what) {
        Rect s = new Rect(x.r); if (s.intersect(r) && s.width() > Ui.density && s.height() > Ui.density) found(name, "on top of each other: \"" + x.line + "\" and " + what);
    }

    /** The app's own words are never shortened, and no word is broken in the middle. */
    private static void words(String name, TextView t) {
        Layout l = t.getLayout(); if (l == null || t instanceof EditText) return;
        CharSequence s = t.getText();
        boolean known = false; for (String n : NAMES) if (s.toString().toLowerCase(Locale.ROOT).contains(n)) { known = true; break; }
        for (int i = 0; i < l.getLineCount(); i++) {
            if (l.getEllipsisCount(i) > 0 && !known) found(name, "shortened: \"" + s + "\"");
            int e = l.getLineEnd(i);
            if (i < l.getLineCount() - 1 && e > 0 && e < s.length() && Character.isLetterOrDigit(s.charAt(e - 1)) && Character.isLetterOrDigit(s.charAt(e)) && !known) found(name, "broken word: \"" + s + "\" after \"" + s.subSequence(l.getLineStart(i), e) + "\"");
        }
    }

    private static List<Ink> ink(TextView t) {
        List<Ink> out = new ArrayList<Ink>(); Layout l = t.getLayout(); if (l == null) return out;
        int[] at = new int[2]; t.getLocationInWindow(at);
        int x = at[0] + t.getTotalPaddingLeft() - t.getScrollX(), y = at[1] + t.getTotalPaddingTop() - t.getScrollY();
        int lines = t.getMaxLines() > 0 ? Math.min(l.getLineCount(), t.getMaxLines()) : l.getLineCount();
        for (int i = 0; i < lines; i++) {
            Ink k = new Ink(); k.v = t; k.line = l.getText().subSequence(l.getLineStart(i), l.getLineEnd(i)).toString().trim(); if (k.line.isEmpty()) continue;
            t.getPaint().getTextBounds(k.line, 0, k.line.length(), k.r);
            int top = k.r.top, bottom = k.r.bottom;
            k.r.set(x + (int) l.getLineLeft(i), y + l.getLineBaseline(i) + top, x + (int) l.getLineRight(i), y + l.getLineBaseline(i) + bottom);
            out.add(k);
        }
        return out;
    }

    /** The letters against what is just around them. */
    private static float contrast(Bitmap b, Rect r, int color, TextView t) {
        double sum = 0; int n = 0;
        for (int x = r.left - 3; x <= r.right + 3; x += 3) for (int y : new int[]{r.top - 3, r.bottom + 3}) if (x >= 0 && y >= 0 && x < b.getWidth() && y < b.getHeight()) { sum += Ui.luminance(b.getPixel(x, y)); n++; }
        if (n == 0) return 21;
        double back = sum / n, a = Color.alpha(t.getCurrentTextColor()) / 255.0, front = Ui.luminance(color) * a + back * (1 - a);
        return (float) ((Math.max(back, front) + .05) / (Math.min(back, front) + .05));
    }

    private static void leaves(View v, List<View> out) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() < .05f || v.getWidth() == 0 || v.getHeight() == 0) return;
        if (!(v instanceof ViewGroup) || v instanceof Covers.CoverView) { out.add(v); return; }
        ViewGroup g = (ViewGroup) v; int from = 0;
        for (int i = 0; i < g.getChildCount(); i++) { View c = g.getChildAt(i); if (g instanceof FrameLayout && c instanceof Page && c.getVisibility() == View.VISIBLE && c.getBackground() != null) from = i; } // a page on top of the others
        for (int i = from; i < g.getChildCount(); i++) leaves(g.getChildAt(i), out);
    }
    private static boolean moves(View v) { for (ViewParent p = v.getParent(); p instanceof View; p = p.getParent()) if (scrolls(p) && !(p instanceof HorizontalScrollView)) return true; return false; }
    /** What lies over a list on purpose; what scrolls goes on behind it. */
    private static void floating(View v, List<Rect> out) {
        if (!v.isShown() || scrolls(v)) return;
        if (v.getBackground() != null && (v.isClickable() || v instanceof MainActivity.MiniPlayer || v instanceof Picks || v instanceof Picks.Note || v instanceof NavBar)) { Rect r = box(v); r.inset(0, -Ui.dp(40)); out.add(r); }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) floating(((ViewGroup) v).getChildAt(i), out);
    }

    private static void buttons(View v, String name) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() < .05f) return;
        if (v.hasOnClickListeners() && v.isClickable() && v.getWidth() > 0 && Math.min(v.getWidth(), v.getHeight()) < 36 * Ui.density)
            found(name, "small for a finger: " + said(v) + " " + Math.round(v.getWidth() / Ui.density) + "x" + Math.round(v.getHeight() / Ui.density) + "dp");
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) buttons(((ViewGroup) v).getChildAt(i), name);
    }
    private static String said(View v) {
        if (v.getContentDescription() != null) return v.getContentDescription().toString();
        if (v instanceof TextView) return ((TextView) v).getText().toString();
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { String s = said(((ViewGroup) v).getChildAt(i)); if (!s.isEmpty()) return s; }
        return "";
    }

    /** Scrolled as far as it goes, the last words and buttons are clear of whatever lies over the bottom. */
    private static void end(View v, int limit, String name) {
        if (!v.isShown()) return;
        if (v instanceof ScrollView || v instanceof ListView) {
            ListView l = v instanceof ListView ? (ListView) v : null;
            int first = l == null ? 0 : l.getFirstVisiblePosition(), off = l == null || l.getChildCount() == 0 ? 0 : l.getChildAt(0).getTop() - l.getPaddingTop(), was = v.getScrollY();
            if (l != null) { if (l.getCount() == 0) return; l.setSelection(l.getCount() - 1); layout(l); for (int i = 0; i < 200 && l.canScrollList(1); i++) l.scrollListBy(l.getHeight() / 2); } else ((ScrollView) v).scrollTo(0, 1000000);
            List<View> leaves = new ArrayList<View>(); leaves(v, leaves);
            Ink low = null; for (View x : leaves) if (x instanceof TextView) for (Ink k : ink((TextView) x)) if (low == null || k.r.bottom > low.r.bottom) low = k;
            int[] p = new int[2]; v.getLocationInWindow(p);
            if (low != null && low.r.bottom > Math.min(limit, p[1] + v.getHeight())) found(name, "can't be scrolled into view: \"" + low.line + "\" ends at " + low.r.bottom + ", free down to " + Math.min(limit, p[1] + v.getHeight()));
            if (l != null) { l.setSelectionFromTop(first, off); layout(l); } else v.scrollTo(0, was);
            return;
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) end(((ViewGroup) v).getChildAt(i), limit, name);
    }
    private static void layout(View v) { v.measure(View.MeasureSpec.makeMeasureSpec(v.getWidth(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(v.getHeight(), View.MeasureSpec.EXACTLY)); v.layout(v.getLeft(), v.getTop(), v.getRight(), v.getBottom()); }
}
