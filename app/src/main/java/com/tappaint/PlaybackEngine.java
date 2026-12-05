package com.tappaint;

/**
 * The tap-by-tap playback state machine.
 *
 * <p>Pure logic, no Android types: the accessibility service calls
 * {@link #tick(long)} on a timer and performs whatever {@link Step} comes back.
 * That keeps the tricky part — ordering, delays, group pauses, skipping points
 * that fall outside the image or the box — unit testable on the JVM.
 */
public final class PlaybackEngine {

    public enum State {
        IDLE,
        RUNNING,
        /** Finished a group; waiting for the painter to press Continue. */
        GROUP_BOUNDARY,
        PAUSED,
        FINISHED
    }

    public enum StepType {
        /** Press this point. */
        TAP,
        /** Drag this path, drawing a continuous line. */
        STROKE,
        /** Nothing to do yet — call back later. */
        NOTHING,
        /** A group ended. Change tool/colour, then call {@link #continueAfterGroup(long)}. */
        GROUP_BOUNDARY,
        /** Every group has played. */
        FINISHED
    }

    public static final class Step {
        public final StepType type;
        public final int screenX;
        public final int screenY;
        /** For {@link StepType#STROKE}: one or more screen-space polylines. */
        public final java.util.List<java.util.List<int[]>> paths;
        /** For {@link StepType#STROKE}: ms per sampled step, from the group header. */
        public final int strokeSpeedMsPerStep;
        public final int groupIndex;
        public final int groupCount;
        public final String groupLabel;
        public final int tapsDone;
        public final int tapCount;
        public final int skipped;

        private Step(StepType type, int screenX, int screenY, int groupIndex, int groupCount,
                     String groupLabel, int tapsDone, int tapCount, int skipped) {
            this(type, screenX, screenY, null, groupIndex, groupCount, groupLabel,
                    tapsDone, tapCount, skipped);
        }

        private Step(StepType type, int screenX, int screenY,
                     java.util.List<java.util.List<int[]>> paths,
                     int groupIndex, int groupCount,
                     String groupLabel, int tapsDone, int tapCount, int skipped) {
            this(type, screenX, screenY, paths, TapScript.DEFAULT_SPEED_MS_PER_STEP,
                    groupIndex, groupCount, groupLabel, tapsDone, tapCount, skipped);
        }

        private Step(StepType type, int screenX, int screenY,
                     java.util.List<java.util.List<int[]>> paths, int strokeSpeedMsPerStep,
                     int groupIndex, int groupCount,
                     String groupLabel, int tapsDone, int tapCount, int skipped) {
            this.type = type;
            this.strokeSpeedMsPerStep = strokeSpeedMsPerStep;
            this.screenX = screenX;
            this.screenY = screenY;
            this.paths = paths;
            this.groupIndex = groupIndex;
            this.groupCount = groupCount;
            this.groupLabel = groupLabel;
            this.tapsDone = tapsDone;
            this.tapCount = tapCount;
            this.skipped = skipped;
        }

        static Step of(StepType type) {
            return new Step(type, 0, 0, 0, 0, null, 0, 0, 0);
        }

        public boolean isTap() {
            return type == StepType.TAP;
        }

        public boolean isStroke() {
            return type == StepType.STROKE;
        }
    }

    private TapScript script;
    private Region box;
    /** Dead zone over the floating pad; taps here would hit our own overlay. */
    private Region blocked;
    private int imageWidth;
    private int imageHeight;
    private long tapGapMs = 60;
    /** Gap enforced after a brush stroke; strokes are slow gestures. */
    private long strokeGapMs = 250;
    private long groupGapMs = 400;

    private State state = State.IDLE;
    private int groupIndex;
    private int tapIndex;
    private long nextTapAt;
    private int tapsDone;
    private int skipped;
    private int lastGroupCount;
    private boolean lastWasStroke;

    public void setScript(TapScript script) {
        this.script = script;
        reset();
    }

    public TapScript script() {
        return script;
    }

    public void setBox(Region box) {
        this.box = box;
    }

    public Region box() {
        return box;
    }

    public void setBlockedArea(Region blocked) {
        this.blocked = blocked;
    }

    public Region blockedArea() {
        return blocked;
    }

    public void setImage(int width, int height) {
        this.imageWidth = width;
        this.imageHeight = height;
    }

    public int imageWidth() {
        return imageWidth;
    }

    public int imageHeight() {
        return imageHeight;
    }

    public boolean hasImage() {
        return imageWidth > 0 && imageHeight > 0;
    }

    public void setTapGapMs(long millis) {
        this.tapGapMs = Numbers.clamp(millis, 0, 2000);
    }

    public long tapGapMs() {
        return tapGapMs;
    }

    public void setStrokeGapMs(long millis) {
        this.strokeGapMs = Numbers.clamp(millis, 0, 10000);
    }

    public long strokeGapMs() {
        return strokeGapMs;
    }

    public void setGroupGapMs(long millis) {
        this.groupGapMs = Numbers.clamp(millis, 0, 10000);
    }

    public State state() {
        return state;
    }

    public int tapsDone() {
        return tapsDone;
    }

    public int skippedCount() {
        return skipped;
    }

    /** Taps plus strokes — every instruction the script will draw. */
    public int tapCount() {
        return script == null ? 0 : script.actionCount();
    }

    public void reset() {
        state = State.IDLE;
        groupIndex = 0;
        tapIndex = 0;
        tapsDone = 0;
        skipped = 0;
        nextTapAt = 0;
        lastGroupCount = script == null ? 0 : script.groupCount();
    }

    public boolean canStart() {
        return script != null && !script.isEmpty() && box != null && hasImage();
    }

    /** @return null when playback cannot start, otherwise the reason-free start. */
    public String startBlockReason() {
        if (script == null || script.isEmpty()) {
            return "Load a tap script first.";
        }
        if (!hasImage()) {
            return "Load the artwork first so taps can be converted.";
        }
        if (box == null) {
            return "Drag a region box over the artwork first.";
        }
        if (!box.isUsable()) {
            return "That region box is too small.";
        }
        return null;
    }

    public boolean start(long now) {
        if (startBlockReason() != null) {
            return false;
        }
        state = State.RUNNING;
        groupIndex = 0;
        tapIndex = 0;
        tapsDone = 0;
        skipped = 0;
        nextTapAt = now;
        return true;
    }

    public void pause() {
        if (state == State.RUNNING) {
            state = State.PAUSED;
        }
    }

    public void resume(long now) {
        if (state == State.PAUSED) {
            state = State.RUNNING;
            nextTapAt = now;
        }
    }

    /**
     * True when the engine handed out a gesture and is waiting for the caller to
     * report that it finished. While this is true nothing else may be dispatched.
     */
    public boolean isWaitingForGesture() {
        return state == State.RUNNING && nextTapAt == Long.MAX_VALUE;
    }

    /** Resume the next group; its first tap plays on the next tick. */
    public void continueAfterGroup(long now) {
        if (state == State.GROUP_BOUNDARY) {
            state = State.RUNNING;
            nextTapAt = Math.max(0, now);
        }
    }

    /** Called when a dispatched gesture never completes (e.g. the system dropped it). */
    public void abandonGesture(long now) {
        if (state == State.RUNNING && nextTapAt == Long.MAX_VALUE) {
            nextTapAt = now + tapGapMs;
        }
    }

    public void stop() {
        state = State.IDLE;
        groupIndex = 0;
        tapIndex = 0;
        tapsDone = 0;
        skipped = 0;
    }

    /**
     * Advances the machine. Returns {@link StepType#NOTHING} when it is not yet
     * time for the next tap, so the caller can simply schedule another tick.
     */
    public Step tick(long now) {
        if (state == State.FINISHED) {
            return Step.of(StepType.FINISHED);
        }
        if (state != State.RUNNING) {
            return Step.of(StepType.NOTHING);
        }
        if (now < nextTapAt) {
            return Step.of(StepType.NOTHING);
        }
        if (script == null || groupIndex >= script.groups.size()) {
            state = State.FINISHED;
            return Step.of(StepType.FINISHED);
        }

        TapScript.Group group = script.groups.get(groupIndex);

        if (tapIndex >= group.actions.size()) {
            boolean lastGroup = groupIndex >= script.groups.size() - 1;
            if (lastGroup) {
                state = State.FINISHED;
                return Step.of(StepType.FINISHED);
            }
            state = State.GROUP_BOUNDARY;
            nextTapAt = now + groupGapMs;
            Step boundary = new Step(StepType.GROUP_BOUNDARY, 0, 0,
                    groupIndex + 1, script.groupCount(), group.label,
                    tapsDone, script.tapCount(), skipped);
            groupIndex++;
            tapIndex = 0;
            lastGroupCount = group.actions.size();
            return boundary;
        }

        TapScript.Action action = group.actions.get(tapIndex);
        tapIndex++;
        tapsDone++;

        if (action.isStroke()) {
            java.util.List<java.util.List<int[]>> paths = RegionMath.strokeToScreenPath(
                    action, imageWidth, imageHeight, box, blocked);
            if (paths.isEmpty()) {
                skipped++;
                lastWasStroke = false;
                nextTapAt = now + tapGapMs;
                return new Step(StepType.NOTHING, 0, 0, groupIndex, script.groupCount(),
                        group.label, tapsDone, script.tapCount(), skipped);
            }
            lastWasStroke = true;
            nextTapAt = Long.MAX_VALUE;   // wait for onGestureFinished
            return new Step(StepType.STROKE, paths.get(0).get(0)[0], paths.get(0).get(0)[1],
                    paths, group.speedMsPerStep, groupIndex, script.groupCount(), group.label,
                    tapsDone, script.tapCount(), skipped);
        }

        TapScript.Point point = action.start();
        int[] screen = RegionMath.imageToScreen(point.x, point.y, imageWidth, imageHeight, box);
        // The floating pad is the one spot on screen that is ours; skip it.
        if (screen != null && blocked != null && blocked.contains(screen[0], screen[1])) {
            screen = null;
        }
        if (screen == null) {
            skipped++;
            nextTapAt = now + tapGapMs;
            return new Step(StepType.NOTHING, 0, 0, groupIndex, script.groupCount(),
                    group.label, tapsDone, script.tapCount(), skipped);
        }

        lastWasStroke = false;
        nextTapAt = Long.MAX_VALUE;   // wait for onGestureFinished
        return new Step(StepType.TAP, screen[0], screen[1], groupIndex, script.groupCount(),
                group.label, tapsDone, script.tapCount(), skipped);
    }

    /**
     * Called by the caller once the gesture it dispatched has actually finished.
     * Real completion can be far later than the scheduled gap (a tap is ~40 ms,
     * a long brush stroke seconds), and dispatching while one is still running
     * cancels it — which is why playback waits for this.
     */
    public void onGestureFinished(long now) {
        long gap = lastWasStroke ? strokeGapMs : tapGapMs;
        nextTapAt = now + gap;
    }

    /** How long the caller should wait before calling tick again. */
    public long millisUntilNextTick(long now) {
        if (state == State.GROUP_BOUNDARY) {
            return groupGapMs;
        }
        long delta = nextTapAt - now;
        return Math.max(1, delta);
    }

    /** Counts how many taps and strokes of the loaded script would actually fire. */
    public int countActiveTaps() {
        if (script == null || !hasImage() || box == null) {
            return 0;
        }
        int active = 0;
        for (TapScript.Action action : script.allActions()) {
            if (action.isStroke()) {
                if (!RegionMath.strokeToScreenPath(action, imageWidth, imageHeight, box, blocked)
                        .isEmpty()) {
                    active++;
                }
                continue;
            }
            TapScript.Point point = action.start();
            int[] screen = RegionMath.imageToScreen(point.x, point.y, imageWidth, imageHeight, box);
            if (screen == null) {
                continue;
            }
            if (blocked != null && blocked.contains(screen[0], screen[1])) {
                continue;
            }
            active++;
        }
        return active;
    }

    public int countOutOfImageTaps() {
        if (script == null || !hasImage()) {
            return 0;
        }
        int outside = 0;
        for (TapScript.Action action : script.allActions()) {
            for (TapScript.Point p : action.points) {
                if (!RegionMath.insideImage(p.x, p.y, imageWidth, imageHeight)) {
                    outside++;
                    break;
                }
            }
        }
        return outside;
    }

    /** "Group 2 of 5 · coastline — 18 of 240 taps" for the progress line. */
    public String progressText() {
        if (script == null) {
            return "Idle";
        }
        if (state == State.FINISHED) {
            return "Finished · " + tapsDone + " drawn" + skippedSuffix();
        }
        if (state == State.GROUP_BOUNDARY) {
            return "Paused after group " + Math.max(1, groupIndex) + " of " + script.groupCount()
                    + " · change tool, then continue";
        }
        if (script.groups.isEmpty()) {
            return "Idle";
        }
        int gi = Math.min(groupIndex, script.groups.size() - 1);
        TapScript.Group g = script.groups.get(gi);
        String label = g.label == null || g.label.isEmpty() ? "Group" : g.label;
        return "Group " + (gi + 1) + " of " + script.groupCount() + " · " + label
                + " — " + tapsDone + " of " + script.actionCount() + " drawn" + skippedSuffix();
    }

    private String skippedSuffix() {
        return skipped == 0 ? "" : " · " + skipped + " skipped";
    }
}
