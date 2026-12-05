package com.tappaint;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TapScriptParserTest {

    private static final String SAMPLE =
            "# group: base fill, color #c9a84c\n"
                    + "tap 412 880\n"
                    + "tap 530 910\n"
                    + "\n"
                    + "# pause\n"
                    + "\n"
                    + "# group: coast dots\n"
                    + "\n"
                    + "tap 300 700\n"
                    + "tap 304 702\n";

    @Test
    public void readsGroupsAndTaps() {
        TapScript script = TapScriptParser.parse(SAMPLE);
        assertEquals(2, script.groupCount());
        assertEquals(4, script.tapCount());
        assertEquals("base fill", script.groups.get(0).label);
        assertEquals("#c9a84c", script.groups.get(0).color);
        assertEquals(2, script.groups.get(0).actions.size());
        assertEquals("coast dots", script.groups.get(1).label);
        assertNull(script.groups.get(1).color);
        assertTrue(script.warnings.isEmpty());
    }

    @Test
    public void pauseDirectiveClosesTheCurrentGroup() {
        TapScript script = TapScriptParser.parse(
                "# group: one\ntap 1 1\n# pause\ntap 2 2\n# pause\n");
        assertEquals(2, script.groupCount());
        assertEquals(1, script.groups.get(0).actions.size());
        assertEquals(1, script.groups.get(1).actions.size());
    }

    @Test
    public void tapsBeforeAnyGroupAreCollectedIntoAnImplicitGroup() {
        TapScript script = TapScriptParser.parse("tap 5 6\ntap 7 8\n");
        assertEquals(1, script.groupCount());
        assertEquals("Group 1", script.groups.get(0).label);
        assertEquals(2, script.tapCount());
    }

    @Test
    public void acceptsCommaSeparatedPointsAndBareCoordinates() {
        TapScript script = TapScriptParser.parse("# group: a\n412, 880\n412,881\n");
        assertEquals(2, script.tapCount());
        assertEquals(TapScript.Action.tap(412, 880, 2), script.groups.get(0).actions.get(0));
    }

    @Test
    public void badLinesBecomeWarningsInsteadOfFailingTheFile() {
        TapScript script = TapScriptParser.parse(
                "# group: a\ntap 10 20\ntap nope 30\ntap 40\nhello\n");
        assertEquals(1, script.tapCount());
        assertEquals(3, script.warnings.size());
    }

    @Test
    public void commentsAndBlankLinesAreIgnored() {
        TapScript script = TapScriptParser.parse(
                "// a note\n\n# a note\n# group: fill\n\ntap 1 2\n");
        assertTrue(script.warnings.isEmpty());
        assertEquals(1, script.tapCount());
    }

    @Test
    public void emptyInputIsAnEmptyScript() {
        assertTrue(TapScriptParser.parse("").isEmpty());
        assertTrue(TapScriptParser.parse(null).isEmpty());
    }

    @Test
    public void colorIsStrippedFromLabel() {
        TapScript script = TapScriptParser.parse("# group: borders, color #FF0000\ntap 1 1\n");
        assertEquals("borders", script.groups.get(0).label);
        assertEquals("#ff0000", script.groups.get(0).color);
    }

    @Test
    public void groupWithoutAColorKeepsItsCommasOut() {
        assertEquals("borders", TapScriptParser.stripColor("borders,"));
    }

    @Test
    public void aBrushBecomesOneStrokeAction() {
        TapScript script = TapScriptParser.parse("# group: coast\nbrush 300 700 480 690\n");
        assertEquals(1, script.groupCount());
        assertEquals(0, script.tapCount());
        assertEquals(1, script.strokeCount());
        TapScript.Action stroke = script.groups.get(0).actions.get(0);
        assertTrue(stroke.isStroke());
        assertEquals(2, stroke.points.size());
        assertEquals(new TapScript.Point(480, 690), stroke.end());
    }

    @Test
    public void aBrushCanBeAPolyline() {
        TapScript script = TapScriptParser.parse("brush 10 10 20 20 30 25 40 10\n");
        TapScript.Action stroke = script.groups.get(0).actions.get(0);
        assertEquals(4, stroke.points.size());
        assertTrue(stroke.lengthInImage() > 30);
    }

    @Test
    public void brushAcceptsDashAndCommaSeparators() {
        assertEquals(3, TapScriptParser.parse("brush 1 1 - 2 2 -> 3 3\n")
                .groups.get(0).actions.get(0).points.size());
        assertEquals(2, TapScriptParser.parse("brush 1,1 2,2\n")
                .groups.get(0).actions.get(0).points.size());
    }

    @Test
    public void aBrushNeedsTwoPoints() {
        TapScript script = TapScriptParser.parse("brush 5 5\n");
        assertTrue(script.isEmpty());
        assertEquals(1, script.warnings.size());
        assertTrue(script.warnings.get(0).contains("at least two points"));
    }

    @Test
    public void brushAndTapMixInsideOneGroup() {
        TapScript script = TapScriptParser.parse(
                "# group: mixed\ntap 1 1\nbrush 2 2 3 3\n4 4\n");
        assertEquals(1, script.groupCount());
        assertEquals(2, script.tapCount());
        assertEquals(1, script.strokeCount());
        assertEquals(3, script.actionCount());
        assertTrue(script.describe().contains("2 taps"));
        assertTrue(script.describe().contains("1 stroke"));
    }

    @Test
    public void anOverlongStrokeIsRejected() {
        StringBuilder sb = new StringBuilder("brush");
        for (int i = 0; i <= TapScriptParser.MAX_STROKE_POINTS; i++) {
            sb.append(' ').append(i).append(' ').append(i);
        }
        TapScript script = TapScriptParser.parse(sb.toString());
        assertTrue(script.isEmpty());
        assertEquals(1, script.warnings.size());
    }

    @Test
    public void everyDirectionWorksIncludingDiagonals() {
        // Up, down, left, right and all four diagonals in one stroke.
        TapScript script = TapScriptParser.parse(
                "brush 100 100 200 200 100 300 0 200 100 100 +50 +50\n");
        TapScript.Action stroke = script.groups.get(0).actions.get(0);
        assertEquals(6, stroke.points.size());
        assertEquals(new TapScript.Point(100, 100), stroke.start());
        assertEquals(new TapScript.Point(150, 150), stroke.end());   // relative from 100,100
    }

    @Test
    public void curveShapeAndBlobCarryTheirFlags() {
        TapScript script = TapScriptParser.parse(
                "curve 0 0 10 10 20 0\nshape 30 30 40 40 50 30\nblob 60 60 70 70 80 60\n");
        java.util.List<TapScript.Action> a = script.groups.get(0).actions;
        assertTrue(a.get(0).curved);
        assertFalse(a.get(0).closed);
        assertFalse(a.get(1).curved);
        assertTrue(a.get(1).closed);
        assertTrue(a.get(2).curved);
        assertTrue(a.get(2).closed);
    }

    @Test
    public void relativeOffsetsChainFromThePreviousPoint() {
        TapScript script = TapScriptParser.parse("blob 500 500 +60 0 +60 +60 -60 +60 -60 -60\n");
        java.util.List<TapScript.Point> pts = script.groups.get(0).actions.get(0).points;
        assertEquals(new TapScript.Point(500, 500), pts.get(0));
        assertEquals(new TapScript.Point(560, 500), pts.get(1));
        assertEquals(new TapScript.Point(620, 560), pts.get(2));
        assertEquals(new TapScript.Point(560, 620), pts.get(3));
        assertEquals(new TapScript.Point(500, 560), pts.get(4));
        assertTrue(script.groups.get(0).actions.get(0).closed);
    }

    @Test
    public void aPointThatGoesOffTheTopOrLeftIsRejected() {
        // 10,10 then a -20 X offset lands at -10, which cannot be on the image.
        TapScript script = TapScriptParser.parse("brush 10 10 -20 0\n");
        assertTrue(script.isEmpty());
        assertEquals(1, script.warnings.size());
    }

    @Test
    public void groupSpeedIsReadAndClamped() {
        // Anything faster than the floor is raised to it: a stroke dispatched
        // quicker than the app can sample lands as a short stub.
        TapScript tooFast = TapScriptParser.parse("# group: coast, speed 2\nbrush 0 0 10 0\n");
        assertEquals(TapScript.MIN_SPEED_MS_PER_STEP, tooFast.groups.get(0).speedMsPerStep);

        TapScript normal = TapScriptParser.parse("# group: coast, speed 60\nbrush 0 0 10 0\n");
        assertEquals(60, normal.groups.get(0).speedMsPerStep);

        TapScript slow = TapScriptParser.parse("# group: coast, speed 999\nbrush 0 0 10 0\n");
        assertEquals(TapScript.MAX_SPEED_MS_PER_STEP, slow.groups.get(0).speedMsPerStep);

        TapScript none = TapScriptParser.parse("# group: coast\nbrush 0 0 10 0\n");
        assertEquals(TapScript.DEFAULT_SPEED_MS_PER_STEP, none.groups.get(0).speedMsPerStep);
    }

    @Test
    public void speedIsNotPartOfTheGroupLabel() {
        TapScript script = TapScriptParser.parse("# group: coastline, speed 18\nbrush 0 0 5 5\n");
        assertEquals("coastline", script.groups.get(0).label);
    }

    @Test
    public void negativeCoordinatesAreRejected() {
        assertNull(TapScriptParser.parsePoint("-4 9"));
        assertNotNull(TapScriptParser.parsePoint("4 9"));
    }
}
