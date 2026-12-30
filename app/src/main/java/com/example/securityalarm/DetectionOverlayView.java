package com.example.securityalarm;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

public final class DetectionOverlayView extends View {

    private final Paint boxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelBackgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF labelBounds = new RectF();
    private List<DetectionBox> detections = new ArrayList<>();
    private float sourceWidth;
    private float sourceHeight;

    public DetectionOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        boxPaint.setStyle(Paint.Style.STROKE);
        boxPaint.setStrokeWidth(dp(2));
        labelBackgroundPaint.setStyle(Paint.Style.FILL);
        labelPaint.setColor(0xFFFFFFFF);
        labelPaint.setTextSize(dp(12));
        labelPaint.setFakeBoldText(true);
        setWillNotDraw(false);
    }

    public void setDetections(List<DetectionBox> boxes, float imageWidth, float imageHeight) {
        detections = new ArrayList<>(boxes);
        sourceWidth = imageWidth;
        sourceHeight = imageHeight;
        invalidate();
    }

    public void clear() {
        detections.clear();
        sourceWidth = 0;
        sourceHeight = 0;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (sourceWidth <= 0 || sourceHeight <= 0 || getWidth() <= 0 || getHeight() <= 0) {
            return;
        }

        float scale = Math.min(getWidth() / sourceWidth, getHeight() / sourceHeight);
        float offsetX = (getWidth() - sourceWidth * scale) / 2f;
        float offsetY = (getHeight() - sourceHeight * scale) / 2f;

        for (DetectionBox detection : detections) {
            int color = detection.moving ? 0xFFFFA64D : 0xFF58B7FF;
            boxPaint.setColor(color);
            labelBackgroundPaint.setColor(detection.moving ? 0xE6A64B00 : 0xE63370A8);
            RectF sourceBox = detection.bounds;
            RectF screenBox = new RectF(
                    offsetX + sourceBox.left * scale,
                    offsetY + sourceBox.top * scale,
                    offsetX + sourceBox.right * scale,
                    offsetY + sourceBox.bottom * scale);
            canvas.drawRoundRect(screenBox, dp(7), dp(7), boxPaint);

            String text = detection.label + " " + Math.round(detection.score * 100) + "%"
                    + (detection.moving ? " · Moving" : "");
            float textWidth = labelPaint.measureText(text);
            float labelLeft = Math.max(0, Math.min(screenBox.left, getWidth() - textWidth - dp(14)));
            float labelTop = Math.max(0, screenBox.top - dp(26));
            labelBounds.set(labelLeft, labelTop, labelLeft + textWidth + dp(14), labelTop + dp(24));
            canvas.drawRoundRect(labelBounds, dp(5), dp(5), labelBackgroundPaint);
            canvas.drawText(text, labelBounds.left + dp(7),
                    labelBounds.bottom - dp(7), labelPaint);
        }
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    public static final class DetectionBox {
        public final String label;
        public final float score;
        public final RectF bounds;
        public final boolean moving;

        public DetectionBox(String label, float score, RectF bounds, boolean moving) {
            this.label = label;
            this.score = score;
            this.bounds = new RectF(bounds);
            this.moving = moving;
        }
    }
}
