package com.zkerhub.link.app;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;
import android.view.ViewGroup;

/**
 * The only class that animates or waits (DECISIONS S48 G4, ProbeTests checks it): effect opacity, the frame loop and
 * the repeating and one-shot timers. Opacity is worked out from the clock on every frame, never from an animator, so
 * the system's animator duration scale cannot change it (G5). All times come from {@link Theme}.
 */
final class Anim {
    private static Handler handler;
    private static int frameLoops;
    private static int sampleLoops;

    private Anim() {
    }

    /** A source of time in milliseconds, so the effect and the chime can be tested with a clock of their own. */
    interface Clock {
        long now();
    }

    /** Milliseconds since boot, the one clock of the app part. */
    static long now() {
        return SystemClock.elapsedRealtime();
    }

    /** False when Android's "remove animations" is on: a page that moves its values checks this and then changes them at once (charging-page CP24g). */
    static boolean motionOn() {
        return android.animation.ValueAnimator.areAnimatorsEnabled();
    }

    /** Frame loops running now; a test of the cleanup counts these. */
    static int frameLoops() {
        return frameLoops;
    }

    private static Handler handler() {
        if (handler == null) {
            handler = new Handler(Looper.getMainLooper());
        }
        return handler;
    }

    /** Runs {@code r} once after a Theme timing. There is no raw delay: every wait is named in {@link Theme.Timing}. */
    static void after(Theme.Timing delay, Runnable r) {
        handler().postDelayed(r, delay.ms);
    }

    static void cancel(Runnable r) {
        handler().removeCallbacks(r);
    }

    /** How long to wait, asked each time it is needed, so a loop can follow a setting and no method here takes a number (S56). */
    interface Delay {
        long ms();
    }

    /** Where a delayed run is queued: the main handler in the app, a queue of its own in a test. */
    interface Poster {
        void post(Runnable r, Delay delay);

        void cancel(Runnable r);
    }

    /** The poster of the main handler, which the app's loops and timers use. */
    static Poster poster() {
        return new Poster() {
            @Override
            public void post(Runnable r, Delay delay) {
                handler().postDelayed(r, delay.ms());
            }

            @Override
            public void cancel(Runnable r) {
                handler().removeCallbacks(r);
            }
        };
    }

    /** Sampling loops running now; a test of the cleanup counts these (SP17). */
    static int sampleLoops() {
        return sampleLoops;
    }

    /**
     * Calls {@code r} again a fixed delay after the last call has ended (SP17), so a slow call is followed at once, never queued behind itself:
     * at most one run is waiting. A call that throws does not end the loop. Starting twice keeps one loop.
     */
    static final class Loop implements Runnable {
        private final Delay delay;
        private final Runnable r;
        private final Poster poster;
        private boolean running;

        Loop(Delay delay, Runnable r) {
            this(delay, r, poster());
        }

        Loop(Delay delay, Runnable r, Poster poster) {
            this.delay = delay;
            this.r = r;
            this.poster = poster;
        }

        void start() {
            if (!running) {
                running = true;
                sampleLoops++;
                poster.post(this, delay);
            }
        }

        void stop() {
            if (running) {
                running = false;
                sampleLoops--;
                poster.cancel(this);
            }
        }

        @Override
        public void run() {
            if (!running) {
                return;
            }
            try {
                r.run();
            } finally {
                if (running) {
                    poster.post(this, delay);
                }
            }
        }
    }

    /** Calls {@code r} once after the delay, unless stopped first; starting again moves it. */
    static final class Once implements Runnable {
        private final Delay delay;
        private final Runnable r;
        private final Poster poster;
        private boolean pending;

        Once(Delay delay, Runnable r) {
            this(delay, r, poster());
        }

        Once(Delay delay, Runnable r, Poster poster) {
            this.delay = delay;
            this.r = r;
            this.poster = poster;
        }

        void start() {
            stop();
            pending = true;
            poster.post(this, delay);
        }

        void stop() {
            if (pending) {
                pending = false;
                poster.cancel(this);
            }
        }

        @Override
        public void run() {
            if (pending) {
                pending = false;
                r.run();
            }
        }
    }

    /**
     * Opacity of the warning effects (G5, G6) and the phase of the pulse. A change of state starts a straight line
     * from the current opacity: ON rises to 1 over the rise time, FADING falls to 0 over the fade time, OFF and PENDING
     * are 0 at once. The pulse starts when the warning leaves OFF or PENDING and stops at OFF.
     */
    static final class Fx {
        private Output.State state = Output.State.OFF;
        private float from;
        private float to;
        private long start;
        private long duration;
        private final Grow size;
        private long pulseStart;
        private boolean pulsing;
        private final Clock clock;

        /** The effect reads time from this clock: no method takes a number (S56). */
        Fx(Clock clock) {
            this.clock = clock;
            this.size = new Grow(clock);
        }

        /** Back to OFF and still, with no motion: a preview that was left. */
        void reset() {
            state = Output.State.OFF;
            from = 0;
            to = 0;
            duration = 0;
            pulsing = false;
            size.reset();
        }

        void update(Output.State next) {
            size.set(next == Output.State.ON);
            if (next == state) {
                return;
            }
            long now = clock.now();
            float current = alpha();
            state = next;
            start = now;
            if (next == Output.State.ON) {
                from = current;
                to = 1;
                duration = Theme.Timing.RISE.ms;
                if (!pulsing) {
                    pulsing = true;
                    pulseStart = now;
                }
            } else if (next == Output.State.FADING) {
                from = current;
                to = 0;
                duration = Theme.Timing.FADE.ms;
            } else {
                from = 0;
                to = 0;
                duration = 0;
                pulsing = false;
            }
        }

        float alpha() {
            if (duration <= 0) {
                return to;
            }
            float t = (clock.now() - start) / (float) duration;
            t = Math.max(0, Math.min(1, t));
            return from + (to - from) * t;
        }

        /** How far the sign and its number have grown, 0 (normal) to 1 (large): its own eased motion, apart from the opacity (S141). */
        float grow() {
            return size.progress();
        }

        /** 0 to 1 within the pulse cycle; 0 while not pulsing. */
        float phase() {
            if (!pulsing) {
                return 0;
            }
            long period = Theme.Timing.PULSE.ms;
            long since = Math.max(0, clock.now() - pulseStart);
            return (since % period) / (float) period;
        }

        /** True while something is moving: a ramp or the pulse. */
        boolean active() {
            return pulsing || alpha() != to || size.active();
        }
    }

    /**
     * The size of the warning sign, 0 (normal) to 1 (large), eased on its own (S141). Growing takes the grow time and shrinking
     * the fade time, each scaled by the distance left to go; a turn-round starts from where the size is now, so it never jumps.
     * It is read from the clock, never from an animator.
     */
    static final class Grow {
        private final Clock clock;
        private boolean large;
        private float from;
        private long start;

        Grow(Clock clock) {
            this.clock = clock;
        }

        /** To normal at once, with no motion. */
        void reset() {
            large = false;
            from = 0;
        }

        /** Sets the target; the same target again changes nothing. */
        void set(boolean next) {
            if (next == large) {
                return;
            }
            from = progress();
            start = clock.now();
            large = next;
        }

        float progress() {
            float to = large ? 1 : 0;
            double span = (large ? Theme.Timing.GROW.ms : Theme.Timing.FADE.ms) * Math.abs(to - from);
            double t = span <= 0 ? 1 : (clock.now() - start) / span;
            if (t >= 1) {
                return to;
            }
            return from + (to - from) * (float) Ease.bezier(Math.max(0, t));
        }

        /** True while it is moving; false once it has reached its target, so nothing needs a frame. */
        boolean active() {
            return progress() != (large ? 1 : 0);
        }
    }

    /**
     * A level that follows a yes or no: it rises over the rise time and falls over the fade time, in a straight line from where
     * it is, so it is never a step (S22, S28).
     */
    static final class Level {
        private final Clock clock;
        private boolean on;
        private float from;
        private long start;

        Level(Clock clock) {
            this.clock = clock;
        }

        void set(boolean next) {
            if (next == on) {
                return;
            }
            from = alpha();
            start = clock.now();
            on = next;
        }

        float alpha() {
            long span = on ? Theme.Timing.RISE.ms : Theme.Timing.FADE.ms;
            float t = span <= 0 ? 1 : Math.max(0, Math.min(1, (clock.now() - start) / (float) span));
            float to = on ? 1 : 0;
            return from + (to - from) * t;
        }

        boolean active() {
            return alpha() != (on ? 1 : 0);
        }
    }

    /**
     * How far the quick panel is open, 0 (closed) to 1 (open), for its open and close motion (S78). A change of target starts
     * a new run from where the panel is now, so a turn-round never jumps: opening eases out over the open time, closing
     * eases in over the close time, each scaled by the distance left to go. It is read from the clock, never from an animator.
     */
    static final class Reveal {
        private final Clock clock;
        private boolean open;
        private float from;
        private long start;

        Reveal(Clock clock) {
            this.clock = clock;
        }

        void set(boolean next) {
            if (next == open) {
                return;
            }
            from = progress();
            start = clock.now();
            open = next;
        }

        /** Back to closed and still, for a panel that was taken away. */
        void reset() {
            open = false;
            from = 0;
        }

        float progress() {
            float to = open ? 1 : 0;
            double span = (open ? Theme.Timing.PANEL_OPEN.ms : Theme.Timing.PANEL_CLOSE.ms) * Math.abs(to - from);
            double t = span <= 0 ? 1 : (clock.now() - start) / span;
            if (t >= 1) {
                return to;
            }
            t = Math.max(0, t);
            double eased = open ? 1 - Math.pow(1 - t, Theme.EASE_POWER) : Math.pow(t, Theme.EASE_POWER);
            return from + (to - from) * (float) eased;
        }

        /** True while it is moving; false once it has reached its target, so nothing needs a frame. */
        boolean active() {
            return progress() != (open ? 1 : 0);
        }
    }

    /**
     * How far the rail's list is open, 0 (closed) to 1 (open) (S93, S96). A change of target starts a new run from where the
     * list is now, over the slide time scaled by the distance left, so a turn-round never jumps in height or in the chevron's
     * angle. It eases in and out and is read from the clock, never from an animator. {@link #snap} jumps without a motion.
     */
    static final class Slide {
        private final Clock clock;
        private final Theme.Timing span;
        private boolean open;
        private float from;
        private long start;
        /** How long the run that is on its way lasts, in ms: the span times the distance it had to go; 0 when none is (S178). */
        private double run;

        Slide(Clock clock) {
            this(clock, Theme.Timing.RAIL_SLIDE);
        }

        /** A slide over another timing: the toggle's turn round the sign uses {@link Theme.Timing#RAIL_TURN} (S145). */
        Slide(Clock clock, Theme.Timing span) {
            this.clock = clock;
            this.span = span;
        }

        boolean target() {
            return open;
        }

        /** Sets the target; the same target again changes nothing, so a repeated order never restarts a motion. */
        void set(boolean next) {
            if (next == open) {
                return;
            }
            from = progress();
            start = clock.now();
            open = next;
            run = span.ms * Math.abs((open ? 1 : 0) - from);
        }

        /** To the target at once, with no motion: a rail that comes back from its edge tab, or a first draw. */
        void snap(boolean next) {
            open = next;
            from = next ? 1 : 0;
            run = 0;
        }

        float progress() {
            float to = open ? 1 : 0;
            double length = span.ms * Math.abs(to - from);
            double t = length <= 0 ? 1 : (clock.now() - start) / length;
            if (t >= 1) {
                return to;
            }
            t = Math.max(0, t);
            double eased = t < 0.5 ? 0.5 * Math.pow(2 * t, Theme.EASE_POWER) : 1 - 0.5 * Math.pow(2 * (1 - t), Theme.EASE_POWER);
            return from + (to - from) * (float) eased;
        }

        /** True from the set that changes the target until the span times the distance has run, by the clock and not by the value; a snap ends it at once, so nothing needs a frame (S178). */
        boolean active() {
            return run > 0 && clock.now() - start < run;
        }
    }

    /** A place in pixels, left and top: what {@link Glide} is told, since Anim's methods take no number (S56). */
    static final class Place {
        float x;
        float y;
    }

    /**
     * The HUD sign's glide from one mode's place to another's (S129d, S131): from where the sign is now to the new place over
     * {@link Theme#HUD_MODE_GLIDE_MS} on the cubic-bezier {@link Theme#MODE_MOVE_EASE}. A new target mid-glide starts again from the
     * place shown, so nothing jumps; the same target again changes nothing. Read from the clock, never from an animator. Both
     * ends are exact: no overshoot, and once finished the place is the target to the pixel.
     */
    static final class Glide {
        private final Clock clock;
        private final Place from = new Place();
        private final Place target = new Place();
        private long start;
        private boolean moving;

        Glide(Clock clock) {
            this.clock = clock;
        }

        /** To the place at once, with no motion: a first reading, a HUD that was off, or the page's own edit. */
        void snap(Place at) {
            from.x = at.x;
            from.y = at.y;
            target.x = at.x;
            target.y = at.y;
            moving = false;
        }

        /** Glides to the place; false (nothing restarts) when it is already the target. */
        boolean to(Place at) {
            if (at.x == target.x && at.y == target.y) {
                return false;
            }
            from.x = x();
            from.y = y();
            target.x = at.x;
            target.y = at.y;
            start = clock.now();
            moving = true;
            return true;
        }

        /**
         * The share of the way gone, eased, 0 to 1: the cubic-bezier through (0,0), (x1,y1), (x2,y2), (1,1) read as y at the share of
         * the time. The curve is solved for its parameter by bisection.
         */
        private double eased() {
            double t = (clock.now() - start) / (double) Theme.HUD_MODE_GLIDE_MS;
            if (t >= 1) {
                return 1;
            }
            if (t <= 0) {
                return 0;
            }
            float[] p = Theme.MODE_MOVE_EASE;
            double dx = p[2] - p[0];
            double cx = p[0] + p[0] + p[0];
            double bx = dx + dx + dx - cx;
            double ax = 1 - cx - bx;
            double dy = p[3] - p[1];
            double cy = p[1] + p[1] + p[1];
            double by = dy + dy + dy - cy;
            double ay = 1 - cy - by;
            double lo = 0;
            double hi = 1;
            double u = t;
            for (int i = 0; i < Theme.EASE_STEPS; i++) {
                double v = ((ax * u + bx) * u + cx) * u;
                if (Math.abs(v - t) < Theme.EASE_EPS) {
                    break;
                }
                if (v < t) {
                    lo = u;
                } else {
                    hi = u;
                }
                u = (lo + hi) / 2;
            }
            return ((ay * u + by) * u + cy) * u;
        }

        float x() {
            return moving && clock.now() - start < Theme.HUD_MODE_GLIDE_MS ? from.x + (target.x - from.x) * (float) eased() : target.x;
        }

        float y() {
            return moving && clock.now() - start < Theme.HUD_MODE_GLIDE_MS ? from.y + (target.y - from.y) * (float) eased() : target.y;
        }

        /** True while it is on its way, so a frame is needed; false once it has reached the target. */
        boolean active() {
            if (moving && clock.now() - start >= Theme.HUD_MODE_GLIDE_MS) {
                moving = false;
            }
            return moving;
        }
    }

    /** The quick button's press feedback (S78): it dips to the press scale and is back at full size within the press time. */
    static final class Press {
        private final Clock clock;
        private boolean running;
        private long start;

        Press(Clock clock) {
            this.clock = clock;
        }

        void start() {
            running = true;
            start = clock.now();
        }

        float scale() {
            if (!running) {
                return 1;
            }
            float t = (clock.now() - start) / (float) Theme.Timing.BUTTON_PRESS.ms;
            if (t >= 1) {
                return 1;
            }
            float dip = 1 - Math.abs(2 * Math.max(0, t) - 1);
            return 1 - (1 - Theme.BUTTON_PRESS_SCALE) * dip;
        }

        boolean active() {
            return running && clock.now() - start < Theme.Timing.BUTTON_PRESS.ms;
        }
    }

    /**
     * The old picture of a screen, fading out over the new one (S124 idea 13). The picture is 1 when it starts and 0 after the
     * theme fade time, in a straight line, read from the clock.
     */
    static final class Crossfade {
        private final Clock clock;
        private final long start;

        Crossfade(Clock clock) {
            this.clock = clock;
            this.start = clock.now();
        }

        float alpha() {
            long span = Theme.Timing.THEME_FADE.ms;
            float t = span <= 0 ? 1 : Math.max(0, Math.min(1, (clock.now() - start) / (float) span));
            return 1 - t;
        }

        boolean active() {
            return alpha() > 0;
        }
    }

    /**
     * Runs {@code rebuild}, which builds the screen again for a new Theme, and fades the new screen in over the old one, which
     * stays under it for the fade time. Only the new screen takes touches. With nothing on screen it only rebuilds.
     */
    static void crossfade(Activity screen, Runnable rebuild) {
        final ViewGroup content = (ViewGroup) screen.findViewById(Theme.CONTENT_VIEW_ID);
        int shown = content == null ? 0 : content.getChildCount();
        final View old = shown == 0 ? null : content.getChildAt(shown - 1);
        rebuild.run();
        int built = content == null ? 0 : content.getChildCount();
        if (old == null || built == 0) {
            return;
        }
        final View fresh = content.getChildAt(built - 1);
        content.addView(old, 0);
        final Crossfade fade = new Crossfade(new Clock() {
            @Override
            public long now() {
                return Anim.now();
            }
        });
        fresh.setAlpha(1 - fade.alpha());
        final Frames[] loop = new Frames[1];
        loop[0] = new Frames(new Runnable() {
            @Override
            public void run() {
                fresh.setAlpha(1 - fade.alpha());
                if (!fade.active()) {
                    loop[0].stop();
                    content.removeView(old);
                }
            }
        });
        loop[0].start();
    }

    /** A loop that calls {@code onFrame} once per display frame while started. Starting twice keeps one loop. */
    static final class Frames implements Choreographer.FrameCallback {
        private final Runnable onFrame;
        private boolean running;

        Frames(Runnable onFrame) {
            this.onFrame = onFrame;
        }

        void start() {
            if (!running) {
                running = true;
                frameLoops++;
                Choreographer.getInstance().postFrameCallback(this);
            }
        }

        void stop() {
            if (running) {
                running = false;
                frameLoops--;
                Choreographer.getInstance().removeFrameCallback(this);
            }
        }

        @Override
        public void doFrame(long frameTimeNanos) {
            if (!running) {
                return;
            }
            Choreographer.getInstance().postFrameCallback(this);
            onFrame.run();
        }
    }

    /** Calls {@code r} every Theme timing while started. Starting twice keeps one timer. */
    static final class Every implements Runnable {
        private final Runnable r;
        private final Theme.Timing period;
        private boolean running;

        Every(Theme.Timing period, Runnable r) {
            this.period = period;
            this.r = r;
        }

        void start() {
            if (!running) {
                running = true;
                handler().postDelayed(this, period.ms);
            }
        }

        void stop() {
            running = false;
            handler().removeCallbacks(this);
        }

        @Override
        public void run() {
            if (!running) {
                return;
            }
            handler().postDelayed(this, period.ms);
            r.run();
        }
    }
}
