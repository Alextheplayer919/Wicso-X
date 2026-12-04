package com.tappaint;

/** Small numeric helpers shared by the region maths and the playback engine. */
public final class Numbers {

    private Numbers() {
    }

    public static int clamp(int value, int min, int max) {
        if (value < min) {
            return min;
        }
        return Math.min(value, max);
    }

    public static long clamp(long value, long min, long max) {
        if (value < min) {
            return min;
        }
        return Math.min(value, max);
    }

    /** Formats a count with a singular/plural word: 1 tap, 4 taps. */
    public static String plural(int count, String singular, String plural) {
        return count == 1 ? count + " " + singular : count + " " + plural;
    }
}
