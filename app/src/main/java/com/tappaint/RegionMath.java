package com.tappaint;

/**
 * Converts tap points between the loaded image's own pixel space and the
 * screen space of the region box the user dragged over that image.
 *
 * <p>Scripts are authored against the image ({@code tap 842 311} = 842 px
 * across, 311 px down on the artwork). Playback needs screen points, so every
 * point is mapped linearly across the box. Because the box is locked to the
 * image aspect ratio, both axes share one scale factor and the mapping stays
 * accurate.
 */
public final class RegionMath {

    private RegionMath() {
    }

    public static float ratioOf(int imageWidth, int imageHeight) {
        if (imageHeight <= 0) {
            return 1f;
        }
        return (float) imageWidth / (float) imageHeight;
    }

    /**
     * Maps an image pixel to a screen point inside {@code box}.
     *
     * @return the screen point as {@code {x, y}}, or {@code null} when the
     *         point is outside the image and must be skipped.
     */
    public static int[] imageToScreen(int imageX, int imageY, int imageWidth, int imageHeight, Region box) {
        if (box == null || imageWidth <= 0 || imageHeight <= 0) {
            return null;
        }
        if (imageX < 0 || imageY < 0 || imageX >= imageWidth || imageY >= imageHeight) {
            return null;
        }
        double fx = imageWidth == 1 ? 0d : (double) imageX / (double) (imageWidth - 1);
        double fy = imageHeight == 1 ? 0d : (double) imageY / (double) (imageHeight - 1);

        // The whole box extent is used so the first and last image pixels land
        // on the box's own edges.
        int sx = box.left + (int) Math.round(fx * Math.max(0, box.width()));
        int sy = box.top + (int) Math.round(fy * Math.max(0, box.height()));

        if (!box.contains(sx, sy)) {
            return null;
        }
        return new int[]{sx, sy};
    }

    /**
     * Turns a drag into an aspect-locked box anchored at the drag origin.
     * Whichever axis the user pulled furthest decides the size, so the box
     * always follows the pointer while keeping the image ratio.
     */
    public static Region fitDrag(int x1, int y1, int x2, int y2, float ratio,
                                 int screenWidth, int screenHeight) {
        if (ratio <= 0f) {
            ratio = 1f;
        }
        float dragW = Math.abs(x2 - x1);
        float dragH = Math.abs(y2 - y1);
        float w;
        float h;
        if (dragW / ratio >= dragH) {
            w = dragW;
            h = dragW / ratio;
        } else {
            h = dragH;
            w = dragH * ratio;
        }
        return place(x1, y1, x2 >= x1, y2 >= y1, w, h, ratio, screenWidth, screenHeight);
    }

    /** Largest aspect-correct box that fits the screen, centred. */
    public static Region fitScreen(int imageWidth, int imageHeight, int screenWidth, int screenHeight) {
        float ratio = ratioOf(imageWidth, imageHeight);
        float w = screenWidth;
        float h = w / ratio;
        if (h > screenHeight) {
            h = screenHeight;
            w = h * ratio;
        }
        int left = Math.round((screenWidth - w) / 2f);
        int top = Math.round((screenHeight - h) / 2f);
        return new Region(left, top, left + Math.round(w), top + Math.round(h));
    }

    private static Region place(int x1, int y1, boolean positiveX, boolean positiveY,
                                float w, float h, float ratio,
                                int screenWidth, int screenHeight) {
        float maxW = Math.max(1, screenWidth);
        float maxH = Math.max(1, screenHeight);

        // Shrink to fit without breaking the ratio.
        if (w > maxW) {
            w = maxW;
            h = w / ratio;
        }
        if (h > maxH) {
            h = maxH;
            w = h * ratio;
        }
        if (w < Region.MIN_SIDE) {
            w = Region.MIN_SIDE;
            h = w / ratio;
        }
        if (h < Region.MIN_SIDE) {
            h = Region.MIN_SIDE;
            w = h * ratio;
        }

        int width = Math.max(1, Math.round(w));
        int height = Math.max(1, Math.round(h));

        int left = positiveX ? x1 : x1 - width;
        int top = positiveY ? y1 : y1 - height;

        // Slide the box back inside the screen rather than clipping it,
        // because clipping one axis would break the aspect lock.
        left = Numbers.clamp(left, 0, Math.max(0, screenWidth - width));
        top = Numbers.clamp(top, 0, Math.max(0, screenHeight - height));

        return new Region(left, top, left + width, top + height);
    }

    // ---- brush strokes ---------------------------------------------------

    /** Spacing between sampled points along a stroke, in screen pixels. */
    public static final float STROKE_STEP_PX = 6f;

    /**
     * Converts an image-space polyline into the screen-space path to drag,
     * sampling every {@link #STROKE_STEP_PX} or so.
     *
     * <p>Points outside the image or under the floating pad are dropped. If the
     * gap they leave is longer than one step the stroke is split there, so a
     * brush never drags through a point it was not asked to touch.
     *
     * @return one list of screen points per continuous segment.
     */
    public static java.util.List<java.util.List<int[]>> strokeToScreenPath(
            java.util.List<TapScript.Point> points,
            int imageWidth, int imageHeight, Region box, Region blocked) {
        return strokeToScreenPath(points, false, false, imageWidth, imageHeight, box, blocked);
    }

    /** Convenience overload taking a whole action. */
    public static java.util.List<java.util.List<int[]>> strokeToScreenPath(
            TapScript.Action action,
            int imageWidth, int imageHeight, Region box, Region blocked) {
        return strokeToScreenPath(action.points, action.curved, action.closed,
                imageWidth, imageHeight, box, blocked);
    }

    /**
     * @param curved smooth the path with a Catmull-Rom spline through every point
     * @param closed append the first point again, so islands join up seamlessly
     */
    public static java.util.List<java.util.List<int[]>> strokeToScreenPath(
            java.util.List<TapScript.Point> points, boolean curved, boolean closed,
            int imageWidth, int imageHeight, Region box, Region blocked) {
        if (curved) {
            points = smoothPath(points, closed);
        } else if (closed && points != null && points.size() >= 2) {
            java.util.List<TapScript.Point> looped = new java.util.ArrayList<>(points);
            looped.add(points.get(0));
            points = looped;
        }
        java.util.List<java.util.List<int[]>> segments = new java.util.ArrayList<>();
        if (points == null || points.size() < 2) {
            return segments;
        }
        java.util.List<int[]> current = new java.util.ArrayList<>();
        for (int i = 1; i < points.size(); i++) {
            TapScript.Point from = points.get(i - 1);
            TapScript.Point to = points.get(i);
            int steps = Math.max(1,
                    (int) Math.ceil(Math.hypot(to.x - from.x, to.y - from.y) / STROKE_STEP_PX));
            for (int step = (i == 1 ? 0 : 1); step <= steps; step++) {
                double t = (double) step / (double) steps;
                int ix = (int) Math.round(from.x + (to.x - from.x) * t);
                int iy = (int) Math.round(from.y + (to.y - from.y) * t);
                int[] screen = imageToScreen(ix, iy, imageWidth, imageHeight, box);
                if (screen == null || (blocked != null && blocked.contains(screen[0], screen[1]))) {
                    if (!current.isEmpty()) {
                        if (current.size() >= 2) {
                            segments.add(current);
                        }
                        current = new java.util.ArrayList<>();
                    }
                    continue;
                }
                int[] last = current.isEmpty() ? null : current.get(current.size() - 1);
                if (last != null && last[0] == screen[0] && last[1] == screen[1]) {
                    continue;   // the same screen pixel; nothing new to draw
                }
                current.add(screen);
            }
        }
        if (current.size() >= 2) {
            segments.add(current);
        }
        return segments;
    }

    /**
     * Catmull-Rom spline through the given points: the curve passes exactly
     * through every control point, which is what makes hand-written coastline
     * coordinates land where the script says. Endpoints are duplicated so the
     * curve starts and finishes on the first and last point.
     */
    static java.util.List<TapScript.Point> smoothPath(java.util.List<TapScript.Point> points,
                                                      boolean closed) {
        if (points == null || points.size() < 3) {
            if (closed && points != null && points.size() >= 2) {
                java.util.List<TapScript.Point> looped = new java.util.ArrayList<>(points);
                looped.add(points.get(0));
                return looped;
            }
            return points;
        }
        java.util.List<TapScript.Point> src = new java.util.ArrayList<>(points);
        if (closed) {
            src.add(points.get(0));
        }
        int last = src.size() - 1;
        java.util.List<TapScript.Point> out = new java.util.ArrayList<>();
        for (int i = 0; i < last; i++) {
            TapScript.Point p0 = src.get(Math.max(0, i - 1));
            TapScript.Point p1 = src.get(i);
            TapScript.Point p2 = src.get(i + 1);
            TapScript.Point p3 = src.get(Math.min(last, i + 2));
            // Segment length decides the number of samples; ~4 px apart.
            int steps = Math.max(2, (int) Math.ceil(Math.hypot(p2.x - p1.x, p2.y - p1.y) / 4.0));
            for (int step = 0; step < steps; step++) {
                double t = (double) step / (double) steps;
                out.add(catmullRom(p0, p1, p2, p3, t));
            }
        }
        out.add(src.get(last));
        return out;
    }

    private static TapScript.Point catmullRom(TapScript.Point p0, TapScript.Point p1,
                                              TapScript.Point p2, TapScript.Point p3,
                                              double t) {
        double t2 = t * t;
        double t3 = t2 * t;
        int x = (int) Math.round(0.5 * ((2 * p1.x)
                + (-p0.x + p2.x) * t
                + (2 * p0.x - 5 * p1.x + 4 * p2.x - p3.x) * t2
                + (-p0.x + 3 * p1.x - 3 * p2.x + p3.x) * t3));
        int y = (int) Math.round(0.5 * ((2 * p1.y)
                + (-p0.y + p2.y) * t
                + (2 * p0.y - 5 * p1.y + 4 * p2.y - p3.y) * t2
                + (-p0.y + 3 * p1.y - 3 * p2.y + p3.y) * t3));
        return new TapScript.Point(Math.max(0, x), Math.max(0, y));
    }

    /** True when an image point is inside the artwork. */
    public static boolean insideImage(int x, int y, int imageWidth, int imageHeight) {
        return imageWidth > 0 && imageHeight > 0
                && x >= 0 && y >= 0 && x < imageWidth && y < imageHeight;
    }

    // ---- box editing (used by the floating overlay) ----------------------

    public static final int CORNER_TOP_LEFT = 0;
    public static final int CORNER_TOP_RIGHT = 1;
    public static final int CORNER_BOTTOM_RIGHT = 2;
    public static final int CORNER_BOTTOM_LEFT = 3;

    /** No corner is within reach of the touch. */
    public static final int NO_CORNER = -1;

    /**
     * Which corner handle is under {@code (x, y)}, or {@link #NO_CORNER}.
     * A plain tap nowhere near a handle must never change the box.
     */
    public static int cornerAt(Region box, int x, int y, float radius) {
        if (box == null) {
            return NO_CORNER;
        }
        int[] cx = {box.left, box.right, box.right, box.left};
        int[] cy = {box.top, box.top, box.bottom, box.bottom};
        int best = NO_CORNER;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            double d = Math.hypot(x - cx[i], y - cy[i]);
            if (d <= radius && d < bestDistance) {
                best = i;
                bestDistance = d;
            }
        }
        return best;
    }

    /**
     * Resizes {@code box} from one corner while the opposite corner stays put,
     * keeping the artwork ratio. The drag's dominant axis decides the size, so
     * the box follows the finger without ever being stretched.
     */
    public static Region resizeFromCorner(Region box, int corner, int dragX, int dragY,
                                          float ratio, int screenWidth, int screenHeight) {
        if (box == null) {
            return null;
        }
        if (ratio <= 0f) {
            ratio = 1f;
        }
        int ax;
        int ay;
        boolean positiveX;
        boolean positiveY;
        switch (corner) {
            case CORNER_TOP_LEFT:
                ax = box.right;
                ay = box.bottom;
                positiveX = false;
                positiveY = false;
                break;
            case CORNER_TOP_RIGHT:
                ax = box.left;
                ay = box.bottom;
                positiveX = true;
                positiveY = false;
                break;
            case CORNER_BOTTOM_RIGHT:
                ax = box.left;
                ay = box.top;
                positiveX = true;
                positiveY = true;
                break;
            case CORNER_BOTTOM_LEFT:
            default:
                ax = box.right;
                ay = box.top;
                positiveX = false;
                positiveY = true;
                break;
        }

        float dx = Math.abs(dragX - ax);
        float dy = Math.abs(dragY - ay);
        float w;
        if (dx / ratio >= dy) {
            w = dx;
        } else {
            w = dy * ratio;
        }
        float h = w / ratio;
        return place(ax, ay, positiveX, positiveY, w, h, ratio, screenWidth, screenHeight);
    }

    /** Moves the box without resizing it, kept on screen. */
    public static Region translate(Region box, int dx, int dy, int screenWidth, int screenHeight) {
        if (box == null) {
            return null;
        }
        int width = box.width();
        int height = box.height();
        int left = Numbers.clamp(box.left + dx, 0, Math.max(0, screenWidth - width));
        int top = Numbers.clamp(box.top + dy, 0, Math.max(0, screenHeight - height));
        return new Region(left, top, left + width, top + height);
    }

    /**
     * True when {@code box} is close enough to the image ratio to be trusted.
     * A pixel or two of drift from rounding is fine; a visibly stretched box
     * is not, since it would skew every tap on the stretched axis.
     */
    public static boolean matchesRatio(Region box, int imageWidth, int imageHeight, float tolerance) {
        if (box == null || box.height() <= 0 || imageHeight <= 0) {
            return false;
        }
        float boxRatio = (float) box.width() / (float) box.height();
        float imageRatio = ratioOf(imageWidth, imageHeight);
        return Math.abs(boxRatio - imageRatio) <= tolerance;
    }
}
