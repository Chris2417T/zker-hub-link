package com.zeekrlife.fake;

import com.ecarx.fake.ICar;

/** Test double for a vendor car object (outside the allowed prefixes) that hands out a given function object. */
public class CarImpl implements ICar {
    private final Object function;

    public CarImpl(Object function) {
        this.function = function;
    }

    @Override
    public Object getICarFunction() {
        return function;
    }

    @Override
    public Object getSensorManager() {
        return null;
    }
}
