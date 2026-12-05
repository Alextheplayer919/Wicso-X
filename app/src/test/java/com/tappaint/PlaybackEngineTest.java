package com.tappaint;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

public class PlaybackEngineTest {

    private PlaybackEngine engine;

    private static final String SCRIPT =
            "# group: base fill, color #c9a84c\n"
                    + "tap 0 0\n"
                    + "tap 100 100\n"
                    + "# pause\n"
                    + "# group: coast\n"
                    + "tap 200 200\n"
                    + "tap 5 5\n";

    @Before
    public void setUp() {
        engine = new PlaybackEngine();
        engine.setImage(1000, 1000);
        engine.setBox(new Region(0, 0, 99, 99));
        engine.setScript(TapScriptParser.parse(SCRIPT));
        engine.setTapGapMs(10);
        engine.setGroupGapMs(500);
    }

    /** Ticks, then reports the dispatched gesture as finished at the same time. */
    private PlaybackEngine.Step tickAndFinish(long now) {
        PlaybackEngine.Step step = engine.tick(now);
        if (step.type == PlaybackEngine.StepType.TAP
                || step.type == PlaybackEngine.StepType.STROKE) {
            engine.onGestureFinished(now);
        }
        return step;
    }

    @Test
    public void cannotStartWithoutEverythingLoaded() {
        PlaybackEngine empty = new PlaybackEngine();
        assertNotNull(empty.startBlockReason());
        assertFalse(empty.start(0));
    }

    @Test
    public void playsTapsOneAtATimeWithADelay() {
        assertTrue(engine.start(0));

        PlaybackEngine.Step first = engine.tick(0);
        assertEquals(PlaybackEngine.StepType.TAP, first.type);
        assertEquals(0, first.screenX);
        assertEquals(0, first.screenY);
        engine.onGestureFinished(0);

        // Too soon: nothing happens yet.
        assertEquals(PlaybackEngine.StepType.NOTHING, engine.tick(5).type);

        PlaybackEngine.Step second = engine.tick(10);
        assertEquals(PlaybackEngine.StepType.TAP, second.type);
        assertEquals(10, second.screenX);
        assertEquals(10, second.screenY);
    }

    @Test
    public void stopsAtAGroupBoundaryAndWaitsForContinue() {
        engine.start(0);
        tickAndFinish(0);
        tickAndFinish(10);
        PlaybackEngine.Step boundary = engine.tick(20);

        assertEquals(PlaybackEngine.StepType.GROUP_BOUNDARY, boundary.type);
        assertEquals(PlaybackEngine.State.GROUP_BOUNDARY, engine.state());
        assertEquals(2, boundary.groupCount);

        // Ticking while waiting must not fire the next group.
        assertEquals(PlaybackEngine.StepType.NOTHING, engine.tick(60).type);

        engine.continueAfterGroup(70);
        PlaybackEngine.Step next = engine.tick(70);
        assertEquals(PlaybackEngine.StepType.TAP, next.type);
        assertEquals(20, next.screenX);
        assertEquals(20, next.screenY);
    }

    @Test
    public void skipsTapsOutsideTheImage() {
        engine.setImage(10, 10);
        engine.start(0);
        tickAndFinish(0);        // tap 0 0 -> fires
        engine.tick(10);         // tap 100 100 -> outside, skipped
        engine.tick(20);         // boundary
        engine.continueAfterGroup(30);
        PlaybackEngine.Step skipped = engine.tick(30);
        assertEquals(PlaybackEngine.StepType.NOTHING, skipped.type);

        // tap 5 5 is inside a 10x10 image and still fires afterwards.
        PlaybackEngine.Step last = engine.tick(40);
        assertEquals(PlaybackEngine.StepType.TAP, last.type);
        assertTrue(engine.skippedCount() >= 2);
    }

    @Test
    public void pauseAndResumeDoNotLosePosition() {
        engine.start(0);
        engine.tick(0);
        engine.pause();
        assertEquals(PlaybackEngine.StepType.NOTHING, engine.tick(1000).type);

        engine.resume(2000);
        PlaybackEngine.Step resumed = engine.tick(2000);
        assertEquals(PlaybackEngine.StepType.TAP, resumed.type);
        assertEquals(10, resumed.screenX);
    }

    @Test
    public void continueMustWorkFromBothPausedAndGroupBoundary() {
        // The service calls resume() and continueAfterGroup() together so one
        // button handles both stops. Each must be a no-op in the other's state.
        engine.start(0);
        engine.tick(0);
        engine.pause();
        engine.continueAfterGroup(10);          // wrong state: must not revive
        assertEquals(PlaybackEngine.State.PAUSED, engine.state());
        engine.resume(10);                      // right state: revives
        assertEquals(PlaybackEngine.State.RUNNING, engine.state());

        // Tap 1 played before the pause; tap 2 and the group stop are still due.
        assertEquals(PlaybackEngine.StepType.TAP, engine.tick(10).type);
        engine.onGestureFinished(10);
        PlaybackEngine.Step boundary = engine.tick(20);
        assertEquals(PlaybackEngine.StepType.GROUP_BOUNDARY, boundary.type);
        engine.resume(30);                      // wrong state: must not skip the stop
        assertEquals(PlaybackEngine.State.GROUP_BOUNDARY, engine.state());
        engine.continueAfterGroup(30);          // right state: moves on
        assertEquals(PlaybackEngine.State.RUNNING, engine.state());
    }

    @Test
    public void finishesAfterTheLastGroup() {
        engine.start(0);
        tickAndFinish(0);
        tickAndFinish(10);
        engine.tick(20);          // boundary
        engine.continueAfterGroup(30);
        tickAndFinish(30);
        tickAndFinish(40);
        PlaybackEngine.Step finished = engine.tick(50);

        assertEquals(PlaybackEngine.StepType.FINISHED, finished.type);
        assertEquals(PlaybackEngine.State.FINISHED, engine.state());
        assertEquals(4, engine.tapsDone());
        assertEquals(PlaybackEngine.StepType.FINISHED, engine.tick(60).type);
    }

    @Test
    public void stopResetsToIdle() {
        engine.start(0);
        engine.tick(0);
        engine.stop();
        assertEquals(PlaybackEngine.State.IDLE, engine.state());
        assertEquals(0, engine.tapsDone());
        assertEquals(PlaybackEngine.StepType.NOTHING, engine.tick(100).type);
    }

    @Test
    public void countsActiveAndOutOfImageTaps() {
        assertEquals(4, engine.countActiveTaps());
        assertEquals(0, engine.countOutOfImageTaps());

        engine.setImage(50, 50);
        assertEquals(2, engine.countActiveTaps());
        assertEquals(2, engine.countOutOfImageTaps());
    }

    @Test
    public void nothingIsIssuedUntilTheLastGestureReportsCompletion() {
        // Two taps: after the first, the engine must refuse to advance.
        engine.start(0);
        assertEquals(PlaybackEngine.StepType.TAP, engine.tick(0).type);
        assertTrue(engine.isWaitingForGesture());

        // Long after the scheduled delay it still waits.
        assertEquals(PlaybackEngine.StepType.NOTHING, engine.tick(100000).type);

        engine.onGestureFinished(100000);
        assertFalse(engine.isWaitingForGesture());
        assertEquals(PlaybackEngine.StepType.NOTHING, engine.tick(100005).type);
        assertEquals(PlaybackEngine.StepType.TAP, engine.tick(100010).type);
    }

    @Test
    public void aStrokeWaitsForItsOwnCompletionPlusTheStrokeGap() {
        PlaybackEngine brush = new PlaybackEngine();
        brush.setImage(1000, 1000);
        brush.setBox(new Region(0, 0, 99, 99));
        brush.setTapGapMs(10);
        brush.setStrokeGapMs(250);
        brush.setScript(TapScriptParser.parse(
                "# group: lines\nbrush 0 0 999 0\nbrush 0 500 999 500\n"));
        brush.start(0);
        assertEquals(PlaybackEngine.StepType.STROKE, brush.tick(0).type);

        brush.onGestureFinished(3000);      // the drag took 3 s
        assertEquals(250, brush.millisUntilNextTick(3000));
        assertEquals(PlaybackEngine.StepType.NOTHING, brush.tick(3200).type);
        assertEquals(PlaybackEngine.StepType.STROKE, brush.tick(3250).type);
    }

    @Test
    public void anAbandonedGestureDoesNotStallPlayback() {
        engine.start(0);
        engine.tick(0);
        assertTrue(engine.isWaitingForGesture());
        engine.abandonGesture(5000);
        assertFalse(engine.isWaitingForGesture());
        assertEquals(PlaybackEngine.StepType.TAP, engine.tick(5010).type);
    }

    @Test
    public void aBrushProducesOneStrokeStepWithAPath() {
        PlaybackEngine brush = new PlaybackEngine();
        brush.setImage(1000, 1000);
        brush.setBox(new Region(0, 0, 99, 99));
        brush.setScript(TapScriptParser.parse("# group: line\nbrush 100 100 300 100\n"));
        brush.setTapGapMs(10);
        brush.start(0);

        PlaybackEngine.Step step = brush.tick(0);
        assertEquals(PlaybackEngine.StepType.STROKE, step.type);
        assertTrue(step.isStroke());
        assertEquals(1, step.paths.size());
        // Sampled every ~6 px, and the path runs left to right.
        assertTrue(step.paths.get(0).size() > 2);
        int[] first = step.paths.get(0).get(0);
        int[] last = step.paths.get(0).get(step.paths.get(0).size() - 1);
        assertEquals(10, first[0]);
        assertEquals(30, last[0]);
        assertEquals(10, last[1]);
    }

    @Test
    public void aStrokeWhollyOutsideTheImageIsSkipped() {
        PlaybackEngine brush = new PlaybackEngine();
        brush.setImage(50, 50);
        brush.setBox(new Region(0, 0, 99, 99));
        brush.setScript(TapScriptParser.parse("# group: line\nbrush 100 100 200 200\n"));
        brush.start(0);
        assertEquals(PlaybackEngine.StepType.NOTHING, brush.tick(0).type);
        assertEquals(1, brush.skippedCount());
    }

    @Test
    public void aStrokeCountsAsOneActiveAction() {
        PlaybackEngine brush = new PlaybackEngine();
        brush.setImage(1000, 1000);
        brush.setBox(new Region(0, 0, 99, 99));
        brush.setScript(TapScriptParser.parse(
                "# group: mixed\ntap 0 0\nbrush 100 100 300 100\n"));
        assertEquals(2, brush.countActiveTaps());
    }

    @Test
    public void aStrokeIsSplitAroundTheFloatingPad() {
        PlaybackEngine brush = new PlaybackEngine();
        brush.setImage(1000, 1000);
        brush.setBox(new Region(0, 0, 99, 99));
        brush.setScript(TapScriptParser.parse("# group: line\nbrush 0 0 999 0\n"));
        // The line maps to screen y=0; a pad over its middle splits it in two.
        brush.setBlockedArea(new Region(40, 0, 60, 10));
        brush.start(0);
        PlaybackEngine.Step step = brush.tick(0);
        assertEquals(PlaybackEngine.StepType.STROKE, step.type);
        assertEquals(2, step.paths.size());
    }

    @Test
    public void tapsUnderTheFloatingPadAreSkipped() {
        // Box 0..99 maps image 0..999 -> 0..99; pad sits over the top-left square.
        engine.setBlockedArea(new Region(0, 0, 15, 15));
        engine.start(0);
        // tap 0 0 would land at 0,0 — under the pad — so nothing is dispatched.
        assertEquals(PlaybackEngine.StepType.NOTHING, engine.tick(0).type);
        // tap 100 100 lands at 10,10 — still under the pad.
        assertEquals(PlaybackEngine.StepType.NOTHING, engine.tick(10).type);
        // The counts respect the pad too.
        assertTrue(engine.countActiveTaps() < 4);
    }

    @Test
    public void noPadMeansNothingExtraIsSkipped() {
        engine.setBlockedArea(null);
        assertEquals(4, engine.countActiveTaps());
    }

    @Test
    public void progressTextNamesTheCurrentGroup() {
        engine.start(0);
        engine.tick(0);
        String text = engine.progressText();
        assertTrue(text.contains("Group 1 of 2"));
        assertTrue(text.contains("base fill"));
        assertTrue(text.contains("1 of 4 drawn"));
    }

    @Test
    public void groupBoundaryTextAsksForAToolChange() {
        engine.start(0);
        tickAndFinish(0);
        tickAndFinish(10);
        engine.tick(20);
        assertTrue(engine.progressText().contains("change tool"));
    }

    @Test
    public void delayIsClampedToSaneBounds() {
        engine.setTapGapMs(-50);
        assertEquals(0, engine.tapGapMs());
        engine.setTapGapMs(999999);
        assertEquals(2000, engine.tapGapMs());
    }

    @Test
    public void aTapExactlyOnTheBoxEdgeStillFires() {
        PlaybackEngine tiny = new PlaybackEngine();
        tiny.setImage(2, 2);
        tiny.setBox(new Region(100, 100, 199, 199));
        tiny.setScript(TapScriptParser.parse("tap 1 1\n"));
        tiny.start(0);
        PlaybackEngine.Step step = tiny.tick(0);
        assertEquals(PlaybackEngine.StepType.TAP, step.type);
        assertEquals(199, step.screenX);
        assertEquals(199, step.screenY);
    }

    @Test
    public void notReadyBeforeAnImageIsLoaded() {
        PlaybackEngine noImage = new PlaybackEngine();
        noImage.setBox(new Region(0, 0, 10, 10));
        noImage.setScript(TapScriptParser.parse("tap 1 1\n"));
        assertNotNull(noImage.startBlockReason());
        assertFalse(noImage.start(0));
    }
}
