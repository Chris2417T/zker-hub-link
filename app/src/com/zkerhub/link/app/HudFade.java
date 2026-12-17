package com.zkerhub.link.app;

/**
 * Smooth ease-in-out fade (0..1) for HUD elements (Blind spot, Speed limit sign, Power bar). Pure Java, zero Android imports.
 * Reversing mid-fade starts smoothly from the current alpha without jumping; snapping skips animation for previews and teardown.
 */
final class HudFade {
    private boolean target;
    private boolean moving;
    private float from;
    private long start;
    private long duration;
    private final long inMs;

    HudFade(boolean initialOn) {
        this(initialOn, Theme.HUD_FADE_IN_MS);
    }

    /** {@code inMs}: how long this one takes to come on; the speed limit sign has its own time (HF3). */
    HudFade(boolean initialOn, long inMs) {
        this.inMs = inMs;
        this.target = initialOn;
        this.from = initialOn ? 1f : 0f;
    }

    /** Transitions toward {@code on} (1f or 0f). Returns true if alpha or animation state changed. */
    boolean set(boolean on, long now, boolean animate) {
        if (!animate) {
            boolean changed = moving || target != on;
            snap(on);
            return changed;
        }
        if (target == on) {
            return false;
        }
        from = value(now);
        target = on;
        start = now;
        duration = on ? inMs : Theme.HUD_FADE_OUT_MS;
        moving = duration > 0L;
        return true;
    }

    /** Current alpha (0f..1f) at {@code now}, clearing {@link #moving} once the transition finishes. */
    float value(long now) {
        if (!moving) {
            return target ? 1f : 0f;
        }
        long elapsed = Math.max(0L, now - start);
        if (elapsed >= duration) {
            moving = false;
            return target ? 1f : 0f;
        }
        float u = elapsed / (float) duration;
        float inv = 1f - u;
        float ease = 1f - inv * inv;
        float to = target ? 1f : 0f;
        return from + (to - from) * ease;
    }

    /** True while the fade is still animating at {@code now} and needs another display frame. */
    boolean active(long now) {
        value(now);
        return moving;
    }

    /** True while the element should still be drawn at {@code now} (alpha > 0). */
    boolean visible(long now) {
        return value(now) > 0f;
    }

    /** Snaps immediately with no animation frames. */
    void snap(boolean on) {
        target = on;
        from = on ? 1f : 0f;
        moving = false;
    }
}
