package app.pu94x.ksuwebuipin;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/** Square icon preview; when croppable, drag to move and pinch to zoom the image. */
final class CropView extends View {

    private static final float MAX_ZOOM = 6f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final ScaleGestureDetector pinch;
    private Bitmap shown;
    private boolean croppable;
    // Crop state of the last croppable image, kept while a monogram is shown instead.
    private Bitmap image;
    private float zoom;
    private float centerX;
    private float centerY;
    private float lastX;
    private float lastY;

    CropView(Context ctx) {
        super(ctx);
        pinch = new ScaleGestureDetector(ctx, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                zoomAround(d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false);
    }

    void show(Bitmap bitmap, boolean canCrop) {
        shown = bitmap;
        croppable = canCrop;
        if (canCrop && image != bitmap) {
            image = bitmap;
            zoom = 1f;
            centerX = bitmap.getWidth() / 2f;
            centerY = bitmap.getHeight() / 2f;
        }
        invalidate();
    }

    /** The visible square as a bitmap of the given size. */
    Bitmap render(int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        draw(new Canvas(out), size);
        return out;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        draw(canvas, getWidth());
    }

    private void draw(Canvas canvas, int size) {
        if (shown == null) return;
        float side = croppable ? side() : Math.min(shown.getWidth(), shown.getHeight());
        float x = croppable ? centerX : shown.getWidth() / 2f;
        float y = croppable ? centerY : shown.getHeight() / 2f;
        Matrix m = new Matrix();
        m.setTranslate(side / 2f - x, side / 2f - y);
        m.postScale(size / side, size / side);
        canvas.drawBitmap(shown, m, paint);
    }

    /** Edge length of the crop square in image pixels. */
    private float side() {
        return Math.min(image.getWidth(), image.getHeight()) / zoom;
    }

    private void zoomAround(float factor, float focusX, float focusY) {
        float before = side();
        zoom = Math.max(1f, Math.min(MAX_ZOOM, zoom * factor));
        float change = before - side();
        // Keeps the image point under the fingers in place.
        centerX += change * (focusX / getWidth() - 0.5f);
        centerY += change * (focusY / getHeight() - 0.5f);
        clamp();
    }

    private void clamp() {
        float half = side() / 2f;
        centerX = Math.max(half, Math.min(image.getWidth() - half, centerX));
        centerY = Math.max(half, Math.min(image.getHeight() - half, centerY));
        invalidate();
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!croppable) return false;
        getParent().requestDisallowInterceptTouchEvent(true);
        pinch.onTouchEvent(event);

        // Average of the fingers still down, so lifting one does not make the image jump.
        int action = event.getActionMasked();
        int lifting = action == MotionEvent.ACTION_POINTER_UP ? event.getActionIndex() : -1;
        float x = 0f;
        float y = 0f;
        int count = 0;
        for (int i = 0; i < event.getPointerCount(); i++) {
            if (i == lifting) continue;
            x += event.getX(i);
            y += event.getY(i);
            count++;
        }
        x /= count;
        y /= count;
        if (action == MotionEvent.ACTION_MOVE) {
            float perPixel = side() / getWidth();
            centerX -= (x - lastX) * perPixel;
            centerY -= (y - lastY) * perPixel;
            clamp();
        }
        lastX = x;
        lastY = y;
        return true;
    }
}
