package com.ecarx.fake.listen;

/** Test double for the ECARX function interface with its watcher and write-like methods (the 7X's own list). Never part of the APK. */
public interface ICarFunction {
    Object getFunctionValue(int id);

    Object getFunctionValue(int id, int zone);

    Object getCustomizeFunctionValue(int id);

    Object getCustomizeFunctionValue(int id, int zone);

    Object isFunctionSupported(int id);

    Object isFunctionSupported(int id, int zone);

    Object getSupportedFunctionZones(int id);

    Object getSupportedFunctionValue(int id);

    Object getSupportedFunctionValue(int id, int zone);

    Object getBytesFunctionValue(int id, int zone);

    void registerFunctionValueWatcher(IFunctionValueWatcher watcher);

    void registerFunctionValueWatcher(int id, IFunctionValueWatcher watcher);

    void registerFunctionValueWatcher(int[] ids, IFunctionValueWatcher watcher);

    void registerFunctionValueWatcherWithArrayLocked(IFunctionValueWatcher watcher, int[] ids);

    void unregisterFunctionValueWatcher(IFunctionValueWatcher watcher);

    void setAdapt(ISensor.Adapt adapt);

    void setBytesFunctionValue(int id, int zone, byte[] value);

    void setCustomizeFunctionValue(int id, float value);

    void setCustomizeFunctionValue(int id, int zone, float value);

    void setFunctionValue(int id, int value);

    void setFunctionValue(int id, int zone, int value);

    /** The car's own watcher type. */
    interface IFunctionValueWatcher {
        void onFunctionValueChanged(int id, int zone, int value);

        void onCustomizeFunctionValueChanged(int id, int zone, float value);
    }
}
