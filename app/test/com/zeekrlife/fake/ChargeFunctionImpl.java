package com.zeekrlife.fake;

import com.ecarx.fake.ICustomFunction;

/** Test double for the vendor function object while charging: plain reads say "impl" + id, float reads say "cust" + id + "@" + zone. */
public class ChargeFunctionImpl extends FunctionImpl implements ICustomFunction {
    @Override
    public Object getCustomizeFunctionValue(int id, int zone) {
        return "cust" + id + "@" + zone;
    }
}
