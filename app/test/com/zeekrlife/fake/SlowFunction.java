package com.zeekrlife.fake;

import com.ecarx.fake.IFunction;

import java.util.concurrent.atomic.AtomicInteger;

/** Test double: a function object that counts how many threads are inside a read at once. */
public class SlowFunction implements IFunction {
    public static final AtomicInteger INSIDE = new AtomicInteger();
    public static final AtomicInteger MOST = new AtomicInteger();

    @Override
    public Object getFunctionValue(int id) {
        int now = INSIDE.incrementAndGet();
        MOST.accumulateAndGet(now, Math::max);
        try {
            Thread.sleep(2);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            INSIDE.decrementAndGet();
        }
        return "slow" + id;
    }

    @Override
    public Object setFunctionValue(int id, int value) {
        throw new AssertionError("must never be reached");
    }

    @Override
    public Object getSupportedFunctionZones(int id) {
        return null;
    }
}
