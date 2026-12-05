package com.tappaint;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RegionMathTest {

    private static final int IMAGE_W = 2000;
    private static final int IMAGE_H = 1000;

    @Test
    public void cornersOfTheImageMapToCornersOfTheBox() {
        Region box = new Region(100, 200, 600, 400);
        assertArrayEquals(new int[]{100, 200},
                RegionMath.imageToScreen(0, 0, IMAGE_W, IMAGE_H, box));
        assertArrayEquals(new int[]{600, 400},
                RegionMath.imageToScreen(IMAGE_W - 1, IMAGE_H - 1, IMAGE_W, IMAGE_H, box));
    }

    @Test
    public void centreOfTheImageMapsToTheMiddleOfTheBox() {
        Region box = new Region(0, 0, 1000, 500);
        int[] mid = RegionMath.imageToScreen(999, 499, IMAGE_W, IMAGE_H, box);
        assertNotNull(mid);
        assertEquals(500, mid[0], 1);
        assertEquals(250, mid[1], 1);
    }

    @Test
    public void aKnownPointScalesPredictably() {
        // 25% across a 2000 px image, 40% down a 1000 px image.
        Region box = new Region(100, 100, 900, 500);
        int[] point = RegionMath.imageToScreen(500, 400, IMAGE_W, IMAGE_H, box);
        assertArrayEquals(new int[]{300, 260}, point);
    }

    @Test
    public void tapsOutsideTheImageAreSkipped() {
        Region box = new Region(0, 0, 800, 400);
        assertNull(RegionMath.imageToScreen(2000, 10, IMAGE_W, IMAGE_H, box));
        assertNull(RegionMath.imageToScreen(10, 1000, IMAGE_W, IMAGE_H, box));
        assertNull(RegionMath.imageToScreen(-1, 10, IMAGE_W, IMAGE_H, box));
    }

    @Test
    public void missingBoxOrImageSkipsTheTap() {
        assertNull(RegionMath.imageToScreen(1, 1, IMAGE_W, IMAGE_H, null));
        assertNull(RegionMath.imageToScreen(1, 1, 0, 0, new Region(0, 0, 10, 10)));
    }

    @Test
    public void dragLocksToTheImageRatioWhicheverAxisIsLonger() {
        Region wide = RegionMath.fitDrag(100, 100, 500, 130, 2f, 1080, 2000);
        assertEquals(400, wide.width(), 1);
        assertEquals(200, wide.height(), 1);

        Region tall = RegionMath.fitDrag(100, 100, 140, 400, 2f, 1080, 2000);
        assertEquals(600, tall.width(), 1);
        assertEquals(300, tall.height(), 1);
    }

    @Test
    public void dragCanRunUpAndLeft() {
        Region box = RegionMath.fitDrag(500, 500, 300, 400, 2f, 1080, 2000);
        assertTrue(box.left < 500);
        assertTrue(box.top < 500);
        assertEquals(2f, (float) box.width() / box.height(), 0.01f);
    }

    @Test
    public void boxIsKeptOnScreenWithoutBreakingTheRatio() {
        Region box = RegionMath.fitDrag(1000, 1900, 1400, 2000, 2f, 1080, 1920);
        assertTrue(box.left >= 0);
        assertTrue(box.top >= 0);
        assertTrue(box.right <= 1080);
        assertTrue(box.bottom <= 1920);
        assertEquals(2f, (float) box.width() / box.height(), 0.01f);
    }

    @Test
    public void fitScreenCentresTheLargestCorrectBox() {
        Region box = RegionMath.fitScreen(2000, 1000, 1080, 2400);
        assertEquals(1080, box.width(), 1);
        assertEquals(540, box.height(), 1);
        assertEquals(0, box.left, 1);
        assertTrue(box.top > 800);
    }

    @Test
    public void ratioGuardAcceptsSmallRoundingAndRejectsStretch() {
        Region good = new Region(0, 0, 1000, 500);
        Region stretched = new Region(0, 0, 1000, 800);
        assertTrue(RegionMath.matchesRatio(good, IMAGE_W, IMAGE_H, 0.05f));
        assertFalse(RegionMath.matchesRatio(stretched, IMAGE_W, IMAGE_H, 0.05f));
    }

    @Test
    public void portraitArtworkWorksToo() {
        Region box = new Region(0, 0, 500, 1000);
        int[] bottomRight = RegionMath.imageToScreen(999, 1999, 1000, 2000, box);
        assertArrayEquals(new int[]{500, 1000}, bottomRight);
    }

    // ---- strokes and curves ---------------------------------------------

    @Test
    public void aDiagonalStrokeMapsEveryDirection() {
        Region box = new Region(0, 0, 99, 99);
        java.util.List<TapScript.Point> pts = java.util.Arrays.asList(
                new TapScript.Point(0, 0), new TapScript.Point(99, 99), new TapScript.Point(0, 99));
        java.util.List<java.util.List<int[]>> path =
                RegionMath.strokeToScreenPath(pts, 100, 100, box, null);
        assertEquals(1, path.size());
        int[] first = path.get(0).get(0);
        int[] last = path.get(0).get(path.get(0).size() - 1);
        assertEquals(0, first[0]);
        assertEquals(99, last[1]);      // down-left diagonal ended at the bottom-left
    }

    @Test
    public void aClosedShapeComesBackToItsFirstPoint() {
        Region box = new Region(0, 0, 99, 99);
        TapScript.Action shape = TapScript.Action.stroke(java.util.Arrays.asList(
                new TapScript.Point(10, 10), new TapScript.Point(90, 10),
                new TapScript.Point(50, 90)), 1, false, true);
        java.util.List<int[]> path = RegionMath.strokeToScreenPath(shape, 100, 100, box, null).get(0);
        int[] first = path.get(0);
        int[] last = path.get(path.size() - 1);
        assertEquals(first[0], last[0]);
        assertEquals(first[1], last[1]);
    }

    @Test
    public void aCurvePassesThroughItsControlPoints() {
        java.util.List<TapScript.Point> pts = java.util.Arrays.asList(
                new TapScript.Point(0, 0), new TapScript.Point(100, 100),
                new TapScript.Point(200, 0), new TapScript.Point(300, 100));
        java.util.List<TapScript.Point> smooth = RegionMath.smoothPath(pts, false);
        assertTrue(smooth.size() > pts.size());
        assertEquals(pts.get(0), smooth.get(0));
        assertEquals(pts.get(pts.size() - 1), smooth.get(smooth.size() - 1));
        // The spline bulges above the straight chord between points 1 and 2.
        boolean bulges = smooth.stream().anyMatch(p -> p.y < 100 && p.x > 100 && p.x < 200);
        assertTrue(bulges);
    }

    @Test
    public void aClosedCurveJoinsUpSmoothly() {
        java.util.List<TapScript.Point> pts = java.util.Arrays.asList(
                new TapScript.Point(0, 50), new TapScript.Point(50, 0),
                new TapScript.Point(100, 50), new TapScript.Point(50, 100));
        java.util.List<TapScript.Point> smooth = RegionMath.smoothPath(pts, true);
        assertEquals(smooth.get(0), smooth.get(smooth.size() - 1));
    }

    @Test
    public void smoothingNeedsAtLeastThreePoints() {
        java.util.List<TapScript.Point> two = java.util.Arrays.asList(
                new TapScript.Point(0, 0), new TapScript.Point(10, 10));
        assertEquals(2, RegionMath.smoothPath(two, false).size());
    }

    // ---- corner resizing used by the floating overlay -------------------

    @Test
    public void onlyAHandleNearATouchCounts() {
        Region box = new Region(100, 100, 500, 300);
        assertEquals(RegionMath.CORNER_TOP_LEFT, RegionMath.cornerAt(box, 104, 96, 40));
        assertEquals(RegionMath.CORNER_BOTTOM_RIGHT, RegionMath.cornerAt(box, 498, 302, 40));
        // Middle of the box is not a handle.
        assertEquals(RegionMath.NO_CORNER, RegionMath.cornerAt(box, 300, 200, 40));
        // Far outside is not a handle either.
        assertEquals(RegionMath.NO_CORNER, RegionMath.cornerAt(box, 700, 600, 40));
    }

    @Test
    public void resizingFromACornerKeepsTheOppositeCornerFixed() {
        Region box = new Region(100, 100, 500, 300);
        Region resized = RegionMath.resizeFromCorner(
                box, RegionMath.CORNER_BOTTOM_RIGHT, 700, 400, 2f, 1080, 2000);
        assertEquals(100, resized.left);
        assertEquals(100, resized.top);
        assertEquals(2f, (float) resized.width() / resized.height(), 0.02f);
        assertTrue(resized.width() > box.width());
    }

    @Test
    public void resizingFromTheTopLeftMovesOnlyThatCorner() {
        Region box = new Region(200, 200, 600, 400);
        Region resized = RegionMath.resizeFromCorner(
                box, RegionMath.CORNER_TOP_LEFT, 100, 150, 2f, 1080, 2000);
        assertEquals(600, resized.right);
        assertEquals(400, resized.bottom);
        assertEquals(2f, (float) resized.width() / resized.height(), 0.02f);
    }

    @Test
    public void resizeIsClampedToTheScreenWithoutBreakingRatio() {
        Region box = new Region(100, 100, 500, 300);
        Region resized = RegionMath.resizeFromCorner(
                box, RegionMath.CORNER_BOTTOM_RIGHT, 5000, 5000, 2f, 1080, 1920);
        assertTrue(resized.right <= 1080);
        assertTrue(resized.bottom <= 1920);
        assertEquals(2f, (float) resized.width() / resized.height(), 0.02f);
    }

    @Test
    public void movingTheBoxKeepsItsSize() {
        Region box = new Region(100, 100, 500, 300);
        Region moved = RegionMath.translate(box, 60, 40, 1080, 2000);
        assertEquals(160, moved.left);
        assertEquals(140, moved.top);
        assertEquals(box.width(), moved.width());
        assertEquals(box.height(), moved.height());
    }

    @Test
    public void movingTheBoxStopsAtTheScreenEdge() {
        Region box = new Region(100, 100, 500, 300);
        Region moved = RegionMath.translate(box, -500, -500, 1080, 2000);
        assertEquals(0, moved.left);
        assertEquals(0, moved.top);
        assertEquals(box.width(), moved.width());
    }

    private static void assertArrayEquals(int[] expected, int[] actual) {
        assertNotNull(actual);
        assertEquals(expected[0], actual[0]);
        assertEquals(expected[1], actual[1]);
    }
}
