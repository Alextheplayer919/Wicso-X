package com.tappaint;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;

/**
 * Keeps the region box and the Start/Stop pad floating over whatever app is on
 * screen — ibisPaint in particular — so you can size the box and drive playback
 * without leaving the canvas.
 *
 * <p>Two separate windows:
 * <ul>
 *   <li><b>Box window</b> — {@code FLAG_NOT_TOUCHABLE} unless the pad is in edit
 *       mode, and never focusable. It cannot swallow a dispatched tap.</li>
 *   <li><b>Pad window</b> — touchable, but small and parked in a corner you drag
 *       it to. Dispatched taps land in the painting app, not here.</li>
 * </ul>
 */
public final class OverlayService extends Service {

    private static final String CHANNEL_ID = "overlay";
    private static final int NOTIFICATION_ID = 43;

    private static boolean running;
    private static OverlayService instance;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private WindowManager windowManager;
    private WindowManager.LayoutParams boxParams;
    private WindowManager.LayoutParams padParams;
    private BoxOverlayView boxView;
    private ControlPadView padView;
    private AppState state;
    private boolean editing;

    public static boolean isRunning() {
        return running;
    }

    /** Lets the accessibility service keep the pad's play/stop state current. */
    public static void refreshPad() {
        OverlayService service = instance;
        if (service != null) {
            service.handler.post(service::refresh);
        }
    }

    /** Screen rectangle of the floating pad, or null when it is hidden. */
    public static Region padArea() {
        OverlayService service = instance;
        if (service == null || service.padView == null || service.padParams == null) {
            return null;
        }
        int x = service.padParams.x;
        int y = service.padParams.y;
        int w = service.padView.getWidth();
        int h = service.padView.getHeight();
        if (w == 0 || h == 0) {
            return null;
        }
        return new Region(x, y, x + w, y + h);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        state = AppState.get(this);
        windowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        startAsForeground();
    }

    /**
     * Android 14+ requires the foreground-service type to be passed explicitly,
     * and the manifest must declare FOREGROUND_SERVICE plus the matching
     * per-type permission (see AndroidManifest.xml).
     */
    private void startAsForeground() {
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && !android.provider.Settings.canDrawOverlays(this)) {
            ToastHelper.show(this, "Allow TapPaint to draw over other apps first.");
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && ControlReceiver.ACTION_STOP.equals(intent.getAction())
                && intent.getBooleanExtra("close", false)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (windowManager == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (boxView == null) {
            addWindows();
        }
        instance = this;
        running = true;
        refresh();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        instance = null;
        if (windowManager != null) {
            if (boxView != null) {
                try {
                    windowManager.removeView(boxView);
                } catch (IllegalArgumentException ignored) {
                    // already gone
                }
            }
            if (padView != null) {
                try {
                    windowManager.removeView(padView);
                } catch (IllegalArgumentException ignored) {
                    // already gone
                }
            }
        }
        boxView = null;
        padView = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ---- windows ---------------------------------------------------------

    private int overlayType() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    private void addWindows() {
        boxView = new BoxOverlayView(this);
        boxView.setImage(state.imageWidth(), state.imageHeight());
        boxView.setBox(state.region());
        boxView.setListener(new BoxOverlayView.Listener() {
            @Override
            public void onBoxChanged(Region box) {
                // Live update only; nothing is persisted mid-drag.
                padView.setBoxTaps(Counter.activeTaps(state, box));
            }

            @Override
            public void onDragFinished(Region box) {
                state.setRegion(box);
                updateBoxTouchability();
                padView.setBoxTaps(Counter.activeTaps(state, box));
                ToastHelper.show(OverlayService.this,
                        "Box " + box.width() + "×" + box.height() + " saved");
            }
        });

        // Never focusable: no IME, no back-key capture over the painting app.
        boxParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        boxParams.gravity = Gravity.TOP | Gravity.START;

        windowManager.addView(boxView, boxParams);

        padView = new ControlPadView(this);
        padView.setListener(this::togglePlayback);

        padParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        padParams.gravity = Gravity.TOP | Gravity.START;
        padParams.x = dp(16);
        padParams.y = dp(120);

        padView.setOnTouchListener(new DragToMove());
        windowManager.addView(padView, padParams);

        boxView.post(() -> {
            int w = boxView.getWidth();
            int h = boxView.getHeight();
            // The window is laid out in screen space, so the saved box is used as is.
            if (state.region() == null) {
                boxView.ensureBox(w, h);
                if (state.region() == null && boxView.getBox() != null) {
                    state.setRegion(boxView.getBox());
                }
            } else {
                boxView.setBox(state.region());
            }
            padView.setBoxTaps(Counter.activeTaps(state, state.region()));
            updateBoxTouchability();
        });
    }

    /**
     * The box window is touchable only while editing, and never focusable.
     * During playback it is NOT_TOUCHABLE, so every dispatched tap passes
     * straight through to the painting app.
     */
    private void updateBoxTouchability() {
        if (boxView == null || boxParams == null) {
            return;
        }
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        if (!editing) {
            flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        }
        boxParams.flags = flags;
        try {
            windowManager.updateViewLayout(boxView, boxParams);
        } catch (IllegalArgumentException ignored) {
            // view removed between edits
        }
        boxView.setEditing(editing);
    }

    // ---- controls --------------------------------------------------------

    private void togglePlayback() {
        if (TapAccessibilityService.isPlaying()) {
            TapAccessibilityService.requestStop(this);
            refresh();
            return;
        }
        // Playback needs a saved box; commit what is on screen first.
        if (boxView.getBox() != null) {
            state.setRegion(boxView.getBox());
        }
        String blocked = state.newEngine().startBlockReason();
        if (blocked != null) {
            ToastHelper.show(this, blocked);
            return;
        }
        editing = false;
        updateBoxTouchability();
        TapAccessibilityService.requestStart(this);
        refresh();
    }

    /** Switches between editing the box and leaving it inert for playback. */
    public void setEditing(boolean on) {
        editing = on;
        updateBoxTouchability();
        refresh();
    }

    public boolean isEditing() {
        return editing;
    }

    private void refresh() {
        if (padView == null) {
            return;
        }
        boolean playing = TapAccessibilityService.isPlaying()
                || TapAccessibilityService.isPaused()
                || TapAccessibilityService.isWaitingForContinue();
        padView.setPlaying(playing);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    // ---- pad dragging ----------------------------------------------------

    private final class DragToMove implements View.OnTouchListener {
        private int startX;
        private int startY;
        private float touchX;
        private float touchY;
        private long downAt;
        private boolean moved;

        @Override
        public boolean onTouch(View view, MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startX = padParams.x;
                    startY = padParams.y;
                    touchX = event.getRawX();
                    touchY = event.getRawY();
                    downAt = System.currentTimeMillis();
                    moved = false;
                    return false;   // let the pad handle its own click

                case MotionEvent.ACTION_MOVE:
                    int dx = Math.round(event.getRawX() - touchX);
                    int dy = Math.round(event.getRawY() - touchY);
                    if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) {
                        moved = true;
                    }
                    if (moved) {
                        padParams.x = Math.max(0, startX + dx);
                        padParams.y = Math.max(0, startY + dy);
                        try {
                            windowManager.updateViewLayout(padView, padParams);
                        } catch (IllegalArgumentException ignored) {
                            // removed
                        }
                    }
                    return moved;

                case MotionEvent.ACTION_UP:
                    return moved;
                default:
                    return false;
            }
        }
    }

    // ---- notification (keeps the service alive) --------------------------

    private Notification buildNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL_ID,
                        getString(R.string.overlay_channel_name),
                        NotificationManager.IMPORTANCE_MIN);
                channel.setDescription(getString(R.string.overlay_channel_description));
                channel.setShowBadge(false);
                manager.createNotificationChannel(channel);
            }
        }

        Intent open = new Intent(this, MainActivity.class);
        PendingIntent openIntent = PendingIntent.getActivity(
                this, 0, open, PendingIntent.FLAG_IMMUTABLE);
        PendingIntent closeIntent = PendingIntent.getService(this, 1,
                new Intent(this, OverlayService.class)
                        .setAction(ControlReceiver.ACTION_STOP)
                        .putExtra("close", true),
                PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);

        builder.setSmallIcon(R.drawable.ic_stat_tap)
                .setContentTitle("Box is on the canvas")
                .setContentText("Drag the pad's handles in the app to edit; the box itself stays inert.")
                .setContentIntent(openIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_close_clear_cancel, "Hide box", closeIntent).build());
        return builder.build();
    }

    /** Small helper so the pad can show how many taps will fire. */
    static final class Counter {
        static int activeTaps(AppState state, Region box) {
            PlaybackEngine engine = state.newEngine();
            engine.setBox(box);
            return engine.countActiveTaps();
        }
    }
}
