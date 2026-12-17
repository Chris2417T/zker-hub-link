package com.ecarx.fake;

import com.zeekrlife.fake.RogueSensor;
import com.zeekrlife.fake.SensorCarImpl;
import com.zeekrlife.fake.SensorImpl;

/** Test doubles for {@code Car.create(Context)} with a sensor manager: a working one, a failing one and one the gate must refuse. */
public final class FakeSensorCar {
    private FakeSensorCar() {
    }

    /** Speed 13.40348 m/s and gear P (0x00200230). */
    public static Object create(Object context) {
        return new SensorCarImpl(new SensorImpl(13.40348f, 0x00200230));
    }

    /** Own classes: a second {@code create} here would be found first by name and count. */
    public static final class Failing {
        private Failing() {
        }

        public static Object create(Object context) {
            return new SensorCarImpl(new SensorImpl(null, null));
        }
    }

    /** A connect that takes a second, as the 7X's first one did. */
    public static final class Slow {
        private Slow() {
        }

        public static Object create(Object context) {
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            return FakeSensorCar.create(context);
        }
    }

    /** A connect that fails until {@code works} is set, counting its attempts. */
    public static final class Flaky {
        public static volatile boolean works;
        public static volatile int creates;

        private Flaky() {
        }

        public static Object create(Object context) {
            creates++;
            if (!works) {
                throw new IllegalStateException("car service not ready");
            }
            return FakeSensorCar.create(context);
        }
    }

    /** A working car that also has a function interface, as the 7X has: the HUD Dynamic switch reads 1 (S129f). */
    public static final class WithFunction {
        private WithFunction() {
        }

        public static Object create(Object context) {
            return new SensorCarImpl(new SensorImpl(13.40348f, 0x00200230), new com.zeekrlife.fake.FunctionImpl());
        }
    }

    /** A working car whose function object also has the float getter (charge-tracker E1). */
    public static final class WithCharge {
        private WithCharge() {
        }

        public static Object create(Object context) {
            return new SensorCarImpl(new SensorImpl(13.40348f, 0x00200230), new com.zeekrlife.fake.ChargeFunctionImpl());
        }
    }

    public static final class Rogue {
        private Rogue() {
        }

        public static Object create(Object context) {
            return new SensorCarImpl(new RogueSensor());
        }
    }
}
