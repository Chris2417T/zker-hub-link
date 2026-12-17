package android.car;

/** Test double in an allowed package (android.car.): the car-manager lookup and a setter. Never part of the APK. */
public final class FakeCarHost {
    private FakeCarHost() {
    }

    public static Object getCarManager(String name) {
        return "manager:" + name;
    }

    public static Object setIntProperty(int id, int value) {
        throw new AssertionError("must never be reached");
    }
}
