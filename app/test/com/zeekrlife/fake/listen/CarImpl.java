package com.zeekrlife.fake.listen;

import com.ecarx.fake.listen.ICarConnect;

/** Test double for the vendor car object with the connect-watcher methods. */
public class CarImpl implements ICarConnect {
    private final Object sensor;
    private final Object function;

    public CarImpl(Object sensor, Object function) {
        this.sensor = sensor;
        this.function = function;
    }

    @Override
    public Object getICarFunction() {
        return function;
    }

    @Override
    public Object getSensorManager() {
        return sensor;
    }

    @Override
    public void registerConnectWatcher(IConnectWatcher watcher) {
        throw new AssertionError("must never be reached");
    }

    @Override
    public void unregisterConnectWatcher() {
        throw new AssertionError("must never be reached");
    }
}
