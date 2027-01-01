package com.ev.octave;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * What plays, in which order. Pure Java, tested by test/QueueTest.java.
 * Every entry has its own key, so the same song can be in the queue twice.
 */
public final class PlayQueue {
    public static final int REPEAT_OFF = 0, REPEAT_ALL = 1, REPEAT_ONE = 2;

    public static final class Item {
        public final long key, trackId;
        Item(long key, long trackId) { this.key = key; this.trackId = trackId; }
    }

    private final Random random;
    /** The order things play in. */
    private List<Item> order = new ArrayList<Item>();
    /** The order before shuffling, so turning shuffle off puts everything back. */
    private List<Item> base = new ArrayList<Item>();
    private int pos = -1;
    private long nextKey = 1;
    private boolean shuffled;
    private int repeat = REPEAT_OFF;
    /** Counts up whenever songs come, go or change places. */
    private int changes;
    /** The long part of {@link #encode}, kept until that happens. */
    private String written;
    /** What was put into the queue by hand, by {@link Item#key}. */
    private Set<Long> added = new java.util.HashSet<Long>();
    /** How many of those are still to come. */
    public int waiting() {
        int n = 0;
        if (!added.isEmpty()) for (int i = pos + 1; i < order.size(); i++) if (added.contains(order.get(i).key)) n++;
        return n;
    }

    /** The whole queue as it is, to go back to. */
    public static final class Kept {
        private final List<Item> order, base;
        private final Set<Long> added;
        private final int pos;
        private final boolean shuffled;
        Kept(PlayQueue q) { order = new ArrayList<Item>(q.order); base = new ArrayList<Item>(q.base); added = q.added; pos = q.pos; shuffled = q.shuffled; }
    }
    public Kept keep() { return new Kept(this); }
    public void back(Kept k) {
        changed();
        order = new ArrayList<Item>(k.order);
        base = new ArrayList<Item>(k.base);
        added = k.added;
        pos = k.pos;
        shuffled = k.shuffled;
    }

    private void changed() { changes++; written = null; again = null; }
    public int changes() { return changes; }

    public PlayQueue(Random random) { this.random = random; }

    public int size() { return order.size(); }
    public int position() { return pos; }
    public boolean shuffled() { return shuffled; }
    public int repeat() { return repeat; }
    public List<Item> items() { return Collections.unmodifiableList(order); }
    public Item current() { return pos < 0 ? null : order.get(pos); }
    public void setRepeat(int mode) { repeat = mode < REPEAT_OFF || mode > REPEAT_ONE ? REPEAT_OFF : mode; }

    /** Replaces the queue. start is an index into ids; -1 with shuffle on starts anywhere. */
    public void set(List<Long> ids, int start, boolean shuffle) {
        changed();
        added = new java.util.HashSet<Long>();
        base = make(ids);
        order = new ArrayList<Item>(base);
        shuffled = false;
        if (order.isEmpty()) {
            pos = -1;
            shuffled = shuffle;
            return;
        }
        if (start < 0) start = shuffle ? random.nextInt(order.size()) : 0;
        pos = Math.min(start, order.size() - 1);
        if (shuffle) setShuffled(true);
    }

    /** The current song keeps playing either way. */
    public void setShuffled(boolean on) {
        if (on == shuffled) return;
        shuffled = on;
        changed();
        Item now = current();
        if (now == null) return;
        if (on) {
            order = new ArrayList<Item>(base);
            order.remove(now);
            Collections.shuffle(order, random);
            order.add(0, now);
            pos = 0;
        } else {
            order = new ArrayList<Item>(base);
            pos = order.indexOf(now);
        }
    }

    /** Shuffled and repeating all: the order of the next time around, once the last song is reached. The song that just played isn't first. */
    private List<Item> again;
    private List<Item> again() {
        if (!shuffled || repeat == REPEAT_OFF || order.size() < 3 || pos != order.size() - 1) return null;
        if (again == null) {
            again = new ArrayList<Item>(order);
            Collections.shuffle(again, random);
            if (again.get(0) == order.get(pos)) Collections.swap(again, 0, 1 + random.nextInt(again.size() - 1));
        }
        return again;
    }

    /** Where playback goes next, or -1 at the end. auto = the song ended by itself. */
    private int nextIndex(boolean auto) {
        if (pos < 0) return -1;
        if (auto && repeat == REPEAT_ONE) return pos;
        if (pos + 1 < order.size()) return pos + 1;
        return repeat == REPEAT_OFF ? -1 : 0;
    }

    public Item peekNext(boolean auto) {
        int i = nextIndex(auto);
        return i < 0 ? null : i == 0 && again() != null ? again().get(0) : order.get(i);
    }

    /** Moves on and returns the new current entry, or null (without moving) at the end. */
    public Item advance(boolean auto) {
        int i = nextIndex(auto);
        if (i < 0) return null;
        if (i == 0 && again() != null) { List<Item> next = again(); changed(); order = next; }
        pos = i;
        return order.get(i);
    }

    /** The entry before this one, or null (without moving) at the start. */
    public Item back() {
        if (pos > 0) pos--;
        else if (pos == 0 && repeat != REPEAT_OFF) pos = order.size() - 1;
        else return null;
        return order.get(pos);
    }

    public Item jumpTo(long key) {
        int i = indexOf(order, key);
        if (i < 0) return null;
        pos = i;
        return order.get(i);
    }

    /** Puts songs right after the current one. */
    public void playNext(List<Long> ids) {
        changed();
        List<Item> more = make(ids);
        for (Item it : more) added.add(it.key);
        Item now = current();
        base.addAll(now == null ? base.size() : base.indexOf(now) + 1, more);
        order.addAll(pos + 1, more);
        if (pos < 0 && !order.isEmpty()) pos = 0;
    }

    /** These come after the current song, in place of what did. What was put into the queue by hand and is still to come stays, in front of them, and comes only once. */
    public void follow(List<Long> ids) {
        List<Item> now = new ArrayList<Item>();
        if (pos >= 0) now.add(order.get(pos));
        for (int i = pos + 1; i < order.size(); i++) if (added.contains(order.get(i).key)) now.add(order.get(i));
        changed();
        Set<Long> had = new java.util.HashSet<Long>();
        for (Item it : now) had.add(it.trackId);
        List<Long> rest = new ArrayList<Long>();
        for (Long id : ids) if (!had.contains(id)) rest.add(id);
        now.addAll(make(rest));
        base = now;
        order = new ArrayList<Item>(base);
        shuffled = false;
        pos = order.isEmpty() ? -1 : 0;
    }

    public void addLast(List<Long> ids) {
        int had = order.size();
        goOn(ids);
        for (Item it : order.subList(had, order.size())) added.add(it.key);
    }

    /** As {@link #addLast}, for songs that Octave picked: they give way like the rest when other music starts. */
    public void goOn(List<Long> ids) {
        changed();
        List<Item> more = make(ids);
        base.addAll(more);
        order.addAll(more);
        if (pos < 0 && !order.isEmpty()) pos = 0;
    }

    /** To another place. The current song goes on. */
    public void move(int from, int to) {
        if (from < 0 || to < 0 || from >= order.size() || to >= order.size() || from == to) return;
        changed();
        Item now = current();
        order.add(to, order.remove(from));
        pos = order.indexOf(now);
        if (!shuffled) base = new ArrayList<Item>(order);
    }

    /** Puts this entry right behind the other one. Returns false if one of them is gone or nothing changes. */
    public boolean moveAfter(long key, long after) {
        int from = indexOf(order, key), to = indexOf(order, after);
        if (from < 0 || to < 0 || from == to || from == to + 1) return false;
        move(from, from < to ? to : to + 1);
        return true;
    }

    /** Returns true if the current song was the one removed; the one after it is then current. */
    public boolean remove(long key) {
        int i = indexOf(order, key);
        if (i < 0) return false;
        changed();
        boolean wasCurrent = i == pos;
        base.remove(order.remove(i));
        if (i < pos || pos >= order.size()) pos--;
        return wasCurrent;
    }

    /** An entry that was taken out, and what it came after. */
    public static final class Out {
        public final Item it;
        private final long after, before;
        private Out(Item it, long after, long before) { this.it = it; this.after = after; this.before = before; }
    }

    /** Takes out one that isn't playing; null if it is, or is gone. */
    public Out take(long key) {
        int i = indexOf(order, key), b = indexOf(base, key);
        if (i < 0 || i == pos) return null;
        Out o = new Out(order.get(i), i == 0 ? 0 : order.get(i - 1).key, b <= 0 ? 0 : base.get(b - 1).key);
        remove(key);
        return o;
    }

    /** Back to its place, or right after the playing song when that place has gone by. False when other music plays by now. */
    public boolean putBack(Out o) {
        int at = o.after == 0 ? 0 : indexOf(order, o.after) + 1;
        if (pos < 0 || o.after != 0 && at == 0 || indexOf(order, o.it.key) >= 0) return false;
        changed();
        order.add(Math.max(at, pos + 1), o.it);
        if (shuffled) base.add(o.before == 0 ? 0 : Math.max(0, indexOf(base, o.before) + 1), o.it);
        else base = new ArrayList<Item>(order);
        return true;
    }

    /** Drops songs that are no longer on the phone. Returns true if the current song was one of them. */
    public boolean retain(Set<Long> known) {
        List<Item> kept = new ArrayList<Item>(order.size());
        int at = 0;
        for (int i = 0; i < order.size(); i++) if (known.contains(order.get(i).trackId)) {
            if (i < pos) at++;
            kept.add(order.get(i));
        }
        if (kept.size() == order.size()) return false;
        changed();
        boolean lost = !known.contains(current().trackId);
        List<Item> before = new ArrayList<Item>(kept.size());
        for (Item it : base) if (known.contains(it.trackId)) before.add(it);
        order = kept;
        base = before;
        pos = Math.min(at, kept.size() - 1);
        return lost;
    }

    /** Some songs have a new number. Where they are in the queue, and what plays, stays the same. */
    public void renumber(java.util.Map<Long, Long> ids) {
        if (ids.isEmpty()) return;
        java.util.HashMap<Item, Item> made = new java.util.HashMap<Item, Item>();
        for (int i = 0; i < order.size(); i++) {
            Item it = order.get(i);
            Long id = ids.get(it.trackId);
            if (id != null) { Item n = new Item(it.key, id); made.put(it, n); order.set(i, n); }
        }
        if (made.isEmpty()) return;
        for (int i = 0; i < base.size(); i++) { Item n = made.get(base.get(i)); if (n != null) base.set(i, n); }
        changed();
    }

    /** repeat;shuffled;pos;play order as track ids;for each of those, its place before shuffling */
    public String encode() {
        if (written == null) written = write();
        return repeat + ";" + (shuffled ? 1 : 0) + ";" + pos + ";" + written;
    }

    /** Tells this list of songs from any other. */
    public int mark() { encode(); return written.hashCode(); }

    /** Goes to this place, if there is one. */
    public void place(int i) { if (i >= 0 && i < order.size()) pos = i; }

    private String write() {
        StringBuilder ids = new StringBuilder(), places = new StringBuilder();
        java.util.HashMap<Item, Integer> place = new java.util.HashMap<Item, Integer>();
        for (int i = 0; i < base.size(); i++) place.put(base.get(i), i);
        for (int i = 0; i < order.size(); i++) {
            if (i > 0) { ids.append(','); places.append(','); }
            ids.append(order.get(i).trackId);
            places.append(place.get(order.get(i)));
        }
        return ids + ";" + places;
    }

    /** Restores encode(). Returns false, leaving the queue empty, if the text is damaged. */
    public boolean decode(String text) {
        changed();
        order = new ArrayList<Item>();
        base = new ArrayList<Item>();
        pos = -1;
        shuffled = false;
        repeat = REPEAT_OFF;
        if (text == null) return false;
        try {
            String[] part = text.split(";", -1);
            if (part.length != 5) return false;
            List<Item> items = new ArrayList<Item>();
            if (!part[3].isEmpty()) for (String s : part[3].split(",")) items.add(new Item(nextKey++, Long.parseLong(s)));
            Item[] before = new Item[items.size()];
            if (!items.isEmpty()) {
                String[] places = part[4].split(",");
                if (places.length != before.length) return false;
                for (int i = 0; i < before.length; i++) {
                    int p = Integer.parseInt(places[i]);
                    if (before[p] != null) return false;
                    before[p] = items.get(i);
                }
            }
            int at = Integer.parseInt(part[2]);
            if (items.isEmpty() ? at != -1 : at < 0 || at >= items.size()) return false;
            setRepeat(Integer.parseInt(part[0]));
            shuffled = part[1].equals("1");
            order = items;
            Collections.addAll(base, before);
            pos = at;
            return true;
        } catch (NumberFormatException e) {
            return false;
        } catch (IndexOutOfBoundsException e) {
            return false;
        }
    }

    private List<Item> make(Collection<Long> ids) {
        List<Item> out = new ArrayList<Item>(ids.size());
        for (Long id : ids) out.add(new Item(nextKey++, id));
        return out;
    }

    private static int indexOf(List<Item> list, long key) {
        for (int i = 0; i < list.size(); i++) if (list.get(i).key == key) return i;
        return -1;
    }
}
