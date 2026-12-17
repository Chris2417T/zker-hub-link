package android.car;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Test double in android.car. for the Trip 2 reads: a setting_zeekr manager that has no blind-spot constant at all, answers a float or an
 * int only in the area the real car uses, and gives 255 / 1.4E-45 in any other. Never part of the APK.
 */
public final class FakeTripCar {
    /** How many of the next cars made answer "no manager" (the first connect of the real car); one car is made for each connect. */
    public static volatile int managerMissing;
    /** True: every read of the manager throws, as a link that has gone bad. */
    public static volatile boolean down;
    /** How many times a connect asked for the car. */
    public static volatile int creates;
    /** Every (property, area) the manager was asked, in order. */
    public static final List<String> asked = Collections.synchronizedList(new ArrayList<String>());
    public static volatile float energy = 16.9f;
    public static volatile float average = 15.5f;
    public static volatile int speed = 300;
    public static volatile int time = 12660;

    public static final class Manager {
        public float getFloatProperty(int propId, int areaId) {
            asked.add("f" + Integer.toHexString(propId) + "@" + Integer.toHexString(areaId));
            if (down) {
                throw new IllegalStateException("manager down");
            }
            if (propId == 0x7060 && areaId == 0) {
                return energy;
            }
            if (propId == 0xF004 && areaId == 0x80000000) {
                return average;
            }
            return Float.MIN_VALUE;
        }

        public int getIntProperty(int propId, int areaId) {
            asked.add("i" + Integer.toHexString(propId) + "@" + Integer.toHexString(areaId));
            if (down) {
                throw new IllegalStateException("manager down");
            }
            if (propId == 0x7042 && areaId == 0x80000000) {
                return speed;
            }
            if (propId == 0x7041 && areaId == 0x80000000) {
                return time;
            }
            return 255;
        }
    }

    private final Manager manager = new Manager();
    private final boolean missing;

    private FakeTripCar(boolean missing) {
        this.missing = missing;
    }

    public static FakeTripCar createCar(Object ctx) {
        creates++;
        boolean missing = managerMissing > 0;
        if (missing) {
            managerMissing--;
        }
        return new FakeTripCar(missing);
    }

    public Object getCarManager(String service) {
        if (!"setting_zeekr".equals(service)) {
            return null;
        }
        return missing ? null : manager;
    }

    public void disconnect() {
    }
}
