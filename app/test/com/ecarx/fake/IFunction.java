package com.ecarx.fake;

/** Test double: the interface a vendor implementation class (outside com.ecarx.) implements. Never part of the APK. */
public interface IFunction {
    Object getFunctionValue(int id);

    Object setFunctionValue(int id, int value);

    Object getSupportedFunctionZones(int id);
}
