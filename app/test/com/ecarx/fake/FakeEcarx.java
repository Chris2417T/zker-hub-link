package com.ecarx.fake;

/** Test double in an allowed package (com.ecarx.): static methods the ReflectGate tests call. Never part of the APK. */
public final class FakeEcarx {
    private FakeEcarx() {
    }

    public static Object setFunctionValue(int id, int value) {
        throw new AssertionError("must never be reached");
    }

    public static Object getFunctionValue(int id) {
        return id + 1;
    }
}
