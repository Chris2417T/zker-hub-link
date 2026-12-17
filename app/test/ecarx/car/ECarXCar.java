package ecarx.car;

import ecarx.car.hardware.signal.CarSignalManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Test double for the Cityray's ECarXCar (the car_signal route), in the package the discovery asks about. Never part of the APK. */
public class ECarXCar {
    public static final List<String> CALLS = Collections.synchronizedList(new ArrayList<String>());

    public Object getCarManager(String name) {
        CALLS.add("getCarManager:" + name);
        return "car_signal".equals(name) ? new CarSignalManager() : "other";
    }

    public void disconnect() {
        CALLS.add("disconnect");
        throw new AssertionError("must never be reached");
    }

    public Object getProperty(int id) {
        CALLS.add("getProperty");
        throw new AssertionError("must never be reached");
    }
}
