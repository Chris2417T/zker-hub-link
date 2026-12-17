package com.zeekrlife.fake.listen;

import com.ecarx.fake.listen.ISignalRoute;

/** Test double: a vendor sensor object that has the Cityray's route to the signal manager. */
public class SensorRouteImpl extends SensorImpl implements ISignalRoute {
    @Override
    public Object getECarXCar() {
        return new ecarx.car.ECarXCar();
    }
}
