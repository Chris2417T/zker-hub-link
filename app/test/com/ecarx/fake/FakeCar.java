package com.ecarx.fake;

import com.zeekrlife.fake.CarImpl;
import com.zeekrlife.fake.FunctionImpl;
import com.zeekrlife.fake.RogueFunction;
import com.zeekrlife.fake.SlowFunction;

/** Test doubles for {@code Car.create(Context)}: a car whose function object throws a car-side denial, and one the gate must refuse. */
public final class FakeCar {
    private FakeCar() {
    }

    public static Object create(Object context) {
        return new CarImpl(new FunctionImpl());
    }

    /** Own class: a car whose function object counts concurrent reads. */
    public static final class Slow {
        private Slow() {
        }

        public static Object create(Object context) {
            return new CarImpl(new SlowFunction());
        }
    }

    /** Own class: a second {@code create} here would be found first by name and count. */
    public static final class Rogue {
        private Rogue() {
        }

        public static Object create(Object context) {
            return new CarImpl(new RogueFunction());
        }
    }
}
