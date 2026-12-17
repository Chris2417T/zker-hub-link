package com.zkerhub.link.app;

import android.graphics.Shader;

/**
 * The glow's gradients for the two colours the look uses (hud-edge-glow D4a, D11): built when the colours change and never otherwise, so a frame builds none.
 * The factory makes one gradient; a test counts its calls.
 */
final class PowerEdgeShaders {
    /** Makes the unit gradient for a colour. */
    interface Factory {
        Shader make(int colour);
    }

    private final Factory factory;
    private int accel;
    private int regen;
    private boolean ready;
    private Shader accelShader;
    private Shader regenShader;

    PowerEdgeShaders(Factory factory) {
        this.factory = factory;
    }

    /** Builds the gradients for these two colours; the same two again build nothing. */
    void prepare(int accelColour, int regenColour) {
        if (ready && accel == accelColour && regen == regenColour) {
            return;
        }
        accel = accelColour;
        regen = regenColour;
        ready = true;
        accelShader = factory.make(accelColour);
        regenShader = factory.make(regenColour);
    }

    /** The gradient of the acceleration colour, or of the regeneration's for any other. */
    Shader of(int colour) {
        return colour == accel ? accelShader : regenShader;
    }
}
