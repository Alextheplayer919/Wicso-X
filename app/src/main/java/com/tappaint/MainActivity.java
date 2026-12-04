package com.tappaint;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.IOException;
import java.util.List;

/**
 * The whole setup screen: load artwork, show the floating box, load a script,
 * adjust the delay, play. Deliberately one scrollable page — no navigation.
 */
public final class MainActivity extends Activity implements TapAccessibilityService.PlaybackListener {

    private static final int REQUEST_IMAGE = 101;
    private static final int REQUEST_SCRIPT = 102;

    private AppState state;

    private TextView serviceStatus;
    private TextView imageStatus;
    private ImageView imagePreview;
    private View imagePreviewFrame;
    private TextView regionStatus;
    private TextView scriptStatus;
    private TextView scriptDetail;
    private TextView delayLabel;
    private TextView progressLabel;
    private TextView continueHint;
    private Button startButton;
    private Button pauseButton;
    private Button stopButton;
    private Button continueButton;

    private boolean serviceOn;
    private String blockedReason;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        state = AppState.get(this);

        serviceStatus = findViewById(R.id.service_status);
        imageStatus = findViewById(R.id.image_status);
        imagePreview = findViewById(R.id.image_preview);
        imagePreviewFrame = findViewById(R.id.image_preview_frame);
        regionStatus = findViewById(R.id.region_status);
        scriptStatus = findViewById(R.id.script_status);
        scriptDetail = findViewById(R.id.script_detail);
        delayLabel = findViewById(R.id.delay_label);
        progressLabel = findViewById(R.id.progress_label);
        continueHint = findViewById(R.id.continue_hint);
        startButton = findViewById(R.id.btn_start);
        pauseButton = findViewById(R.id.btn_pause);
        stopButton = findViewById(R.id.btn_stop);
        continueButton = findViewById(R.id.btn_continue);

        findViewById(R.id.btn_accessibility)
                .setOnClickListener(v -> openAccessibilitySettings());
        findViewById(R.id.btn_image).setOnClickListener(v -> pickImage());
        findViewById(R.id.btn_image_clear).setOnClickListener(v -> clearImage());
        findViewById(R.id.btn_region).setOnClickListener(v -> showOverlay());
        findViewById(R.id.btn_region_clear).setOnClickListener(v -> clearRegion());
        findViewById(R.id.btn_load).setOnClickListener(v -> pickScript());

        startButton.setOnClickListener(v -> TapAccessibilityService.requestStart(this));
        pauseButton.setOnClickListener(v -> TapAccessibilityService.requestPause(this));
        stopButton.setOnClickListener(v -> TapAccessibilityService.requestStop(this));
        continueButton.setOnClickListener(v -> TapAccessibilityService.requestContinue(this));

        SeekBar seek = findViewById(R.id.delay_seek);
        seek.setMax(390); // 5 ms steps above the 50 ms floor, up to 2000 ms
        seek.setProgress((int) ((state.delayMs() - AppState.MIN_DELAY_MS) / 5));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                long delay = AppState.MIN_DELAY_MS + progress * 5L;
                delayLabel.setText("Delay between taps: " + delay + " ms");
                if (fromUser) {
                    state.setDelayMs(delay);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });

        requestNotificationPermission();
        refreshAll();
    }

    /**
     * Android 13+ blocks notifications unless the permission is granted. Without
     * it the Pause/Stop buttons in the shade never appear, so ask on first run.
     */
    private void requestNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1001);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        TapAccessibilityService.addListener(this);
        refreshAll();
    }

    @Override
    protected void onPause() {
        TapAccessibilityService.removeListener(this);
        super.onPause();
    }

    // ---- refresh ---------------------------------------------------------

    private void refreshAll() {
        refreshService();
        refreshImage();
        refreshRegion();
        refreshScript();
        refreshDelay();
        refreshControls();
    }

    private void refreshService() {
        boolean on = TapAccessibilityService.isRunning();
        serviceStatus.setText(on ? R.string.status_on : R.string.status_off);
        serviceStatus.setTextColor(getColor(on ? R.color.accent : R.color.text_primary));
    }

    private void refreshImage() {
        if (!state.hasImage()) {
            imageStatus.setText("No image loaded — taps cannot be converted yet.");
            imageStatus.setTextColor(getColor(R.color.text_secondary));
            imagePreviewFrame.setVisibility(View.GONE);
            return;
        }
        imageStatus.setText(state.imageName() == null ? "Artwork loaded"
                : state.imageName());
        imageStatus.setTextColor(getColor(R.color.text_primary));

        android.graphics.Bitmap preview = Artwork.loadPreview(this, 720);
        if (preview != null) {
            imagePreview.setImageBitmap(preview);
            imagePreviewFrame.setVisibility(View.VISIBLE);
        } else {
            imagePreviewFrame.setVisibility(View.GONE);
        }
    }

    private void refreshRegion() {
        Region region = state.region();
        if (region == null) {
            regionStatus.setText("No region chosen — taps are blocked.");
            regionStatus.setTextColor(getColor(R.color.text_secondary));
            return;
        }
        if (!state.hasImage()) {
            regionStatus.setText("Region " + region.width() + " × " + region.height() + " px");
            regionStatus.setTextColor(getColor(R.color.text_primary));
            return;
        }
        float scale = (float) region.width() / (float) state.imageWidth();
        boolean ratioOk = RegionMath.matchesRatio(region, state.imageWidth(), state.imageHeight(), 0.05f);
        String line = region.width() + " × " + region.height() + " px"
                + "  ·  artwork scaled 1:" + String.format(java.util.Locale.US, "%.2f", scale);
        if (!ratioOk) {
            line = line + "  ·  ratio drifted, redraw the box";
        }
        regionStatus.setText(line);
        regionStatus.setTextColor(getColor(ratioOk ? R.color.text_primary : R.color.accent));
    }

    private void refreshScript() {
        TapScript script = state.script();
        if (script.isEmpty()) {
            scriptStatus.setText("No script loaded.");
            scriptStatus.setTextColor(getColor(R.color.text_secondary));
            scriptDetail.setVisibility(View.GONE);
            return;
        }
        scriptStatus.setText(Numbers.plural(script.tapCount(), "tap", "taps")
                + " in " + Numbers.plural(script.groupCount(), "group", "groups"));
        scriptStatus.setTextColor(getColor(R.color.text_primary));

        PlaybackEngine counter = state.newEngine();
        int outside = counter.countOutOfImageTaps();
        int active = counter.countActiveTaps();

        StringBuilder detail = new StringBuilder();
        if (state.hasImage()) {
            detail.append(active).append(" of ").append(script.tapCount())
                    .append(" taps land on the artwork");
            if (outside > 0) {
                detail.append("  ·  ").append(outside).append(" outside the image");
            }
        } else {
            detail.append("Load the artwork to check these taps.");
        }
        List<String> warnings = script.warnings;
        if (!warnings.isEmpty()) {
            detail.append("\n").append(warnings.size())
                    .append(warnings.size() == 1 ? " line skipped: " : " lines skipped: ")
                    .append(warnings.get(0));
        }
        scriptDetail.setText(detail.toString());
        scriptDetail.setVisibility(View.VISIBLE);
        scriptDetail.setTextColor(getColor(warnings.isEmpty()
                ? R.color.text_secondary : R.color.accent));
    }

    private void refreshDelay() {
        delayLabel.setText("Delay between taps: " + state.delayMs() + " ms");
    }

    private void refreshControls() {
        serviceOn = TapAccessibilityService.isRunning();
        PlaybackEngine probe = state.newEngine();
        blockedReason = probe.startBlockReason();

        startButton.setEnabled(serviceOn && blockedReason == null);
        startButton.setAlpha(startButton.isEnabled() ? 1f : 0.45f);

        boolean playing = TapAccessibilityService.isPlaying();
        boolean paused = TapAccessibilityService.isPaused();
        boolean waiting = TapAccessibilityService.isWaitingForContinue();

        pauseButton.setVisibility(waiting ? View.GONE : View.VISIBLE);
        pauseButton.setEnabled(playing);
        pauseButton.setAlpha(playing ? 1f : 0.45f);
        continueButton.setVisibility(waiting ? View.VISIBLE : View.GONE);
        stopButton.setEnabled(playing || paused || waiting);
        stopButton.setAlpha(stopButton.isEnabled() ? 1f : 0.45f);
        continueHint.setVisibility(waiting ? View.VISIBLE : View.GONE);

        refreshProgressLine(serviceOn, probe);
    }

    private void refreshProgressLine(boolean accessibilityOn, PlaybackEngine probe) {
        if (!accessibilityOn) {
            progressLabel.setText("Turn on the accessibility service to play.");
            return;
        }
        if (blockedReason != null) {
            progressLabel.setText(blockedReason);
            return;
        }
        String last = TapAccessibilityService.lastStatus();
        if (!TextUtils.isEmpty(last) && !"Idle".equals(last)) {
            progressLabel.setText(last);
            return;
        }
        progressLabel.setText(probe.countActiveTaps() + " of " + probe.tapCount()
                + " taps will land on the artwork.");
    }

    // ---- actions ---------------------------------------------------------

    private void openAccessibilitySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            ToastHelper.show(this, "Find TapPaint and turn it on.");
        } catch (ActivityNotFoundException e) {
            ToastHelper.show(this, "Could not open accessibility settings on this device.");
        }
    }

    private void pickImage() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        startActivityForResult(intent, REQUEST_IMAGE);
    }

    private void clearImage() {
        state.clearImage();
        state.setRegion(null);
        refreshAll();
    }

    /** Draws the box and the Start/Stop pad over other apps. */
    private void showOverlay() {
        if (!state.hasImage()) {
            ToastHelper.show(this, "Load your image first so the box can lock to its ratio.");
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            ToastHelper.show(this, "Allow TapPaint to draw over other apps, then press again.");
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (ActivityNotFoundException e) {
                ToastHelper.show(this, "Could not open the draw-over-apps setting.");
            }
            return;
        }
        Intent intent = new Intent(this, OverlayService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
        ToastHelper.show(this, "Box shown — switch to ibisPaint, then use the pad.");
    }

    private void hideOverlay() {
        stopService(new Intent(this, OverlayService.class));
        refreshRegion();
        refreshControls();
    }

    private void clearRegion() {
        state.setRegion(null);
        hideOverlay();
        refreshRegion();
        refreshControls();
    }

    private void pickScript() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/plain");
        startActivityForResult(intent, REQUEST_SCRIPT);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK) {
            return;
        }
        if (requestCode == REQUEST_IMAGE && data != null && data.getData() != null) {
            importImage(data.getData());
        } else if (requestCode == REQUEST_SCRIPT && data != null && data.getData() != null) {
            importScript(data.getData());
        }
    }

    private void importImage(Uri uri) {
        String name = displayName(uri);
        try {
            Artwork artwork = state.importArtwork(uri, name);
            ToastHelper.show(this, "Image " + artwork.width + " × " + artwork.height
                    + " — position the box over it in your painting app.");
            refreshAll();
            showOverlay();
        } catch (IOException e) {
            ToastHelper.show(this, e.getMessage() == null
                    ? "Could not read that image." : e.getMessage());
        }
    }

    private void importScript(Uri uri) {
        try {
            state.importScriptFile(uri);
            TapScript script = state.script();
            ToastHelper.show(this, Numbers.plural(script.tapCount(), "tap", "taps")
                    + " loaded in " + Numbers.plural(script.groupCount(), "group", "groups") + ".");
            refreshScript();
            refreshControls();
        } catch (IOException e) {
            ToastHelper.show(this, "Could not read that script.");
        }
    }

    private String displayName(Uri uri) {
        String name = uri.getLastPathSegment();
        if (TextUtils.isEmpty(name)) {
            return "artwork";
        }
        int slash = name.lastIndexOf('/');
        return slash >= 0 ? name.substring(slash + 1) : name;
    }

    // ---- playback listener ------------------------------------------------

    @Override
    public void onPlayback(PlaybackEngine.State playbackState, String statusLine) {
        runOnUiThread(() -> {
            progressLabel.setText(statusLine);
            refreshControls();
        });
    }
}
