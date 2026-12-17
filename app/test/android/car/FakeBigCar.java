package android.car;

import java.util.ArrayList;
import java.util.List;

/**
 * Test double in android.car. for the whole property section: a property manager with a few properties and a setting_zeekr manager that lists
 * {@link #ZEEKR_COUNT} (790, the real car's count) unnamed integer properties, each with one area. Never part of the APK.
 */
public final class FakeBigCar {
    public static final int ZEEKR_COUNT = 790;
    /** Milliseconds each setting_zeekr read takes. */
    public static volatile long readMs;
    /** Milliseconds each property-manager read takes (the first scan). */
    public static volatile long propertyReadMs;
    /** The first property-manager read blocks this long and ignores an interrupt, as a car call that cannot be cancelled. */
    public static volatile long propertyBlockMs;
    /** The setting_zeekr property whose read blocks for {@link #blockMs}, or -1. */
    public static volatile int blockId = -1;
    public static volatile long blockMs;
    public static final List<Integer> zeekrReads = new ArrayList<Integer>();

    public static final class Config {
        private final int id;
        private final Class<?> type;

        Config(int id, Class<?> type) {
            this.id = id;
            this.type = type;
        }

        public int getPropertyId() {
            return id;
        }

        public int[] getAreaIds() {
            return new int[] {0};
        }

        public Class<?> getPropertyType() {
            return type;
        }
    }

    public static final class Property {
        public List<Config> getPropertyList() {
            List<Config> out = new ArrayList<Config>();
            for (int i = 0; i < 5; i++) {
                out.add(new Config(0x11400000 + i, Integer.class));
            }
            return out;
        }

        public int getIntProperty(int propId, int areaId) throws InterruptedException {
            if (propertyBlockMs > 0) {
                long end = System.nanoTime() + propertyBlockMs * 1_000_000;
                while (System.nanoTime() < end) {
                    try {
                        Thread.sleep(10);
                    } catch (InterruptedException ignored) {
                        // keeps blocking: the cut worker comes back late
                    }
                }
                propertyBlockMs = 0;
            }
            if (propertyReadMs > 0) {
                Thread.sleep(propertyReadMs);
            }
            return propId & 0xFF;
        }
    }

    public static final class Zeekr {
        public List<Config> getPropertyList() {
            List<Config> out = new ArrayList<Config>();
            for (int i = 0; i < ZEEKR_COUNT; i++) {
                out.add(new Config(0x29100000 + i, Integer.class));
            }
            return out;
        }

        public int getIntProperty(int propId, int areaId) throws InterruptedException {
            synchronized (zeekrReads) {
                zeekrReads.add(propId);
            }
            if (propId == blockId) {
                Thread.sleep(blockMs);
            } else if (readMs > 0) {
                Thread.sleep(readMs);
            }
            return propId & 0xFFF;
        }
    }

    public static FakeBigCar createCar(Object ctx) {
        return new FakeBigCar();
    }

    public Object getCarManager(String service) {
        if ("property".equals(service)) {
            return new Property();
        }
        return "setting_zeekr".equals(service) ? new Zeekr() : null;
    }

    public void disconnect() {
    }
}
