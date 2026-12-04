package com.tappaint;

/**
 * A parsed tap script: an ordered list of groups. Every group ends with a
 * pause so the painter can switch brush, colour or tool between passes.
 */
public final class TapScript {

    /** One point to press, in screen pixels. */
    public static final class Tap {
        public final int x;
        public final int y;

        public Tap(int x, int y) {
            this.x = x;
            this.y = y;
        }

        @Override
        public String toString() {
            return "tap " + x + " " + y;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Tap)) {
                return false;
            }
            Tap t = (Tap) other;
            return t.x == x && t.y == y;
        }

        @Override
        public int hashCode() {
            return x * 31 + y;
        }
    }

    /** A run of taps played back to back, then a pause. */
    public static final class Group {
        public final String label;
        /** Colour written in the header as "#rrggbb", or {@code null}. */
        public final String color;
        public final java.util.List<Tap> taps;
        /** Line number of the group header, for error messages. */
        public final int line;

        public Group(String label, String color, java.util.List<Tap> taps, int line) {
            this.label = label;
            this.color = color;
            this.taps = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(taps));
            this.line = line;
        }

        public String headerText() {
            StringBuilder sb = new StringBuilder();
            sb.append(label == null || label.isEmpty() ? "Group" : label);
            if (color != null) {
                sb.append("  ").append(color);
            }
            return sb.toString();
        }
    }

    /** Shown in the progress line; 0 = no taps, 1 = first group. */
    public final java.util.List<Group> groups;
    /** Lines that could not be understood, with their 1-based line numbers. */
    public final java.util.List<String> warnings;

    public TapScript(java.util.List<Group> groups, java.util.List<String> warnings) {
        this.groups = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(groups));
        this.warnings = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(warnings));
    }

    public int tapCount() {
        int total = 0;
        for (Group g : groups) {
            total += g.taps.size();
        }
        return total;
    }

    public int groupCount() {
        return groups.size();
    }

    public boolean isEmpty() {
        return tapCount() == 0;
    }

    /** Flattens every tap in script order, ignoring group boundaries. */
    public java.util.List<Tap> allTaps() {
        java.util.List<Tap> out = new java.util.ArrayList<>();
        for (Group g : groups) {
            out.addAll(g.taps);
        }
        return out;
    }
}
