package com.tappaint;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Parses the plain-text tap script format.
 *
 * <pre>
 * # group: base fill, color #c9a84c
 * tap 412 880
 * tap 530 910
 * # pause
 * # group: coast dots
 * tap 300 700
 * </pre>
 *
 * Unknown lines are collected as warnings instead of failing the whole file,
 * so a stray typo never blocks a long script.
 */
public final class TapScriptParser {

    private TapScriptParser() {
    }

    public static TapScript parse(String text) {
        List<TapScript.Group> groups = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        if (text == null) {
            return new TapScript(groups, warnings);
        }

        String currentLabel = null;
        String currentColor = null;
        int currentLine = 1;
        List<TapScript.Tap> currentTaps = new ArrayList<>();
        boolean groupOpen = false;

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
                    if (groupOpen) {
                        groups.add(new TapScript.Group(currentLabel, currentColor, currentTaps, currentLine));
                    }
                    String header = body.substring("group:".length()).trim();
                    currentColor = extractColor(header);
                    currentLabel = stripColor(header);
                    if (currentLabel.isEmpty()) {
                        currentLabel = "Group " + (groups.size() + 1);
                    }
                    currentTaps = new ArrayList<>();
                    currentLine = lineNo;
                    groupOpen = true;
                } else if (bodyLower.startsWith("pause") || bodyLower.startsWith("wait")) {
                    if (groupOpen) {
                        groups.add(new TapScript.Group(currentLabel, currentColor, currentTaps, currentLine));
                        groupOpen = false;
                        currentLabel = null;
                        currentColor = null;
                        currentTaps = new ArrayList<>();
                    }
                }
                // Any other comment is a note for humans and is ignored.
                continue;
            }

            String normalised = lower.startsWith("tap ") || lower.equals("tap")
                    ? raw.substring(3).trim()
                    : raw;

            int[] point = parsePoint(normalised);
            if (point == null) {
                warnings.add("Line " + lineNo + ": could not read \"" + raw + "\"");
                continue;
            }
            if (!groupOpen) {
                currentLabel = "Group " + (groups.size() + 1);
                currentColor = null;
                currentTaps = new ArrayList<>();
                currentLine = lineNo;
                groupOpen = true;
            }
            currentTaps.add(new TapScript.Tap(point[0], point[1]));
        }

        if (groupOpen) {
            groups.add(new TapScript.Group(currentLabel, currentColor, currentTaps, currentLine));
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
