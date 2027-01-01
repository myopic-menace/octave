package com.ev.octave;

import java.util.*;

/** Run: javac -d /tmp/qt src/com/ev/octave/PlayQueue.java test/QueueTest.java && java -cp /tmp/qt com.ev.octave.QueueTest */
public class QueueTest {
    static int checks;
    static void eq(Object want, Object got, String what) {
        checks++;
        if (!want.equals(got)) throw new AssertionError(what + ": wanted " + want + ", got " + got);
    }
    static List<Long> l(long... a) { List<Long> o = new ArrayList<Long>(); for (long x : a) o.add(x); return o; }
    static List<Long> ids(PlayQueue q) { List<Long> o = new ArrayList<Long>(); for (PlayQueue.Item i : q.items()) o.add(i.trackId); return o; }
    static long now(PlayQueue q) { return q.current() == null ? -1 : q.current().trackId; }
    static PlayQueue q(long... a) { PlayQueue q = new PlayQueue(new Random(4)); q.set(l(a), 0, false); return q; }

    public static void main(String[] z) {
        PlayQueue q = q(1, 2, 3);
        q.advance(true); q.advance(true);
        eq(3L, now(q), "moves on"); eq(true, q.advance(true) == null, "ends"); eq(3L, now(q), "stays on the last song");
        q.setRepeat(PlayQueue.REPEAT_ALL); q.advance(true); eq(1L, now(q), "repeat all wraps"); q.back(); eq(3L, now(q), "back wraps");
        q.setRepeat(PlayQueue.REPEAT_ONE); q.advance(true); eq(3L, now(q), "repeat one stays"); q.advance(false); eq(1L, now(q), "pressing next leaves repeat one");
        q.setRepeat(PlayQueue.REPEAT_OFF); eq(true, q.back() == null, "nothing before the first"); eq(1L, now(q), "back does not move");

        q = q(1, 2, 3, 4, 5, 6, 7, 8); q.advance(true); q.advance(true); q.setShuffled(true);
        eq(3L, now(q), "shuffle keeps the song"); eq(0, q.position(), "and puts it first");
        eq(new TreeSet<Long>(l(1, 2, 3, 4, 5, 6, 7, 8)), new TreeSet<Long>(ids(q)), "shuffle loses nothing");
        q.playNext(l(20, 21)); eq(l(3, 20, 21), ids(q).subList(0, 3), "play next while shuffled"); q.addLast(l(30));
        q.setShuffled(false); eq(l(1, 2, 3, 20, 21, 4, 5, 6, 7, 8, 30), ids(q), "unshuffle restores the order"); eq(3L, now(q), "unshuffle keeps the song");

        q = q(5, 5, 5); long k = q.items().get(2).key; q.jumpTo(k); eq(2, q.position(), "same song three times"); q.setShuffled(true); q.setShuffled(false); eq(2, q.position(), "still the third");

        q = q(1, 2, 3, 4); q.advance(true); q.move(1, 3); eq(l(1, 3, 4, 2), ids(q), "move"); eq(2L, now(q), "move keeps the song"); q.move(0, 3); eq(2, q.position(), "position follows");
        q = q(1, 2, 3, 4); long a = q.items().get(0).key, d = q.items().get(3).key; eq(true, q.moveAfter(d, a), "behind the first"); eq(l(1, 4, 2, 3), ids(q), "up"); eq(true, q.moveAfter(d, q.items().get(3).key), "down again"); eq(l(1, 2, 3, 4), ids(q), "down");
        eq(false, q.moveAfter(d, q.items().get(2).key), "there already"); eq(false, q.moveAfter(d, d), "behind itself"); eq(false, q.moveAfter(d, 99), "behind one that is gone"); eq(false, q.moveAfter(99, a), "one that is gone"); eq(l(1, 2, 3, 4), ids(q), "nothing changed");
        q.setShuffled(true); q.moveAfter(q.items().get(3).key, q.items().get(0).key); q.setShuffled(false); eq(l(1, 2, 3, 4), ids(q), "the order under the shuffle stays");
        q = q(1, 2, 3); q.advance(true); eq(false, q.remove(q.items().get(0).key), "remove earlier"); eq(2L, now(q), "keeps the song");
        eq(true, q.remove(q.current().key), "remove current"); eq(3L, now(q), "next one takes over"); eq(true, q.remove(q.current().key), "remove last"); eq(-1, q.position(), "empty");
        q = q(1, 2, 3); q.jumpTo(q.items().get(2).key); q.remove(q.current().key); eq(2L, now(q), "removing the current last song falls back");
        q = q(1, 2, 3, 4); q.advance(true); eq(true, q.retain(new HashSet<Long>(l(1, 4))), "lost the current song"); eq(4L, now(q), "goes to the next that is left"); eq(l(1, 4), ids(q), "retain");
        q = new PlayQueue(new Random(1)); q.playNext(l(9)); eq(9L, now(q), "play next into an empty queue"); q.set(l(), 0, true); eq(true, q.current() == null, "empty set"); eq(true, q.peekNext(true) == null, "empty peek");

        // Shuffled and repeated: another order each time, never the same song twice in a row, and all of them
        int other = 0;
        for (int n = 0; n < 300; n++) {
            q = new PlayQueue(new Random(n)); q.set(l(1, 2, 3, 4, 5, 6, 7), 0, true); q.setRepeat(PlayQueue.REPEAT_ALL); List<Long> was = ids(q); for (int i = 0; i < 6; i++) q.advance(true);
            long last = now(q); PlayQueue.Item p = q.peekNext(true); eq(true, p == q.peekNext(false), "asked twice"); eq(true, p == q.advance(true), "what was lined up comes"); eq(false, last == now(q), "not the same song again"); eq(0, q.position(), "at the start");
            eq(new TreeSet<Long>(was), new TreeSet<Long>(ids(q)), "all of them"); if (!was.equals(ids(q))) other++; PlayQueue b = new PlayQueue(new Random(1)); eq(true, b.decode(q.encode()), "saved"); eq(ids(q), ids(b), "as it is now"); q.setShuffled(false); eq(l(1, 2, 3, 4, 5, 6, 7), ids(q), "and back in order");
        }
        eq(true, other > 290, "another order");
        q = q(1, 2, 3); q.setRepeat(PlayQueue.REPEAT_ALL); q.advance(true); q.advance(true); q.advance(true); eq(l(1, 2, 3), ids(q), "without shuffle the order stays");

        // What a restart brings back, after any mix of changes
        Random r = new Random(7);
        for (int n = 0; n < 3000; n++) {
            q = new PlayQueue(r); List<Long> some = new ArrayList<Long>(); for (int i = r.nextInt(9); i > 0; i--) some.add((long) r.nextInt(6));
            q.set(some, -1, r.nextBoolean()); q.setRepeat(r.nextInt(3));
            for (int i = 0; i < 8; i++) switch (r.nextInt(7)) {
                case 0: q.setShuffled(r.nextBoolean()); break;
                case 1: q.playNext(l(r.nextInt(6))); break;
                case 2: q.addLast(l(r.nextInt(6))); break;
                case 3: if (q.size() > 0) q.remove(q.items().get(r.nextInt(q.size())).key); break;
                case 4: if (q.size() > 0) q.move(r.nextInt(q.size()), r.nextInt(q.size())); break;
                case 5: PlayQueue.Item p = q.peekNext(true); eq(true, p == q.advance(true), "peek tells the truth"); break;
                default: q.back();
            }
            eq(q.size() == 0, q.position() < 0, "a queue with songs has a current one");
            PlayQueue b = new PlayQueue(r); eq(true, b.decode(q.encode()), "decodes"); eq(q.encode(), b.encode(), "same after a restart");
            q.setShuffled(false); b.setShuffled(false); eq(ids(q), ids(b), "same order under the shuffle"); eq(q.position(), b.position(), "same place");
        }
        for (int turn = 0; turn < 500; turn++) { // songs gone from the phone: all at once is the same as one by one
            List<Long> some = new ArrayList<Long>(); for (int i = r.nextInt(12); i >= 0; i--) some.add((long) r.nextInt(8));
            PlayQueue one = new PlayQueue(new Random(turn)), all = new PlayQueue(new Random(turn)); int at = r.nextInt(some.size()); boolean mix = r.nextBoolean();
            one.set(some, at, mix); all.set(some, at, mix);
            for (int i = r.nextInt(5); i > 0; i--) { one.advance(false); all.advance(false); }
            Set<Long> known = new HashSet<Long>(); for (long i = 0; i < 8; i++) if (r.nextBoolean()) known.add(i);
            boolean lost = false; for (PlayQueue.Item it : new ArrayList<PlayQueue.Item>(one.items())) if (!known.contains(it.trackId)) lost |= one.remove(it.key);
            eq(lost, all.retain(known), "the current one was among them"); eq(one.encode(), all.encode(), "the rest");
        }
        PlayQueue hand = new PlayQueue(r); hand.set(Arrays.asList(1L, 2L, 3L), 0, false); eq(0, hand.waiting(), "nothing by hand"); hand.playNext(Arrays.asList(8L)); hand.addLast(Arrays.asList(9L)); eq(2, hand.waiting(), "two by hand");
        PlayQueue.Kept kept = hand.keep(); String was = hand.encode(); hand.set(Arrays.asList(5L, 6L), 1, true); eq(0, hand.waiting(), "a new queue"); hand.back(kept); eq(was, hand.encode(), "all as before"); eq(2, hand.waiting(), "by hand still"); hand.advance(false); eq(1, hand.waiting(), "one is on now");
        PlayQueue on = new PlayQueue(r); on.set(Arrays.asList(1L, 2L, 3L, 4L), 1, false); on.playNext(Arrays.asList(8L)); on.addLast(Arrays.asList(9L)); long key = on.current().key;
        on.follow(Arrays.asList(5L, 9L, 2L, 6L)); eq(Arrays.asList(2L, 8L, 9L, 5L, 6L), ids(on), "other songs follow"); eq(key, on.current().key, "the song goes on"); eq(2, on.waiting(), "by hand stays"); on.goOn(Arrays.asList(7L)); eq(2, on.waiting(), "picked by Octave"); eq(6, on.size(), "at the end");
        on.follow(new ArrayList<Long>()); eq(Arrays.asList(2L, 8L, 9L), ids(on), "nothing follows"); PlayQueue none = new PlayQueue(r); none.follow(Arrays.asList(5L)); eq(5L, none.current().trackId, "into an empty queue");
        List<Long> many = new ArrayList<Long>(); for (long i = 0; i < 60000; i++) many.add(i);
        PlayQueue big = new PlayQueue(r); big.set(many, 30000, true); long t = System.nanoTime();
        big.retain(new HashSet<Long>(many.subList(0, 100))); eq(100, big.size(), "a memory card taken out"); eq(true, System.nanoTime() - t < 1000000000L, "at once");
        for (String bad : new String[]{null, "", "x", "0;0;5;1,2;0,1", "0;0;0;1,2;0,0", "0;0;0;1,2;0", "0;0;0;1,b;0,1", "0;0;0;1,2;0,7", "0;0;-1;1;0"}) {
            PlayQueue b = new PlayQueue(r); eq(false, b.decode(bad), "damaged: " + bad); eq(0, b.size(), "left empty");
        }
        for (int turn = 0; turn < 3000; turn++) { // swiped out of the queue, and back again
            List<Long> some = new ArrayList<Long>(); for (int i = 1 + r.nextInt(8); i > 0; i--) some.add((long) r.nextInt(6));
            PlayQueue s = new PlayQueue(r); s.set(some, -1, r.nextBoolean()); for (int i = r.nextInt(3); i > 0; i--) s.advance(false);
            String before = s.encode(); int at = r.nextInt(s.size()); PlayQueue.Out o = s.take(s.items().get(at).key);
            if (at == s.position() && o == null) { eq(before, s.encode(), "the playing song stays"); continue; }
            eq(some.size() - 1, s.size(), "one less"); long plays = s.current().key;
            if (at < s.position() + 1) { eq(true, s.putBack(o), "back"); eq(plays, s.current().key, "the song goes on"); eq(some.size(), s.size(), "all there"); continue; }
            eq(true, s.putBack(o), "back"); eq(before, s.encode(), "as it was"); eq(false, s.putBack(o), "only once");
        }
        PlayQueue gone = new PlayQueue(r); gone.set(Arrays.asList(1L, 2L, 3L, 4L), 0, false); PlayQueue.Out out = gone.take(gone.items().get(1).key); gone.advance(false); gone.advance(false); eq(true, gone.putBack(out), "its place has gone by"); eq(Arrays.asList(1L, 3L, 4L, 2L), ids(gone), "comes next");
        out = gone.take(gone.items().get(3).key); gone.set(Arrays.asList(5L, 6L), 0, false); eq(false, gone.putBack(out), "other music by now"); eq(2, gone.size(), "left alone");
        System.out.println("QueueTest: " + checks + " checks passed");
    }
}
