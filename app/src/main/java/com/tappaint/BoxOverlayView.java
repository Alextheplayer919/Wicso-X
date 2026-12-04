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
 * The floating region box drawn over the painting app.
 *
 * <p>Safety rules this view enforces:
 * <ul>
 *   <li>A plain tap never changes the box — only a drag that starts on a corner
 *       handle resizes it, and only a drag that starts inside the box moves it.</li>
 *   <li>Outside "edit mode" the whole overlay is {@code FLAG_NOT_TOUCHABLE}, so
 *       taps always fall through to the painting app underneath.</li>
 * </ul>
 */
public final class BoxOverlayView extends View {

    public interface Listener {
        void onBoxChanged(Region box);

        void onDragFinished(Region box);
    }

    private final Paint dimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelBackground = new Paint(Paint.ANTI_ALIAS_FLAG);

    private Region box;
    private float ratio = 1f;
    private int imageWidth;
    private int imageHeight;

    private boolean editing;

    private int activeCorner = RegionMath.NO_CORNER;
    private boolean moving;
    private float downX;
    private float downY;
    private Region startBox;
    private Listener listener;

    public BoxOverlayView(Context context) {
        this(context, null);
    }

    public BoxOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayerType(LAYER_TYPE_SOFTWARE, null);

        dimPaint.setColor(Color.parseColor("#1A000000"));
        dimPaint.setStyle(Paint.Style.FILL);

        borderPaint.setColor(Color.parseColor("#C9A84C"));
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(dp(2));

        handlePaint.setColor(Color.parseColor("#F2EADF"));
        handlePaint.setStyle(Paint.Style.FILL);

        dashPaint.setColor(Color.parseColor("#55C9A84C"));
        dashPaint.setStyle(Paint.Style.STROKE);
        dashPaint.setStrokeWidth(dp(1));
        dashPaint.setPathEffect(new DashPathEffect(new float[]{dp(5), dp(7)}, 0));

        labelPaint.setColor(Color.parseColor("#F2EADF"));
        labelPaint.setTextSize(dp(11));
        labelPaint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL));

        labelBackground.setColor(Color.parseColor("#CC14110E"));
        labelBackground.setStyle(Paint.Style.FILL);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setImage(int width, int height) {
        this.imageWidth = width;
        this.imageHeight = height;
        this.ratio = RegionMath.ratioOf(width, height);
        invalidate();
    }

    /** When false the overlay draws only the box and swallows nothing. */
    public void setEditing(boolean editing) {
        this.editing = editing;
        this.activeCorner = RegionMath.NO_CORNER;
        this.moving = false;
        invalidate();
    }

    public boolean isEditing() {
        return editing;
    }

    public void setBox(Region box) {
        this.box = box;
        invalidate();
    }

    /** @return the current box, or null before the first layout. */
    public Region getBox() {
        return box;
    }

    /** Gives a usable box the first time the overlay is shown. */
    public void ensureBox(int screenWidth, int screenHeight) {
        if (box == null && imageWidth > 0 && imageHeight > 0 && screenWidth > 0) {
            box = RegionMath.fitScreen(imageWidth, imageHeight, screenWidth, screenHeight);
            if (listener != null) {
                listener.onBoxChanged(box);
            }
        }
        invalidate();
    }

    // ---- touch -----------------------------------------------------------

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        // Guard: even if the window is touchable, refuse to act outside edit mode.
        if (!editing) {
            return false;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                downX = event.getX();
                downY = event.getY();
                startBox = box;
                activeCorner = RegionMath.cornerAt(box, Math.round(downX), Math.round(downY), dp(28));
                if (activeCorner != RegionMath.NO_CORNER) {
                    return true;             // resizing from a handle
                }
                moving = box != null && box.contains(Math.round(downX), Math.round(downY));
                // A tap outside both handle and box does nothing at all.
                return moving;
            }

            case MotionEvent.ACTION_MOVE: {
                if (startBox == null) {
                    return false;
                }
                int x = Math.round(event.getX());
                int y = Math.round(event.getY());
                Region updated;
                if (activeCorner != RegionMath.NO_CORNER) {
                    updated = RegionMath.resizeFromCorner(startBox, activeCorner, x, y,
                            ratio, getWidth(), getHeight());
                } else if (moving) {
                    updated = RegionMath.translate(startBox,
                            Math.round(event.getX() - downX), Math.round(event.getY() - downY),
                            getWidth(), getHeight());
                } else {
                    return false;
                }
                if (updated != null && !updated.equals(box)) {
                    box = updated;
                    if (listener != null) {
                        listener.onBoxChanged(box);
                    }
                    invalidate();
                }
                return true;
            }

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                boolean wasEditing = activeCorner != RegionMath.NO_CORNER || moving;
                activeCorner = RegionMath.NO_CORNER;
                moving = false;
                startBox = null;
                if (wasEditing && listener != null && box != null) {
                    listener.onDragFinished(box);
                }
                invalidate();
                return wasEditing;
            }

            default:
                return super.onTouchEvent(event);
        }
    }

    // ---- drawing ---------------------------------------------------------

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (box != null) {
            box = box.clampTo(w, h);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (box == null) {
            return;
        }
        RectF rect = new RectF(box.left, box.top, box.right, box.bottom);

        if (editing) {
            // Dim only the outside, and only while editing, so the artwork stays
            // readable during playback.
            int w = getWidth();
            int h = getHeight();
            canvas.drawRect(0, 0, w, rect.top, dimPaint);
            canvas.drawRect(0, rect.bottom, w, h, dimPaint);
            canvas.drawRect(0, rect.top, rect.left, rect.bottom, dimPaint);
            canvas.drawRect(rect.right, rect.top, w, rect.bottom, dimPaint);

            for (int i = 1; i <= 2; i++) {
                float gx = rect.left + rect.width() * i / 3f;
                float gy = rect.top + rect.height() * i / 3f;
                canvas.drawLine(gx, rect.top, gx, rect.bottom, dashPaint);
                canvas.drawLine(rect.left, gy, rect.right, gy, dashPaint);
            }
        }

        canvas.drawRect(rect, borderPaint);

        if (editing) {
            float r = dp(9);
            corner(canvas, rect.left, rect.top, r);
            corner(canvas, rect.right, rect.top, r);
            corner(canvas, rect.right, rect.bottom, r);
            corner(canvas, rect.left, rect.bottom, r);
            drawLabel(canvas, rect);
        }
    }

    private void corner(Canvas canvas, float x, float y, float r) {
        canvas.drawCircle(x, y, r, handlePaint);
        canvas.drawCircle(x, y, r + dp(1), borderPaint);
    }

    private void drawLabel(Canvas canvas, RectF rect) {
        String text = box.width() + "×" + box.height() + " px";
        if (imageWidth > 0) {
            text += "  ·  1:" + String.format(java.util.Locale.US, "%.2f",
                    (double) box.width() / (double) imageWidth);
        }
        float padding = dp(6);
        float textWidth = labelPaint.measureText(text);
        float textHeight = labelPaint.getTextSize();
        float left = rect.left + dp(10);
        float top = rect.top - textHeight - padding * 1.6f;
        if (top < dp(2)) {
            top = rect.top + dp(10);
        }
        canvas.drawRoundRect(left, top, left + textWidth + padding * 2,
                top + textHeight + padding, dp(6), dp(6), labelBackground);
        canvas.drawText(text, left + padding, top + textHeight + padding / 3f, labelPaint);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
