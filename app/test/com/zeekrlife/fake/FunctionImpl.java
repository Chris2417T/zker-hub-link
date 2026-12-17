package com.zeekrlife.fake;

import com.ecarx.fake.IFunction;

/** Test double for a vendor implementation class, which sits outside the allowed prefixes (as com.zeekrlife.adaptapi.car.impl does). */
public class FunctionImpl implements IFunction {
    @Override
    public Object getFunctionValue(int id) {
        return "impl" + id;
    }

    @Override
    public Object setFunctionValue(int id, int value) {
        throw new AssertionError("must never be reached");
    }

    @Override
    public Object getSupportedFunctionZones(int id) {
        throw new SecurityException("car-side permission denial");
    }

    /** Declared only here: no allowed class declares it. */
    public Object helper() {
        return "helper";
    }
}
