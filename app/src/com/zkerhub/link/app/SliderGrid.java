package com.zkerhub.link.app;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/**
 * The shared columns of a card with several sliders (DECISIONS S121): the label, minus, the track, plus and the value. The layout is
 * {@link SliderPlan}'s, decided once for each measure from the width the grid is given; this view measures its children, asks for the plan
 * and places each part exactly in the box the plan gives it. Children are added five to a row with {@link #addRow}.
 */
final class SliderGrid extends ViewGroup {
    static final int COLUMNS = SliderPlan.COLUMNS;

    private final int gap;
    private final int touch;
    private final int trackMin;
    private int valueCol;
    private final int labelCap;
    private int stackBelow;
    private SliderPlan.Result planned;

    SliderGrid(Context context) {
        super(context);
        float font = context.getResources().getConfiguration().fontScale;
        gap = Ui.dp(context, Theme.TARGET_GAP_DP);
        touch = Ui.dp(context, Theme.APP_TOUCH_DP);
        trackMin = Ui.dp(context, Theme.MIN_TRACK_DP);
        valueCol = SliderPlan.scaled(Ui.dp(context, Theme.SLIDER_VALUE_COL_DP), font);
        labelCap = SliderPlan.scaled(Ui.dp(context, Theme.SLIDER_LABEL_MAX_DP), font);
    }

    /** A grid narrower than {@code px} puts each label above its slider, the slider the full width (the width a setting row stacks at). */
    SliderGrid stackBelow(int px) {
        stackBelow = px;
        return this;
    }

    /** The value column is at least {@code px} wide: the widest value and default line of the card's sliders, so neither wraps (U24c). */
    SliderGrid valueAtLeast(int px) {
        valueCol = Math.max(valueCol, px);
        return this;
    }

    /** The grid has no value column: the value is shown elsewhere (beside the row's label, O2), and the row gives the track the room. */
    SliderGrid noValue() {
        valueCol = 0;
        return this;
    }

    /** One slider row: its label, minus, the track, plus and the value. */
    void addRow(View label, View minus, View track, View plus, View value) {
        addView(label);
        addView(minus);
        addView(track);
        addView(plus);
        addView(value);
    }

    /** Measures the children at the plan's widths and plans the grid once, from the width this measure was given; layout only applies that plan. */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = View.MeasureSpec.getSize(widthSpec);
        planned = SliderPlan.layout(getChildCount() / COLUMNS, width, stackBelow, touch, trackMin, valueCol, gap, labelCap, new SliderPlan.Cells() {
            @Override
            public int labelWidth(int row, int atMost) {
                View label = getChildAt(row * COLUMNS);
                label.measure(View.MeasureSpec.makeMeasureSpec(atMost, Theme.MEASURE_AT_MOST),
                        View.MeasureSpec.makeMeasureSpec(0, Theme.MEASURE_UNSPECIFIED));
                return label.getMeasuredWidth();
            }

            @Override
            public int height(int row, int col, int w) {
                View child = getChildAt(row * COLUMNS + col);
                child.measure(View.MeasureSpec.makeMeasureSpec(w, Theme.MEASURE_EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, Theme.MEASURE_UNSPECIFIED));
                return child.getMeasuredHeight();
            }
        });
        setMeasuredDimension(width, planned.total);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        if (planned == null || planned.x.length != getChildCount()) {
            return;
        }
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).layout(planned.x[i], planned.y[i], planned.x[i] + planned.w[i], planned.y[i] + planned.h[i]);
        }
    }
}
