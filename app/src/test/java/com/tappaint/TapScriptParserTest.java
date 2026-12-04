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
        assertEquals(2, script.groups.get(0).taps.size());
        assertEquals("coast dots", script.groups.get(1).label);
        assertNull(script.groups.get(1).color);
        assertTrue(script.warnings.isEmpty());
    }

    @Test
    public void pauseDirectiveClosesTheCurrentGroup() {
        TapScript script = TapScriptParser.parse(
                "# group: one\ntap 1 1\n# pause\ntap 2 2\n# pause\n");
        assertEquals(2, script.groupCount());
        assertEquals(1, script.groups.get(0).taps.size());
        assertEquals(1, script.groups.get(1).taps.size());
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
        assertEquals(new TapScript.Tap(412, 880), script.groups.get(0).taps.get(0));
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
    public void negativeCoordinatesAreRejected() {
        assertNull(TapScriptParser.parsePoint("-4 9"));
        assertNotNull(TapScriptParser.parsePoint("4 9"));
    }
}
