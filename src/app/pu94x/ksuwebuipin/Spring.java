package app.pu94x.ksuwebuipin;

import android.animation.ValueAnimator;
import android.view.Choreographer;

/** Retargetable spring using the M3 Expressive motion tokens. */
final class Spring implements Choreographer.FrameCallback {

    interface Listener {
        void onValue(float value);
    }

    private final float stiffness;
    private final float dampingRatio;
    private final Listener listener;
    private float value;
    private float velocity;
    private float target;
    private long lastNanos;
    private boolean running;
    private Runnable onRest;

    private Spring(float dampingRatio, float stiffness, float start, Listener listener) {
        this.dampingRatio = dampingRatio;
        this.stiffness = stiffness;
        this.value = start;
        this.target = start;
        this.listener = listener;
    }

    /** md.sys.motion.spring.fast.spatial: presses and shape morphs. */
    static Spring fast(float start, Listener l) {
        return new Spring(0.6f, 800f, start, l);
    }

    /** md.sys.motion.spring.default.spatial: things that move across the screen. */
    static Spring spatial(float start, Listener l) {
        return new Spring(0.8f, 380f, start, l);
    }

    /** md.sys.motion.spring.default.effects: color and opacity, no overshoot. */
    static Spring effects(float start, Listener l) {
        return new Spring(1f, 1600f, start, l);
    }

    void to(float newTarget) {
        to(newTarget, null);
    }

    void to(float newTarget, Runnable whenAtRest) {
        target = newTarget;
        onRest = whenAtRest;
        if (!ValueAnimator.areAnimatorsEnabled()) {
            settle();
        } else if (!running) {
            running = true;
            lastNanos = 0;
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    @Override
    public void doFrame(long now) {
        if (!running) return;
        float dt = lastNanos == 0 ? 1f / 60f : Math.min((now - lastNanos) / 1e9f, 0.064f);
        lastNanos = now;
        float damping = 2f * dampingRatio * (float) Math.sqrt(stiffness);
        for (float left = dt; left > 0f; left -= 0.004f) {
            float h = Math.min(left, 0.004f);
            velocity += (-stiffness * (value - target) - damping * velocity) * h;
            value += velocity * h;
        }
        if (Math.abs(value - target) < 0.002f && Math.abs(velocity) < 0.02f) {
            settle();
        } else {
            listener.onValue(value);
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    private void settle() {
        running = false;
        Choreographer.getInstance().removeFrameCallback(this);
        value = target;
        velocity = 0f;
        listener.onValue(value);
        Runnable done = onRest;
        onRest = null;
        if (done != null) done.run();
    }
}
