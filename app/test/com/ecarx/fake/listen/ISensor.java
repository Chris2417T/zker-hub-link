package com.ecarx.fake.listen;

/** Test double for the ECARX sensor interface with its listener methods (the 7X's own list, 8 Dec 2026 catalogue). Never part of the APK. */
public interface ISensor {
    Object getSensorEvent(int id);

    Object getSensorLatestValue(int id);

    Object getSensorArrayData(int id);

    Object getSensorGroupLatestValue(int group);

    Object getMountAngle();

    Object isSensorSupported(int id);

    void registerListener(ISensorListener listener, int id);

    void registerListener(ISensorListener listener, int id, int rate);

    void unregisterListener(ISensorListener listener);

    void setAdapt(Adapt adapt);

    /** The car's own listener type; callbacks of several shapes, with every primitive return type. */
    interface ISensorListener {
        void onSensorEventChanged(int id, int value);

        void onSensorValueChanged(int id, float value);

        int onOdd(int a, int b, long c);

        boolean onBool(int a);

        long onLong();

        float onFloat();

        double onDouble();

        short onShort();

        byte onByte();

        char onChar();

        Object onObject(Object a);

        void onMany(int id, int zone, byte[] bytes, Object[] objects, int[] ints, float[] floats, Object thing, String text);
    }

    /** An argument type of the write-like list, so the signatures print as the car's do. */
    interface Adapt {
    }
}
