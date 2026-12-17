package com.zeekrlife.fake.listen;

import com.ecarx.fake.listen.ICarFunction;
import com.ecarx.fake.listen.ISensor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Test double for the vendor function object: answers by a function of (method, id, zone), counts every call, can refuse the whole watcher. */
public class FunctionImpl implements ICarFunction {
    /** What a getter returns: null for nothing, a Throwable is thrown. */
    public interface Answer {
        Object of(String method, int id, int zone);
    }

    public final List<String> calls = Collections.synchronizedList(new ArrayList<String>());
    public volatile IFunctionValueWatcher watcher;
    public volatile boolean failWhole;
    public volatile boolean failUnregister;
    public volatile int failChunksOver = Integer.MAX_VALUE;
    public volatile Answer answer = (m, id, z) -> null;
    public volatile Runnable onRegister;

    private Object ans(String m, int id, int zone) {
        calls.add(m);
        Object v = answer.of(m, id, zone);
        if (v instanceof RuntimeException) {
            throw (RuntimeException) v;
        }
        return v;
    }

    @Override
    public Object getFunctionValue(int id) {
        return ans("getFunctionValue", id, 0);
    }

    @Override
    public Object getFunctionValue(int id, int zone) {
        return ans("getFunctionValue2", id, zone);
    }

    @Override
    public Object getCustomizeFunctionValue(int id) {
        return ans("getCustomizeFunctionValue", id, 0);
    }

    @Override
    public Object getCustomizeFunctionValue(int id, int zone) {
        return ans("getCustomizeFunctionValue2", id, zone);
    }

    @Override
    public Object isFunctionSupported(int id) {
        return ans("isFunctionSupported", id, 0);
    }

    @Override
    public Object isFunctionSupported(int id, int zone) {
        return ans("isFunctionSupported2", id, zone);
    }

    @Override
    public Object getSupportedFunctionZones(int id) {
        return ans("getSupportedFunctionZones", id, 0);
    }

    @Override
    public Object getSupportedFunctionValue(int id) {
        return ans("getSupportedFunctionValue", id, 0);
    }

    @Override
    public Object getSupportedFunctionValue(int id, int zone) {
        return ans("getSupportedFunctionValue2", id, zone);
    }

    @Override
    public Object getBytesFunctionValue(int id, int zone) {
        return ans("getBytesFunctionValue", id, zone);
    }

    @Override
    public void registerFunctionValueWatcher(IFunctionValueWatcher w) {
        calls.add("registerFunctionValueWatcher");
        if (failWhole) {
            throw new IllegalStateException("no whole-form watcher");
        }
        watcher = w;
        if (onRegister != null) {
            onRegister.run();
        }
    }

    @Override
    public void registerFunctionValueWatcher(int id, IFunctionValueWatcher w) {
        calls.add("registerFunctionValueWatcher1");
        throw new AssertionError("must never be reached");
    }

    @Override
    public void registerFunctionValueWatcher(int[] ids, IFunctionValueWatcher w) {
        calls.add("registerFunctionValueWatcherIds:" + ids.length);
        if (ids.length > failChunksOver) {
            throw new IllegalStateException("chunk too long " + ids.length);
        }
        watcher = w;
    }

    @Override
    public void registerFunctionValueWatcherWithArrayLocked(IFunctionValueWatcher w, int[] ids) {
        calls.add("registerFunctionValueWatcherWithArrayLocked");
        throw new AssertionError("must never be reached");
    }

    @Override
    public void unregisterFunctionValueWatcher(IFunctionValueWatcher w) {
        calls.add("unregisterFunctionValueWatcher");
        if (failUnregister) {
            throw new IllegalStateException("cannot unregister");
        }
    }

    @Override
    public void setAdapt(ISensor.Adapt adapt) {
        calls.add("setAdapt");
        throw new AssertionError("must never be reached");
    }

    @Override
    public void setBytesFunctionValue(int id, int zone, byte[] value) {
        calls.add("setBytesFunctionValue");
        throw new AssertionError("must never be reached");
    }

    @Override
    public void setCustomizeFunctionValue(int id, float value) {
        calls.add("setCustomizeFunctionValue");
        throw new AssertionError("must never be reached");
    }

    @Override
    public void setCustomizeFunctionValue(int id, int zone, float value) {
        calls.add("setCustomizeFunctionValue3");
        throw new AssertionError("must never be reached");
    }

    @Override
    public void setFunctionValue(int id, int value) {
        calls.add("setFunctionValue");
        throw new AssertionError("must never be reached");
    }

    @Override
    public void setFunctionValue(int id, int zone, int value) {
        calls.add("setFunctionValue3");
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
