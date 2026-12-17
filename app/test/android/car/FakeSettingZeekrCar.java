package android.car;

/** Test double in android.car. for setting_zeekr LCMA blind-spot mirror lamp reads and extra Car managers. Never part of the APK. */
public final class FakeSettingZeekrCar {
    public static volatile int leftValue = 0;
    public static volatile int rightValue = 0;
    public static volatile int navActive = 0;
    public static volatile int sensorSpeedLimit = 80;
    public static volatile String drivingState = "PARKED";
    public static volatile CarSettingStateChangeCallback registeredSettingCb;
    public static volatile boolean unregisteredSettingCb;
    public static volatile boolean disconnected;

    public interface CarSettingStateChangeCallback {
        void onStateChanged(int propId, int areaId, int value);
    }

    public static final class FakeSettingZeekrManager {
        public static final int ID_SETTING_FUNC_LCMA_INDCN_DATA = 0x29010100;
        public static final int ID_SETTING_FUNC_NAVI_ACTIVE = 0x29010200;
        public static final int ID_SETTING_FUNC_USER_PASSWORD = 0x29010300;

        public int getIntProperty(int propId, int areaId) {
            if (propId == ID_SETTING_FUNC_NAVI_ACTIVE) {
                return navActive;
            }
            if (propId == ID_SETTING_FUNC_USER_PASSWORD) {
                throw new AssertionError("private constant must never be read");
            }
            if (propId != ID_SETTING_FUNC_LCMA_INDCN_DATA) {
                return 255;
            }
            if (areaId == 0x1) {
                return leftValue;
            }
            if (areaId == 0x4) {
                return rightValue;
            }
            return 255;
        }

        public boolean registerSettingCallback(CarSettingStateChangeCallback cb) {
            registeredSettingCb = cb;
            return true;
        }

        public boolean unregisterSettingCallback(CarSettingStateChangeCallback cb) {
            if (cb == registeredSettingCb) {
                unregisteredSettingCb = true;
                registeredSettingCb = null;
            }
            return true;
        }
    }

    public static final class FakeSensorManager {
        public int[] getSupportedSensors() {
            return new int[] {11};
        }

        public String getLatestSensorEvent(int sensorType) {
            return sensorType == 11 ? "CarSensorEvent{type=11,val=" + sensorSpeedLimit + "}" : null;
        }
    }

    public static final class FakeDrivingStateManager {
        public String getCurrentCarDrivingState() {
            return "CarDrivingStateEvent{state=" + drivingState + "}";
        }
    }

    private final FakeSettingZeekrManager mgr = new FakeSettingZeekrManager();
    private final FakeSensorManager sensorMgr = new FakeSensorManager();
    private final FakeDrivingStateManager drivingMgr = new FakeDrivingStateManager();

    public static FakeSettingZeekrCar createCar(Object ctx) {
        return new FakeSettingZeekrCar();
    }

    public Object getCarManager(String service) {
        if ("setting_zeekr".equals(service)) {
            return mgr;
        }
        if ("sensor".equals(service)) {
            return sensorMgr;
        }
        if ("drivingstate".equals(service)) {
            return drivingMgr;
        }
        return null;
    }

    public void disconnect() {
        disconnected = true;
    }
}
