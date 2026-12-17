package com.zkerhub.link.app;

/**
 * The gear tones' own read of the car's gear (DECISIONS G3, G7 N1): one timer of {@link Theme#GEAR_POLL_MS}, running only while the
 * Gear tones switch is on and the drive runs, feeding {@link GearToneEngine} and nothing else. It never touches the drive's own gear read
 * ({@code CarFeed.pollGear}), so the 1 s read that "Show the sign in P" and the HUD's gear use keeps its rate. The
 * drive calls {@link #apply} at every stored change and every tick, and {@link #stop} when it ends.
 */
class GearToneFeed {
    /** The timer: the real one needs a screen's looper, so a test gives its own. */
    interface Ticker {
        void start();

        void stop();
    }

    private final AppPrefs prefs;
    private final GearToneEngine engine;
    private final CarFeed.Source source;
    private final Anim.Clock clock;
    private Ticker timer;

    GearToneFeed(AppPrefs prefs, GearToneEngine.Sink sink, CarFeed.Source source, Anim.Clock clock) {
        this.prefs = prefs;
        this.engine = new GearToneEngine(sink);
        this.source = source;
        this.clock = clock;
    }

    /** The feed that reads the car, for the drive. */
    static GearToneFeed real(AppPrefs prefs, GearToneEngine.Sink sink) {
        return new GearToneFeed(prefs, sink, CarFeed.sensors(), new Anim.Clock() {
            @Override
            public long now() {
                return Anim.now();
            }
        });
    }

    /** The timer of the one read; a test overrides this. */
    Ticker ticker(final Runnable step) {
        final Anim.Every every = new Anim.Every(Theme.Timing.GEAR_POLL, step);
        return new Ticker() {
            @Override
            public void start() {
                every.start();
            }

            @Override
            public void stop() {
                every.stop();
            }
        };
    }

    /** True while the timer runs. */
    boolean running() {
        return timer != null;
    }

    /** Carries the stored settings into the engine and starts or stops the one timer to match the master switch, at once. */
    void apply() {
        GearTones gears = prefs.gearTones();
        engine.settings(gears);
        if (gears.on && timer == null) {
            timer = ticker(new Runnable() {
                @Override
                public void run() {
                    poll();
                }
            });
            timer.start();
        } else if (!gears.on && timer != null) {
            timer.stop();
            timer = null;
        }
    }

    /** One fresh read of the gear into the engine: the timer's step, and the tests'. */
    void poll() {
        engine.read(CarFeed.readGear(source), clock.now());
    }

    /** The drive ended: the timer stops and a tone that sounds is faded out. */
    void stop() {
        if (timer != null) {
            timer.stop();
            timer = null;
        }
        engine.stop();
    }
}
