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
