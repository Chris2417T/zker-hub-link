package com.zeekrlife.fake;

/** Test double: a vendor sensor object whose getters are declared by no allowed type, so the gate must refuse them. */
public class RogueSensor {
    public Object getSensorEvent(int id) {
        return 0x00200230;
    }

    public Object getSensorLatestValue(int id) {
        return 13.40348f;
    }
}
