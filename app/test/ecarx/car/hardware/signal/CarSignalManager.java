package ecarx.car.hardware.signal;

import ecarx.car.ECarXCar;

/** Test double for the Cityray's CarSignalManager. Never part of the APK. */
public class CarSignalManager {
    public Object isFloatSignal(int id) {
        ECarXCar.CALLS.add("isFloatSignal");
        return id == SignalId.CAR_SPD_VEHICLE;
    }

    public Object getSignalValue(int id) {
        ECarXCar.CALLS.add("getSignalValue");
        return 7;
    }

    public Object getFloatSignalValue(int id) {
        ECarXCar.CALLS.add("getFloatSignalValue");
        return 13.5f;
    }

    public void registerCallback(Object filter) {
        ECarXCar.CALLS.add("registerCallback");
        throw new AssertionError("must never be reached");
    }

    public void setSignalValue(int id, int value) {
        ECarXCar.CALLS.add("setSignalValue");
        throw new AssertionError("must never be reached");
    }
}
