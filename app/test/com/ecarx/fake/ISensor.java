package com.ecarx.fake;

/** Test double: the sensor interface a vendor implementation class implements. Never part of the APK. */
public interface ISensor {
    Object getSensorEvent(int id);

    Object getSensorLatestValue(int id);
}
