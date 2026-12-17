package com.zeekrlife.fake;

/** Test double: a vendor function object whose zones method is declared by no allowed type, so the gate must refuse it. */
public class RogueFunction {
    public Object getSupportedFunctionZones(int id) {
        return new int[] {1, 2};
    }
}
