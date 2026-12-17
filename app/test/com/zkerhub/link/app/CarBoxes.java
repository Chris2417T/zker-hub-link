package com.zkerhub.link.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The test oracle for what the car blocks after L8 (refuter-25 row 1), written out by value and sharing no code with {@link HudCar}: the gear and the route items
 * from the Theme rows, the four band rectangles and the car picture as literals. The car view row and its clear inside are not obstacles.
 */
final class CarBoxes {
    private static final int[][][] BAND = {
        {},
        {{695, 30, 414, 64}, {695, 94, 34, 172}, {1065, 94, 44, 172}, {695, 266, 414, 34}},
        {{512, 30, 416, 64}, {512, 94, 34, 176}, {884, 94, 44, 176}, {512, 270, 416, 34}}};
    private static final int[][] PICTURE = {null, {863, 193, 78, 70}, {682, 195, 75, 58}};

    private CarBoxes() {
    }

    /** What items keep off in a mode: the gear and route items always, the band and the picture while {@code blocked}. */
    static int[][] of(HudMode mode, boolean blocked) {
        int s = mode == HudMode.STANDARD ? 0 : mode == HudMode.DYNAMIC ? 1 : 2;
        List<int[]> out = new ArrayList<>();
        out.add(Theme.HUD_CAR_ROWS[s][0]);
        for (int i = 3; i < Theme.HUD_CAR_ROWS[s].length; i++) {
            out.add(Theme.HUD_CAR_ROWS[s][i]);
        }
        if (blocked && s > 0) {
            out.addAll(Arrays.asList(BAND[s]));
            out.add(PICTURE[s]);
        }
        return out.toArray(new int[0][]);
    }

    /** As {@link #of} with the switch on, the stored default. */
    static int[][] on(HudMode mode) {
        return of(mode, true);
    }
}
