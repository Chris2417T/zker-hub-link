package com.zeekrlife.fake;

import com.ecarx.fake.ISensor;

/** Test double for a vendor sensor object: speed in m/s and a gear code, or a car-side error when a value is null. */
public class SensorImpl implements ISensor {
    private final Object speed;
    private final Object gear;

    public SensorImpl(Object speed, Object gear) {
        this.speed = speed;
        this.gear = gear;
    }

    @Override
    public Object getSensorEvent(int id) {
        if (gear == null) {
            throw new IllegalStateException("car-side failure");
        }
        return gear;
    }

    @Override
    public Object getSensorLatestValue(int id) {
        if (speed == null) {
            throw new IllegalStateException("car-side failure");
        }
        return speed;
    }
}
