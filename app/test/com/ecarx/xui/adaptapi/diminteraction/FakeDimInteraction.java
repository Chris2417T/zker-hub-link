package com.ecarx.xui.adaptapi.diminteraction;

import android.content.Context;

/** Test fake for ECARX DimInteraction read-only discovery, getters & callback listeners. */
public final class FakeDimInteraction {
    public static final String FAKE_SERVICE = "fake_dim";
    public static volatile int naviMode = 1;
    public static volatile int naviStatus = 0;
    public static volatile int showOption = 0;
    public static volatile IProjectionScreenCallback registeredProj;
    public static volatile boolean unregisteredProj;

    public interface IProjectionScreenCallback {
        void onProjectionScreenAction(int action);
    }

    public static FakeDimInteraction create(Context context) {
        return new FakeDimInteraction();
    }

    public int getShowPresentationOption() {
        return showOption;
    }

    public String getDimDisplayCardItem() {
        return "card:" + showOption;
    }

    public FakeMenu getDimMenuInteraction() {
        return new FakeMenu();
    }

    public FakeNavi getNaviInteraction() {
        return new FakeNavi();
    }

    public static final class FakeMenu {
        public int getNaviMode() {
            return naviMode;
        }

        public int getMenuTab() {
            return 2;
        }

        public void setNaviMode(int mode) {
            throw new AssertionError("write method must never be called");
        }
    }

    public static final class FakeNavi {
        public int getNaviStatus() {
            return naviStatus;
        }

        public boolean registerProjectionScreenCallback(IProjectionScreenCallback cb) {
            registeredProj = cb;
            return true;
        }

        public boolean unregisterProjectionScreenCallback(IProjectionScreenCallback cb) {
            if (registeredProj == cb) {
                unregisteredProj = true;
                registeredProj = null;
            }
            return true;
        }

        public void updateTurnByTurnArrow(int arrow) {
            throw new AssertionError("write method must never be called");
        }
    }
}
