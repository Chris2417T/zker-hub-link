package com.ecarx.fake.listen;

import com.zeekrlife.fake.listen.CarImpl;

/** Test double for {@code Car.create(Context)}: the car whose sensor and function objects the test planted in the statics. */
public final class FakeListenCar {
    public static volatile Object sensor;
    public static volatile Object function;

    private FakeListenCar() {
    }

    public static Object create(Object context) {
        return new CarImpl(sensor, function);
    }
}
