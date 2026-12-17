package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.ScrollView;

/**
 * The touch slider of the Settings screens (DECISIONS S83): a thick track and a big thumb, drawn here and not a SeekBar. The
 * whole height of the row is the touch area, a tap jumps the thumb to the finger and a drag from anywhere on the track moves it,
 * with no need to grab the thumb. Values snap to the setting's step. A touch that changes the value asks its listener for one
 * {@code begin()} (the Undo snapshot) just before the first change, then one {@code set()} for each new value. A move past the
 * system touch slop along the track is a drag and the page's scroll view is told not to take it; a move past the slop across the
 * track is the page's to scroll and leaves the value alone. A slider may carry detents (S173, UI step 4): ticks under the track, and a
 * drag is pulled to the one it comes near (a touch on the track only; the stored value, the - and + buttons and the clamp never are).
 * Every slider shows a default mark (U23): a notch across the track at the setting's default, under the thumb, the default asked each time it is drawn.
 * While a finger is down the thumb is larger and a bubble above it shows the value, for a moment after the lift.
 */
final class Slider extends View {
    /** What a touch does to the setting. */
    interface Listener {
        /** A touch starts: keep the Undo snapshot. Called once per touch. */
        void begin();

        /** The value under the finger changed. */
        void set(long value);

        /** A touch that changed the value is over (lifted or cancelled). */
        void lift();
    }

    private final SliderGesture gesture;
    private final SliderGesture.Host host;
    private final Paint paint = new Paint();
    private final RectF rect = new RectF();
    private final float track;
    private final float thumb;
    private final long min;
    private final long max;
    private final int row;
    private final float slop;
    private final float thumbHeld;
    private final Context context;
    private final Widgets.Value dflt;
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private long[] stops;
    private Widgets.Format format;
    private boolean sent;
    private long last;
    private boolean lingering;
    private final Runnable linger = new Runnable() {
        @Override
        public void run() {
            lingering = false;
            invalidate();
        }
    };

    Slider(Context context, long min, long max, long step, Widgets.Value dflt, final Listener listener) {
        super(context);
        this.dflt = dflt;
        this.gesture = new SliderGesture(min, max, step);
        this.host = new SliderGesture.Host() {
            @Override
            public void begin() {
                listener.begin();
            }

            @Override
            public void set(long value) {
                long v = pull(value, stops, Slider.this.min, Slider.this.max);
                if (v != value) {
                    gesture.set(v);
                }
                // The first value of a touch always goes on (it follows begin()); a pulled drag then says nothing new until it leaves the detent
                if (!sent || v != last) {
                    sent = true;
                    last = v;
                    listener.set(v);
                }
                invalidate();
            }

            @Override
            public void block() {
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
            }

            @Override
            public void lift() {
                listener.lift();
            }
        };
        this.min = min;
        this.max = max;
        this.track = Ui.dpk(context, Theme.SLIDER_TRACK_DP);
        this.thumb = Ui.dpk(context, Theme.SLIDER_THUMB_DP);
        this.row = Ui.dp(context, UiSize.touchDp(Ui.sizeIndex(context)));
        this.slop = ViewConfiguration.get(context).getScaledTouchSlop();
        this.context = context;
        this.thumbHeld = Ui.dpk(context, Theme.SLIDER_THUMB_HELD_DP);
        paint.setAntiAlias(true);
        text.setTextAlign(Paint.Align.CENTER);
        setMinimumHeight(row);
    }

    /** Gives the slider its detents (null or none: plain) and the text its bubble shows for a value. */
    void marks(long[] stops, Widgets.Format format) {
        this.stops = stops != null && stops.length > 0 ? stops : null;
        this.format = format;
    }

    /** True when the slider has detents, so its row is taller than the track. */
    boolean marked() {
        return stops != null;
    }

    /**
     * What a drag reports for {@code value}: the nearest detent when one is within {@code SLIDER_DETENT_PERMILLE} thousandths of the range, else the
     * value. Only a touch on the track calls this; the stored value, the - and + buttons and the clamp never do, so every value stays
     * reachable by them.
     */
    static long pull(long value, long[] stops, long min, long max) {
        if (stops == null) {
            return value;
        }
        long best = value;
        long nearest = 0;
        boolean found = false;
        for (long stop : stops) {
            long away = Math.abs(value - stop);
            if (away * Theme.PERMILLE_WHOLE <= Theme.SLIDER_DETENT_PERMILLE * (max - min) && (!found || away < nearest)) {
                found = true;
                nearest = away;
                best = stop;
            }
        }
        return best;
    }

    /** The x of the default mark: the default's place along the track from {@code from} to {@code to}, held to the range (U23). */
    static float defaultX(long dflt, long min, long max, float from, float to) {
        return from + (to - from) * SliderGesture.fraction(dflt, min, max);
    }

    /** Whether detent labels are drawn for {@code count} detents (few enough to read). */
    static boolean labelled(int count) {
        return count > 0 && count <= Theme.SLIDER_TICK_LABELS_MAX;
    }

    /** The bubble's left edge: centred on the thumb, held inside the slider's width so it stays inside the card. */
    static float bubbleLeft(float thumbX, float bubbleWidth, float viewWidth) {
        return Math.max(0f, Math.min(thumbX - bubbleWidth / 2, viewWidth - bubbleWidth));
    }

    /** Whether a slider with this format shows a bubble: the format gives text (the bare Preview length slider's gives none). */
    static boolean bubbled(Widgets.Format format, long at) {
        return format != null && !format.of(at).isEmpty();
    }

    /** How many parents up (its row or grid, then its card) a slider lets draw outside their edges: none without a bubble. */
    static int unclipLevels(boolean bubbled) {
        return bubbled ? 2 : 0;
    }

    /** The thumb is down, or was a moment ago. */
    private boolean held() {
        return gesture.dragging() || lingering;
    }

    /** A size in sp as pixels: the density times the text size the owner chose. */
    private float sp(int size) {
        return Ui.dp(context, Ui.spk(context, size) * context.getResources().getConfiguration().fontScale);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        // The bubble rises above the row, so the row or grid and its card may not cut it off; no parent beyond, and none for a slider without a bubble
        ViewParent p = getParent();
        for (int level = 0; level < unclipLevels(bubbled(format, min)) && p instanceof ViewGroup; level++, p = p.getParent()) {
            ((ViewGroup) p).setClipChildren(false);
            if (p instanceof ScrollView) {
                break;
            }
        }
    }


    /** Shows a value that was stored elsewhere (the setting changed, or Undo); does not call the listener. Ignored while a finger is down. */
    void show(long value) {
        if (gesture.dragging()) {
            return;
        }
        gesture.set(value);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(View.MeasureSpec.getSize(widthSpec), resolveSize(height(), heightSpec));
    }

    /** The track's row; with detents, tall enough for the ticks (and their labels) under the track and as much over it, so - and + stay level with the track. */
    private int height() {
        int h = Math.max(row, Math.round(thumb));
        if (stops == null) {
            return h;
        }
        float under = track / 2 + Ui.dpk(context, Theme.SLIDER_TICK_GAP_DP) + Ui.dpk(context, Theme.SLIDER_TICK_H_DP);
        float room = 0;
        if (labelled(stops.length)) {
            text.setTextSize(sp(Theme.TEXT_TICK_SP));
            under += text.descent() - text.ascent();
            room = Ui.dpk(context, Theme.SLIDER_TICK_ROOM_DP);
        }
        return Math.max(h, Math.round(2 * under + room));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        gesture.setSpan(thumb / 2, w - thumb / 2);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int kind = SliderGesture.map(e.getActionMasked(), e.getActionIndex());
        if (kind == SliderGesture.DOWN) {
            Anim.cancel(linger);
            lingering = false;
            sent = false;
        }
        boolean was = gesture.dragging();
        gesture.touch(kind, e.getX(), e.getY(), slop, host);
        if ((kind == SliderGesture.UP || kind == SliderGesture.CANCEL) && was) {
            lingering = true;
            Anim.cancel(linger);
            Anim.after(Theme.Timing.BUBBLE_HIDE, linger);
        }
        invalidate();
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth();
        float mid = (stops != null ? getHeight() : Math.max(row, Math.round(thumb))) / 2f;
        float from = thumb / 2;
        float to = w - thumb / 2;
        float at = from + (to - from) * SliderGesture.fraction(gesture.value(), min, max);
        float r = track / 2;
        float ring = r / 2;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(isEnabled() ? Theme.control : Theme.raised);
        rect.set(from - r, mid - r, to + r, mid + r);
        c.drawRoundRect(rect, r, r, paint);
        paint.setColor(Theme.accent);
        rect.set(from - r, mid - r, at + r, mid + r);
        c.drawRoundRect(rect, r, r, paint);
        if (stops != null) {
            ticks(c, from, to, mid);
        }
        defaultMark(c, defaultX(dflt.get(), min, max, from, to), mid);
        boolean down = held();
        float face = (down ? thumbHeld : thumb) / 2;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Theme.onAccent);
        c.drawCircle(at, mid, face, paint);
        paint.setColor(Theme.accent);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(ring);
        c.drawCircle(at, mid, face - ring / 2, paint);
        if (down && bubbled(format, min)) {
            bubble(c, at, mid, w);
        }
    }

    /** The notch across the track at the setting's default (U23). Drawn before the thumb, so the thumb covers it and nothing else does. */
    private void defaultMark(Canvas c, float x, float mid) {
        float w = Ui.dpk(context, Theme.SLIDER_DEFAULT_W_DP);
        float h = Ui.dpk(context, Theme.SLIDER_DEFAULT_H_DP);
        float o = Ui.dpk(context, Theme.SLIDER_DEFAULT_OUTLINE_DP);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Theme.pageInk);
        rect.set(x - w / 2 - o, mid - h / 2 - o, x + w / 2 + o, mid + h / 2 + o);
        c.drawRect(rect, paint);
        paint.setColor(Theme.sliderDefault);
        rect.set(x - w / 2, mid - h / 2, x + w / 2, mid + h / 2);
        c.drawRect(rect, paint);
    }

    /** One tick under the track for each detent, and its number under it when there are few. */
    private void ticks(Canvas c, float from, float to, float mid) {
        float tw = Ui.dpk(context, Theme.SLIDER_TICK_W_DP);
        float top = mid + track / 2 + Ui.dpk(context, Theme.SLIDER_TICK_GAP_DP);
        float bottom = top + Ui.dpk(context, Theme.SLIDER_TICK_H_DP);
        boolean names = labelled(stops.length);
        text.setTextSize(sp(Theme.TEXT_TICK_SP));
        text.setColor(Theme.pageMuted);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Theme.pageMuted);
        float[] centre = new float[stops.length];
        float[] width = new float[stops.length];
        for (int i = 0; i < stops.length; i++) {
            centre[i] = from + (to - from) * SliderGesture.fraction(stops[i], min, max);
            width[i] = text.measureText(String.valueOf(stops[i]));
        }
        // Which numbers are drawn is the plan's: every one when none touch, else every second or third (G19)
        boolean[] drawn = SliderPlan.tickLabels(centre, width, Ui.dpk(context, Theme.SPACE_S_DP));
        for (int i = 0; i < stops.length; i++) {
            rect.set(centre[i] - tw / 2, top, centre[i] + tw / 2, bottom);
            c.drawRect(rect, paint);
            if (names && drawn[i]) {
                c.drawText(String.valueOf(stops[i]), centre[i], bottom - text.ascent(), text);
            }
        }
    }

    /** The value in a box above the thumb, in the page's ink and background so it reads on the card day and night. */
    private void bubble(Canvas c, float at, float mid, float w) {
        float pad = Ui.dpk(context, Theme.SPACE_S_DP);
        String s = format.of(gesture.value());
        text.setTextSize(sp(Theme.TEXT_PRIMARY_SP));
        text.setColor(Theme.pageBg);
        float bw = Math.max(Ui.dpk(context, Theme.SLIDER_BUBBLE_W_DP), text.measureText(s) + 2 * pad);
        float bh = Ui.dpk(context, Theme.SLIDER_BUBBLE_H_DP);
        float left = bubbleLeft(at, bw, w);
        float bottom = mid - thumbHeld / 2 - Ui.dpk(context, Theme.SLIDER_BUBBLE_GAP_DP);
        float radius = Ui.dpk(context, Theme.RADIUS_S_DP);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Theme.pageInk);
        rect.set(left, bottom - bh, left + bw, bottom);
        c.drawRoundRect(rect, radius, radius, paint);
        c.drawText(s, left + bw / 2, bottom - bh / 2 - (text.ascent() + text.descent()) / 2, text);
    }
}
