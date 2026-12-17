package com.ecarx.fake;

/** Test doubles for {@code Car.create(Context)} with a car info manager: a working one, one with a getter that throws, and one whose manager has no getter. Never part of the APK. */
public final class FakeInfoCar {
    private FakeInfoCar() {
    }

    /** The car hands out a manager; it answers 148.5 for the battery id and 7.5 for the others. */
    public static Object create(Object context) {
        return new InfoCar(new Manager(false));
    }

    /** Own classes: a second {@code create} here would be found first by name and count. */
    public static final class Throwing {
        private Throwing() {
        }

        public static Object create(Object context) {
            return new InfoCar(new Manager(true));
        }
    }

    public static final class NoGetter {
        private NoGetter() {
        }

        public static Object create(Object context) {
            return new InfoCar(new Object());
        }
    }

    /** A car whose own getter for the manager throws. */
    public static final class ManagerThrows {
        private ManagerThrows() {
        }

        public static Object create(Object context) {
            return new ThrowingCar();
        }
    }

    public static final class InfoCar {
        private final Object manager;

        InfoCar(Object manager) {
            this.manager = manager;
        }

        public Object getICarFunction() {
            return new Object();
        }

        public Object getSensorManager() {
            return null;
        }

        public Object getCarInfoManager() {
            return manager;
        }
    }

    public static final class ThrowingCar {
        public Object getICarFunction() {
            return new Object();
        }

        public Object getSensorManager() {
            return null;
        }

        public Object getCarInfoManager() {
            throw new IllegalStateException("no manager today");
        }
    }

    public static final class Manager {
        private final boolean throwing;

        Manager(boolean throwing) {
            this.throwing = throwing;
        }

        public float getCarInfoFloat(int id) {
            if (throwing) {
                throw new IllegalStateException("denied");
            }
            return id == 0x200200 ? 148.5f : 7.5f;
        }
    }
}
