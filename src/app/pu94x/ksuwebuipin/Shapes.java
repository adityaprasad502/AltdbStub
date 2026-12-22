package app.pu94x.ksuwebuipin;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.Choreographer;
import android.view.View;

/** Material shape library subset: rounded polar shapes that morph into each other. */
final class Shapes {

    private static final int POINTS = 120;

    private Shapes() {}

    /** Appends a shape with {@code lobes} bumps of the given depth; {@code morph} blends two. */
    static void build(Path path, float cx, float cy, float radius, float rotation,
            int lobesA, float depthA, int lobesB, float depthB, float morph) {
        path.rewind();
        for (int i = 0; i < POINTS; i++) {
            double theta = 2 * Math.PI * i / POINTS;
            double a = 1 - depthA * (1 - Math.cos(lobesA * theta)) / 2;
            double b = 1 - depthB * (1 - Math.cos(lobesB * theta)) / 2;
            double r = radius * (a + (b - a) * morph);
            float x = cx + (float) (r * Math.cos(theta + rotation));
            float y = cy + (float) (r * Math.sin(theta + rotation));
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
    }

    /** A static cookie shape holding either a short monogram or an icon. */
    static final class Badge extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final String label;
        private final Drawable icon;
        private final int lobes;

        Badge(Context ctx, int lobes, int background, int foreground, String label, Drawable icon) {
            super(ctx);
            this.lobes = lobes;
            this.label = label;
            this.icon = icon;
            fill.setColor(background);
            text.setColor(foreground);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTypeface(Typeface.create(Typeface.SANS_SERIF, 700, false));
            if (icon != null) icon.setTint(foreground);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float radius = Math.min(cx, cy);
            build(path, cx, cy, radius, 0f, lobes, 0.12f, lobes, 0.12f, 0f);
            canvas.drawPath(path, fill);
            if (icon != null) {
                int half = Math.round(radius * 0.45f);
                icon.setBounds((int) cx - half, (int) cy - half, (int) cx + half, (int) cy + half);
                icon.draw(canvas);
            } else {
                text.setTextSize(radius * 0.72f);
                Paint.FontMetrics fm = text.getFontMetrics();
                canvas.drawText(label, cx, cy - (fm.ascent + fm.descent) / 2f, text);
            }
        }
    }

    /** M3 Expressive contained loading indicator. Animates only while visible. */
    static final class Loader extends View implements Choreographer.FrameCallback {
        private static final int[] LOBES = {10, 9, 5, 2, 8, 4};
        private static final float[] DEPTH = {0.14f, 0.09f, 0.16f, 0.3f, 0.2f, 0.24f};
        private static final long STEP_MS = 650L;

        private final Paint container = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint active = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private boolean running;

        Loader(Context ctx, ThemeTokens t) {
            super(ctx);
            container.setColor(t.primaryContainer);
            active.setColor(t.onPrimaryContainer);
            setContentDescription("Loading");
        }

        @Override
        public void onVisibilityAggregated(boolean visible) {
            super.onVisibilityAggregated(visible);
            if (visible == running) return;
            running = visible;
            if (visible) Choreographer.getInstance().postFrameCallback(this);
            else Choreographer.getInstance().removeFrameCallback(this);
        }

        @Override
        public void doFrame(long frameTimeNanos) {
            invalidate();
            if (running) Choreographer.getInstance().postFrameCallback(this);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float radius = Math.min(cx, cy);
            canvas.drawCircle(cx, cy, radius, container);
            long now = android.os.SystemClock.uptimeMillis();
            int step = (int) ((now / STEP_MS) % LOBES.length);
            int next = (step + 1) % LOBES.length;
            float p = (now % STEP_MS) / (float) STEP_MS;
            // Damped overshoot, so each morph snaps and settles like a spring.
            float morph = (float) (1 - Math.exp(-6 * p) * Math.cos(7 * p));
            float rotation = (float) ((now % 4000L) / 4000.0 * 2 * Math.PI) + morph * 0.6f;
            build(path, cx, cy, radius * 0.64f, rotation,
                    LOBES[step], DEPTH[step], LOBES[next], DEPTH[next], morph);
            canvas.drawPath(path, active);
        }
    }
}
