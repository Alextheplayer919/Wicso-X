package com.tappaint;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Path;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Performs the taps. A single stationary press per point — never a swipe — so
 * every press lands exactly where the script asks.
 */
public final class TapAccessibilityService extends AccessibilityService {

    private static final String TAG = "TapPaint";
    private static final String CHANNEL_ID = "playback";
    private static final int NOTIFICATION_ID = 42;
    private static final long TAP_DURATION_MS = 40L;
    /**
     * A painting app only samples a drag while it is moving, so a stroke that
     * finishes in a few frames draws almost nothing. The per-step time comes from
     * the group header ("speed 25"); these are the bounds.
     */
    /** Never shorter than this, so a short stroke is not over in a blink. */
    private static final long STROKE_MIN_DURATION_MS = 1200L;
    /**
     * Ceiling for one stroke. Anything faster than the script asks for would be
     * dropped by painting apps, so this is generous rather than tight: a very
     * long coastline is allowed to take up to half a minute.
     */
    private static final long STROKE_MAX_DURATION_MS = 30000L;
    /** Watchdog: if a gesture never reports completion, stop waiting forever. */
    /** Long enough for the slowest stroke plus slack; never chops a long line. */
    private static final long GESTURE_TIMEOUT_MS = 35000L;

    private static TapAccessibilityService instance;
    private static final List<PlaybackListener> listeners = new ArrayList<>();
    private static String lastStatusLine = "Idle";

    /** Implemented by the UI so the screen can mirror the service state. */
    public interface PlaybackListener {
        void onPlayback(PlaybackEngine.State state, String statusLine);
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private PlaybackEngine engine;
    private boolean notificationShown;
    private long gestureStartedAt;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            runTick();
        }
    };

    // ---- lifecycle -------------------------------------------------------

    @Override
    public void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        createChannel();
        notifyStatus("Ready. Drag the box, then press Start in TapPaint.");
    }

    @Override
    public boolean onUnbind(Intent intent) {
        stopPlayback();
        instance = null;
        notifyStatus("Accessibility service is off.");
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(ticker);
        instance = null;
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Not needed: TapPaint never inspects what is on screen.
    }

    @Override
    public void onInterrupt() {
        pausePlayback();
    }

    public static boolean isRunning() {
        return instance != null;
    }

    public static String lastStatus() {
        return lastStatusLine;
    }

    public static boolean isPlaying() {
        return instance != null && instance.engine != null
                && instance.engine.state() == PlaybackEngine.State.RUNNING;
    }

    public static boolean isPaused() {
        return instance != null && instance.engine != null
                && instance.engine.state() == PlaybackEngine.State.PAUSED;
    }

    public static boolean isWaitingForContinue() {
        return instance != null && instance.engine != null
                && instance.engine.state() == PlaybackEngine.State.GROUP_BOUNDARY;
    }

    public static void addListener(PlaybackListener listener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public static void removeListener(PlaybackListener listener) {
        listeners.remove(listener);
    }

    private void notifyStatus(String line) {
        lastStatusLine = line;
        OverlayService.refreshPad();
        for (PlaybackListener listener : new ArrayList<>(listeners)) {
            listener.onPlayback(engine == null ? PlaybackEngine.State.IDLE : engine.state(), line);
        }
    }

    // ---- controls (callable from the UI) ---------------------------------

    public static void requestStart(Context context) {
        TapAccessibilityService service = instance;
        AppState state = AppState.get(context);
        if (service == null) {
            ToastHelper.show(context, "Turn on the TapPaint accessibility service first.");
            return;
        }
        PlaybackEngine engine = state.newEngine();
        // Never dispatch a tap onto our own floating pad.
        engine.setBlockedArea(OverlayService.padArea());
        String blocked = engine.startBlockReason();
        if (blocked != null) {
            ToastHelper.show(context, blocked);
            return;
        }
        service.beginWith(engine);
    }

    public static void requestPause(Context context) {
        if (instance != null) {
            instance.pausePlayback();
        }
    }

    public static void requestResume(Context context) {
        if (instance != null) {
            instance.resumePlayback();
        }
    }

    /** Continue after a pause or a group stop. Safe in either state. */
    public static void requestContinue(Context context) {
        if (instance != null) {
            instance.continueAfterGroupPause();
        }
    }

    public static void requestStop(Context context) {
        if (instance != null) {
            instance.stopPlayback();
        }
    }

    // ---- playback --------------------------------------------------------

    private void beginWith(PlaybackEngine freshEngine) {
        handler.removeCallbacks(ticker);
        engine = freshEngine;
        engine.start(android.os.SystemClock.uptimeMillis());
        showNotification();
        notifyStatus("Playing — " + engine.progressText());
        handler.post(ticker);
    }

    private void pausePlayback() {
        if (engine == null) {
            return;
        }
        engine.pause();
        handler.removeCallbacks(ticker);
        updateNotification("Paused", true);
        notifyStatus("Paused · " + engine.progressText());
    }

    private void resumePlayback() {
        if (engine == null) {
            return;
        }
        engine.resume(android.os.SystemClock.uptimeMillis());
        updateNotification("Playing", false);
        notifyStatus("Playing — " + engine.progressText());
        handler.removeCallbacks(ticker);
        handler.post(ticker);
    }

    private void continueAfterGroupPause() {
        if (engine == null) {
            return;
        }
        long now = android.os.SystemClock.uptimeMillis();
        // Each call only acts in its own state, so calling both is safe:
        engine.resume(now);              // PAUSED -> RUNNING
        engine.continueAfterGroup(now);  // GROUP_BOUNDARY -> RUNNING
        updateNotification("Playing", false);
        notifyStatus("Playing — " + engine.progressText());
        handler.removeCallbacks(ticker);
        handler.post(ticker);
    }

    private void stopPlayback() {
        handler.removeCallbacks(ticker);
        if (engine != null) {
            engine.stop();
        }
        dismissNotification();
        notifyStatus("Stopped.");
    }

    private void finishPlayback() {
        handler.removeCallbacks(ticker);
        String summary = engine == null ? "Finished." : engine.progressText();
        dismissNotification();
        notifyStatus(summary);
    }

    private void runTick() {
        if (engine == null) {
            return;
        }
        long now = android.os.SystemClock.uptimeMillis();
        // Never start a gesture while the previous one is still running: a new
        // dispatch cancels it, which is what chopped strokes into short lines.
        if (engine.isWaitingForGesture()) {
            if (now - gestureStartedAt > GESTURE_TIMEOUT_MS) {
                Log.w(TAG, "Gesture never completed; continuing");
                engine.abandonGesture(now);
            } else {
                return;
            }
        }
        PlaybackEngine.Step step = engine.tick(now);

        switch (step.type) {
            case TAP:
                performTap(step.screenX, step.screenY);
                notifyStatus(engine.progressText());
                break;

            case STROKE:
                performStroke(step);
                notifyStatus(engine.progressText());
                break;

            case GROUP_BOUNDARY:
                notifyStatus("Group " + (step.groupIndex) + " of " + step.groupCount
                        + " done · change tool, then press Continue");
                updateNotification("Waiting for you", true);
                break;

            case FINISHED:
                finishPlayback();
                return;

            case NOTHING:
            default:
                break;
        }

        if (engine.state() == PlaybackEngine.State.RUNNING) {
            handler.postDelayed(ticker, engine.millisUntilNextTick(now));
        } else if (engine.state() == PlaybackEngine.State.FINISHED) {
            finishPlayback();
        }
    }

    /**
     * Drags one continuous line (or several, when a stroke is split around the
     * floating pad). The whole path is one gesture so the brush never lifts.
     */
    private void performStroke(PlaybackEngine.Step step) {
        if (step.paths == null || step.paths.isEmpty()) {
            return;
        }
        GestureDescription.Builder builder = new GestureDescription.Builder();
        for (java.util.List<int[]> segment : step.paths) {
            if (segment.size() < 2) {
                continue;
            }
            Path path = new Path();
            path.moveTo(segment.get(0)[0], segment.get(0)[1]);
            for (int i = 1; i < segment.size(); i++) {
                path.lineTo(segment.get(i)[0], segment.get(i)[1]);
            }
            int perStep = Math.max(TapScript.MIN_SPEED_MS_PER_STEP,
                    Math.min(TapScript.MAX_SPEED_MS_PER_STEP, step.strokeSpeedMsPerStep));
            long duration = Math.max(STROKE_MIN_DURATION_MS,
                    Math.min(STROKE_MAX_DURATION_MS, (long) segment.size() * perStep));
            builder.addStroke(new GestureDescription.StrokeDescription(path, 0, duration));
        }
        GestureDescription gesture = builder.build();
        gestureStartedAt = android.os.SystemClock.uptimeMillis();
        boolean accepted = dispatchGesture(gesture, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                onGestureDone();
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                Log.w(TAG, "A brush stroke was cancelled by the system.");
                onGestureDone();
            }
        }, null);
        if (!accepted) {
            Log.w(TAG, "System refused a brush stroke.");
            onGestureDone();
        }
    }

    private void performTap(int x, int y) {
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, TAP_DURATION_MS);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(stroke)
                .build();
        gestureStartedAt = android.os.SystemClock.uptimeMillis();
        boolean accepted = dispatchGesture(gesture, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                onGestureDone();
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                Log.w(TAG, "A tap was cancelled by the system.");
                onGestureDone();
            }
        }, null);
        if (!accepted) {
            Log.w(TAG, "System refused a tap at " + x + "," + y);
            onGestureDone();
        }
    }

    /** The single place that releases the engine after a gesture. */
    private void onGestureDone() {
        if (engine == null) {
            return;
        }
        long now = android.os.SystemClock.uptimeMillis();
        engine.onGestureFinished(now);
        handler.removeCallbacks(ticker);
        handler.postDelayed(ticker, Math.max(1, engine.millisUntilNextTick(now)));
    }

    // ---- notification ----------------------------------------------------

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager == null) {
                return;
            }
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.control_channel_name),
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription(getString(R.string.control_channel_description));
            channel.setShowBadge(false);
            manager.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification(String text, boolean paused) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent openIntent = PendingIntent.getActivity(
                this, 0, open, PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);

        builder.setSmallIcon(R.drawable.ic_stat_tap)
                .setContentTitle(paused ? getString(R.string.notification_paused)
                        : getString(R.string.notification_playing))
                .setContentText(text)
                .setContentIntent(openIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false);

        PendingIntent pauseIntent = PendingIntent.getBroadcast(this, 1,
                new Intent(this, ControlReceiver.class).setAction(ControlReceiver.ACTION_PAUSE),
                PendingIntent.FLAG_IMMUTABLE);
        PendingIntent resumeIntent = PendingIntent.getBroadcast(this, 2,
                new Intent(this, ControlReceiver.class).setAction(ControlReceiver.ACTION_RESUME),
                PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stopIntent = PendingIntent.getBroadcast(this, 3,
                new Intent(this, ControlReceiver.class).setAction(ControlReceiver.ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE);

        // Show Continue at a group stop too, not just when paused.
        boolean showContinue = paused || isWaitingForContinue();
        // Actions need an icon id to render in the collapsed notification shade.
        if (showContinue) {
            builder.addAction(new Notification.Action.Builder(
                    android.R.drawable.ic_media_play, "Continue", resumeIntent).build());
        } else {
            builder.addAction(new Notification.Action.Builder(
                    android.R.drawable.ic_media_pause, "Pause", pauseIntent).build());
        }
        builder.addAction(new Notification.Action.Builder(
                android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent).build());
        return builder.build();
    }

    private void showNotification() {
        NotificationManager manager =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        manager.notify(NOTIFICATION_ID, buildNotification(engine == null ? "" : engine.progressText(), false));
        notificationShown = true;
    }

    private void updateNotification(String title, boolean paused) {
        if (!notificationShown) {
            return;
        }
        NotificationManager manager =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }
        manager.notify(NOTIFICATION_ID, buildNotification(title, paused));
    }

    private void dismissNotification() {
        NotificationManager manager =
                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.cancel(NOTIFICATION_ID);
        }
        notificationShown = false;
    }
}
