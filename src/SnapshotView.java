package ru.pmtools.holsttablet;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/** Read-only offline viewport. All touch handling stays inside this view. */
final class SnapshotView extends View {
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final GestureDetector gestures;
    private final ScaleGestureDetector pinch;
    private Bitmap image;
    private float zoom = 1, x, y;

    SnapshotView(Context context) {
        super(context);
        setBackgroundColor(0xff101b2d);
        setContentDescription("Сохранённый фрагмент. Двойное касание меняет масштаб.");
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                scale(zoom * d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) { return performClick(); }
            @Override public boolean onDoubleTap(MotionEvent e) {
                scale(zoom > 1 ? 1 : 2.5f, e.getX(), e.getY());
                return true;
            }
            @Override public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (!pinch.isInProgress()) {
                    x -= dx;
                    y -= dy;
                    invalidate();
                }
                return true;
            }
        });
    }

    void display(Bitmap bitmap) {
        image = bitmap;
        x = y = 0;
        zoom = 1;
        invalidate();
    }

    private void scale(float next, float focusX, float focusY) {
        next = Math.max(1, Math.min(6, next));
        x += (focusX - getWidth()/2f - x) * (1 - next/zoom);
        y += (focusY - getHeight()/2f - y) * (1 - next/zoom);
        zoom = next;
        invalidate();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        pinch.onTouchEvent(event);
        gestures.onTouchEvent(event);
        return true;
    }

    @Override public boolean performClick() { return super.performClick(); }

    @Override protected void onDraw(Canvas canvas) {
        if (image == null) return;
        float w = image.getWidth(), h = image.getHeight();
        float ratio = zoom * Math.min(getWidth()/w, getHeight()/h);
        float dx = Math.max(0, (ratio*w - getWidth()) / 2);
        float dy = Math.max(0, (ratio*h - getHeight()) / 2);
        x = Math.max(-dx, Math.min(dx, x));
        y = Math.max(-dy, Math.min(dy, y));
        canvas.translate(getWidth()/2f + x, getHeight()/2f + y);
        canvas.scale(ratio, ratio);
        canvas.drawBitmap(image, -w/2, -h/2, paint);
    }
}
