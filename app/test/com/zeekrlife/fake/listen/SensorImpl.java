package com.zeekrlife.fake.listen;

import com.ecarx.fake.listen.ISensor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BiFunction;

/** Test double for the vendor sensor object (outside the allowed prefixes, as the 7X's is): counts every call, can throw on register. */
public class SensorImpl implements ISensor {
    public final List<String> calls = Collections.synchronizedList(new ArrayList<String>());
    public volatile ISensorListener listener;
    public volatile Runnable onRegister;
    /** Ids whose registerListener throws. */
    public final List<Integer> failIds = new ArrayList<>();
    public volatile boolean failUnregister;
    /** The answer of a getter, by method name and id. */
    public volatile BiFunction<String, Integer, Object> answer = (m, id) -> null;

    @Override
    public Object getSensorEvent(int id) {
        calls.add("getSensorEvent");
        return answer.apply("getSensorEvent", id);
    }

    @Override
    public Object getSensorLatestValue(int id) {
        calls.add("getSensorLatestValue");
        return answer.apply("getSensorLatestValue", id);
    }

    @Override
    public Object getSensorArrayData(int id) {
        calls.add("getSensorArrayData");
        return answer.apply("getSensorArrayData", id);
    }

    @Override
    public Object getSensorGroupLatestValue(int group) {
        calls.add("getSensorGroupLatestValue");
        return answer.apply("getSensorGroupLatestValue", group);
    }

    @Override
    public Object getMountAngle() {
        calls.add("getMountAngle");
        return answer.apply("getMountAngle", 0);
    }

    @Override
    public Object isSensorSupported(int id) {
        calls.add("isSensorSupported");
        return answer.apply("isSensorSupported", id);
    }

    @Override
    public void registerListener(ISensorListener l, int id) {
        calls.add("registerListener:" + id);
        listener = l;
        if (onRegister != null) {
            onRegister.run();
        }
        if (failIds.contains(id)) {
            throw new IllegalStateException("register refused " + id);
        }
    }

    @Override
    public void registerListener(ISensorListener l, int id, int rate) {
        calls.add("registerListener3");
        throw new AssertionError("must never be reached");
    }

    @Override
    public void unregisterListener(ISensorListener l) {
        calls.add("unregisterListener");
        if (failUnregister) {
            throw new IllegalStateException("cannot unregister");
        }
    }

    @Override
    public void setAdapt(Adapt adapt) {
        calls.add("setAdapt");
        throw new AssertionError("must never be reached");
    }

    public int count(String prefix) {
        int n = 0;
        synchronized (calls) {
            for (String c : calls) {
                if (c.startsWith(prefix)) {
                    n++;
                }
            }
        }
        return n;
    }
}
