package com.zkerhub.link.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

/**
 * The screen check on the HUD (DECISIONS S101, S104), in one of three looks. Rulers: on each side a ruler with a tick every 10 px
 * to 300 px in, a long numbered tick every 50 px (the number on the inner side, so a visible tick always has a readable
 * number), a colour and a letter per side, a faint grid every 10 % of the width and height, and the display size in the middle
 * (no build version: the app part cannot read it under the class gate). Matrix: the whole window as a chessboard of 40 px
 * cells, each with its name and its top-left pixel, every 5th line brighter. Car graphics (S130, fine look S156): four different corner markers at the
 * visible area's corners, a violet grid every 20 px with a labelled line every 100 px, and the build label. Drawn once; nothing animates, and nothing is allocated while drawing.
 */
final class CheckView extends View {
    private final boolean matrix;
    private final boolean car;
    private final boolean fine;
    private final String build;
    private final int[] insets;
    private final String[] markerTexts = new String[4];
    private final int[][] boxes = new int[4][];
    private final float[][][] strokes = new float[4][][];
    private String[] carLabels = new String[0];
    private String buildText = "";
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float textPx;
    private String[] names = new String[0];
    private String[] pixels = new String[0];
    private final String[][] rulerLabels = new String[Theme.RULER_LETTERS.length()][CheckGeometry.ticks()];
    private final String[] gridAcross = new String[CheckGeometry.gridLines()];
    private final String[] gridDown = new String[CheckGeometry.gridLines()];
    private String sizeText = "";
    private int rows;

    CheckView(Context context, int mode, String build, int[] insets) {
        super(context);
        this.matrix = mode == ScreenCheck.MATRIX;
        this.car = ScreenCheck.isCar(mode);
        this.fine = mode == ScreenCheck.CAR_GRAPHICS_FINE;
        this.build = build;
        this.insets = insets;
        textPx = Theme.SCREEN_CHECK_TEXT_DP * context.getResources().getDisplayMetrics().density;
        fill.setStyle(Paint.Style.FILL);
        text.setTypeface(Typeface.DEFAULT_BOLD);
    }

    /** The matrix and ruler labels are built here, once per size, so drawing allocates nothing. */
    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        for (int side = 0; side < rulerLabels.length; side++) {
            for (int i = 0; i < CheckGeometry.ticks(); i++) {
                rulerLabels[side][i] = CheckGeometry.rulerLabel(side, CheckGeometry.tickAt(i));
            }
        }
        for (int i = 0; i < CheckGeometry.gridLines(); i++) {
            gridAcross[i] = CheckGeometry.gridLabel(true, i);
            gridDown[i] = CheckGeometry.gridLabel(false, i);
        }
        sizeText = CheckGeometry.sizeLabel(w, h);
        int cols = CheckGeometry.cols(w);
        rows = CheckGeometry.rows(h);
        names = new String[cols * rows];
        pixels = new String[cols * rows];
        for (int c = 0; c < cols; c++) {
            for (int r = 0; r < rows; r++) {
                names[c * rows + r] = CheckGeometry.cellName(c, r);
                pixels[c * rows + r] = CheckGeometry.cellPixel(c, r);
            }
        }
        if (car) {
            prepareCar(w, h);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        if (car) {
            drawCar(c, getWidth(), getHeight());
        } else if (matrix) {
            drawMatrix(c, getWidth(), getHeight());
        } else {
            drawRulers(c, getWidth(), getHeight());
        }
    }

    /** The car graphics labels and marker boxes, built once per size, so drawing allocates nothing. */
    private void prepareCar(int w, int h) {
        carLabels = new String[Math.max(lines(w), lines(h))];
        for (int i = 0; i < carLabels.length; i++) {
            carLabels[i] = String.valueOf(lineAt(i));
        }
        for (int k = 0; k < markerTexts.length; k++) {
            boxes[k] = CheckGeometry.markerBox(k, w, h, insets);
            strokes[k] = CheckGeometry.markerLines(k, boxes[k]);
            markerTexts[k] = CheckGeometry.markerLabel(k, w, h, insets);
        }
        buildText = CheckGeometry.buildLabel(build);
    }

    private void drawCar(Canvas c, int w, int h) {
        for (int i = 0; i < lines(w); i++) {
            carLine(c, lineAt(i), 0, lineAt(i), h, strong(i));
        }
        for (int i = 0; i < lines(h); i++) {
            carLine(c, 0, lineAt(i), w, lineAt(i), strong(i));
        }
        text.setTextSize(Theme.CAR_GFX_TEXT_PX);
        text.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < lines(w); i++) {
            if (labelled(i)) {
                word(c, carLabels[i], lineAt(i), h * Theme.GRID_LABEL_X_AT, Theme.CAR_GFX_COLOUR);
            }
        }
        for (int i = 0; i < lines(h); i++) {
            if (labelled(i)) {
                word(c, carLabels[i], w * Theme.GRID_LABEL_Y_AT, lineAt(i), Theme.CAR_GFX_COLOUR);
            }
        }
        fill.setColor(Theme.CAR_GFX_COLOUR);
        fill.setStrokeWidth(Theme.CAR_GFX_MARKER_STROKE_PX);
        for (int k = 0; k < markerTexts.length; k++) {
            int[] b = boxes[k];
            marker(c, k, b);
            boolean right = k == CheckGeometry.TOP_RIGHT || k == CheckGeometry.BOTTOM_RIGHT;
            boolean bottom = k == CheckGeometry.BOTTOM_LEFT || k == CheckGeometry.BOTTOM_RIGHT;
            text.setTextAlign(right ? Paint.Align.RIGHT : Paint.Align.LEFT);
            word(c, markerTexts[k], right ? b[0] - Theme.CAR_GFX_GAP_PX : b[2] + Theme.CAR_GFX_GAP_PX,
                    bottom ? b[3] : b[1] + Theme.CAR_GFX_TEXT_PX, Theme.CAR_GFX_COLOUR);
        }
        int[] first = boxes[CheckGeometry.TOP_LEFT];
        text.setTextAlign(Paint.Align.LEFT);
        word(c, buildText, first[2] + Theme.CAR_GFX_GAP_PX, first[1] + 2 * Theme.CAR_GFX_TEXT_PX + Theme.CAR_GFX_GAP_PX,
                Theme.CAR_GFX_COLOUR);
    }

    /** A square, a ring, a triangle outline and a cross: four shapes no one can swap. */
    private void marker(Canvas c, int corner, int[] b) {
        fill.setStyle(Paint.Style.FILL);
        if (corner == CheckGeometry.TOP_LEFT) {
            c.drawRect(b[0], b[1], b[2], b[3], fill);
        } else if (corner == CheckGeometry.BOTTOM_LEFT || corner == CheckGeometry.BOTTOM_RIGHT) {
            for (float[] l : strokes[corner]) {
                c.drawLine(l[0], l[1], l[2], l[3], fill);
            }
        } else if (corner == CheckGeometry.TOP_RIGHT) {
            fill.setStyle(Paint.Style.STROKE);
            c.drawCircle((b[0] + b[2]) / 2f, (b[1] + b[3]) / 2f, (b[2] - b[0]) / 2f - Theme.CAR_GFX_MARKER_STROKE_PX / 2f, fill);
            fill.setStyle(Paint.Style.FILL);
        }
    }

    /** The grid in use: the 10 px look or the fine one. */
    private int lines(int length) {
        return fine ? CheckGeometry.fineLines(length) : CheckGeometry.carLines(length);
    }

    private int lineAt(int i) {
        return fine ? CheckGeometry.fineLineAt(i) : CheckGeometry.carLineAt(i);
    }

    private boolean strong(int i) {
        return fine ? CheckGeometry.fineStrong(i) : CheckGeometry.carLabelled(i);
    }

    private boolean labelled(int i) {
        return fine ? CheckGeometry.fineLabelled(i) : CheckGeometry.carLabelled(i);
    }

    private void carLine(Canvas c, float x1, float y1, float x2, float y2, boolean labelled) {
        fill.setColor(labelled ? Theme.CAR_GFX_MAJOR_COLOUR : Theme.CAR_GFX_GRID_COLOUR);
        fill.setStrokeWidth(labelled ? Theme.CAR_GFX_MAJOR_PX : Theme.CAR_GFX_LINE_PX);
        c.drawLine(x1, y1, x2, y2, fill);
    }

    private void drawMatrix(Canvas c, int w, int h) {
        int cell = Theme.MATRIX_CELL_PX;
        int cols = CheckGeometry.cols(w);
        for (int col = 0; col < cols; col++) {
            for (int row = 0; row < rows; row++) {
                fill.setColor(CheckGeometry.tone(col, row));
                c.drawRect(col * cell, row * cell, (col + 1) * cell, (row + 1) * cell, fill);
            }
        }
        for (int col = 0; col <= cols; col++) {
            line(c, col * cell, 0, col * cell, h, CheckGeometry.isMajor(col));
        }
        for (int row = 0; row <= rows; row++) {
            line(c, 0, row * cell, w, row * cell, CheckGeometry.isMajor(row));
        }
        text.setTextAlign(Paint.Align.LEFT);
        text.setColor(Theme.SCREEN_CHECK_INK);
        for (int col = 0; col < cols; col++) {
            for (int row = 0; row < rows; row++) {
                float x = col * cell + Theme.RULER_NUMBER_GAP_PX;
                text.setTextSize(Theme.MATRIX_NAME_PX);
                c.drawText(names[col * rows + row], x, row * cell + Theme.MATRIX_NAME_PX, text);
                text.setTextSize(Theme.MATRIX_COORD_PX);
                c.drawText(pixels[col * rows + row], x, (row + 1) * cell - Theme.RULER_NUMBER_GAP_PX, text);
            }
        }
    }

    private void line(Canvas c, float x1, float y1, float x2, float y2, boolean major) {
        fill.setColor(major ? Theme.MATRIX_MAJOR_COLOUR : Theme.MATRIX_LINE_COLOUR);
        fill.setStrokeWidth(major ? Theme.MATRIX_MAJOR_PX : Theme.MATRIX_LINE_PX);
        c.drawLine(x1, y1, x2, y2, fill);
    }

    private void drawRulers(Canvas c, int w, int h) {
        fill.setColor(Theme.GRID_COLOUR);
        fill.setStrokeWidth(Theme.GRID_STROKE_PX);
        for (int i = 0; i < CheckGeometry.gridLines(); i++) {
            float x = CheckGeometry.gridAt(i, w);
            float y = CheckGeometry.gridAt(i, h);
            c.drawLine(x, 0, x, h, fill);
            c.drawLine(0, y, w, y, fill);
        }
        text.setTextSize(textPx * Theme.GRID_TEXT_SCALE);
        text.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < CheckGeometry.gridLines(); i++) {
            word(c, gridAcross[i], CheckGeometry.gridAt(i, w), h * Theme.GRID_LABEL_X_AT, Theme.SCREEN_CHECK_INK);
            word(c, gridDown[i], w * Theme.GRID_LABEL_Y_AT, CheckGeometry.gridAt(i, h), Theme.SCREEN_CHECK_INK);
        }
        text.setTextSize(textPx);
        for (int side = 0; side < Theme.RULER_LETTERS.length(); side++) {
            ruler(c, side, w, h);
        }
        centre(c, w, h);
    }

    /**
     * One side's ruler. Left and right: ticks across the ruler line, each long tick reaching down to its own numbered row so the
     * numbers do not overlap. Top and bottom: the numbers sit beside their tick, one row each.
     */
    private void ruler(Canvas c, int side, int w, int h) {
        int colour = Theme.RULER_COLOURS[side];
        float at = Theme.RULER_AT[side];
        boolean sideways = side == CheckGeometry.LEFT || side == CheckGeometry.RIGHT;
        float line = textPx * (1 + Theme.GRID_TEXT_SCALE);
        float base = sideways ? h * at : w * at;
        fill.setColor(colour);
        fill.setStrokeWidth(Theme.RULER_STROKE_PX);
        for (int i = 0; i < CheckGeometry.ticks(); i++) {
            float d = CheckGeometry.tickAt(i);
            boolean isLong = CheckGeometry.isLong(i);
            float half = (isLong ? Theme.RULER_LONG_LEN_PX : Theme.RULER_TICK_LEN_PX) / 2f;
            float number = base + CheckGeometry.numberRow(i) * line;
            if (side == CheckGeometry.LEFT || side == CheckGeometry.RIGHT) {
                float x = side == CheckGeometry.LEFT ? d : w - d;
                c.drawLine(x, base - half, x, isLong ? number : base + half, fill);
                if (isLong) {
                    text.setTextAlign(side == CheckGeometry.LEFT ? Paint.Align.LEFT : Paint.Align.RIGHT);
                    float gap = side == CheckGeometry.LEFT ? Theme.RULER_NUMBER_GAP_PX : -Theme.RULER_NUMBER_GAP_PX;
                    word(c, rulerLabels[side][i], x + gap, number + textPx / 2f, colour);
                }
            } else {
                float y = side == CheckGeometry.TOP ? d : h - d;
                c.drawLine(base - half, y, base + half, y, fill);
                if (isLong) {
                    text.setTextAlign(Paint.Align.LEFT);
                    word(c, rulerLabels[side][i], base + half + Theme.RULER_NUMBER_GAP_PX, CheckGeometry.numberBaseline(side, y, textPx), colour);
                }
            }
        }
    }

    private void centre(Canvas c, int w, int h) {
        text.setTextAlign(Paint.Align.CENTER);
        float line = textPx * (1 + Theme.GRID_TEXT_SCALE);
        float boxW = text.measureText(sizeText) / 2f + textPx / 2f;
        fill.setColor(Theme.MATRIX_TONES[0]);
        c.drawRect(w / 2f - boxW, h / 2f - line, w / 2f + boxW, h / 2f + line / 2f, fill);
        word(c, sizeText, w / 2f, h / 2f, Theme.SCREEN_CHECK_INK);
    }

    /** Text with a dark outline, so it can be read on any background. */
    private void word(Canvas c, String s, float x, float y, int colour) {
        text.setStyle(Paint.Style.STROKE);
        text.setStrokeWidth(Theme.SCREEN_CHECK_OUTLINE_PX);
        text.setColor(Theme.SCREEN_CHECK_OUTLINE);
        c.drawText(s, x, y, text);
        text.setStyle(Paint.Style.FILL);
        text.setColor(colour);
        c.drawText(s, x, y, text);
    }
}
