package com.zeekrlife.fake;

import com.ecarx.fake.ICar;

/** Test double for a vendor car object that hands out a given sensor object and, if given, a function object. */
public class SensorCarImpl implements ICar {
    private final Object sensor;
    private final Object function;

    public SensorCarImpl(Object sensor) {
        this(sensor, null);
    }

    public SensorCarImpl(Object sensor, Object function) {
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
}
