package com.tappaint;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * The small floating pad: drag it anywhere, tap the button to start or stop
 * playback, and flip between playing and editing the box.
 *
 * <p>Only the pad's own window is touchable — never the box window — so a
 * dispatched tap can never land on the overlay.
 */
public final class ControlPadView extends View {

    public interface Listener {
        void onPlayPause();
    }

    private static final int MODE_START = 0;
    private static final int MODE_STOP = 1;

    private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint accent = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int mode = MODE_START;
    private int boxTaps;
    private String hint = "";
    private Listener listener;

    public ControlPadView(Context context) {
        super(context);
        setLayerType(LAYER_TYPE_SOFTWARE, null);

        background.setColor(Color.parseColor("#E614110E"));
        background.setStyle(Paint.Style.FILL);

        ring.setColor(Color.parseColor("#C9A84C"));
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(dp(1.5f));

        accent.setColor(Color.parseColor("#C9A84C"));
        accent.setStyle(Paint.Style.FILL);

        label.setColor(Color.parseColor("#F2EADF"));
        label.setTextSize(dp(12));
        label.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        label.setTextAlign(Paint.Align.CENTER);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setPlaying(boolean playing) {
        this.mode = playing ? MODE_STOP : MODE_START;
        invalidate();
    }

    public void setHint(String hint) {
        this.hint = hint == null ? "" : hint;
        invalidate();
    }

    public void setBoxTaps(int taps) {
        this.boxTaps = taps;
        invalidate();
    }

    public boolean isPlaying() {
        return mode == MODE_STOP;
    }

    private RectF buttonRect() {
        float size = getWidth() - dp(8);
        return new RectF(dp(4), dp(4), dp(4) + size, dp(4) + size);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int size = Math.round(dp(58));
        setMeasuredDimension(size, size);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() != MotionEvent.ACTION_UP) {
            return true;   // the drag itself is handled by the window
        }
        if (buttonRect().contains(event.getX(), event.getY())) {
            if (listener != null) {
                listener.onPlayPause();
            }
            invalidate();
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        RectF r = buttonRect();
        float cx = r.centerX();
        float cy = r.centerY();
        float radius = r.width() / 2f;

        canvas.drawCircle(cx, cy, radius, background);
        canvas.drawCircle(cx, cy, radius - dp(1), ring);

        if (mode == MODE_STOP) {
            // square = stop
            float half = radius * 0.32f;
            canvas.drawRoundRect(new RectF(cx - half, cy - half, cx + half, cy + half),
                    dp(3), dp(3), accent);
        } else {
            // triangle = start
            android.graphics.Path path = new android.graphics.Path();
            float half = radius * 0.38f;
            path.moveTo(cx - half * 0.7f, cy - half);
            path.lineTo(cx + half, cy);
            path.lineTo(cx - half * 0.7f, cy + half);
            path.close();
            canvas.drawPath(path, accent);
        }
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
