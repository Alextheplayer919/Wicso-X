package com.tappaint;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RegionTest {

    @Test
    public void dragIsNormalisedRegardlessOfDirection() {
        Region region = Region.fromDrag(500, 400, 100, 50);
        assertEquals(100, region.left);
        assertEquals(50, region.top);
        assertEquals(500, region.right);
        assertEquals(400, region.bottom);
    }

    @Test
    public void containsCountsTheEdges() {
        Region region = new Region(10, 20, 110, 220);
        assertTrue(region.contains(10, 20));
        assertTrue(region.contains(110, 220));
        assertTrue(region.contains(60, 120));
        assertFalse(region.contains(9, 120));
        assertFalse(region.contains(60, 221));
    }

    @Test
    public void tinyBoxesAreNotUsable() {
        assertFalse(new Region(0, 0, 10, 400).isUsable());
        assertTrue(new Region(0, 0, 40, 40).isUsable());
    }

    @Test
    public void serialisationRoundTrips() {
        Region region = new Region(12, 34, 560, 780);
        assertEquals(region, Region.parse(region.serialize()));
    }

    @Test
    public void brokenSerialisationIsRejected() {
        assertNull(Region.parse(null));
        assertNull(Region.parse("1,2,3"));
        assertNull(Region.parse("a,b,c,d"));
    }

    @Test
    public void clampingKeepsTheBoxOnScreen() {
        Region clamped = new Region(-50, -50, 5000, 5000).clampTo(1000, 800);
        assertEquals(0, clamped.left);
        assertEquals(0, clamped.top);
        assertEquals(999, clamped.right);
        assertEquals(799, clamped.bottom);
    }

    @Test
    public void widthAndHeightAreReadable() {
        Region region = new Region(10, 10, 210, 110);
        assertEquals(200, region.width());
        assertEquals(100, region.height());
        assertEquals(110, region.centerX());
        assertEquals(60, region.centerY());
    }
}
