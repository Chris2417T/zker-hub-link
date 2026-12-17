package com.zkerhub.link.app;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;
import java.util.Set;

/**
 * Right-hand column of the Map Editor's Edits tab: lists all user-added/edited speed cameras
 * with their nearest road name, coordinates, type and travel direction, plus quick controls
 * to jump to the camera on the map, cycle type/direction, mute/unmute, or delete.
 */
final class CameraEditsList {
    interface Host {
        void camerasChanged();

        void showCameraOnMap(CameraStore.UserCamera u);
    }

    private final Context context;
    private final AppPrefs prefs;
    private final OsmLimits map;
    private final MapGeometry geometry;
    private final Host host;
    private final LinearLayout view;
    private final TextView empty;
    private final ScrollView scroll;
    private final LinearLayout rows;

    CameraEditsList(Context context, AppPrefs prefs, OsmLimits map, MapGeometry geometry, Host host) {
        this.context = context;
        this.prefs = prefs;
        this.map = map;
        this.geometry = geometry;
        this.host = host;
        view = Ui.column(context);
        empty = Ui.text(context, "No camera edits yet. Tap \"+ Camera\" on the map or double-tap the speed limit sign while driving.", false, true);
        empty.setGravity(Theme.GRAVITY_CENTER);
        view.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1));
        scroll = new ScrollView(context);
        rows = Ui.column(context);
        scroll.addView(rows);
        view.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        refresh();
    }

    View view() {
        return view;
    }

    void refresh() {
        List<CameraStore.UserCamera> users = prefs.camUsers();
        Set<Long> muted = prefs.camMuted();
        rows.removeAllViews();
        boolean none = users.isEmpty();
        empty.setVisibility(none ? View.VISIBLE : View.GONE);
        scroll.setVisibility(none ? View.GONE : View.VISIBLE);
        if (none) {
            return;
        }
        int pad = Ui.dp(context, Theme.GAP_DP);
        for (int i = users.size() - 1; i >= 0; i--) {
            final CameraStore.UserCamera u = users.get(i);
            final boolean isMuted = muted.contains(u.id);
            LinearLayout card = Ui.column(context);
            card.setBackground(Ui.edged(context, Theme.surface));
            card.setPadding(pad, pad, pad, pad);
            String road = MapCameraPlacement.nearestRoad(map, geometry, u.latE6 / Theme.MAP_CAM_MICRO, u.lonE6 / Theme.MAP_CAM_MICRO);
            String headText = (road.isEmpty() ? "Unnamed road" : road) + " · " + CameraStore.typeName(u.type) + (isMuted ? " (muted)" : "");
            card.addView(Ui.text(context, headText, true, false));
            String subText = CameraData.formatCoords(u.latE6, u.lonE6) + " · " + MapCameraPlacement.bearingLabel(u.bearing);
            card.addView(Ui.text(context, subText, false, true));
            WrapRow actions = new WrapRow(context);
            actions.addView(MapUi.button(context, "Map", false, Theme.MAP_SEGMENT_MIN_W_DP, Theme.MAP_CHIP_DP, new Runnable() {
                @Override
                public void run() {
                    host.showCameraOnMap(u);
                }
            }));
            actions.addView(MapUi.button(context, "Type", false, Theme.MAP_SEGMENT_MIN_W_DP, Theme.MAP_CHIP_DP, new Runnable() {
                @Override
                public void run() {
                    List<CameraStore.UserCamera> next = prefs.camUsers();
                    if (CameraStore.cycleUserType(next, u.id)) {
                        prefs.setCamUsers(next);
                        host.camerasChanged();
                        refresh();
                    }
                }
            }));
            actions.addView(MapUi.button(context, "Dir", false, Theme.MAP_SEGMENT_MIN_W_DP, Theme.MAP_CHIP_DP, new Runnable() {
                @Override
                public void run() {
                    List<CameraStore.UserCamera> next = prefs.camUsers();
                    if (CameraStore.cycleUserDirection(next, u.id)) {
                        prefs.setCamUsers(next);
                        host.camerasChanged();
                        refresh();
                    }
                }
            }));
            actions.addView(MapUi.button(context, isMuted ? "Unmute" : "Mute", false, Theme.MAP_SEGMENT_MIN_W_DP, Theme.MAP_CHIP_DP, new Runnable() {
                @Override
                public void run() {
                    prefs.toggleCamMuted(u.id);
                    host.camerasChanged();
                    refresh();
                }
            }));
            actions.addView(MapUi.button(context, "Delete", false, Theme.MAP_SEGMENT_MIN_W_DP, Theme.MAP_CHIP_DP, new Runnable() {
                @Override
                public void run() {
                    List<CameraStore.UserCamera> next = prefs.camUsers();
                    if (CameraStore.removeUser(next, u.id)) {
                        prefs.setCamUsers(next);
                        Set<Long> m = prefs.camMuted();
                        if (m.remove(u.id)) {
                            prefs.setCamMuted(m);
                        }
                        host.camerasChanged();
                        refresh();
                    }
                }
            }));
            card.addView(actions, Ui.below(context, -1));
            rows.addView(card, Ui.below(context, -1));
        }
    }
}
