package com.zkerhub.link.readings;

/**
 * The one door from the speed-limit app into the probe package (DECISIONS S57, S59, S60): the car's speed, gear and charging state,
 * read-only. {@link #read} and {@link #readFloat} are the only public members; the class gate lets the app refer to the signatures on its
 * allowlist (today {@code read}) and nothing else in {@code readings}. It accepts nine IDs (speed, gear, the HUD Dynamic and navigation switches, S129f, S167a, the two turn indicators, hud-signals D2, and the accelerator depth, the brake depth and the power flow, power-bar D3), eight charging IDs (charge-tracker E1) and, through {@link #readFloat}, the three charging floats, and throws {@link ReflectGate.Refusal} for any other. Every read goes
 * through {@link EcarxReader} and so through {@link ReflectGate}.
 *
 * <p>The connection to the car is never made on the caller's thread (the first connect took about a second on the 7X).
 * A {@link #read} that finds the link not connected, no attempt running and the backoff time passed starts exactly one
 * attempt on a short-lived thread, which ends when the attempt ends. Until it is ready, {@link #read} returns
 * {@code "!error"}. There is no loop and no sleep: attempts only follow reads, and reads stop when the drive stops.
 * {@link #BACKOFF_MS} only decides whether a read may start the next attempt. There is one {@link EcarxReader} for the
 * process.</p>
 *
 * <p>Results: the value as text, or {@code "!gate"} (the gate refused), {@code "!absent"} (no ECARX on this device) or
 * {@code "!error"} (anything else, including not connected yet). The context comes from {@link ProbeApp}.</p>
 *
 * <p>Pure Java: the car class name, context, delays and clock are parameters of {@link Link}, so the tests run it on the
 * JVM. The delays live here, not in the app's Theme, because the probe package may not name the app.</p>
 */
public final class CarSensors {
    /** Speed in m/s (a continuous sensor). */
    static final int SPEED = 0x00100100;
    /** Gear (a discrete sensor): P 0x00200230, R 0x00200240, N 0x00200210, D 0x00200220. */
    static final int GEAR = 0x00200200;
    /** The HUD Dynamic switch, IHUD.SETTING_FUNC_HUD_SR_MODE (a function, not a sensor): 1 on, 0 off. Read with getFunctionValue (S129f). */
    static final int HUD_SR_MODE = 0x27100900;
    /** The car's HUD navigation-information switch, SETTING_FUNC_HUD_DISPLAY_NAVI (a function): 1 on, 0 off. Read only, with getFunctionValue (S167a). */
    static final int HUD_NAV_INFO = 0x27030300;
    /** The left and right turn indicators, BCM_FUNC_LIGHT_LEFT_TRUN_SIGNAL and BCM_FUNC_LIGHT_RIGHT_TRUN_SIGNAL (functions): 1 on, 0 off. Read only, with getFunctionValue (hud-signals D1, D2). */
    static final int TURN_LEFT = 0x21051100;
    static final int TURN_RIGHT = 0x21051200;
    /** The accelerator pedal depth and the brake pedal depth (continuous sensors, read with getSensorValue) and the power flow (a function, regeneration modes among its codes). Read only (power-bar D3, D4). */
    static final int ACCEL_DEPTH = 0x00101400;
    static final int BRAKE_DEPTH = 0x00101300;
    static final int POWER_FLOW = 0x24010100;
    /** Charging state (charge-tracker E1, measured on the AC run): plug state and type and the charge status are functions, the battery state a discrete sensor. */
    static final int PLUG_STATE = 0x24130200;
    static final int PLUG_TYPE = 0x24130100;
    static final int BATTERY_STATE = 0x00201500;
    static final int CHARGE_STATUS = 0x24205000;
    /** Battery percent and charging energy: UNVERIFIED while charging, so only read to be recorded. EV_BATTERY_LEVEL is a continuous sensor, the others functions. */
    static final int BATT_SOC_RAW = 0x20240C00;
    static final int EV_BATTERY_LEVEL = 0x00100A00;
    static final int CHARGING_SOC = 0x24100200;
    static final int CHARGING_ENERGY = 0x24140500;
    /** The charging voltage, current, power, live HV battery SoC (0.1 % resolution while charging) and charge target limit: floats, read only with getCustomizeFunctionValue in the global zone. */
    static final int CHARGE_VOLTS = 0x24140100;
    static final int CHARGE_AMPS = 0x24140200;
    static final int CHARGE_KW = 0x2420C000;
    static final int CHARGE_LIVE_SOC = 0x24120400;
    static final int CHARGE_TARGET_SOC = 0x24100200;
    /** Side-mirror blind-spot warning lamps (ID_SETTING_FUNC_LCMA_INDCN_DATA on setting_zeekr, areas 0x1 left / 0x4 right). Read only. */
    static final int BSM_LEFT = 0x28070201;
    static final int BSM_RIGHT = 0x28070202;
    /** Trip 2 on setting_zeekr (measured 10-11 Dec 2026): energy kWh and average kWh/100 km (floats), average speed 0.1 km/h and time in seconds (ints). Read only, getters only. */
    static final int TRIP_ENERGY = 0x7060;
    static final int TRIP_AVERAGE = 0xF004;
    static final int TRIP_SPEED = 0x7042;
    static final int TRIP_TIME = 0x7041;
    /** Trip 2 distance (CP40, measured 17 Dec 2026): a whole number in 0.1 km, 519 for the screen's 51.9 km. */
    static final int TRIP_DISTANCE = 0x7040;
    /** The battery size figure (CP32): a float in area 0 on the same link; measured 148.5 on 10, 11 and 16 Dec 2026, its unit not stated. */
    static final int BATTERY_SIZE = 0x9083;
    /** The odometer in whole km (a continuous sensor, read with getSensorValue). */
    static final int ODOMETER = 0x00100700;
    /** Trip 2's energy used while driving, in kWh (a continuous sensor, read with getSensorValue; Trip 1's is the id 0x00103100, never read). */
    static final int MOTION_ENERGY = 0x00103200;
    /** The area the Trip 2 average, speed and time are read in; the energy uses area 0. */
    static final int TRIP_AREA = 0x80000000;
    /** Live HUD navigation projection active state via DimInteraction.registerProjectionScreenEventCallback (1 = active, 0 = off). Read only. */
    static final int HUD_NAV_ACTIVE = 0x2703FF01;
    static final int PROJ_HUD_REQUEST = 0x0000FF01;
    static final int PROJ_HUD_START = 0x0000FF02;
    static final int PROJ_HUD_END = 0x0000FF03;
    static final String GATE = "!gate";
    static final String ABSENT = "!absent";
    static final String ERROR = "!error";
    /** Wait after the 1st, 2nd and 3rd failed attempt and every later one: 2, 4, 8, then 30 s (S59). */
    static final long[] BACKOFF_MS = {2000, 4000, 8000, 30000};

    private static final Link LINK = new Link(EcarxReader.CAR_CLASS, null, BACKOFF_MS);

    private CarSensors() {
    }

    /** Called once by {@link ProbeApp}; the app cannot call it. */
    static void attach(Object context) {
        LINK.attach(context);
    }

    /** The value of {@code 0x00100100} (speed), {@code 0x00200200} (gear) or {@code 0x27100900} (the HUD Dynamic switch) or {@code 0x27030300} (the HUD navigation-information switch) as text, or one of the three failure texts. */
    public static String read(int id) {
        return LINK.read(id);
    }

    /** The value of the charging voltage ({@code 0x24140100}), current ({@code 0x24140200}) or power ({@code 0x2420C000}) as text, or one of the three failure texts; any other id is refused. */
    public static String readFloat(int id) {
        return LINK.readFloat(id);
    }

    /** Milliseconds on a clock that only goes forward. */
    interface Clock {
        long now();
    }

    /** One connection to the car's sensors. */
    static final class Link {
        private final EcarxReader reader = new EcarxReader();
        private final CarPropertiesReader.SettingZeekr bsm = new CarPropertiesReader.SettingZeekr();
        private final CarPropertiesReader.SettingZeekr trip = new CarPropertiesReader.SettingZeekr();
        private final String carClass;
        private final String bsmClass;
        private final String dimClass;
        private final long[] backoffMs;
        private final Clock clock;
        private Object context;
        private Thread worker;
        private Thread lastWorker;
        private int failures;
        private long notBefore;
        private volatile boolean ready;
        private volatile boolean absent;
        private volatile boolean refused;
        private Thread bsmWorker;
        private int bsmFailures;
        private long bsmNotBefore;
        private volatile boolean bsmReady;
        private volatile boolean bsmAbsent;
        private volatile boolean bsmRefused;
        private Thread tripWorker;
        private Thread lastTripWorker;
        private int tripFailures;
        private long tripNotBefore;
        private volatile boolean tripReady;
        private volatile boolean tripAbsent;
        private volatile boolean tripRefused;
        private Thread navWorker;
        private int navFailures;
        private long navNotBefore;
        private volatile boolean navReady;
        private volatile boolean navAbsent;
        private volatile boolean navRefused;
        private volatile boolean navActive;
        private ReflectGate.Listening.DimHooks navHooks;
        /** Connect attempts made so far (the tests count them). */
        volatile int attempts;

        Link(String carClass, Object context, long[] backoffMs) {
            this(carClass, context, backoffMs, new Clock() {
                @Override
                public long now() {
                    return System.nanoTime() / 1_000_000;
                }
            });
        }

        Link(String carClass, Object context, long[] backoffMs, Clock clock) {
            this(carClass, CarPropertiesReader.CAR_CLASS, DimProbe.DIM_CLASS, context, backoffMs, clock);
        }

        Link(String carClass, String bsmClass, Object context, long[] backoffMs, Clock clock) {
            this(carClass, bsmClass, DimProbe.DIM_CLASS, context, backoffMs, clock);
        }

        Link(String carClass, String bsmClass, String dimClass, Object context, long[] backoffMs, Clock clock) {
            this.carClass = carClass;
            this.bsmClass = bsmClass;
            this.dimClass = dimClass;
            this.context = context;
            this.backoffMs = backoffMs;
            this.clock = clock;
            this.notBefore = clock.now();
            this.bsmNotBefore = clock.now();
            this.tripNotBefore = clock.now();
            this.navNotBefore = clock.now();
        }

        synchronized void attach(Object c) {
            context = c;
        }

        boolean ready() {
            return ready;
        }

        /** True while an attempt's thread is running. */
        synchronized boolean attempting() {
            return worker != null;
        }

        /** The thread of the latest attempt, so a test can wait for it to end. */
        synchronized Thread lastWorker() {
            return lastWorker;
        }

        /** The eight charging ids {@link #read} takes besides the nine drive ids. */
        private static boolean chargeRead(int id) {
            return id == PLUG_STATE || id == PLUG_TYPE || id == BATTERY_STATE || id == CHARGE_STATUS || id == BATT_SOC_RAW
                    || id == EV_BATTERY_LEVEL || id == CHARGING_SOC || id == CHARGING_ENERGY;
        }

        private static boolean tripFloat(int id) {
            return id == TRIP_ENERGY || id == TRIP_AVERAGE || id == BATTERY_SIZE;
        }

        private static boolean tripInt(int id) {
            return id == TRIP_SPEED || id == TRIP_TIME || id == TRIP_DISTANCE;
        }

        private static boolean floatRead(int id) {
            return id == CHARGE_VOLTS || id == CHARGE_AMPS || id == CHARGE_KW || id == CHARGE_LIVE_SOC || id == CHARGE_TARGET_SOC;
        }

        /** The float door: the five charging floats, always in the global zone. */
        String readFloat(int id) {
            if (tripFloat(id)) {
                return readTrip(id, true);
            }
            if (!floatRead(id)) {
                throw new ReflectGate.Refusal("CarSensors.readFloat reads only the charging voltage, current, power, live SoC and target limit");
            }
            if (!ready) {
                startAttempt();
                return absent ? ABSENT : refused ? GATE : ERROR;
            }
            EcarxReader.Reading r;
            synchronized (this) {
                r = reader.customize(id, EcarxReader.ZONE_GLOBAL);
            }
            if (r.ok()) {
                return r.value;
            }
            return r.error.startsWith("Refusal") ? GATE : ERROR;
        }

        String read(int id) {
            if (tripInt(id)) {
                return readTrip(id, false);
            }
            if (id == ODOMETER || id == MOTION_ENERGY) {
                return readOdometer(id);
            }
            if (id == BSM_LEFT || id == BSM_RIGHT) {
                return readBsm(id == BSM_LEFT);
            }
            if (id == HUD_NAV_ACTIVE) {
                return readNavActive();
            }
            if (id != SPEED && id != GEAR && id != HUD_SR_MODE && id != HUD_NAV_INFO && id != TURN_LEFT && id != TURN_RIGHT
                    && id != ACCEL_DEPTH && id != BRAKE_DEPTH && id != POWER_FLOW && !chargeRead(id)) {
                throw new ReflectGate.Refusal("CarSensors reads only speed, gear, the two HUD switches, the two turn indicators, the two pedal depths, the power flow and the charging ids");
            }
            if (!ready) {
                startAttempt();
                return absent ? ABSENT : refused ? GATE : ERROR;
            }
            EcarxReader.Reading r;
            synchronized (this) {
                r = id == SPEED || id == ACCEL_DEPTH || id == BRAKE_DEPTH || id == EV_BATTERY_LEVEL ? reader.sensorValue(id)
                        : id == GEAR || id == BATTERY_STATE ? reader.sensorEvent(id) : reader.function(id);
            }
            if (r.ok()) {
                return r.value;
            }
            return r.error.startsWith("Refusal") ? GATE : ERROR;
        }

        /** The odometer and Trip 2's motion energy: their own door ahead of the drive ids, so their pinned test stays as it is. */
        private String readOdometer(int id) {
            if (!ready) {
                startAttempt();
                return absent ? ABSENT : refused ? GATE : ERROR;
            }
            EcarxReader.Reading r;
            synchronized (this) {
                r = reader.sensorValue(id);
            }
            if (r.ok()) {
                return r.value;
            }
            return r.error.startsWith("Refusal") ? GATE : ERROR;
        }

        /** Trip 2 through its own setting_zeekr link, which needs the manager only, not the blind-spot id. */
        private String readTrip(int id, boolean asFloat) {
            if (!tripReady) {
                startTripAttempt();
                return tripAbsent ? ABSENT : tripRefused ? GATE : ERROR;
            }
            return trip.readTrip(id, id == TRIP_ENERGY || id == BATTERY_SIZE ? 0 : TRIP_AREA, asFloat);
        }

        private String readBsm(boolean left) {
            if (!bsmReady) {
                startBsmAttempt();
                return bsmAbsent ? ABSENT : bsmRefused ? GATE : ERROR;
            }
            return bsm.readSide(left);
        }

        private String readNavActive() {
            if (!navReady) {
                startNavAttempt();
                return navAbsent ? ABSENT : navRefused ? GATE : ERROR;
            }
            return navActive ? "1" : "0";
        }

        private synchronized void startNavAttempt() {
            if (navWorker != null || (context == null && DimProbe.DIM_CLASS.equals(dimClass)) || navAbsent || clock.now() < navNotBefore) {
                return;
            }
            final Object ctx = context;
            navWorker = new Thread(new Runnable() {
                @Override
                public void run() {
                    attemptNav(ctx);
                }
            }, "car-dim-nav-connect");
            navWorker.setDaemon(true);
            navWorker.start();
        }

        private void attemptNav(Object ctx) {
            boolean ok = false;
            boolean isAbsent = false;
            boolean isRefused = false;
            try {
                Class<?> cls = ReflectGate.forName(dimClass);
                ReflectGate.Call create = ReflectGate.find(cls, "create", 1);
                Object dim = create == null ? null : create.run(null, ctx);
                if (dim != null) {
                    Object navi = null;
                    ReflectGate.Call getNavi = ReflectGate.find(dim.getClass(), "getNaviInteraction", 0);
                    if (getNavi != null) {
                        try {
                            navi = getNavi.run(dim);
                        } catch (Throwable ignored) {
                            // navi sub-interaction optional
                        }
                    }
                    navHooks = ReflectGate.Listening.attachDim(dim, navi, new ReflectGate.Listening.Sink() {
                        @Override
                        public void offer(ReflectGate.Listening.Push push) {
                            if (("dim:onProjectionScreenStateChange".equals(push.method) || "dim:onProjectionScreenAction".equals(push.method))
                                    && push.args.length > 0 && push.args[0] instanceof Integer) {
                                int st = (Integer) push.args[0];
                                if (st == PROJ_HUD_REQUEST || st == PROJ_HUD_START) {
                                    navActive = true;
                                } else if (st == PROJ_HUD_END) {
                                    navActive = false;
                                }
                            }
                        }
                    });
                    ok = true;
                }
            } catch (ClassNotFoundException e) {
                isAbsent = true;
            } catch (ReflectGate.Refusal e) {
                isRefused = true;
            } catch (Throwable ignored) {
                // retry on backoff
            }
            synchronized (this) {
                if (ok) {
                    navRefused = false;
                    navReady = true;
                } else if (isAbsent) {
                    navAbsent = true;
                } else {
                    navRefused = isRefused;
                    navNotBefore = clock.now() + backoffMs[Math.min(navFailures, backoffMs.length - 1)];
                    navFailures++;
                }
                navWorker = null;
            }
        }

        private synchronized void startBsmAttempt() {
            if (bsmWorker != null || context == null || bsmAbsent || clock.now() < bsmNotBefore) {
                return;
            }
            final Object ctx = context;
            bsmWorker = new Thread(new Runnable() {
                @Override
                public void run() {
                    attemptBsm(ctx);
                }
            }, "car-bsm-connect");
            bsmWorker.setDaemon(true);
            bsmWorker.start();
        }

        private void attemptBsm(Object ctx) {
            String status = bsm.connect(bsmClass, ctx);
            synchronized (this) {
                if (bsm.connected()) {
                    bsmRefused = false;
                    bsmReady = true;
                } else if (status.startsWith("class not found")) {
                    bsmAbsent = true;
                } else {
                    bsmRefused = status.startsWith("error: Refusal");
                    bsmNotBefore = clock.now() + backoffMs[Math.min(bsmFailures, backoffMs.length - 1)];
                    bsmFailures++;
                }
                bsmWorker = null;
            }
        }

        private synchronized void startTripAttempt() {
            if (tripWorker != null || context == null || tripAbsent || clock.now() < tripNotBefore) {
                return;
            }
            final Object ctx = context;
            tripWorker = new Thread(new Runnable() {
                @Override
                public void run() {
                    attemptTrip(ctx);
                }
            }, "car-trip-connect");
            tripWorker.setDaemon(true);
            lastTripWorker = tripWorker;
            tripWorker.start();
        }

        private void attemptTrip(Object ctx) {
            String status = trip.connect(bsmClass, ctx);
            synchronized (this) {
                if (trip.managerUp()) {
                    tripRefused = false;
                    tripReady = true;
                } else if (status.startsWith("class not found")) {
                    tripAbsent = true;
                } else {
                    tripRefused = status.startsWith("error: Refusal");
                    tripNotBefore = clock.now() + backoffMs[Math.min(tripFailures, backoffMs.length - 1)];
                    tripFailures++;
                }
                tripWorker = null;
            }
        }

        /** The thread of the latest Trip 2 attempt, so a test can wait for it to end. */
        synchronized Thread lastTripWorker() {
            return lastTripWorker;
        }

        /** Starts one attempt if there is a context, none is running, the car is not absent and the backoff has passed. */
        private synchronized void startAttempt() {
            if (worker != null || context == null || absent || clock.now() < notBefore) {
                return;
            }
            final Object ctx = context;
            worker = new Thread(new Runnable() {
                @Override
                public void run() {
                    attempt(ctx);
                }
            }, "car-sensors-connect");
            worker.setDaemon(true);
            lastWorker = worker;
            worker.start();
        }

        /** Runs on the attempt's thread: one connect, then the thread ends. */
        private void attempt(Object ctx) {
            attempts++;
            String status = reader.connect(carClass, ctx);
            synchronized (this) {
                if (reader.connected()) {
                    refused = false;
                    ready = true;
                } else if (status.startsWith("class not found")) {
                    absent = true;
                } else {
                    refused = status.startsWith("error: Refusal");
                    notBefore = clock.now() + backoffMs[Math.min(failures, backoffMs.length - 1)];
                    failures++;
                }
                worker = null;
            }
        }
    }
}
