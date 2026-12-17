package com.zkerhub.link.readings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The raw-capture step's read-only listeners (DECISIONS PA2, PA3): one sensor listener and one function-value watcher, made by
 * {@link ReflectGate#listener} and registered through {@link ReflectGate#listenMethod}, only while the step runs. Callbacks go into
 * a bounded queue that never blocks the car's thread; the capture's own thread drains it. {@link #close} (any thread) makes the
 * listener objects inert at once; {@link #unregister} (the capture's thread, once) takes the car out of the loop. A listener that
 * cannot be removed is inert and only counted ({@link #afterClose}). Nothing here sets, requests or writes anything on the car.
 */
final class RawListen implements ReflectGate.Listening.Sink {
    static final int QUEUE = 20_000;
    static final int DRAIN = 5_000;
    static final int MAX_FAILURES_LISTED = 20;
    static final int MAX_REGISTER_CALLS = 200;
    static final int CHUNK = 50;

    private final EcarxReader reader;
    private final ArrayBlockingQueue<ReflectGate.Listening.Push> queue = new ArrayBlockingQueue<>(QUEUE);
    private final AtomicLong queueDropped = new AtomicLong();
    private final AtomicLong afterClose = new AtomicLong();
    private final AtomicLong offered = new AtomicLong();
    private final AtomicBoolean unregistered = new AtomicBoolean();
    private volatile boolean closed;
    private volatile boolean anyRegistered;
    private volatile String unregisterResult = "pending";
    private volatile ReflectGate.Listening.Listener sensorListener;
    private volatile ReflectGate.Listening.Listener watcherListener;
    private Class<?> sensorType;
    private Class<?> watcherType;
    private boolean watcherWholeForm;

    RawListen(EcarxReader reader) {
        this.reader = reader;
    }

    @Override
    public void offer(ReflectGate.Listening.Push push) {
        if (closed) {
            afterClose.incrementAndGet();
        } else if (queue.offer(push)) {
            offered.incrementAndGet();
        } else {
            queueDropped.incrementAndGet();
        }
    }

    /** Takes at most {@code max} queued callbacks. */
    List<ReflectGate.Listening.Push> drain(int max) {
        List<ReflectGate.Listening.Push> out = new ArrayList<>();
        queue.drainTo(out, max);
        return out;
    }

    int queued() {
        return queue.size();
    }

    long queueDropped() {
        return queueDropped.get();
    }

    long offered() {
        return offered.get();
    }

    /** Callbacks that came after {@link #close}: counted, never written. */
    long afterClose() {
        return afterClose.get() + (sensorListener == null ? 0 : sensorListener.afterClose())
                + (watcherListener == null ? 0 : watcherListener.afterClose());
    }

    boolean unregisteredYet() {
        return unregistered.get();
    }

    String unregisterResult() {
        return unregisterResult;
    }

    /** Safe from any thread: the listener objects stop recording at once. Does not touch the car. */
    void close() {
        closed = true;
        ReflectGate.Listening.Listener s = sensorListener;
        ReflectGate.Listening.Listener w = watcherListener;
        if (s != null) {
            s.close();
        }
        if (w != null) {
            w.close();
        }
    }

    private static Json.Obj describe(Class<?> t) {
        if (t == null) {
            return null;
        }
        Json.Arr methods = Json.arr();
        for (String m : ReflectGate.signatures(t)) {
            methods.add(m);
        }
        return Json.obj().put("name", t.getName()).put("isInterface", t.isInterface()).put("methods", methods);
    }

    /**
     * Registers on the capture's thread, under the reader's lock: one sensor listener call per id, then the function watcher. Returns the
     * {@code probe:rawListen} line. Stops at once when {@link #close} has been called, so nothing registers after an unregister.
     */
    String register(List<Integer> sensorIds, List<Integer> functionIds) {
        Json.Obj line = Json.obj();
        Object sensor = reader.sensorObject();
        Object function = reader.functionObject();
        synchronized (reader.lock()) {
            line.put("sensors", registerSensors(sensor, sensorIds));
            line.put("functions", registerFunctions(function, functionIds));
        }
        line.put("sensorListenerType", describe(sensorType)).put("watcherType", describe(watcherType));
        line.put("queue", QUEUE);
        return line.toString();
    }

    private Json.Obj registerSensors(Object sensor, List<Integer> ids) {
        Json.Obj o = Json.obj().put("wanted", ids.size());
        if (sensor == null) {
            return o.put("status", "no sensor interface");
        }
        Class<?> lt = ReflectGate.Listening.listenerType(sensor.getClass(), "registerListener", 2);
        if (lt == null) {
            return o.put("status", "no sensor listener type");
        }
        sensorType = lt;
        int ok = 0;
        int failed = 0;
        Json.Arr first = Json.arr();
        try {
            ReflectGate.Listening.Listen reg = ReflectGate.Listening.listenMethod(sensor.getClass(), "registerListener", lt, int.class);
            sensorListener = ReflectGate.Listening.listener(lt, this);
            for (int id : ids) {
                if (closed || unregistered.get()) {
                    o.put("stoppedBy", "step ended");
                    break;
                }
                try {
                    reg.run(sensor, sensorListener.proxy, id);
                    ok++;
                    anyRegistered = true;
                } catch (ReflectGate.Refusal e) {
                    throw e;
                } catch (Throwable t) {
                    failed++;
                    if (first.size() < MAX_FAILURES_LISTED) {
                        first.add(VehicleSignals.hex(id) + " threw:" + EcarxReader.describe(t));
                    }
                }
            }
        } catch (ReflectGate.Refusal e) {
            return o.put("status", "refused: " + EcarxReader.describe(e)).put("ok", ok).put("failed", failed);
        } catch (Throwable t) {
            return o.put("status", "error: " + EcarxReader.describe(t)).put("ok", ok).put("failed", failed);
        }
        return o.put("status", "registered").put("ok", ok).put("failed", failed).put("firstFailures", first);
    }

    private Json.Obj registerFunctions(Object function, List<Integer> ids) {
        Json.Obj o = Json.obj().put("wanted", ids.size());
        if (function == null) {
            return o.put("status", "no function interface");
        }
        Class<?> wt = ReflectGate.Listening.listenerType(function.getClass(), "registerFunctionValueWatcher", 1);
        if (wt == null) {
            return o.put("status", "no function watcher type");
        }
        watcherType = wt;
        if (closed || unregistered.get()) {
            return o.put("status", "step ended");
        }
        try {
            watcherListener = ReflectGate.Listening.listener(wt, this);
            try {
                ReflectGate.Listening.Listen one = ReflectGate.Listening.listenMethod(function.getClass(), "registerFunctionValueWatcher", wt);
                one.run(function, watcherListener.proxy);
                anyRegistered = true;
                watcherWholeForm = true;
                return o.put("status", "registered").put("form", "whole");
            } catch (ReflectGate.Refusal e) {
                throw e;
            } catch (Throwable t) {
                o.put("wholeFormFailed", EcarxReader.describe(t));
            }
            ReflectGate.Listening.Listen part = ReflectGate.Listening.listenMethod(function.getClass(), "registerFunctionValueWatcher", int[].class, wt);
            int[] all = new int[ids.size()];
            for (int i = 0; i < all.length; i++) {
                all[i] = ids.get(i);
            }
            int[] calls = new int[1];
            int[] ok = new int[1];
            Json.Arr first = Json.arr();
            for (int from = 0; from < all.length; from += CHUNK) {
                registerPart(part, function, Arrays.copyOfRange(all, from, Math.min(all.length, from + CHUNK)), calls, ok, first);
            }
            return o.put("status", ok[0] > 0 ? "registered" : "failed").put("form", "ids").put("calls", calls[0]).put("okIds", ok[0])
                    .put("firstFailures", first);
        } catch (ReflectGate.Refusal e) {
            return o.put("status", "refused: " + EcarxReader.describe(e));
        } catch (Throwable t) {
            return o.put("status", "error: " + EcarxReader.describe(t));
        }
    }

    /** A chunk that throws is halved down to single ids, within {@link #MAX_REGISTER_CALLS} calls in all. */
    private void registerPart(ReflectGate.Listening.Listen part, Object function, int[] ids, int[] calls, int[] ok, Json.Arr first) throws Exception {
        if (ids.length == 0 || calls[0] >= MAX_REGISTER_CALLS || closed || unregistered.get()) {
            return;
        }
        calls[0]++;
        try {
            part.run(function, ids, watcherListener.proxy);
            ok[0] += ids.length;
            anyRegistered = true;
        } catch (ReflectGate.Refusal e) {
            throw e;
        } catch (Throwable t) {
            if (ids.length == 1) {
                if (first.size() < MAX_FAILURES_LISTED) {
                    first.add(VehicleSignals.hex(ids[0]) + " threw:" + EcarxReader.describe(t));
                }
                return;
            }
            int mid = ids.length / 2;
            registerPart(part, function, Arrays.copyOfRange(ids, 0, mid), calls, ok, first);
            registerPart(part, function, Arrays.copyOfRange(ids, mid, ids.length), calls, ok, first);
        }
    }

    /**
     * Closes the listener objects first, then unregisters exactly once (the capture's thread, under the reader's lock). Returns how it
     * went: "none registered", "ok" or "threw:...". A second call returns the first call's answer without touching the car.
     */
    String unregister() {
        if (!unregistered.compareAndSet(false, true)) {
            return unregisterResult;
        }
        close();
        if (!anyRegistered) {
            unregisterResult = "none registered";
            return unregisterResult;
        }
        StringBuilder bad = new StringBuilder();
        Object sensor = reader.sensorObject();
        Object function = reader.functionObject();
        synchronized (reader.lock()) {
            if (sensorListener != null && sensor != null && sensorType != null) {
                try {
                    ReflectGate.Listening.listenMethod(sensor.getClass(), "unregisterListener", sensorType).run(sensor, sensorListener.proxy);
                } catch (Throwable t) {
                    bad.append("sensor threw:").append(EcarxReader.describe(t)).append(' ');
                }
            }
            if (watcherListener != null && function != null && watcherType != null) {
                try {
                    ReflectGate.Listening.listenMethod(function.getClass(), "unregisterFunctionValueWatcher", watcherType)
                            .run(function, watcherListener.proxy);
                } catch (Throwable t) {
                    bad.append("watcher threw:").append(EcarxReader.describe(t));
                }
            }
        }
        unregisterResult = bad.length() == 0 ? "ok" : "threw:" + bad.toString().trim();
        return unregisterResult;
    }

    boolean wholeWatcher() {
        return watcherWholeForm;
    }
}
