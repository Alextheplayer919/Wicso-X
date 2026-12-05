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
 *       two points give a straight line, more give a polyline. Any direction:
 *       diagonals, L-bends, zig-zags.</li>
 *   <li>{@code curve ...} — the same points, smoothed into a curve.</li>
 *   <li>{@code shape ...} — closes the path back to its first point (islands).</li>
 *   <li>{@code blob ...} — curved and closed (organic coastlines).</li>
 *   <li>Points are absolute by default; a {@code +x +y} offset is relative to
 *       the previous point, for stamping repeated patterns.</li>
 * </ul>
 * Group headers accept an optional {@code speed} in ms per 6 px of path.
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
        int speed = TapScript.DEFAULT_SPEED_MS_PER_STEP;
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
                        groups.add(new TapScript.Group(label, color, actions, groupLine, speed));
                    }
                    String header = body.substring("group:".length()).trim();
                    color = extractColor(header);
                    speed = extractSpeed(header);
                    label = stripColor(header);
                    if (label.isEmpty()) {
                        label = "Group " + (groups.size() + 1);
                    }
                    actions = new ArrayList<>();
                    groupLine = lineNo;
                    open = true;
                } else if (bodyLower.startsWith("pause") || bodyLower.startsWith("wait")) {
                    if (open) {
                        groups.add(new TapScript.Group(label, color, actions, groupLine, speed));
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
                        || first.equals("stroke") || first.equals("curve") || first.equals("path")
                        || first.equals("shape") || first.equals("blob")
                        || first.equals("poly") || first.equals("polygon")) {
                    keyword = first;
                    rest = head.length > 1 ? head[1].trim() : "";
                }
            }

            boolean wantsStroke = !keyword.isEmpty() && !keyword.equals("tap");
            boolean curved = keyword.equals("curve") || keyword.equals("path") || keyword.equals("blob");
            boolean closed = keyword.equals("shape") || keyword.equals("blob")
                    || keyword.equals("polygon");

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
                actions.add(TapScript.Action.stroke(points, lineNo, curved, closed));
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
            groups.add(new TapScript.Group(label, color, actions, groupLine, speed));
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
        String cleaned = line.replace(',', ' ').trim();
        if (cleaned.isEmpty()) {
            return null;
        }
        // Standalone separators are decoration: "1 1 - 2 2 -> 3 3".
        // A sign attached to a number ("+60 -20") is an offset and must survive.
        List<String> tokens = new ArrayList<>();
        for (String token : cleaned.split("\\s+")) {
            if (token.isEmpty() || token.equals("-") || token.equals("->")
                    || token.equals("\u2192") || token.equals("--")) {
                continue;
            }
            tokens.add(token);
        }
        String[] parts = tokens.toArray(new String[0]);
        if (parts.length % 2 != 0) {
            return null;
        }
        int count = parts.length / 2;
        if (count > limit) {
            return null;
        }
        List<TapScript.Point> points = new ArrayList<>(count);
        int cursorX = 0;
        int cursorY = 0;
        boolean haveCursor = false;
        for (int i = 0; i < parts.length; i += 2) {
            String sx = parts[i];
            String sy = parts[i + 1];
            boolean relative = isOffset(sx) || isOffset(sy);
            try {
                int x = Integer.parseInt(stripSign(sx));
                int y = Integer.parseInt(stripSign(sy));
                if (relative) {
                    // +dx +dy moves from the previous point (or from the origin).
                    x = (haveCursor ? cursorX : 0) + x * signOf(sx);
                    y = (haveCursor ? cursorY : 0) + y * signOf(sy);
                } else if (!haveCursor) {
                    cursorX = x;
                    cursorY = y;
                    haveCursor = true;
                }
                if (x < 0 || y < 0) {
                    return null;
                }
                cursorX = x;
                cursorY = y;
                haveCursor = true;
                points.add(new TapScript.Point(x, y));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return points;
    }

    static boolean isOffset(String token) {
        return token.length() > 1 && (token.charAt(0) == '+' || token.charAt(0) == '-')
                && Character.isDigit(token.charAt(1));
    }

    static int signOf(String token) {
        return token.startsWith("-") ? -1 : 1;
    }

    static String stripSign(String token) {
        return isOffset(token) ? token.substring(1) : token;
    }

    /** Reads an optional "speed 20" (ms per 6 px step) from a group header. */
    static int extractSpeed(String header) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?i)\\bspeed\\s*[:=]?\\s*(\\d{1,3})\\b").matcher(header);
        if (!m.find()) {
            return TapScript.DEFAULT_SPEED_MS_PER_STEP;
        }
        try {
            return Numbers.clamp(Integer.parseInt(m.group(1)),
                    TapScript.MIN_SPEED_MS_PER_STEP, TapScript.MAX_SPEED_MS_PER_STEP);
        } catch (NumberFormatException e) {
            return TapScript.DEFAULT_SPEED_MS_PER_STEP;
        }
    }

    static String extractColor(String header) {
        java.util.regex.Matcher m =
                java.util.regex.Pattern.compile("#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})").matcher(header);
        return m.find() ? "#" + m.group(1).toLowerCase(Locale.US) : null;
    }

    static String stripColor(String header) {
        return header
                .replaceAll("(?i)\\bspeed\\s*[:=]?\\s*\\d{1,3}", "")
                .replaceAll("(?i)\\bcolou?r\\s*", "")
                .replaceAll("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?", "")
                .replaceAll("\\s{2,}", " ")
                .replaceAll("^[,\\s]+|[,\\s]+$", "")
                .trim();
    }
}
