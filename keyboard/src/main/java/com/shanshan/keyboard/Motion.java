package com.shanshan.keyboard;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * What moves on the keyboard, by the time of each picture. Everything reacts at once and only takes its time to settle, so that
 * typing never waits for it.
 */
final class Motion {
    private static final int LET_GO_MS = 220, WORD_MS = 140, PAGE_MS = 200, TAKEN_MS = 420, SPRING_MS = 480;
    /** How soon the spring under the keys calms down, and how fast it swings. */
    private static final double CALM = 6, SWING = 11;
    /** A key follows a finger less the farther it goes, up to this share of its height. */
    private static final float FARTHEST = .5f;
    /** How far it goes along when a swipe that way means nothing. */
    private static final float WRONG_WAY = .3f;
    /** How long a chosen word or symbol can be read before it fades, as a share of its way. */
    private static final float READABLE = .4f;

    /** A suggestion or symbol that was chosen and is on its way to the text. */
    static final class Taken {
        final String label;
        /** Where its middle was. */
        final float x, y;
        final boolean isWord;
        private final long since;

        private Taken(String label, boolean isWord, float x, float y, long since) {
            this.label = label;
            this.isWord = isWord;
            this.x = x;
            this.y = y;
            this.since = since;
        }
    }

    private static final class Press {
        final long since;
        /** When the key was let go, or HELD. */
        long end = HELD;

        Press(long since) {
            this.since = since;
        }
    }

    /** A key that a finger pulls, or that goes back to its place. */
    private static final class Pull {
        /** How far the key is from its place, as a share of its height. Down is positive. */
        float way;
        /** How far the swipe is, from 0 to 1. */
        float swipe;
        /** The finger is far enough. */
        boolean enough;
        long enoughSince = NEVER, end = HELD;
    }

    private static final long HELD = Long.MAX_VALUE, NEVER = Long.MIN_VALUE / 2;

    private final boolean on;
    private final Map<Key, Press> presses = new HashMap<>();
    private final Map<Key, Pull> pulls = new HashMap<>();
    private final String[] words;
    private final long[] wordsSince;
    private long pageSince = NEVER;
    private Taken taken;

    /**
     * @param on    false if the system's animations are off
     * @param words at how many places there can be suggestions
     */
    Motion(boolean on, int words) {
        this.on = on;
        this.words = new String[words];
        wordsSince = new long[words];
    }

    /** How much of a key is still lit, from 1 while it is held to 0. */
    float lit(Key key, boolean active, long now) {
        Press press = presses.get(key);
        if (active) {
            if (press == null || press.end != HELD) {
                presses.put(key, new Press(now));
            }
            return 1;
        }
        if (press != null && press.end == HELD) {
            press.end = now;
        }
        return press == null ? 0 : 1 - eased(press.end, LET_GO_MS, now);
    }

    /** How much larger a key is, from 0 to 1 and a little beyond both. Call {@link #lit} first. */
    float grown(Key key, long now) {
        Press press = presses.get(key);
        if (press == null) {
            return 0;
        }
        // Half of it at once, so that a quick tap can be seen, too
        return press.end == HELD ? .5f + .5f * sprung(press.since, now) : 1 - sprung(press.end, now);
    }

    /**
     * A finger that is on a key moved.
     *
     * @param way    how far from where it landed, as a share of the key's height. Down is positive.
     * @param up     whether the swipe goes up
     * @param swipe  how far the swipe is, from 0 to 1
     * @param enough whether it is far enough
     */
    void pull(Key key, float way, boolean up, float swipe, boolean enough, long now) {
        Pull pull = pulls.get(key);
        if (pull == null || pull.end != HELD) {
            pull = new Pull();
            pulls.put(key, pull);
        }
        float far = FARTHEST * (float) (1 - Math.exp(-Math.abs(way) / FARTHEST));
        pull.way = !on ? 0 : Math.signum(way) * far * (way < 0 == up ? 1 : WRONG_WAY);
        pull.swipe = swipe;
        if (pull.enough != enough) {
            pull.enough = enough;
            pull.enoughSince = now;
        }
    }

    /** The finger is gone, or can't swipe anymore. */
    void endPull(Key key, long now) {
        Pull pull = pulls.get(key);
        if (pull != null && pull.end == HELD) {
            pull.end = now;
        }
    }

    /** What the key shows is something else now, so it doesn't have to go back. */
    void forgetSwipe(Key key) {
        Pull pull = pulls.get(key);
        if (pull != null) {
            pull.swipe = 0;
            pull.enough = false;
        }
    }

    /** How far a key is from its place, as a share of its height. It swings back when it's let go. */
    float way(Key key, long now) {
        Pull pull = pulls.get(key);
        return pull == null ? 0 : pull.way * left(pull, now);
    }

    /** How far the swipe on a key is, from 0 to 1 and a little below 0 on the way back. */
    float swipe(Key key, long now) {
        Pull pull = pulls.get(key);
        return pull == null ? 0 : pull.swipe * left(pull, now);
    }

    /** From 0 to 1 and a little beyond when a swipe gets far enough. */
    float enough(Key key, long now) {
        Pull pull = pulls.get(key);
        if (pull == null || pull.enoughSince == NEVER) {
            return 0;
        }
        float sprung = sprung(pull.enoughSince, now);
        return (pull.enough ? sprung : 1 - sprung) * Math.max(0, left(pull, now));
    }

    private float left(Pull pull, long now) {
        return pull.end == HELD ? 1 : 1 - sprung(pull.end, now);
    }

    /** How far a suggestion has come in, from 0 to 1. It starts when another one takes the place. */
    float word(int place, String label, long now) {
        if (!label.equals(words[place])) {
            words[place] = label;
            wordsSince[place] = now;
        }
        return eased(wordsSince[place], WORD_MS, now);
    }

    /** There is no suggestion at this place. */
    void noWord(int place) {
        words[place] = null;
    }

    void take(String label, boolean isWord, float x, float y, long now) {
        taken = new Taken(label, isWord, x, y, now);
    }

    /** The suggestion or symbol that was chosen a moment ago, or null. */
    Taken taken(long now) {
        if (taken != null && progress(taken.since, TAKEN_MS, now) == 1) {
            taken = null;
        }
        return taken;
    }

    float wayOf(Taken taken, long now) {
        return eased(taken.since, TAKEN_MS, now);
    }

    float opacityOf(Taken taken, long now) {
        return 1 - Math.max(0, progress(taken.since, TAKEN_MS, now) - READABLE) / (1 - READABLE);
    }

    void turnPage(long now) {
        pageSince = now;
    }

    /** How far the letters or symbols have come in, from 0 to 1. */
    float page(long now) {
        return eased(pageSince, PAGE_MS, now);
    }

    /** Whether the next picture will be different. */
    boolean isMoving(long now) {
        if (!on) {
            return false;
        }
        boolean moving = now - pageSince < PAGE_MS || taken(now) != null;
        for (Iterator<Press> all = presses.values().iterator(); all.hasNext(); ) {
            Press press = all.next();
            if (press.end != HELD && now - press.end >= SPRING_MS) {
                all.remove();
            } else {
                moving |= press.end != HELD || now - press.since < SPRING_MS;
            }
        }
        for (Iterator<Pull> all = pulls.values().iterator(); all.hasNext(); ) {
            Pull pull = all.next();
            if (pull.end != HELD && now - pull.end >= SPRING_MS) {
                all.remove();
            } else {
                moving |= pull.end != HELD || now - pull.enoughSince < SPRING_MS;
            }
        }
        for (int i = 0; i < words.length; i++) {
            moving |= words[i] != null && now - wordsSince[i] < WORD_MS;
        }
        return moving;
    }

    private float progress(long since, int length, long now) {
        return on ? Math.max(0, Math.min(1, (now - since) / (float) length)) : 1;
    }

    /** From 0 to 1, a little too far, and back, like on a spring. */
    private float sprung(long since, long now) {
        float time = progress(since, SPRING_MS, now);
        return time == 1 ? 1 : (float) (1 - Math.exp(-CALM * time) * (Math.cos(SWING * time) + CALM / SWING * Math.sin(SWING * time)));
    }

    /** Fast at first. */
    private float eased(long since, int length, long now) {
        float left = 1 - progress(since, length, now);
        return 1 - left * left * left;
    }
}
