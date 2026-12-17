package com.zkerhub.link.app;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/**
 * Draws a {@link SignalScene} (hud-edge-glow D4a): gradients only, no mask filter, shadow layer or software layer. Every paint, shader and path is made in
 * {@link #set}, when the settings or the layout change; {@link #draw} makes nothing, clips each group to its pieces and moves the sweep or the march by one translate.
 */
final class SignalPainter implements SignalScene.Sink {
    private Canvas canvas;
    private SignalScene scene;
    private Paint[][] fill = new Paint[2][];
    private Paint[][] stroke = new Paint[2][];
    private Path[][] paths = new Path[2][];

    /** The colour at {@code alpha}; the caller multiplies in the Opacity of the place (power-bar D28a). */
    private static int colour(int rgb, float alpha) {
        return (Math.round(Math.max(0f, Math.min(1f, alpha)) * Theme.ALPHA_MAX) << Theme.SIGNAL_ALPHA_SHIFT) | (rgb & Theme.RGB_MASK);
    }

    /** Makes the paints of every operation of the scene; nothing is made again until the next call. */
    void set(SignalScene next) {
        scene = next;
        float k = next.opacity / (float) Theme.PERCENT;
        for (int s = 0; s < 2; s++) {
            SignalScene.Op[] ops = next.side[s].ops;
            fill[s] = new Paint[ops.length];
            stroke[s] = new Paint[ops.length];
            paths[s] = new Path[ops.length];
            for (int i = 0; i < ops.length; i++) {
                SignalScene.Op o = ops[i];
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setStyle(Paint.Style.FILL);
                if (o.kind == SignalScene.RECT) {
                    p.setColor(colour(next.rgb, o.alpha[0] * k));
                } else if (o.kind == SignalScene.LINEAR || o.kind == SignalScene.RADIAL) {
                    int[] colours = new int[o.alpha.length];
                    for (int c = 0; c < colours.length; c++) {
                        colours[c] = colour(o.white && c == 0 ? Theme.SIGNAL_COLOURS[2] : next.rgb, o.alpha[c] * k);
                    }
                    p.setShader(o.kind == SignalScene.LINEAR
                            ? new LinearGradient(o.g[4], o.g[5], o.g[6], o.g[7], colours, o.at, Shader.TileMode.CLAMP)
                            : new RadialGradient(o.g[0], o.g[1], o.g[2], colours, o.at, Shader.TileMode.CLAMP));
                } else if (o.kind == SignalScene.LINES) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(o.lineW);
                    p.setStrokeCap(Paint.Cap.ROUND);
                    p.setStrokeJoin(Paint.Join.ROUND);
                    p.setColor(colour(next.rgb, o.alpha[0] * k));
                    Path line = new Path();
                    line.moveTo(o.g[0], o.g[1]);
                    line.lineTo(o.g[2], o.g[3]);
                    line.lineTo(o.g[4], o.g[5]);
                    paths[s][i] = line;
                } else {
                    p.setColor(colour(next.rgb, o.alpha[0] * k));
                    paths[s][i] = path(o.path);
                    if (o.path.kind != ArrowShapes.FILL) {
                        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
                        line.setStyle(Paint.Style.STROKE);
                        line.setStrokeWidth(o.path.lineW);
                        line.setColor(colour(next.rgb, o.alpha[0] * k));
                        boolean mitre = o.path.kind == ArrowShapes.OUTLINE;
                        line.setStrokeJoin(mitre ? Paint.Join.MITER : Paint.Join.ROUND);
                        line.setStrokeCap(o.path.kind == ArrowShapes.STROKE ? Paint.Cap.ROUND : Paint.Cap.BUTT);
                        stroke[s][i] = line;
                        if (o.path.kind == ArrowShapes.STROKE || mitre) {
                            p = null;
                        }
                    }
                }
                fill[s][i] = p;
            }
        }
    }

    private static Path path(ArrowShapes.Built b) {
        Path out = new Path();
        int at = 0;
        for (int cmd : b.cmd) {
            if (cmd == ArrowShapes.M) {
                out.moveTo(b.pts[at], b.pts[at + 1]);
                at += 2;
            } else if (cmd == ArrowShapes.L) {
                out.lineTo(b.pts[at], b.pts[at + 1]);
                at += 2;
            } else if (cmd == ArrowShapes.C) {
                out.cubicTo(b.pts[at], b.pts[at + 1], b.pts[at + 2], b.pts[at + 3], b.pts[at + 4], b.pts[at + 5]);
                at += 6;
            } else {
                out.close();
            }
        }
        return out;
    }

    /** Draws what the state shows: its lit sides, onto this canvas. Makes no object: the state plays its scene onto this painter. */
    void play(Canvas c, HudArrowDraw state, boolean frozen, long now) {
        canvas = c;
        state.play(this, frozen, now);
        canvas = null;
    }

    @Override
    public void save() {
        canvas.save();
    }

    @Override
    public void clip(int left, int top, int right, int bottom) {
        canvas.clipRect(left, top, right, bottom);
    }

    @Override
    public void translate(float dx, float dy) {
        canvas.translate(dx, dy);
    }

    @Override
    public void restore() {
        canvas.restore();
    }

    @Override
    public void op(int side, int index) {
        SignalScene.Op o = scene.side[side].ops[index];
        Paint p = fill[side][index];
        Paint line = stroke[side][index];
        Path path = paths[side][index];
        if (o.kind == SignalScene.RADIAL) {
            canvas.drawCircle(o.g[0], o.g[1], o.g[2], p);
        } else if (o.kind == SignalScene.RECT || o.kind == SignalScene.LINEAR) {
            canvas.drawRect(o.g[0], o.g[1], o.g[2], o.g[3], p);
        } else if (o.kind == SignalScene.LINES) {
            canvas.drawPath(path, p);
        } else {
            if (p != null) {
                canvas.drawPath(path, p);
            }
            if (line != null) {
                canvas.drawPath(path, line);
            }
        }
    }
}
