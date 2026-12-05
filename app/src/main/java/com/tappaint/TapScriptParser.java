package com.tappaint;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Parses the plain-text paint script format.
 *
 * <pre>
 * # group: base fill, color #c9a84c
 * tap 412 880
 * tap 530 910
 * # pause
 * # group: coast line
 * brush 300 700 480 690 600 710
 * brush 300 700 - 480 690 - 600 710
 * </pre>
 *
 * <ul>
 *   <li>{@code tap x y} — one stationary press.</li>
 *   <li>{@code brush x1 y1 x2 y2 ...} — a continuous drag through the points;
 *       two points give a straight line, more give a polyline.</li>
 * </ul>
 * Unknown lines are collected as warnings instead of failing the whole file, so
 * a stray typo never blocks a long script.
 */
public final class TapScriptParser {

    /** Upper bound on points in one stroke; keeps a pasted blob sane. */
    public static final int MAX_STROKE_POINTS = 2000;

    private TapScriptParser() {
    }

    public static TapScript parse(String text) {
        List<TapScript.Group> groups = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        if (text == null) {
            return new TapScript(groups, warnings);
        }

        String label = null;
        String color = null;
        int groupLine = 1;
        List<TapScript.Action> actions = new ArrayList<>();
        boolean open = false;

        String[] lines = text.split("\r\n|\r|\n", -1);
        for (int i = 0; i < lines.length; i++) {
            int lineNo = i + 1;
            String raw = lines[i].trim();
            if (raw.isEmpty()) {
                continue;
            }
            String lower = raw.toLowerCase(Locale.US);

            if (lower.startsWith("#") || lower.startsWith("//")) {
                String body = raw.replaceFirst("^#+\\s*", "").replaceFirst("^//\\s*", "");
                String bodyLower = body.toLowerCase(Locale.US);
                if (bodyLower.startsWith("group:")) {
                    if (open) {
                        groups.add(new TapScript.Group(label, color, actions, groupLine));
                    }
                    String header = body.substring("group:".length()).trim();
                    color = extractColor(header);
                    label = stripColor(header);
                    if (label.isEmpty()) {
                        label = "Group " + (groups.size() + 1);
                    }
                    actions = new ArrayList<>();
                    groupLine = lineNo;
                    open = true;
                } else if (bodyLower.startsWith("pause") || bodyLower.startsWith("wait")) {
                    if (open) {
                        groups.add(new TapScript.Group(label, color, actions, groupLine));
                        open = false;
                        label = null;
                        color = null;
                        actions = new ArrayList<>();
                    }
                }
                // Any other comment is a note for humans and is ignored.
                continue;
            }

            // Strip a leading keyword; a bare coordinate line is a tap.
            String keyword = "";
            String rest = raw;
            String[] head = raw.split("\\s+", 2);
            if (head.length > 0) {
                String first = head[0].toLowerCase(Locale.US);
                if (first.equals("tap") || first.equals("brush") || first.equals("line")
                        || first.equals("stroke")) {
                    keyword = first;
                    rest = head.length > 1 ? head[1].trim() : "";
                }
            }

            boolean wantsStroke = keyword.equals("brush") || keyword.equals("line")
                    || keyword.equals("stroke");

            if (wantsStroke) {
                List<TapScript.Point> points = parsePoints(rest, MAX_STROKE_POINTS);
                if (points == null) {
                    warnings.add("Line " + lineNo + ": could not read \"" + raw + "\"");
                    continue;
                }
                if (points.size() < 2) {
                    warnings.add("Line " + lineNo + ": a brush needs at least two points");
                    continue;
                }
                if (!open) {
                    label = "Group " + (groups.size() + 1);
                    color = null;
                    actions = new ArrayList<>();
                    groupLine = lineNo;
                    open = true;
                }
                actions.add(TapScript.Action.stroke(points, lineNo));
                continue;
            }

            int[] point = parsePoint(rest);
            if (point == null) {
                warnings.add("Line " + lineNo + ": could not read \"" + raw + "\"");
                continue;
            }
            if (!open) {
                label = "Group " + (groups.size() + 1);
                color = null;
                actions = new ArrayList<>();
                groupLine = lineNo;
                open = true;
            }
            actions.add(TapScript.Action.tap(point[0], point[1], lineNo));
        }

        if (open) {
            groups.add(new TapScript.Group(label, color, actions, groupLine));
        }
        return new TapScript(groups, warnings);
    }

    /** Accepts "412 880", "412, 880" and "412,880". */
    static int[] parsePoint(String line) {
        String cleaned = line.replace(',', ' ').trim();
        String[] parts = cleaned.split("\\s+");
        if (parts.length != 2) {
            return null;
        }
        try {
            int x = Integer.parseInt(parts[0]);
            int y = Integer.parseInt(parts[1]);
            if (x < 0 || y < 0) {
                return null;
            }
            return new int[]{x, y};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Reads a whitespace- or comma-separated list of points, ignoring {@code -}
     * and {@code ->} separators so pasted polylines stay readable.
     *
     * @return the points, or {@code null} when anything is not a point.
     */
    static List<TapScript.Point> parsePoints(String line, int limit) {
        String cleaned = line.replace(',', ' ').replace("->", " ").replace("-", " ").trim();
        if (cleaned.isEmpty()) {
            return null;
        }
        String[] parts = cleaned.split("\\s+");
        if (parts.length % 2 != 0) {
            return null;
        }
        int count = parts.length / 2;
        if (count > limit) {
            return null;
        }
        List<TapScript.Point> points = new ArrayList<>(count);
        for (int i = 0; i < parts.length; i += 2) {
            try {
                int x = Integer.parseInt(parts[i]);
                int y = Integer.parseInt(parts[i + 1]);
                if (x < 0 || y < 0) {
                    return null;
                }
                points.add(new TapScript.Point(x, y));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return points;
    }

    static String extractColor(String header) {
        java.util.regex.Matcher m =
                java.util.regex.Pattern.compile("#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})").matcher(header);
        return m.find() ? "#" + m.group(1).toLowerCase(Locale.US) : null;
    }

    static String stripColor(String header) {
        return header
                .replaceAll("(?i)\\bcolou?r\\s*", "")
                .replaceAll("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?", "")
                .replaceAll("\\s{2,}", " ")
                .replaceAll("^[,\\s]+|[,\\s]+$", "")
                .trim();
    }
}
