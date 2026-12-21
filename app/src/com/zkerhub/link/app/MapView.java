package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/**
 * The offline road map of the corrections screen (DECISIONS S66). It draws, bottom to top: the country background (sea, land,
 * coastline, borders; map redesign M1), the grey lines of the untagged roads from the zoom threshold in, the tagged roads (one call
 * per limit colour at the level of detail the zoom asks for), then the owner's edits and the selected stretch, and the names of
 * places and landmarks. Each layer has its own segment budget, so none takes another's room. The Coverage view draws the same
 * roads in two colours, tagged and untagged. One finger drags, two fingers pinch, a tap that does not wander asks the host what lies
 * under the finger. Nothing moves by itself: the view draws when a finger moves or the host changes something, so an idle map
 * costs no frames (K68); the one move it makes, the pan that brings a picked road clear of the sheet, runs a frame loop only while
 * it lasts. onDraw makes no objects (K66); a change of day or night only sets the paints again ({@link #restyle}), nothing is
 * parsed or built again.
 */
final class MapView extends View {
    /** What the map asks of its owner. */
    interface Host {
        /** A tap that did not drag: the point and how far from it a road still counts. */
        void tapped(double lat, double lon, double radiusM);

        /** The grey lines of the untagged roads came into view or left it (the legend's "No tag" entry follows). */
        void greyChanged(boolean shown);
    }

    private final Host host;
    private final MapGeometry geometry;
    private final BackgroundPaths backdrop;
    private final MapViewport viewport;
    private final MapMotion motion;
    private final float density;
    private final float fontScale;
    private final Paint[] lines;
    private final double[] shown = new double[4];
    private final Paint editedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selectedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint greyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint coverTagged = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint coverUntagged = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint landPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint seaPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint coastPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint placePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint meDot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint meHalo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint meApproxAura = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint meApproxFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint meApproxRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint meDotRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint camFixedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint camRedLightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint camMobilePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint camUserPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint camMutedPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint camRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint camArrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint camPickHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** The legend's words: the eight limit groups of {@link MapGeometry#bucket}, then the owner's edits and the selection. */
    private static final String[] BANDS = {"No tag", "≤30", "40", "50", "60", "70", "80", "90+"};
    private static final String[] MARKS = {"Edited", "Selected"};
    /** The Coverage view's own legend (M5): tagged and no tag only. */
    private static final String[] COVERAGE = {"Tagged", "No tag"};
    /** The segments a frame culls from the background, one buffer for the coastline then the border; and the boxes of the names drawn. */
    private final float[] backgroundSegments = new float[Theme.MAP_MAX_BACKGROUND_SEGMENTS * 4];
    private final float[] nameBoxes = new float[Theme.MAP_MAX_NAMES * 4];
    private float[] edited = new float[0];
    private float[] selected = new float[0];
    /** Where the you-are-here dot is, in map metres, while there is a fresh or approximate fix. */
    private double meX;
    private double meY;
    private boolean meShown;
    private boolean meApprox;
    private double meAccuracyM = Double.NaN;
    private boolean focusedMe;
    private boolean pendingMeFocus;
    private boolean userMoved;
    private boolean coverage;
    private boolean greyNow;
    /** Pre-projected speed camera markers (primitive arrays so onDraw makes zero allocations). */
    private float[] camX = new float[0];
    private float[] camY = new float[0];
    private int[] camType = new int[0];
    private int[] camBearing = new int[0];
    private boolean[] camUser = new boolean[0];
    private boolean[] camMuted = new boolean[0];
    private int camCount;
    private boolean camerasShown = true;
    private boolean camPickShown;
    private double camPickX;
    private double camPickY;
    private int camPickBearing = CameraFile.BEARING_UNKNOWN;
    private int camPickType = CameraFile.TYPE_USER;
    private Canvas target;
    private final MapGeometry.Sink sink = new MapGeometry.Sink() {
        @Override
        public void lines(int bucket, float[] pts, int count) {
            target.drawLines(pts, 0, count, paintOf(bucket));
        }
    };
    private float downX;
    private float downY;
    private float lastX;
    private float lastY;
    private float span;
    private boolean moved;
    /** A finger is on the map: the roads are drawn with the cheap paint (no anti-aliasing, butt caps) until it lifts. */
    private boolean touching;

    MapView(Context context, MapGeometry geometry, BackgroundPaths backdrop, Host host) {
        super(context);
        this.geometry = geometry;
        this.backdrop = backdrop;
        this.host = host;
        this.viewport = new MapViewport(geometry);
        this.density = context.getResources().getDisplayMetrics().density;
        this.fontScale = context.getResources().getConfiguration().fontScale;
        this.motion = new MapMotion(viewport, new Runnable() {
            @Override
            public void run() {
                invalidate();
            }
        });
        lines = new Paint[Theme.MAP_BUCKETS];
        for (int i = 0; i < lines.length; i++) {
            lines[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
        }
        for (Paint p : lines) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
        }
        for (Paint p : new Paint[] {editedPaint, selectedPaint, greyPaint, coverTagged, coverUntagged, coastPaint, borderPaint}) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
        }
        landPaint.setStyle(Paint.Style.FILL);
        seaPaint.setStyle(Paint.Style.FILL);
        meApproxAura.setStyle(Paint.Style.FILL);
        meApproxFill.setStyle(Paint.Style.FILL);
        meApproxRing.setStyle(Paint.Style.STROKE);
        meApproxRing.setStrokeWidth(Theme.MAP_ME_APPROX_RING_DP * density);
        meDotRing.setStyle(Paint.Style.STROKE);
        meDotRing.setStrokeWidth(Theme.MAP_ME_DOT_RING_DP * density);
        camRingPaint.setStyle(Paint.Style.STROKE);
        camArrowPaint.setStyle(Paint.Style.STROKE);
        camArrowPaint.setStrokeCap(Paint.Cap.ROUND);
        camPickHaloPaint.setStyle(Paint.Style.FILL);
        placePaint.setTextAlign(Paint.Align.CENTER);
        placePaint.setTextSize(Theme.MAP_PLACE_SP * density * fontScale);
        restyle();
    }

    MapViewport viewport() {
        return viewport;
    }

    /** Colours again, after day or night changed: only the paints are set, nothing is parsed or built. */
    void restyle() {
        for (int i = 0; i < lines.length; i++) {
            lines[i].setColor(Theme.mapLines[i]);
        }
        editedPaint.setColor(Theme.mapEdited);
        selectedPaint.setColor(Theme.mapSelected);
        greyPaint.setColor(Theme.mapLines[MapGeometry.GREY]);
        coverTagged.setColor(Theme.mapCoverTagged);
        coverUntagged.setColor(Theme.mapCoverUntagged);
        landPaint.setColor(Theme.mapLand);
        seaPaint.setColor(Theme.mapSea);
        coastPaint.setColor(Theme.mapCoast);
        borderPaint.setColor(Theme.mapBorder);
        placePaint.setColor(Theme.mapPlace);
        meDot.setColor(Theme.mapMe);
        meHalo.setColor(Theme.mapMeHalo);
        meApproxAura.setColor(Theme.mapMeApproxAura);
        meApproxFill.setColor(Theme.mapMeApproxFill);
        meApproxRing.setColor(Theme.mapMeApproxRing);
        meDotRing.setColor(Theme.surface);
        camFixedPaint.setColor(Theme.signRed);
        camRedLightPaint.setColor(Theme.amber);
        camMobilePaint.setColor(Theme.mapMe);
        camUserPaint.setColor(Theme.osmGreen);
        camMutedPaint.setColor(Theme.pageMuted);
        camMutedPaint.setAlpha(Theme.ALPHA_MAX * Theme.MAP_CAM_MUTED_ALPHA_PCT / Theme.PERCENT);
        camRingPaint.setColor(Theme.surface);
        camArrowPaint.setColor(Theme.pageInk);
        camPickHaloPaint.setColor(Theme.mapMeHalo);
        invalidate();
    }

    /** What the legend names, in order, one per colour of {@link #legendColours}: the full band legend. */
    static String[] legendLabels() {
        return legendLabels(false, true);
    }

    /** The colours of the full band legend. */
    static int[] legendColours() {
        return legendColours(false, true);
    }

    /**
     * The legend for the view: the limit groups (the "No tag" entry only while the grey lines are drawn), the edits and the
     * selection; in the Coverage view only "Tagged" and "No tag" (M5).
     */
    static String[] legendLabels(boolean coverage, boolean greyShown) {
        if (coverage) {
            return COVERAGE.clone();
        }
        int from = greyShown ? 0 : 1;
        String[] all = new String[BANDS.length - from + MARKS.length];
        for (int i = from; i < BANDS.length; i++) {
            all[i - from] = BANDS[i];
        }
        for (int i = 0; i < MARKS.length; i++) {
            all[BANDS.length - from + i] = MARKS[i];
        }
        return all;
    }

    /** The colours of {@link #legendLabels(boolean, boolean)} for the current day or night. */
    static int[] legendColours(boolean coverage, boolean greyShown) {
        if (coverage) {
            return new int[] {Theme.mapCoverTagged, Theme.mapCoverUntagged};
        }
        int from = greyShown ? 0 : 1;
        int[] colours = new int[Theme.MAP_BUCKETS - from + 2];
        for (int i = from; i < Theme.MAP_BUCKETS; i++) {
            colours[i - from] = Theme.mapLines[i];
        }
        colours[Theme.MAP_BUCKETS - from] = Theme.mapEdited;
        colours[Theme.MAP_BUCKETS - from + 1] = Theme.mapSelected;
        return colours;
    }

    /** The Coverage view on or off: the roads are drawn in the two coverage colours; no data is read again. */
    void setCoverage(boolean on) {
        coverage = on;
        syncGrey();
        invalidate();
    }

    boolean coverage() {
        return coverage;
    }

    /** True while the grey lines of the untagged roads are drawn at the view's zoom. */
    boolean greyShown() {
        return MapLayout.greyShown(1 / viewport.scale(), coverage);
    }

    /** Tells the host when the grey lines came into view or left it; called after every change of the view, never in a frame. */
    private void syncGrey() {
        boolean now = greyShown();
        if (now != greyNow) {
            greyNow = now;
            host.greyChanged(now);
        }
    }

    private Paint paintOf(int bucket) {
        if (coverage) {
            return bucket == MapGeometry.GREY ? coverUntagged : coverTagged;
        }
        return bucket == MapGeometry.GREY ? greyPaint : lines[bucket];
    }

    /** The you-are-here dot at a map point (live GPS fix). */
    void setMe(double x, double y) {
        meX = x;
        meY = y;
        meShown = true;
        meApprox = false;
        meAccuracyM = Double.NaN;
        invalidate();
    }

    /** Approximate/estimated car position when underground or without live GPS: drawn with a glowing estimate circle. */
    void setMeApprox(double x, double y, double accuracyM) {
        meX = x;
        meY = y;
        meShown = true;
        meApprox = true;
        meAccuracyM = accuracyM;
        invalidate();
    }

    /** Computes the glowing estimate circle radius in screen pixels, clamped so it stays clearly legible at all zoom levels. */
    static float approxRadiusPx(double accuracyM, double scale, float density) {
        double metres = Double.isNaN(accuracyM) || accuracyM <= 0 ? Theme.MAP_ME_APPROX_DEFAULT_M : accuracyM;
        float px = (float) (metres * scale);
        float minPx = Theme.MAP_ME_APPROX_MIN_DP * density;
        float maxPx = Theme.MAP_ME_APPROX_MAX_DP * density;
        return Math.max(minPx, Math.min(maxPx, px));
    }

    /** No fix: no dot. */
    void clearMe() {
        if (meShown) {
            meShown = false;
            meApprox = false;
            invalidate();
        }
    }

    /** Zooms once around the car's current location on map open, unless the user already moved or a saved view was restored. */
    void focusMeOnce(double x, double y) {
        if (focusedMe || userMoved) {
            return;
        }
        meX = x;
        meY = y;
        if (getWidth() <= 0 || getHeight() <= 0) {
            pendingMeFocus = true;
            return;
        }
        focusedMe = true;
        pendingMeFocus = false;
        double r = Theme.MAP_OPEN_ME_RADIUS_M;
        viewport.showBox(new double[] {x - r, y - r, x + r, y + r});
        syncGrey();
        invalidate();
    }

    /** Moves the view to a map point, zooming in if the map is currently zoomed out wider than the car focus radius. */
    void centreOn(double x, double y) {
        viewport.centreOnOrZoom(x, y, Theme.MAP_OPEN_ME_RADIUS_M);
        syncGrey();
        invalidate();
    }

    /** The edited stretches to draw over the map, as segments (x1, y1, x2, y2). */
    void setEdited(float[] segments) {
        edited = segments;
        invalidate();
    }

    /** The selected stretch, as segments. */
    void setSelected(float[] segments) {
        selected = segments;
        invalidate();
    }

    /** Replaces the speed-camera markers drawn on the map (pre-projected outside onDraw). */
    void setCameras(java.util.List<MapCameraPlacement.MapCamera> list) {
        int n = list == null ? 0 : list.size();
        if (camX.length < n) {
            camX = new float[n];
            camY = new float[n];
            camType = new int[n];
            camBearing = new int[n];
            camUser = new boolean[n];
            camMuted = new boolean[n];
        }
        for (int i = 0; i < n; i++) {
            MapCameraPlacement.MapCamera c = list.get(i);
            camX[i] = c.x;
            camY[i] = c.y;
            camType[i] = c.redLight ? CameraFile.TYPE_RED_LIGHT : c.type;
            camBearing[i] = c.bearing;
            camUser[i] = c.user;
            camMuted[i] = c.muted;
        }
        camCount = n;
        invalidate();
    }

    void setCamerasShown(boolean shown) {
        if (camerasShown != shown) {
            camerasShown = shown;
            invalidate();
        }
    }

    boolean camerasShown() {
        return camerasShown;
    }

    /** Highlights a selected or newly placed camera with a halo and large direction arrow. */
    void setSelectedCamera(double x, double y, int bearing, int type) {
        camPickX = x;
        camPickY = y;
        camPickBearing = bearing;
        camPickType = type;
        camPickShown = true;
        invalidate();
    }

    void clearSelectedCamera() {
        if (camPickShown) {
            camPickShown = false;
            invalidate();
        }
    }

    /** Tap hit radius in map metres for selecting a camera marker at the current zoom. */
    double cameraHitRadiusM() {
        return Theme.MAP_CAM_HIT_DP * density / viewport.scale();
    }

    void zoomBy(float factor) {
        userMoved = true;
        motion.cancel();
        viewport.zoom(factor, getWidth() / 2f, getHeight() / 2f);
        syncGrey();
        invalidate();
    }

    void fit() {
        userMoved = true;
        motion.cancel();
        viewport.fit();
        syncGrey();
        invalidate();
    }

    /** Puts a saved view back, after the map was loaded or the page was made again. */
    void restoreView(double centreX, double centreY, double scale) {
        focusedMe = true;
        pendingMeFocus = false;
        viewport.restore(centreX, centreY, scale);
        syncGrey();
        invalidate();
    }

    /** The view was changed from outside (a saved view put back on its viewport): the grey state and the legend follow, and the map draws. */
    void viewChanged() {
        syncGrey();
        invalidate();
    }

    /** Shows the box (minX, minY, maxX, maxY) of a stretch. */
    void showBox(double[] box) {
        motion.cancel();
        viewport.showBox(box);
        syncGrey();
        invalidate();
    }

    /** Zooms and centres on a single map point with half-width {@code radiusM}. */
    void showPoint(double x, double y, double radiusM) {
        motion.cancel();
        viewport.showBox(new double[] {x - radiusM, y - radiusM, x + radiusM, y + radiusM});
        syncGrey();
        invalidate();
    }

    /**
     * Brings a picked stretch's box (map metres) clear of the sheet column, the pill and the edges with one eased move: nothing
     * moves when it is already clear. {@code sheetOpen} says whether the sheet is the thing in the way.
     */
    void keepClear(double[] box, boolean sheetOpen) {
        if (getWidth() <= 0 || getHeight() <= 0) {
            return;
        }
        // Screen y runs down while map y runs up
        MapLayout.Box road = new MapLayout.Box(viewport.screenX(box[0]), viewport.screenY(box[3]), viewport.screenX(box[2]), viewport.screenY(box[1]));
        float[] by = MapLayout.panFor(road, MapLayout.free(getWidth(), getHeight(), sheetOpen, density));
        motion.start(by[0], by[1]);
    }

    /** Stops a move in progress: the screen is leaving. */
    void stopMotion() {
        motion.cancel();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        viewport.resize(w, h);
        if (pendingMeFocus && !focusedMe && !userMoved && w > 0 && h > 0) {
            focusedMe = true;
            pendingMeFocus = false;
            double r = Theme.MAP_OPEN_ME_RADIUS_M;
            viewport.showBox(new double[] {meX - r, meY - r, meX + r, meY + r});
        }
        syncGrey();
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(backdrop != null ? Theme.mapSea : Theme.mapBg);
        float scale = (float) viewport.scale();
        float inverse = 1 / scale;
        double metresPerPx = inverse;
        for (Paint p : lines) {
            stroke(p, Theme.MAP_LINE_DP, inverse);
        }
        stroke(coverTagged, Theme.MAP_LINE_DP, inverse);
        stroke(coverUntagged, Theme.MAP_LINE_DP, inverse);
        stroke(greyPaint, Theme.MAP_GREY_LINE_DP, inverse);
        viewport.cullBox(shown, density);
        editedPaint.setStrokeWidth(Theme.MAP_EDITED_DP * density * inverse);
        selectedPaint.setStrokeWidth(Theme.MAP_SELECTED_DP * density * inverse);
        c.save();
        c.translate(getWidth() / 2f - (float) viewport.centreX() * scale, getHeight() / 2f + (float) viewport.centreY() * scale);
        c.scale(scale, -scale);
        if (backdrop != null) {
            drawBackdrop(c, viewport.level(), metresPerPx, inverse);
        }
        target = c;
        if (MapLayout.greyShown(metresPerPx, coverage)) {
            geometry.drawGreyWithin(viewport.level(), Theme.MAP_MAX_GREY_SEGMENTS, shown[0], shown[1], shown[2], shown[3], sink);
        }
        geometry.drawWithin(viewport.level(), Theme.MAP_MAX_SEGMENTS, shown[0], shown[1], shown[2], shown[3], sink);
        c.drawLines(edited, editedPaint);
        c.drawLines(selected, selectedPaint);
        c.restore();
        if (backdrop != null) {
            drawNames(c, metresPerPx);
        }
        if (camerasShown && camCount > 0) {
            drawCameras(c);
        }
        if (camPickShown) {
            drawSelectedCamera(c);
        }
        if (meShown) {
            float x = viewport.screenX(meX);
            float y = viewport.screenY(meY);
            if (meApprox) {
                float r = approxRadiusPx(meAccuracyM, viewport.scale(), density);
                c.drawCircle(x, y, r * Theme.MAP_ME_APPROX_OUTER_SCALE, meApproxAura);
                c.drawCircle(x, y, r, meApproxFill);
                c.drawCircle(x, y, r, meApproxRing);
                c.drawCircle(x, y, Theme.MAP_ME_DP * density, meDot);
                c.drawCircle(x, y, Theme.MAP_ME_DP * density, meDotRing);
            } else {
                c.drawCircle(x, y, Theme.MAP_ME_HALO_DP * density, meHalo);
                c.drawCircle(x, y, Theme.MAP_ME_DP * density, meDot);
            }
        }
    }

    /** Draws visible speed cameras in screen pixels with facing arrows (zero allocations). */
    private void drawCameras(Canvas c) {
        float dotR = Theme.MAP_CAM_DOT_DP * density;
        float arrowLen = Theme.MAP_CAM_ARROW_DP * density;
        float headLen = Theme.MAP_CAM_HEAD_DP * density;
        camRingPaint.setStrokeWidth(Theme.MAP_CAM_RING_DP * density);
        camArrowPaint.setStrokeWidth(Theme.MAP_CAM_STROKE_DP * density);
        for (int i = 0; i < camCount; i++) {
            float mx = camX[i];
            float my = camY[i];
            if (mx < shown[0] || mx > shown[2] || my < shown[1] || my > shown[3]) {
                continue;
            }
            float sx = viewport.screenX(mx);
            float sy = viewport.screenY(my);
            int bear = camBearing[i];
            if (bear != CameraFile.BEARING_UNKNOWN) {
                camArrowPaint.setAlpha(camMuted[i] ? Theme.ALPHA_MAX * Theme.MAP_CAM_MUTED_ALPHA_PCT / Theme.PERCENT : Theme.ALPHA_MAX);
                drawFacingArrow(c, sx, sy, bear, arrowLen, headLen);
            }
            Paint fill = cameraPaint(camType[i], camUser[i], camMuted[i]);
            c.drawCircle(sx, sy, dotR, fill);
            c.drawCircle(sx, sy, dotR, camRingPaint);
        }
        camArrowPaint.setAlpha(Theme.ALPHA_MAX);
    }

    /** Highlights the selected or pending camera with a larger halo and facing arrow. */
    private void drawSelectedCamera(Canvas c) {
        float sx = viewport.screenX(camPickX);
        float sy = viewport.screenY(camPickY);
        float dotR = Theme.MAP_CAM_DOT_DP * density;
        c.drawCircle(sx, sy, Theme.MAP_CAM_PICK_HALO_DP * density, camPickHaloPaint);
        if (camPickBearing != CameraFile.BEARING_UNKNOWN) {
            camArrowPaint.setStrokeWidth(Theme.MAP_CAM_STROKE_DP * density);
            camArrowPaint.setAlpha(Theme.ALPHA_MAX);
            drawFacingArrow(c, sx, sy, camPickBearing, Theme.MAP_CAM_PICK_ARROW_DP * density, Theme.MAP_CAM_HEAD_DP * density);
        }
        camRingPaint.setStrokeWidth(Theme.MAP_CAM_RING_DP * density);
        c.drawCircle(sx, sy, dotR, cameraPaint(camPickType, camPickType == CameraFile.TYPE_USER, false));
        c.drawCircle(sx, sy, dotR, camRingPaint);
    }

    private void drawFacingArrow(Canvas c, float sx, float sy, int bearingDeg, float len, float headLen) {
        double rad = Math.toRadians(bearingDeg);
        float dx = (float) Math.sin(rad);
        float dy = (float) -Math.cos(rad);
        float tipX = sx + dx * len;
        float tipY = sy + dy * len;
        c.drawLine(sx, sy, tipX, tipY, camArrowPaint);
        double leftRad = Math.toRadians(bearingDeg + Theme.MAP_CAM_HEAD_DEG);
        double rightRad = Math.toRadians(bearingDeg - Theme.MAP_CAM_HEAD_DEG);
        c.drawLine(tipX, tipY, tipX + (float) Math.sin(leftRad) * headLen, tipY - (float) Math.cos(leftRad) * headLen, camArrowPaint);
        c.drawLine(tipX, tipY, tipX + (float) Math.sin(rightRad) * headLen, tipY - (float) Math.cos(rightRad) * headLen, camArrowPaint);
    }

    private Paint cameraPaint(int type, boolean user, boolean muted) {
        if (muted) {
            return camMutedPaint;
        }
        if (user && type == CameraFile.TYPE_USER) {
            return camUserPaint;
        }
        if (type == CameraFile.TYPE_RED_LIGHT) {
            return camRedLightPaint;
        }
        if (type == CameraFile.TYPE_MOBILE) {
            return camMobilePaint;
        }
        return camFixedPaint;
    }

    /** A line paint's width in map metres for {@code dp} on the screen; the cheap setting while a finger is down. */
    private void stroke(Paint p, float dp, float inverse) {
        p.setStrokeWidth(dp * density * inverse);
        p.setAntiAlias(!touching);
        p.setStrokeCap(touching ? Paint.Cap.BUTT : Paint.Cap.ROUND);
    }

    /** Land, then the coastline and the borders of the zoom band, all in map metres (the canvas is already in them). */
    private void drawBackdrop(Canvas c, int level, double metresPerPx, float inverse) {
        MapBackground bg = backdrop.background();
        int band = Math.min(level, MapBackground.bands() - 1);
        boolean fine = MapLayout.fineShown(metresPerPx);
        landPaint.setAntiAlias(!touching);
        c.drawPath(backdrop.land(band), landPaint);
        if (fine) {
            c.drawRect(bg.fineMinX(), bg.fineMinY(), bg.fineMaxX(), bg.fineMaxY(), seaPaint);
            c.drawPath(backdrop.fine(), landPaint);
        }
        int budget = Theme.MAP_MAX_BACKGROUND_SEGMENTS;
        int coast = MapBackground.cull(bg.coastOutside(band), shown[0], shown[1], shown[2], shown[3], backgroundSegments, 0, budget);
        coast = MapBackground.cull(fine ? bg.fineCoast() : bg.coastInside(band), shown[0], shown[1], shown[2], shown[3], backgroundSegments, coast, budget);
        int border = MapBackground.cull(bg.borderOutside(band), shown[0], shown[1], shown[2], shown[3], backgroundSegments, coast, budget);
        border = MapBackground.cull(fine ? bg.fineBorder() : bg.borderInside(band), shown[0], shown[1], shown[2], shown[3], backgroundSegments, border, budget);
        stroke(coastPaint, Theme.MAP_COAST_DP, inverse);
        stroke(borderPaint, Theme.MAP_BORDER_DP, inverse);
        c.drawLines(backgroundSegments, 0, coast, coastPaint);
        c.drawLines(backgroundSegments, coast, border - coast, borderPaint);
    }

    /**
     * The names of places and landmarks in screen pixels, most important first (the order of the file: cities, landmarks, towns, airports, checkpoints,
     * towns), each only when the zoom is close enough for its kind and only if it does not cover one already drawn, at most
     * {@link Theme#MAP_MAX_NAMES}. A landmark has a dot, its name beside it.
     */
    private void drawNames(Canvas c, double metresPerPx) {
        MapBackground bg = backdrop.background();
        int count = bg.nameCount();
        int drawn = 0;
        float width = getWidth();
        float height = getHeight();
        float half = (placePaint.descent() - placePaint.ascent()) / 2;
        for (int i = 0; i < count && drawn < Theme.MAP_MAX_NAMES; i++) {
            if (metresPerPx > MapBackground.nameBelowMPerPx(bg.nameKind(i))) {
                continue;
            }
            float x = viewport.screenX(bg.nameX(i));
            float y = viewport.screenY(bg.nameY(i));
            if (x < 0 || y < 0 || x > width || y > height) {
                continue;
            }
            boolean mark = bg.nameKind(i) == MapBackground.AIRPORT || bg.nameKind(i) == MapBackground.CHECKPOINT || bg.nameKind(i) == MapBackground.LANDMARK;
            float w = placePaint.measureText(bg.nameText(i));
            float textY = mark ? y - Theme.MAP_LANDMARK_DP * density : y;
            float left = x - w / 2;
            float top = textY - half;
            float right = x + w / 2;
            float bottom = textY + half;
            boolean clear = true;
            for (int k = 0; k < drawn && clear; k++) {
                clear = right < nameBoxes[k * 4] || left > nameBoxes[k * 4 + 2] || bottom < nameBoxes[k * 4 + 1] || top > nameBoxes[k * 4 + 3];
            }
            if (!clear) {
                // A mark whose label is covered keeps its dot (M14)
                if (mark) {
                    c.drawCircle(x, y, Theme.MAP_LANDMARK_DP * density, placePaint);
                }
                continue;
            }
            nameBoxes[drawn * 4] = left;
            nameBoxes[drawn * 4 + 1] = top;
            nameBoxes[drawn * 4 + 2] = right;
            nameBoxes[drawn * 4 + 3] = bottom;
            drawn++;
            if (mark) {
                c.drawCircle(x, y, Theme.MAP_LANDMARK_DP * density, placePaint);
            }
            c.drawText(bg.nameText(i), x, textY - (placePaint.ascent() + placePaint.descent()) / 2, placePaint);
        }
    }

    /**
     * One finger drags once it passes the touch slop (the map keeps hold of the finger: it moves by the whole way from where
     * it went down). Two fingers pinch about their middle. A finger that lifts leaves the other one dragging from where it is,
     * so there is never a jump.
     */
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                touching = true;
                motion.cancel();
                downX = e.getX();
                downY = e.getY();
                lastX = downX;
                lastY = downY;
                span = 0;
                moved = false;
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                moved = true;
                holdTwo(e);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (e.getPointerCount() >= 2) {
                    float fx = (e.getX(0) + e.getX(1)) / 2;
                    float fy = (e.getY(0) + e.getY(1)) / 2;
                    float now = (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
                    if (span > 0 && now > 0) {
                        viewport.zoom(now / span, fx, fy);
                    }
                    viewport.pan(fx - lastX, fy - lastY);
                    span = now;
                    lastX = fx;
                    lastY = fy;
                    syncGrey();
                    invalidate();
                } else {
                    if (!moved && RailDrag.slipped(e.getX() - downX, e.getY() - downY, density)) {
                        moved = true;
                    }
                    if (moved) {
                        userMoved = true;
                        viewport.pan(e.getX() - lastX, e.getY() - lastY);
                        lastX = e.getX();
                        lastY = e.getY();
                        invalidate();
                    }
                }
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                int keep = e.getActionIndex() == 0 ? 1 : 0;
                lastX = e.getX(keep);
                lastY = e.getY(keep);
                span = 0;
                return true;
            case MotionEvent.ACTION_UP:
                touching = false;
                invalidate();
                if (!moved) {
                    host.tapped(viewport.lat(e.getY()), viewport.lon(e.getX()), viewport.tapRadiusM(density));
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                touching = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private void holdTwo(MotionEvent e) {
        lastX = (e.getX(0) + e.getX(1)) / 2;
        lastY = (e.getY(0) + e.getY(1)) / 2;
        span = (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
    }
}
