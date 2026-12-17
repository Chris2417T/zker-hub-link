package com.ecarx.fake.listen;

/** Test double: the car interface's connect-watcher methods of the 7X's write-like list. Never part of the APK. */
public interface ICarConnect {
    Object getICarFunction();

    Object getSensorManager();

    void registerConnectWatcher(IConnectWatcher watcher);

    void unregisterConnectWatcher();

    /** The car's own connect watcher type. */
    interface IConnectWatcher {
    }
}
