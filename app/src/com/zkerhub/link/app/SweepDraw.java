package com.zkerhub.link.app;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import java.util.List;

/**
 * Replays a sprint sweep plan ({@link SprintSweep#plan}) on a canvas: the one drawer the overlay's meter and the HUD's meter share (designer-04 1.5). Lines, circles, flags and arcs
 * made of short straight steps (no arc call: only the power meter draws arcs); a TEXT op is the caller's, because the overlay and the HUD set their digits differently.
 */
final class SweepDraw {
    /** Draws one TEXT op; the plan's {@code y} is the centre of its digits. */
    interface Text {
        void draw(Canvas c, PowerMeter.Op op);
    }

    private SweepDraw() {
    }

    /** Every op in drawing order, in the canvas's own space; {@code paint} and {@code path} are the caller's, reused. */
    static void replay(Canvas c, List<PowerMeter.Op> ops, Paint paint, Path path, Text text) {
        for (PowerMeter.Op o : ops) {
            switch (o.kind) {
                case PowerMeter.ARC:
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(o.stroke);
                    paint.setStrokeCap(o.round ? Paint.Cap.ROUND : Paint.Cap.BUTT);
                    paint.setColor(o.colour);
                    arc(c, o, paint, path);
                    break;
                case PowerMeter.LINE:
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(o.stroke);
                    paint.setStrokeCap(o.round ? Paint.Cap.ROUND : Paint.Cap.BUTT);
                    paint.setColor(o.colour);
                    c.drawLine(o.x, o.y, o.a, o.b, paint);
                    break;
                case PowerMeter.CIRCLE:
                    paint.setStyle(o.stroke > 0 ? Paint.Style.STROKE : Paint.Style.FILL);
                    paint.setStrokeWidth(o.stroke);
                    paint.setColor(o.colour);
                    c.drawCircle(o.x, o.y, o.a, paint);
                    break;
                case PowerMeter.FLAG:
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(o.colour);
                    path.reset();
                    path.moveTo(o.x, o.y);
                    path.lineTo(o.a, o.b);
                    path.lineTo(o.c, o.d);
                    path.close();
                    c.drawPath(path, paint);
                    break;
                case PowerMeter.TEXT:
                    text.draw(c, o);
                    break;
                default:
                    break;
            }
        }
    }

    /** An op's arc drawn as a path of short straight steps. */
    private static void arc(Canvas c, PowerMeter.Op o, Paint paint, Path path) {
        int steps = Math.max(1, (int) Math.ceil(Math.abs(o.c) / Theme.SPRINT_ARC_STEP_DEG));
        path.reset();
        for (int i = 0; i <= steps; i++) {
            double a = Math.toRadians(o.b + o.c * i / steps);
            float x = o.x + o.a * (float) Math.sin(a);
            float y = o.y - o.a * (float) Math.cos(a);
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        c.drawPath(path, paint);
    }
}
