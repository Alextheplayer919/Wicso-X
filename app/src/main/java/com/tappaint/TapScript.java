package com.tappaint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A parsed paint script: an ordered list of groups, each holding tap points and
 * brush strokes. Every group ends with a pause so the painter can switch brush,
 * colour or tool between passes.
 *
 * <p>Everything is in the <b>image's own pixel coordinates</b>; playback maps
 * each point onto the region box.
 */
public final class TapScript {

    /**
     * Brush speed: milliseconds spent per ~6 px of path.
     *
     * <p>Painting apps sample touch input at their own rate and throw a stroke
     * away when events arrive faster than they can consume them, which is why a
     * too-fast stroke lands as a short stub. 45 ms per 6 px (~133 px/s) is the
     * safe floor: anything quicker is raised to it rather than obeyed, so a
     * script can never draw a broken line. Real brush speeds sit well under
     * this, so the floor does not slow normal drawing down.
     */
    public static final int DEFAULT_SPEED_MS_PER_STEP = 45;
    public static final int MIN_SPEED_MS_PER_STEP = 45;
    public static final int MAX_SPEED_MS_PER_STEP = 160;

    /** One point on the artwork, in image pixels. */
    public static final class Point {
        public final int x;
        public final int y;

        public Point(int x, int y) {
            this.x = x;
            this.y = y;
        }

        @Override
        public String toString() {
            return x + " " + y;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Point)) {
                return false;
            }
            Point p = (Point) other;
            return p.x == x && p.y == y;
        }

        @Override
        public int hashCode() {
            return x * 31 + y;
        }
    }

    public enum Kind {
        /** A single stationary press. */
        TAP,
        /** A press that drags through a path, drawing a continuous line. */
        STROKE
    }

    /** One instruction: a tap point or a brush stroke through 2+ points. */
    public static final class Action {
        public final Kind kind;
        public final List<Point> points;
        /** 1-based source line, for messages. */
        public final int line;
        /** True when the path should be smoothed into a curve through the points. */
        public final boolean curved;
        /** True when the path should come back to its first point. */
        public final boolean closed;

        private Action(Kind kind, List<Point> points, int line, boolean curved, boolean closed) {
            this.kind = kind;
            this.points = Collections.unmodifiableList(new ArrayList<>(points));
            this.line = line;
            this.curved = curved;
            this.closed = closed;
        }

        public static Action tap(int x, int y, int line) {
            List<Point> single = new ArrayList<>(1);
            single.add(new Point(x, y));
            return new Action(Kind.TAP, single, line, false, false);
        }

        public static Action stroke(List<Point> points, int line) {
            return stroke(points, line, false, false);
        }

        public static Action stroke(List<Point> points, int line, boolean curved, boolean closed) {
            if (points.size() < 2) {
                throw new IllegalArgumentException("A stroke needs at least two points");
            }
            return new Action(Kind.STROKE, points, line, curved, closed);
        }

        public boolean isStroke() {
            return kind == Kind.STROKE;
        }

        public Point start() {
            return points.get(0);
        }

        public Point end() {
            return points.get(points.size() - 1);
        }

        /** Straight-line length in image pixels (all segments summed). */
        public double lengthInImage() {
            double total = 0;
            for (int i = 1; i < points.size(); i++) {
                total += Math.hypot(
                        points.get(i).x - points.get(i - 1).x,
                        points.get(i).y - points.get(i - 1).y);
            }
            return total;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Action)) {
                return false;
            }
            Action a = (Action) other;
            return kind == a.kind && curved == a.curved && closed == a.closed
                    && points.equals(a.points);
        }

        @Override
        public int hashCode() {
            return (kind.hashCode() * 31 + points.hashCode()) * 31 + (curved ? 1 : 0) + (closed ? 2 : 0);
        }

        @Override
        public String toString() {
            if (kind == Kind.TAP) {
                return "tap " + start().x + " " + start().y;
            }
            StringBuilder sb = new StringBuilder(
                    closed ? (curved ? "blob" : "shape") : (curved ? "curve" : "brush"));
            for (Point p : points) {
                sb.append(' ').append(p.x).append(' ').append(p.y);
            }
            return sb.toString();
        }
    }

    /** A run of actions played back to back, then a pause. */
    public static final class Group {
        public final String label;
        /** Milliseconds per sampled step for strokes in this group. */
        public final int speedMsPerStep;
        /** Colour written in the header as "#rrggbb", or {@code null}. */
        public final String color;
        public final List<Action> actions;
        /** Line number of the group header, for error messages. */
        public final int line;

        public Group(String label, String color, List<Action> actions, int line) {
            this(label, color, actions, line, DEFAULT_SPEED_MS_PER_STEP);
        }

        public Group(String label, String color, List<Action> actions, int line,
                     int speedMsPerStep) {
            this.label = label;
            this.color = color;
            this.actions = Collections.unmodifiableList(new ArrayList<>(actions));
            this.line = line;
            this.speedMsPerStep = Numbers.clamp(speedMsPerStep,
                    MIN_SPEED_MS_PER_STEP, MAX_SPEED_MS_PER_STEP);
        }

        public int tapCount() {
            int n = 0;
            for (Action a : actions) {
                if (!a.isStroke()) {
                    n++;
                }
            }
            return n;
        }

        public int strokeCount() {
            return actions.size() - tapCount();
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

    public final List<Group> groups;
    /** Lines that could not be understood, with their 1-based line numbers. */
    public final List<String> warnings;

    public TapScript(List<Group> groups, List<String> warnings) {
        this.groups = Collections.unmodifiableList(new ArrayList<>(groups));
        this.warnings = Collections.unmodifiableList(new ArrayList<>(warnings));
    }

    public int tapCount() {
        int total = 0;
        for (Group g : groups) {
            total += g.tapCount();
        }
        return total;
    }

    public int strokeCount() {
        int total = 0;
        for (Group g : groups) {
            total += g.strokeCount();
        }
        return total;
    }

    /** Taps plus strokes — one press/drag each. */
    public int actionCount() {
        int total = 0;
        for (Group g : groups) {
            total += g.actions.size();
        }
        return total;
    }

    public int groupCount() {
        return groups.size();
    }

    public boolean isEmpty() {
        return actionCount() == 0;
    }

    /** Every action in script order, ignoring group boundaries. */
    public List<Action> allActions() {
        List<Action> out = new ArrayList<>();
        for (Group g : groups) {
            out.addAll(g.actions);
        }
        return out;
    }

    /** "4 taps, 2 strokes" for status lines. */
    public String describe() {
        if (isEmpty()) {
            return "no actions";
        }
        String taps = Numbers.plural(tapCount(), "tap", "taps");
        if (strokeCount() == 0) {
            return taps;
        }
        return taps + ", " + Numbers.plural(strokeCount(), "stroke", "strokes");
    }
}
