package com.tappaint;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/**
 * The drag surface for choosing the region box. Draws a dimmed screen with a
 * clear window, and keeps the box locked to the artwork's aspect ratio so the
 * image-pixel to screen mapping stays accurate.
 */
public final class RegionOverlayView extends View {

    private final Paint dimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelBackground = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float ratio = 1f;
    private int imageWidth;
    private int imageHeight;
    private float startX;
    private float startY;
    private boolean dragging;
    private Region current;

    private OnRegionChanged listener;

    public interface OnRegionChanged {
        void onRegionChanged(Region region);
    }

    public RegionOverlayView(Context context) {
        this(context, null);
    }

    public RegionOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayerType(LAYER_TYPE_SOFTWARE, null);

        dimPaint.setColor(Color.parseColor("#B3000000"));
        dimPaint.setStyle(Paint.Style.FILL);

        borderPaint.setColor(Color.parseColor("#C9A84C"));
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(dp(2));
        borderPaint.setShadowLayer(dp(8), 0, 0, Color.parseColor("#66C9A84C"));

        dashPaint.setColor(Color.parseColor("#66C9A84C"));
        dashPaint.setStyle(Paint.Style.STROKE);
        dashPaint.setStrokeWidth(dp(1));
        dashPaint.setPathEffect(new DashPathEffect(new float[]{dp(6), dp(6)}, 0));

        labelPaint.setColor(Color.parseColor("#F2EADF"));
        labelPaint.setTextSize(dp(12));
        labelPaint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL));

        labelBackground.setColor(Color.parseColor("#CC14110E"));
        labelBackground.setStyle(Paint.Style.FILL);
    }

    public void setImage(int width, int height) {
        this.imageWidth = width;
        this.imageHeight = height;
        this.ratio = RegionMath.ratioOf(width, height);
        invalidate();
    }

    public void setRegion(Region region) {
        this.current = region == null || getWidth() == 0
                ? region : region.clampTo(getWidth(), getHeight());
        if (listener != null) {
            listener.onRegionChanged(this.current);
        }
        invalidate();
    }

    public Region region() {
        return current;
    }

    public void setOnRegionChanged(OnRegionChanged listener) {
        this.listener = listener;
    }

    /** Offers the largest correct box as a starting point. */
    public void suggestFullScreen() {
        if (imageWidth <= 0 || imageHeight <= 0 || getWidth() == 0) {
            return;
        }
        current = RegionMath.fitScreen(imageWidth, imageHeight, getWidth(), getHeight());
        if (listener != null) {
            listener.onRegionChanged(current);
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (current != null) {
            current = current.clampTo(w, h);
        } else if (imageWidth > 0) {
            // First layout: show a sensible box so the app is usable at a glance.
            current = RegionMath.fitScreen(imageWidth, imageHeight, w, h);
            if (listener != null) {
                listener.onRegionChanged(current);
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                startX = event.getX();
                startY = event.getY();
                dragging = true;
                current = null;
                invalidate();
                return true;

            case MotionEvent.ACTION_MOVE:
                if (dragging) {
                    current = RegionMath.fitDrag(
                            Math.round(startX), Math.round(startY),
                            Math.round(event.getX()), Math.round(event.getY()),
                            ratio, getWidth(), getHeight());
                    if (listener != null) {
                        listener.onRegionChanged(current);
                    }
                    invalidate();
                }
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                if (current != null && !current.isUsable()) {
                    current = null;
                    if (listener != null) {
                        listener.onRegionChanged(null);
                    }
                }
                if (listener != null && current != null) {
                    listener.onRegionChanged(current);
                }
                invalidate();
                return true;

            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();

        if (current == null) {
            canvas.drawRect(0, 0, w, h, dimPaint);
            drawHint(canvas);
            return;
        }

        RectF box = new RectF(current.left, current.top, current.right, current.bottom);

        // Dim everything outside the box.
        canvas.drawRect(0, 0, w, box.top, dimPaint);
        canvas.drawRect(0, box.bottom, w, h, dimPaint);
        canvas.drawRect(0, box.top, box.left, box.bottom, dimPaint);
        canvas.drawRect(box.right, box.top, w, box.bottom, dimPaint);

        // Thirds guides help place the box on the artwork.
        for (int i = 1; i <= 2; i++) {
            float x = box.left + box.width() * i / 3f;
            float y = box.top + box.height() * i / 3f;
            canvas.drawLine(x, box.top, x, box.bottom, dashPaint);
            canvas.drawLine(box.left, y, box.right, y, dashPaint);
        }

        canvas.drawRect(box, borderPaint);

        // Corner ticks.
        float arm = Math.min(box.width(), box.height()) * 0.12f;
        borderPaint.setStrokeWidth(dp(3));
        canvas.drawLine(box.left, box.top, box.left + arm, box.top, borderPaint);
        canvas.drawLine(box.left, box.top, box.left, box.top + arm, borderPaint);
        canvas.drawLine(box.right, box.bottom, box.right - arm, box.bottom, borderPaint);
        canvas.drawLine(box.right, box.bottom, box.right, box.bottom - arm, borderPaint);
        borderPaint.setStrokeWidth(dp(2));

        drawBoxLabel(canvas, box);
    }

    private void drawBoxLabel(Canvas canvas, RectF box) {
        String text = current.width() + "×" + current.height() + " px";
        if (imageWidth > 0) {
            text = text + "  ·  1:" + String.format(java.util.Locale.US, "%.2f",
                    (double) current.width() / (double) imageWidth);
        }
        float padding = dp(6);
        float textWidth = labelPaint.measureText(text);
        float textHeight = labelPaint.getTextSize();
        float left = box.left + dp(4);
        float top = box.top - textHeight - padding * 2 - dp(4);
        if (top < dp(4)) {
            top = box.top + dp(4);
        }
        canvas.drawRoundRect(left, top, left + textWidth + padding * 2, top + textHeight + padding,
                dp(6), dp(6), labelBackground);
        canvas.drawText(text, left + padding, top + textHeight + padding / 3f, labelPaint);
    }

    private void drawHint(Canvas canvas) {
        String text = "Drag a box over the artwork";
        float textWidth = labelPaint.measureText(text);
        float x = (getWidth() - textWidth) / 2f;
        float y = getHeight() / 2f;
        canvas.drawText(text, x, y, labelPaint);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
