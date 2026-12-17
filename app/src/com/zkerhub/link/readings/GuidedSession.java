package com.zkerhub.link.readings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;

/**
 * Guided steps (PLAN.md §4, Tier 3): the owner does something with the car, the probe polls vehicle signals and logs
 * every change between the step's start and the owner's answer. The probe itself never changes anything: the owner
 * does every action with the car's own controls. Pure Java (unit tested on the JVM with fake watches).
 *
 * <p>Bounded: one step at a time, each stops on its own at its time limit ({@link #limitFor}; the owner picks it for
 * the seven watch steps), and the whole capture keeps at most {@link #MAX_READS} change lines.</p>
 */
public final class GuidedSession {
    public static final class Step {
        public final String id;
        public final String title;
        public final String instruction;
        public final String question;
        public final List<String> answers;
        /** Also watch the charging-domain IDs from the catalogue. */
        public final boolean chargeWatch;
        /** The car moves during this step: speed is logged in 5 km/h steps, so it doesn't log a change every poll. */
        public final boolean driving;
        /**
         * Explore: also watch every value the support check could read, and log only changes (first values stay in
         * memory as the "before"), so hundreds of watched values don't fill the capture.
         */
        public final boolean explore;
        /**
         * The drive step: the usual signals plus every supported reading, a flood guard per endpoint, the map-app
         * broadcast tap, and a slower poll. Only the step with id "drive" has it.
         */
        public final boolean drive;
        /** The Navigation sweep step: three marks taken parked in P, each a snapshot of every readable source (NavSweep). */
        public final boolean sweep;
        /** The Regen sweep step: a drive step read by RegenSweep, with its own time stamps and a "Finished driving" button. */
        public final boolean regen;
        /** The Sign and speed step: a drive step read by SignSpeed, with a question before the start and two after it. */
        public final boolean sign;
        /** The Every value step: a drive step read by EveryValue, with a question before the start and one after it. */
        public final boolean every;
        /** The Raw capture step: a drive step read by RawCapture with read-only listeners, raw values and zones (PA1-PA4). */
        public final boolean raw;
        /** The second question after the drive (the first is {@link #question}), or null. */
        public final String question2;
        /** The default time limit; the watch steps may run longer (see {@link #WATCH_LENGTHS_MS}). */
        public final long maxMs;

        /** The instruction with the time limit of this run written in where it says {limit}. */
        public String instructionFor(long limitMs) {
            return instruction.replace("{limit}", minutesText(limitMs));
        }

        Step(String id, String title, String instruction, String question, boolean chargeWatch, long maxMs, String... answers) {
            this(id, title, instruction, question, chargeWatch, false, false, maxMs, answers);
        }

        Step(String id, String title, String instruction, String question, boolean chargeWatch, boolean driving, long maxMs,
                String... answers) {
            this(id, title, instruction, question, chargeWatch, driving, false, maxMs, answers);
        }

        Step(String id, String title, String instruction, String question, boolean chargeWatch, boolean driving,
                boolean explore, long maxMs, String... answers) {
            this.id = id;
            this.title = title;
            this.instruction = instruction;
            this.question = question;
            this.chargeWatch = chargeWatch;
            this.driving = driving;
            this.explore = explore;
            this.drive = "drive".equals(id);
            this.sweep = "navSweep".equals(id);
            this.regen = "regenSweep".equals(id);
            this.sign = "signSpeed".equals(id);
            this.every = "everyValue".equals(id);
            this.raw = RawCapture.STEP_ID.equals(id);
            this.question2 = this.sign ? SIGN_QUESTION_2 : null;
            this.maxMs = maxMs;
            this.answers = Collections.unmodifiableList(Arrays.asList(answers));
        }
    }

    /**
     * Only the ten steps that send the owner to the car's own screens may run the background watch (the owner's exception
     * to "no background parts", N-PROBE-5, N-PROBE-6 O1, power-bar D24): turn signal, AC limit, drive, Navigation sweep, factory
     * 360, Sentry, explore, the Sign and speed step, the Every value step and the Regen sweep. The door and gear steps stay in front.
     */
    public static boolean allowsBackgroundWatch(Step step) {
        return "turnSignal".equals(step.id) || "acLimit".equals(step.id) || "drive".equals(step.id) || "navSweep".equals(step.id)
                || "factory360".equals(step.id) || "sentry".equals(step.id) || "explore".equals(step.id)
                || "signSpeed".equals(step.id)
                || "everyValue".equals(step.id)
                || "rawCapture".equals(step.id)
                || "regenSweep".equals(step.id);
    }

    /** Where a step goes when it ends (CP41): the Car readings home for a background-watch step, the steps list for an in-front one. */
    public static boolean endsAtHome(Step step) {
        return allowsBackgroundWatch(step);
    }

    /** Whether a step's background watch switch starts On: every watch step does (S158a, as at 5bacc95). */
    public static boolean watchDefaultOn(Step step) {
        return allowsBackgroundWatch(step);
    }

    /** The watch length the watch steps start with, and the only ones they accept (the owner's picker). */
    public static final long DEFAULT_WATCH_MS = 300_000L;
    /** The Navigation sweep starts at 10 minutes (N-PROBE-6 O5). */
    public static final long SWEEP_WATCH_MS = 600_000L;
    /** The Regen sweep starts at 30 minutes (power-bar D24a). */
    public static final long REGEN_WATCH_MS = 1_800_000L;
    public static final List<Long> WATCH_LENGTHS_MS = Collections.unmodifiableList(Arrays.asList(
            300_000L, 600_000L, 900_000L, 1_800_000L));

    /** A watch length from {@link #WATCH_LENGTHS_MS}; anything else becomes the default. */
    static long validWatchLimit(long ms) {
        return WATCH_LENGTHS_MS.contains(ms) ? ms : DEFAULT_WATCH_MS;
    }

    /** The length the picker of {@code step} opens at. */
    public static long defaultWatchMs(Step step) {
        return step.regen || step.sign || step.every || step.raw ? REGEN_WATCH_MS : step.sweep ? SWEEP_WATCH_MS : DEFAULT_WATCH_MS;
    }

    /** The time limit one run of {@code step} gets: the watch steps take the requested length if allowed, the others keep theirs. */
    public static long limitFor(Step step, long requestedMs) {
        if (!allowsBackgroundWatch(step)) {
            return step.maxMs;
        }
        return WATCH_LENGTHS_MS.contains(requestedMs) ? requestedMs : defaultWatchMs(step);
    }

    /** The question asked before the Sign and speed step starts, and its answers (R6, R6a O9). */
    public static final String SIGN_BEFORE_QUESTION = "Is the car's own speed-limit sign display (traffic sign recognition) on?";
    public static final List<String> SIGN_BEFORE_ANSWERS = Collections.unmodifiableList(Arrays.asList("Yes", "No", "Don't know"));
    /** The second question after the drive; the first is the step's own question. */
    public static final String SIGN_QUESTION_2 = "Did you accelerate hard at least once where it was safe?";

    /** "5 minutes", "30 minutes". */
    public static String minutesText(long ms) {
        return (ms / 60_000) + " minutes";
    }

    /** What {@link #answer} did with a tap. */
    public enum Answered { RECORDED, LATE, REFUSED }

    /** Endpoint suffix for speed logged in 5 km/h steps during a driving step. */
    public static final String SPEED_STEPS = "~kmh5";

    /** Speed in m/s as the lower edge of its 5 km/h step ("15" means 15-19 km/h). Other text passes through. */
    static String speedStep(String metresPerSecond) {
        try {
            double kmh = Double.parseDouble(metresPerSecond) * 3.6;
            return String.valueOf(5 * (int) Math.floor(Math.max(0, kmh) / 5));
        } catch (RuntimeException e) {
            return metresPerSecond;
        }
    }

    public static final List<Step> STEPS = Collections.unmodifiableList(Arrays.asList(
            new Step("gear", "Gear: P, R, P",
                    "Keep your foot on the brake. Shift to R, wait 3 seconds, then shift back to P. Stay parked.",
                    "Did the factory reverse camera open and close as usual?", false, 120_000,
                    "Yes", "No", "Skipped"),
            new Step("factory360", "Factory 360 view",
                    "Tap Start watching and wait for the countdown to show \"Background watch on\". Then open the car's own 360 "
                            + "camera view, wait 3 seconds, then close it. Come back to this screen and answer. The step stops by "
                            + "itself after {limit}.",
                    "Did the 360 view open and close as usual?", false, 120_000,
                    "Yes", "No", "Skipped"),
            new Step("sentry", "Sentry mode",
                    "Tap Start watching and wait for the countdown to show \"Background watch on\". Then turn Sentry mode on in "
                            + "the car's settings, wait 3 seconds, then turn it off again. Come back to this screen and answer. "
                            + "The step stops by itself after {limit}.",
                    "Did Sentry turn on and off?", false, 120_000,
                    "Yes", "No", "Skipped"),
            new Step("doors", "Driver door",
                    "Open the driver door, then close it. Do not lock the car (the screen may go to sleep).",
                    "Did you open and close the door?", false, 120_000,
                    "Yes", "Skipped"),
            new Step("acLimit", "AC charging current limit",
                    "Only while AC charging. Tap Start watching and wait for the countdown to show \"Background watch on\". "
                            + "Then open the car's charging settings and change the AC current limit to 32 A, "
                            + "wait 15 s, then 16 A, wait 15 s, then 8 A, wait 15 s, then back to your usual value. "
                            + "Note each value you picked. Come back to this screen and answer. The step stops by itself "
                            + "after {limit}.",
                    "Which values did you set, in order?", true, 300_000,
                    "32-16-8-32", "Other order", "Not charging", "Skipped"),
            // The one step where the car moves. The probe still only watches; it is started and answered while parked.
            new Step("turnSignal", "Turn signal at low speed (driving)",
                    "Only where it is safe and legal to drive slowly, for example an empty car park. Tap Start watching "
                            + "while parked and leave this screen open. Then drive below 30 km/h and use the left turn "
                            + "signal for a few seconds, then the right one, as you normally would. Don't touch this "
                            + "screen while driving. Park in P, then answer. The step stops by itself after {limit}.",
                    "Did the small 360 view appear when you used the turn signal?", false, true, 300_000,
                    "Yes, both sides", "Only one side", "No", "Skipped"),
            // Repeat once per thing you try; the answer labels what you did, so each change can be named
            new Step("explore", "Explore: one control at a time",
                    "Parked. Run all checks first (it finds what this car supports). Tap Start watching and wait for the "
                            + "countdown to show \"Background watch on\", wait 5 s, then use ONE control with the car's own "
                            + "buttons or screen, for example headlights on and off, a window, a seat, the fan or a mirror. "
                            + "Wait 5 s, come back and tap what you did. Repeat this step for each control you want to identify. "
                            + "The step stops by itself after {limit}.",
                    "What did you use?", false, false, true, 180_000,
                    "Lights", "Window or mirror", "Seat", "Climate", "Door or boot", "Other"),
            // Needs Run all checks first (it finds what this car supports). Watches the signs and everything else, while driving.
            new Step("drive", "Drive: watch everything",
                    "Only where it is safe and legal. Run all checks first. Tap Start watching while parked and leave this "
                            + "screen open. Then drive past a few speed-limit signs, as you normally would. Tap an \"I just did\" "
                            + "button only when stopped, or let a passenger tap. Park in P, then answer. The step stops by itself "
                            + "after {limit}.",
                    "Did you see speed-limit signs on the route?", false, true, false, 300_000,
                    "Saw speed signs", "No signs on the route", "Skipped"),
            // Parked in P at the start. Needs Run all checks first. The labels are buttons on the step screen (NavSweep)
            new Step("navSweep", "Navigation sweep",
                    "Parked in P with no route set. Run all checks first. Tap Start watching and wait for the countdown to show "
                            + "\"Background watch on\". The first read (\"1 No route\") takes a few seconds; the probe then reads "
                            + "everything again and again, also while another app is in front. The first 3 reads find "
                            + "values that change by themselves, so leave the route unset until they are done. Then switch to the "
                            + "car's own navigation and start a route, and wait until the HUD shows the minimap or arrows. Come "
                            + "back and tap \"Guidance was on\". End the route, come back and tap \"Route ended\". Both taps are "
                            + "optional; they make the probe read faster for a while. The step stops by itself after {limit}, or when the car leaves P. The capture "
                            + "keeps one full snapshot of at most 2 MB, then only what changed, each with its time.",
                    "Did the HUD show the minimap or arrows while guiding?", false, false, false, 600_000,
                    "Yes", "No", "Skipped"),
            // A drive step that needs no touch once started (power-bar D24, D24a); read by RegenSweep, the marks are optional
            new Step("regenSweep", "Regen sweep (driving)",
                    "Only where it is safe and legal. Parked in P, choose the length below, then tap Start watching and wait for "
                            + "the countdown to show \"Background watch on\". Then just drive: nothing needs a touch until you "
                            + "are done, and the probe keeps reading with the car's own screens in front. Run all checks first. "
                            + "Try each of these for about "
                            + "10 seconds: steady cruise, hard accelerate, gentle lift-off, strong lift-off, light brake, hard "
                            + "brake, and a downhill coast if it is safe. Never tap this screen while driving: the time stamps "
                            + "below are optional, for a passenger or a stop. A passenger may also photograph the car's own regen "
                            + "bar at those moments. When you are parked again, tap \"Finished driving\". The step also stops "
                            + "by itself after {limit}.",
                    "Did you get to try the manoeuvres?", false, true, false, 1_800_000,
                    "Yes", "Some of them", "No", "Skipped"),
            // A drive step that needs no touch once started (R6): the speed every 20 ms and the sign ids, read by SignSpeed
            new Step("signSpeed", "Sign and speed (driving)",
                    "Only where it is safe and legal. Run all checks first. Parked in P, answer the question below, choose the length, "
                            + "then tap Start watching and wait for the countdown to show \"Background watch on\". Then just drive, "
                            + "past some speed-limit signs, and accelerate hard once if it is safe: nothing needs a touch until you "
                            + "are done, and the probe keeps reading with the car's own screens in front. Never tap this screen while "
                            + "driving. When you are parked again, tap \"Finished driving\", then answer the two questions. The step "
                            + "also stops by itself after {limit}.",
                    "Did the car show a speed-limit sign on its screen or HUD during the drive?", false, true, false, 1_800_000,
                    "Yes", "No", "Skipped"),
            // A drive step that needs no touch once started (R7): every id of the catalogue by value, read by EveryValue
            new Step("everyValue", "Every value (driving)",
                    "Only where it is safe and legal. Run all checks first. Parked in P, answer the question below, choose the length, "
                            + "then tap Start watching and wait for the countdown to show \"Background watch on\". Then just drive, "
                            + "past some speed-limit signs: nothing needs a touch until you are done, and the probe keeps reading with "
                            + "the car's own screens in front, using at most half of the time. Never tap this screen while driving; a "
                            + "passenger may tap \"Sign seen\" when the car shows a sign. When you are parked again, tap \"Finished "
                            + "driving\", then answer the question. The step also stops by itself after {limit}.",
                    "Did the car show a speed-limit sign on its screen or HUD during the drive?", false, true, false, 1_800_000,
                    "Yes", "No", "Skipped"),
            // Raw capture (PA1-PA4): every reading in raw form plus read-only ECARX listeners and zones, read by RawCapture
            new Step(RawCapture.STEP_ID, "Raw capture (driving)",
                    "Only where it is safe and legal. Run all checks first. Parked in P, answer the question below, choose the length, "
                            + "then tap Start watching and wait for the countdown to show \"Background watch on\". Then just drive: "
                            + "the probe records raw values, zones and read-only car listeners with the car's own screens in front. "
                            + "Never tap this screen while driving; a passenger may tap \"Sign seen\" when the car shows a sign. "
                            + "When you are parked again, tap \"Finished driving\", then answer the question. The step also stops by "
                            + "itself after {limit}.",
                    "Did the car show a speed-limit sign on its screen or HUD during the drive?", false, true, false, 1_800_000,
                    "Yes", "No", "Skipped")));

    /** One watched value: an endpoint name and how to read it. */
    public interface Source {
        EcarxReader.Reading read();
    }

    public static final class Watch {
        public final String endpoint;
        public final Source source;
        /** The first value is only the "before" of a later change, never a line (the drive step's wide set). */
        public final boolean quiet;
        /** A speed-sign, limit or navigation reading: a higher line cap and a reserve above MAX_READS (drive step). */
        public final boolean sign;

        public Watch(String endpoint, Source source) {
            this(endpoint, source, false, false);
        }

        public Watch(String endpoint, Source source, boolean quiet, boolean sign) {
            this.endpoint = endpoint;
            this.source = source;
            this.quiet = quiet;
            this.sign = sign;
        }
    }

    public interface Listener {
        /** Called on the polling thread after each poll. */
        void onPoll(String stepId, int changes, long elapsedMs);

        /** Called on the polling thread for each value that changed (not for first values). */
        void onChange(String stepId, String endpoint, String before, String after, long sinceMarkerMs);

        /** Called on the polling thread when a step stops on its own. */
        void onTimeout(String stepId);
    }

    /** Delay between the end of one poll cycle and the start of the next. */
    public static final long POLL_MS = 500;
    /** The drive step polls thousands of values: a cycle takes about 1.7 s, so the gap is longer. */
    public static final long DRIVE_POLL_MS = 1000;
    public static final int MAX_READS = 4000;
    /** Endpoint prefix of the lines in the start snapshot. */
    public static final String SNAPSHOT_PREFIX = "hudSettingsSnapshot:";
    /** Drive step flood guard: change lines per endpoint, and for the sign group. */
    public static final int DRIVE_LINE_CAP = 30;
    public static final int DRIVE_SIGN_LINE_CAP = 100;
    /** Lines the sign group may write above MAX_READS, once the other readings have filled it. */
    public static final int DRIVE_SIGN_RESERVE = 500;
    /** Map-app broadcast lines in the drive step. */
    public static final int MAX_BROADCAST_LINES = 300;
    /** Endpoints of the two counts written when the drive step ends. */
    public static final String DRIVE_DROPPED = "probe:driveDropped";
    public static final String BROADCAST_DROPPED = "probe:broadcastDropped";
    /** Written next to the dropped count: {@code <values watched>/<slowest poll ms>}. Not a counted read. */
    public static final String DRIVE_POLL = "probe:drivePoll";
    /** One line per "I just did" tap in the drive step (S175): a read line, never a marker. Not a counted read. */
    public static final String DRIVE_TAP = "probe:driveTap";
    public static final int MAX_DRIVE_TAPS = 200;
    /** The drive step's "I just did" buttons, in screen order. A tap never ends the step. */
    public static final List<String> DRIVE_TAPS = Collections.unmodifiableList(Arrays.asList(
            "Navigation started", "Navigation ended", "HUD: Standard", "HUD: Dynamic", "HUD: Navigation",
            "Minimap shown", "Arrows shown", "Something else"));
    public static final String TAP_HEADING = "I just did (does not end the step)";
    /** One line per time stamp in the Regen sweep (power-bar D24): a read line, never a marker. Not a counted read. */
    public static final String REGEN_TAP = "probe:regenTap";
    /** The Regen sweep's time stamps, in screen order; optional, repeatable, any order. A tap never ends the step. */
    public static final List<String> REGEN_TAPS = Collections.unmodifiableList(Arrays.asList(
            "Cruise", "Hard accelerate", "Gentle lift-off", "Strong lift-off", "Light brake", "Hard brake", "Coast downhill",
            "Regen setting changed"));
    /** The small heading over the Every value step's one optional button. */
    public static final String EVERY_MARK_HEADING = "Optional, for a passenger (never tap while driving; does not end the step)";
    public static final String REGEN_TAP_HEADING = "Time stamps (optional, never tap while driving)";
    /** The reason a "Finished" button ends a background step with; its question then shows and the answer is recorded normally. */
    public static final String FINISHED = "finished";
    /** The reason the off switch ends a sweep with: like {@link #FINISHED}, its question stays open (D24c). */
    public static final String WATCH_OFF = "watch off";
    /** The line under the tap row when a tap was not written. */
    public static final String TAP_ENDED = "Not recorded: the step has ended.";
    public static final String TAP_FULL = "Not recorded: " + MAX_DRIVE_TAPS + " taps is the limit for one step.";

    public static long pollMsFor(Step step) {
        return step.drive ? DRIVE_POLL_MS : POLL_MS;
    }

    private final Capture capture;
    private final Clock clock;
    private ScheduledExecutorService executor;
    private ScheduledExecutorService limitTimer;
    private ScheduledFuture<?> poller;
    private ScheduledFuture<?> timeout;
    private Step current;
    private int currentIndex = -1;
    private long markerAt;
    private int stepChanges;
    private int totalReads;
    private final Map<String, String> last = new HashMap<>();
    /** Drive step: change lines written per endpoint, and what the guards dropped. */
    private final Map<String, Integer> driveLines = new HashMap<>();
    private final Set<String> droppedEndpoints = new HashSet<>();
    private int droppedChanges;
    private int cappedByTotal;
    private int broadcastLines;
    private int broadcastOverCap;
    private int broadcastRepeats;
    /** Drive step: "I just did" taps written in this run. */
    private int driveTaps;
    /** Drive step: values watched, the slowest poll on the elapsed clock, and the poll now reading (if any). */
    private int watched;
    private long slowestPollMs;
    private long pollBegan;
    private boolean polling;
    /** Read once, first thing on the poll thread, when the next step starts (the drive step's HUD settings snapshot). */
    private List<Watch> snapshot;
    private Listener listener;
    private Runnable onFinish;
    private String lastEnd;
    /** Monotonic milliseconds for the time limit (the wall clock can jump); tests give it a fake. */
    private final Clock elapsed;
    private long startElapsed;
    /** This run's time limit, checked once at start and held here (E1). */
    private long limitMs;
    /** Counts runs; a late answer belongs to one run only. */
    private long runCounter;
    /** The finished run whose question may still be answered, or 0. Set under the lock when the time limit ends it. */
    private long lateRun;
    private Step lateStep;
    private int lateIndex;
    private long lateLimitMs;
    /** The open question follows a "Finished" tap (recorded as a normal answer), not the time limit (recorded as late). */
    private boolean lateFinished;
    /** The first after-question is answered and the second is open (the Sign and speed step). */
    private boolean secondOpen;
    /** Runs once, under the lock, just before the end marker of the run now running (the Regen sweep's summary line). */
    private Runnable ending;

    public interface Clock {
        long now();
    }

    public GuidedSession(Capture capture, Clock clock) {
        this(capture, clock, new Clock() {
            @Override
            public long now() {
                return System.nanoTime() / 1_000_000;
            }
        });
    }

    public GuidedSession(Capture capture, Clock clock, Clock elapsed) {
        this.capture = capture;
        this.clock = clock;
        this.elapsed = elapsed;
    }

    /** Watches for a step: the known signals, plus the charging candidates and domain when the step asks for them. */
    public static List<Watch> watchesFor(final EcarxReader reader, Step step, List<Integer> chargeIds) {
        List<Watch> out = new ArrayList<>();
        if (step.sign || step.every || step.raw) {
            return out;   // SignSpeed, EveryValue and RawCapture read on their own thread: the session has nothing to poll for them
        }
        for (final VehicleSignals.Signal s : VehicleSignals.ALL) {
            if (step.driving && s.key.equals("speed")) {
                out.add(new Watch(s.endpoint() + SPEED_STEPS, new Source() {
                    @Override
                    public EcarxReader.Reading read() {
                        EcarxReader.Reading r = s.read(reader);
                        return r.ok() ? new EcarxReader.Reading(speedStep(r.value), null, r.micros) : r;
                    }
                }));
                continue;
            }
            out.add(new Watch(s.endpoint(), new Source() {
                @Override
                public EcarxReader.Reading read() {
                    return s.read(reader);
                }
            }));
        }
        if (step.chargeWatch && chargeIds != null) {
            for (final Integer id : chargeIds) {
                out.add(new Watch("ecarx:function:" + VehicleSignals.hex(id), new Source() {
                    @Override
                    public EcarxReader.Reading read() {
                        return reader.function(id);
                    }
                }));
                out.add(new Watch("ecarx:customize:" + VehicleSignals.hex(id) + "@" + VehicleSignals.hex(EcarxReader.ZONE_GLOBAL),
                        new Source() {
                            @Override
                            public EcarxReader.Reading read() {
                                return reader.customize(id, EcarxReader.ZONE_GLOBAL);
                            }
                        }));
            }
        }
        return out;
    }

    public synchronized boolean running() {
        return current != null;
    }

    public synchronized Step current() {
        return current;
    }

    /** Starts a step: writes the start marker, logs every watch's first value, then polls for changes. */
    public synchronized void start(int index, final List<Watch> watches, final Listener listener) {
        start(index, watches, listener, null);
    }

    /** As {@link #start(int, List, Listener)}; {@code onFinish} runs once when the step ends in any way (to unregister callbacks). */
    public synchronized void start(int index, final List<Watch> watches, final Listener listener, Runnable onFinish) {
        start(index, watches, listener, onFinish, STEPS.get(index).maxMs);
    }

    /**
     * As above with the time limit asked for: the watch steps accept only the lengths in {@link #WATCH_LENGTHS_MS}, anything
     * else becomes the default, and the other steps keep their own limit. The result is held for the whole run.
     */
    public synchronized void start(int index, final List<Watch> watches, final Listener listener, Runnable onFinish,
            long requestedMs) {
        Step step = STEPS.get(index);
        begin(index, watches, listener, onFinish, pollMsFor(step), limitFor(step, requestedMs));
    }

    /**
     * Values to read once, labelled {@link #SNAPSHOT_PREFIX}, at the start of the next step. Reads only; the lines are
     * outside the read counts and caps (one per value, bounded by the list).
     */
    public synchronized void snapshotAtStart(List<Watch> watches) {
        snapshot = watches;
    }

    /** Tests only: the poll gap and a short time limit, not checked. No other class may call this. */
    synchronized void startUnchecked(int index, final List<Watch> watches, final Listener listener, Runnable onFinish,
            long pollMs, long maxMs) {
        begin(index, watches, listener, onFinish, pollMs, maxMs);
    }

    /**
     * The polls run on one thread and the time limit on another, so a read that never returns cannot keep the step alive
     * past its limit.
     */
    private void begin(int index, final List<Watch> watches, final Listener listener, Runnable onFinish, long pollMs,
            long maxMs) {
        stop(null);
        ending = null;
        runCounter++;
        limitMs = maxMs;
        startElapsed = elapsed.now();
        this.onFinish = onFinish;
        current = STEPS.get(index);
        currentIndex = index;
        markerAt = clock.now();
        stepChanges = 0;
        last.clear();
        driveLines.clear();
        droppedEndpoints.clear();
        droppedChanges = 0;
        cappedByTotal = 0;
        broadcastLines = 0;
        broadcastOverCap = 0;
        broadcastRepeats = 0;
        driveTaps = 0;
        watched = watches.size();
        slowestPollMs = 0;
        polling = false;
        this.listener = listener;
        capture.marker(markerAt, current.id, index, current.instructionFor(limitMs), null, "started", limitMs, false);
        final String stepId = current.id;
        // The loops below belong to this run only: after Cancel then Start the old ones read and write nothing more
        final long run = runCounter;
        executor = Executors.newSingleThreadScheduledExecutor(daemon("probe-poll"));
        limitTimer = Executors.newSingleThreadScheduledExecutor(daemon("probe-limit"));
        final List<Watch> snap = snapshot;
        snapshot = null;
        if (snap != null) {
            executor.schedule(new Runnable() {
                @Override
                public void run() {
                    writeSnapshot(run, stepId, snap);
                }
            }, 0, TimeUnit.MILLISECONDS);
        }
        poller = executor.scheduleWithFixedDelay(new Runnable() {
            @Override
            public void run() {
                int changes = poll(run, stepId, watches);
                if (listener != null && changes >= 0) {
                    listener.onPoll(stepId, stepChanges, clock.now() - markerAt);
                }
            }
        }, 0, pollMs, TimeUnit.MILLISECONDS);
        timeout = limitTimer.schedule(new Runnable() {
            @Override
            public void run() {
                boolean stopped;
                synchronized (GuidedSession.this) {
                    stopped = runs(run, stepId);
                    if (stopped) {
                        finishLocked("timeout");
                    }
                }
                if (stopped && listener != null) {
                    listener.onTimeout(stepId);
                }
            }
        }, maxMs, TimeUnit.MILLISECONDS);
    }

    private static ThreadFactory daemon(final String name) {
        return new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, name);
                t.setDaemon(true);
                return t;
            }
        };
    }

    /** True while run {@code run} of step {@code stepId} is the one running. Call with the lock held. */
    private boolean runs(long run, String stepId) {
        return current != null && runCounter == run && current.id.equals(stepId);
    }

    /** One labelled line per value, read now; nothing is kept for change detection. */
    void writeSnapshot(long run, String stepId, List<Watch> watches) {
        for (Watch w : watches) {
            EcarxReader.Reading r;
            try {
                r = w.source.read();
            } catch (Throwable t) {
                r = new EcarxReader.Reading(null, EcarxReader.describe(t), 0);
            }
            synchronized (this) {
                if (!runs(run, stepId)) {
                    return;
                }
                long at = clock.now();
                capture.read(at, SNAPSHOT_PREFIX + w.endpoint, stepId, at - markerAt, null, r.text());
            }
        }
    }

    /** One poll of the run now running. Package-private for tests. */
    int poll(String stepId, List<Watch> watches) {
        return poll(run(), stepId, watches);
    }

    /** The number of the run now running, or of the last one. Package-private for tests. */
    synchronized long run() {
        return runCounter;
    }

    /**
     * One poll for run {@code run}. Returns the number of changes logged, or -1 if that run is no longer the one running.
     * The end is checked between values, so the limit, an answer or a new run stops it within one read.
     */
    int poll(long run, String stepId, List<Watch> watches) {
        if (enforceDeadline()) {
            return -1;   // the timer was late (the head unit slept, say): the limit still holds
        }
        int changes = 0;
        Listener notify;
        long began = elapsed.now();
        synchronized (this) {
            if (!runs(run, stepId)) {
                return -1;
            }
            notify = listener;
            watched = Math.max(watched, watches.size());
            pollBegan = began;
            polling = true;
        }
        for (Watch w : watches) {
            if (ended(run, stepId)) {
                return -1;
            }
            EcarxReader.Reading r;
            try {
                r = w.source.read();
            } catch (Throwable t) {
                r = new EcarxReader.Reading(null, EcarxReader.describe(t), 0);
            }
            String value = r.text();
            String changedFrom = null;
            long changedAt = 0;
            boolean changed = false;
            synchronized (this) {
                if (!runs(run, stepId)) {
                    return -1;
                }
                boolean seen = last.containsKey(w.endpoint);
                String before = last.get(w.endpoint);
                if (seen && equal(before, value)) {
                    continue;
                }
                last.put(w.endpoint, value);
                if (!seen && (current.explore || w.quiet)) {
                    continue;   // explore logs only changes; this first value is the "before" of any later change
                }
                // Drive step: a jittering value can't flood the capture; what is dropped is counted
                boolean guarded = current.drive && seen;
                int lines = guarded && driveLines.containsKey(w.endpoint) ? driveLines.get(w.endpoint) : 0;
                if (guarded && lines >= (w.sign ? DRIVE_SIGN_LINE_CAP : DRIVE_LINE_CAP)) {
                    droppedEndpoints.add(w.endpoint);
                    droppedChanges++;
                    continue;
                }
                // The sign group keeps a reserve above the cap (one slot stays for the final dropped-count line)
                if (totalReads >= (current.drive && w.sign ? MAX_READS + DRIVE_SIGN_RESERVE - 1 : MAX_READS)) {
                    cappedByTotal++;
                    continue;
                }
                long at = clock.now();
                capture.read(at, w.endpoint, stepId, at - markerAt, before, value);
                totalReads++;
                if (guarded) {
                    driveLines.put(w.endpoint, lines + 1);
                }
                if (seen) {
                    stepChanges++;
                    changes++;
                    changed = true;
                    changedFrom = before;
                    changedAt = at - markerAt;
                }
            }
            if (changed && notify != null) {
                notify.onChange(stepId, w.endpoint, changedFrom, value, changedAt);
            }
        }
        synchronized (this) {
            if (runs(run, stepId)) {
                slowestPollMs = Math.max(slowestPollMs, elapsed.now() - began);
                polling = false;
            }
        }
        return changes;
    }

    /** Between two values of a poll: true if run {@code run} is over, or its time limit has passed (which ends it now). */
    private boolean ended(long run, String stepId) {
        synchronized (this) {
            if (!runs(run, stepId)) {
                return true;
            }
        }
        return enforceDeadline();
    }

    /** Changes seen in the current step, or in the last one after it ended. */
    public synchronized int stepChanges() {
        return stepChanges;
    }

    /**
     * Records the owner's answer and stops polling. A background step refuses answers while it runs; after the time limit
     * ended it, the first tap on one of its buttons is written as one extra late marker instead (nothing is watched again), and
     * after a {@link #FINISHED} tap or a sweep's off switch as a normal answer; a tap is never both.
     */
    public synchronized Answered answer(String answer) {
        if (current != null) {
            if (allowsBackgroundWatch(current)) {
                return Answered.REFUSED;   // the question is hidden while a background step runs (N-PROBE-10, D24b O5)
            }
            finishLocked(answer);
            return Answered.RECORDED;
        }
        if (lateRun != 0 && lateRun == runCounter && lateStep.answers.contains(answer)) {
            boolean finished = lateFinished;
            capture.marker(clock.now(), lateStep.id, lateIndex, lateStep.instructionFor(lateLimitMs),
                    secondOpen ? lateStep.question2 : lateStep.question, answer, null, !finished);
            if (!secondOpen && lateStep.question2 != null) {
                secondOpen = true;   // each after-question has its own marker; the second waits for its answer
            } else {
                clearLate();
            }
            return finished ? Answered.RECORDED : Answered.LATE;
        }
        return Answered.REFUSED;
    }

    /**
     * An "I just did" tap in the drive step (or a time stamp in the Regen sweep): one {@link #DRIVE_TAP} ({@link #REGEN_TAP})
     * line with the label and the time since the step's start marker. It never ends the step, is not an answer, and is outside
     * the read counts. Accepted while the step runs and, after its time limit, a "Finished" tap or a sweep's off switch, while its question is still
     * open; at most {@link #MAX_DRIVE_TAPS} per run. Returns the line the screen shows under the buttons.
     */
    public synchronized String tap(String label) {
        Step step = current != null ? current : lateRun != 0 && lateRun == runCounter ? lateStep : null;
        if (step == null || !(step.regen ? REGEN_TAPS : step.drive ? DRIVE_TAPS : Collections.<String>emptyList()).contains(label)) {
            return TAP_ENDED;
        }
        if (driveTaps >= MAX_DRIVE_TAPS) {
            return TAP_FULL;
        }
        long at = clock.now();
        long since = at - markerAt;
        capture.read(at, step.regen ? REGEN_TAP : DRIVE_TAP, step.id, since, null, label);
        driveTaps++;
        return String.format(Locale.US, "Recorded: %s at %d:%02d (%d)", label, since / 60_000, since / 1000 % 60, driveTaps);
    }

    /** "I just did" taps written in this run (or the last one, after it ended). */
    public synchronized int driveTaps() {
        return driveTaps;
    }

    /** True while the step at {@code stepIndex} was ended by its time limit, a Finished tap or a sweep's off switch and its question can still be answered. */
    public synchronized boolean lateOpen(int stepIndex) {
        return lateRun != 0 && lateRun == runCounter && lateIndex == stepIndex;
    }

    /** The after-question waiting for an answer now (the second one after the first is answered), or null when none is open. */
    public synchronized String openQuestion() {
        if (lateRun == 0 || lateRun != runCounter || lateStep == null) {
            return null;
        }
        return secondOpen ? lateStep.question2 : lateStep.question;
    }

    /** The owner left the step, sent the capture or ended the session: no late answer any more. */
    public synchronized void clearLate() {
        secondOpen = false;
        lateRun = 0;
        lateStep = null;
        lateFinished = false;
    }

    /** This run's time limit (or the last run's, after it ended). */
    public synchronized long limitMs() {
        return limitMs;
    }

    /**
     * Ends the running step with "timeout" if its time limit has passed on the monotonic clock, whether or not the timer
     * ran. True if it ended it now.
     */
    public boolean enforceDeadline() {
        String stepId;
        Listener notify;
        synchronized (this) {
            if (current == null || elapsed.now() - startElapsed < limitMs) {
                return false;
            }
            stepId = current.id;
            notify = listener;
            finishLocked("timeout");
        }
        if (notify != null) {
            notify.onTimeout(stepId);
        }
        return true;
    }

    /** Stops without an answer (screen left, app closed). */
    public synchronized void stop(String reason) {
        if (current != null) {
            finishLocked(reason == null ? "stopped" : reason);
        }
        clearLate();
    }

    /** Stops the running step with {@code reason} if it is the step {@code stepId} (a late call never ends a later step). */
    public synchronized void stopStep(String stepId, String reason) {
        if (current != null && current.id.equals(stepId)) {
            finishLocked(reason);
        }
    }

    /**
     * Runs {@code body} under the session's lock, only while a step is running within its time limit. The end marker is written
     * under the same lock, so nothing the body writes can come after it. False if it did not run.
     */
    public synchronized boolean whileRunning(Runnable body) {
        if (current == null || elapsed.now() - startElapsed >= limitMs) {
            return false;
        }
        body.run();
        return true;
    }

    /**
     * Runs {@code body} once, under the lock, just before the end marker of the run now running (nothing is written after the
     * marker). Cleared by the next start. Does nothing when no step is running.
     */
    public synchronized void beforeEnd(Runnable body) {
        if (current != null) {
            ending = body;
        }
    }

    /** How the step last ended (the end marker's answer, "timeout" for the time limit). Readable from {@code onFinish}. */
    public synchronized String lastEnd() {
        return lastEnd;
    }

    /** Clear capture: the whole-capture read count starts again. False (and nothing changes) while a step runs. */
    public synchronized boolean resetReads() {
        if (current != null) {
            return false;
        }
        totalReads = 0;
        return true;
    }

    public synchronized int totalReads() {
        return totalReads;
    }

    /**
     * A map-app broadcast during the drive step: one line on {@code endpoint}. Counts against {@link #MAX_READS} and
     * {@link #MAX_BROADCAST_LINES}; false (and counted) when over either, and when no drive step is running.
     */
    public synchronized boolean broadcastLine(String endpoint, String before, String value) {
        if (current == null || !current.drive) {
            return false;
        }
        if (broadcastLines >= MAX_BROADCAST_LINES || totalReads >= MAX_READS) {
            broadcastOverCap++;
            return false;
        }
        long at = clock.now();
        capture.read(at, endpoint, current.id, at - markerAt, before, value);
        totalReads++;
        broadcastLines++;
        return true;
    }

    /** A broadcast identical to the last one on its action: not written, only counted. */
    public synchronized void broadcastRepeat() {
        if (current != null && current.drive) {
            broadcastRepeats++;
        }
    }

    private void finishLocked(String answer) {
        Runnable summary = ending;
        ending = null;
        if (summary != null) {
            try {
                summary.run();
            } catch (Throwable ignored) {
                // the end marker must be written whatever the summary did
            }
        }
        if (current.drive) {
            // Always written, even when MAX_READS is full: the sign group's reserve leaves a slot for it
            long at = clock.now();
            capture.read(at, DRIVE_DROPPED, current.id, at - markerAt, null,
                    droppedEndpoints.size() + "/" + droppedChanges + "/" + cappedByTotal);
            totalReads++;
            // Not a counted read: how many values were watched and the slowest poll, so a slow poll shows in the file
            long slowest = polling ? Math.max(slowestPollMs, elapsed.now() - pollBegan) : slowestPollMs;
            capture.read(at, DRIVE_POLL, current.id, at - markerAt, null, watched + "/" + slowest);
            if (broadcastLines + broadcastOverCap + broadcastRepeats > 0) {
                capture.read(at, BROADCAST_DROPPED, current.id, at - markerAt, null,
                        broadcastOverCap + "/" + broadcastRepeats);
                totalReads++;
            }
        }
        capture.marker(clock.now(), current.id, currentIndex, current.instructionFor(limitMs), current.question, answer, null, false);
        lastEnd = answer;
        // Only the time limit, a "Finished" tap or the off switch on a background step, leaves the question open, and only for a step that has answer buttons
        boolean finished = (FINISHED.equals(answer) || WATCH_OFF.equals(answer)) && allowsBackgroundWatch(current);
        if (("timeout".equals(answer) || finished) && !current.answers.isEmpty()) {
            secondOpen = false;
            lateRun = runCounter;
            lateStep = current;
            lateIndex = currentIndex;
            lateLimitMs = limitMs;
            lateFinished = finished;
        } else {
            clearLate();
        }
        current = null;
        currentIndex = -1;
        if (poller != null) {
            poller.cancel(false);
        }
        if (timeout != null) {
            timeout.cancel(false);
        }
        if (executor != null) {
            executor.shutdownNow();   // a read that never returns must not keep the step alive
        }
        if (limitTimer != null) {
            limitTimer.shutdown();
        }
        poller = null;
        timeout = null;
        executor = null;
        limitTimer = null;
        Runnable finish = onFinish;
        onFinish = null;
        if (finish != null) {
            try {
                finish.run();
            } catch (Throwable ignored) {
                // releasing must never break ending the step
            }
        }
    }

    private static boolean equal(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }
}
