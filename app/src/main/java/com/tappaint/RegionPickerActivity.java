package com.tappaint;

import android.app.Activity;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

/**
 * Full-screen drag surface. The painter opens this while their painting app is
 * not in the foreground, positions the box, and saves the screen coordinates.
 */
public final class RegionPickerActivity extends Activity {

    public static final String EXTRA_HAS_REGION = "has_region";
    public static final String EXTRA_LEFT = "left";
    public static final String EXTRA_TOP = "top";
    public static final String EXTRA_RIGHT = "right";
    public static final String EXTRA_BOTTOM = "bottom";

    private RegionOverlayView overlay;
    private TextView sizeLabel;
    private AppState state;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_region_picker);

        state = AppState.get(this);
        overlay = findViewById(R.id.overlay);
        sizeLabel = findViewById(R.id.picker_size);

        if (!state.hasImage()) {
            // Without artwork there is no aspect ratio to lock to.
            ToastHelper.show(this, "Load your image first.");
            finish();
            return;
        }

        applyImmersiveMode();
        overlay.setImage(state.imageWidth(), state.imageHeight());

        overlay.setOnRegionChanged(region -> {
            if (region == null) {
                sizeLabel.setText("No box yet");
            } else {
                sizeLabel.setText(region.width() + " × " + region.height()
                        + " px  ·  artwork " + state.imageWidth() + " × " + state.imageHeight());
            }
        });

        Region existing = state.region();
        if (existing != null) {
            overlay.post(() -> overlay.setRegion(existing));
        }

        findViewById(R.id.btn_picker_cancel).setOnClickListener(v -> {
            setResult(RESULT_CANCELED);
            finish();
        });

        findViewById(R.id.btn_picker_save).setOnClickListener(v -> {
            Region region = overlay.region();
            if (region == null) {
                ToastHelper.show(this, "Drag a box first.");
                return;
            }
            if (!region.isUsable()) {
                ToastHelper.show(this, "That box is too small — drag a bigger one.");
                return;
            }
            state.setRegion(region);
            ToastHelper.show(this, "Region saved · " + region.width() + "×" + region.height());
            setResult(RESULT_OK);
            finish();
        });
    }

    private void applyImmersiveMode() {
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getWindow().setDecorFitsSystemWindows(false);
        } else {
            //noinspection deprecation
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
    }
}
