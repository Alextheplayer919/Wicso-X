package com.tappaint;

/**
 * A rectangle in screen pixels. The region box is stored in raw screen
 * coordinates so taps can be replayed without any window translation.
 */
public final class Region {

    public final int left;
    public final int top;
    public final int right;
    public final int bottom;

    public Region(int left, int top, int right, int bottom) {
        this.left = Math.min(left, right);
        this.top = Math.min(top, bottom);
        this.right = Math.max(left, right);
        this.bottom = Math.max(top, bottom);
    }

    /** Builds a region from a drag that may have gone in any direction. */
    public static Region fromDrag(int x1, int y1, int x2, int y2) {
        return new Region(x1, y1, x2, y2);
    }

    public int width() {
        return right - left;
    }

    public int height() {
        return bottom - top;
    }

    /**
     * A region must be at least {@link #MIN_SIDE} pixels on both axes. Anything
     * smaller is treated as a stray drag rather than a deliberate box.
     */
    public static final int MIN_SIDE = 16;

    public boolean isUsable() {
        return width() >= MIN_SIDE && height() >= MIN_SIDE;
    }

    /**
     * True when the point lies inside the box. The edges count as inside so a
     * box drawn exactly on a tap line still fires.
     */
    public boolean contains(int x, int y) {
        return x >= left && x <= right && y >= top && y <= bottom;
    }

    public int centerX() {
        return left + width() / 2;
    }

    public int centerY() {
        return top + height() / 2;
    }

    public Region clampTo(int screenWidth, int screenHeight) {
        return new Region(
                Numbers.clamp(left, 0, Math.max(0, screenWidth - 1)),
                Numbers.clamp(top, 0, Math.max(0, screenHeight - 1)),
                Numbers.clamp(right, 0, Math.max(0, screenWidth - 1)),
                Numbers.clamp(bottom, 0, Math.max(0, screenHeight - 1)));
    }

    /** Persisted as "left,top,right,bottom". */
    public String serialize() {
        return left + "," + top + "," + right + "," + bottom;
    }

    /** @return the parsed region, or {@code null} when the string is malformed. */
    public static Region parse(String raw) {
        if (raw == null) {
            return null;
        }
        String[] parts = raw.split(",");
        if (parts.length != 4) {
            return null;
        }
        try {
            return new Region(
                    Integer.parseInt(parts[0].trim()),
                    Integer.parseInt(parts[1].trim()),
                    Integer.parseInt(parts[2].trim()),
                    Integer.parseInt(parts[3].trim()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof Region)) {
            return false;
        }
        Region r = (Region) other;
        return left == r.left && top == r.top && right == r.right && bottom == r.bottom;
    }

    @Override
    public int hashCode() {
        return ((left * 31 + top) * 31 + right) * 31 + bottom;
    }

    @Override
    public String toString() {
        return "Region(" + left + ", " + top + " → " + right + ", " + bottom
                + "; " + width() + "×" + height() + ")";
    }
}
