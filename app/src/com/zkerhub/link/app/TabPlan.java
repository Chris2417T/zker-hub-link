package com.zkerhub.link.app;

/**
 * The hidden tab (H1 to H3) as a plain list of draw operations: every path with its points, arcs and sweeps, every ring and stripe stroke, every
 * glow band and every text with its place, size and opacity, in drawing order. {@link #build} makes the list from the sign, with no canvas and no
 * paint, so the JVM tests can check all of it; {@link SignRenderer#drawTab} only replays it. The storage is made once and reused every frame.
 */
final class TabPlan {
    static final int FILL = 0;
    static final int STROKE = 1;
    static final int TEXT = 2;

    /** Which of the renderer's paints an operation uses; {@link Op#rail} picks the rail-coloured one of a box look for FACE and NUMBER. */
    static final int GLOW = 0;
    static final int FACE = 1;
    static final int RING_IDLE = 2;
    static final int RING_AMBER = 3;
    static final int RING_RED = 4;
    static final int DISC = 5;
    static final int NUMBER = 6;
    static final int NUMBER_RED = 7;

    static final int MOVE = 0;
    static final int LINE = 1;
    static final int ARC = 2;
    static final int MAX_SEGS = 6;
    static final int SEG_VALUES = 6;
    /**
     * The glow bands, the seven other operations a plan can hold at most (face, red face, ring, amber ring, red ring, number, red number) and the
     * text operations of a rolling number, which stand in the place of the number's two ({@link Theme#SIGN_ROLL_TEXT_OPS}), with room (sign-roll SR6 7).
     */
    static final int MAX_OPS = Theme.GLOW_STEPS + 8 + Theme.SIGN_ROLL_TEXT_OPS;

    /** How the plan measures the number: its width at a text size, and the offset that centres it on its line, in the paint the look uses. */
    interface Ink {
        float width(boolean rail, float size, String text);

        float middle(boolean rail, float size);
    }

    /** One draw operation. A path has {@link #segs} segments; a text has its string, place, size and stroke. */
    static final class Op {
        int kind;
        int paint;
        /** The face or number is the rail's own colour (the box looks), not the sign's. */
        boolean rail;
        /** The stroke width of a STROKE path. */
        float width;
        /** The opacity the paint is toned to; unused when {@link #alpha} is set. */
        float opacity;
        /** The exact alpha of a glow band, or -1 to use {@link #opacity}. */
        int alpha;
        /** The path is closed before it is drawn. */
        boolean close;
        int segs;
        final int[] type = new int[MAX_SEGS];
        /** Per segment: x, y for a move or a line; left, top, right, bottom, start, sweep for an arc. */
        final float[] v = new float[type.length * SEG_VALUES];
        String text;
        float x;
        float y;
        float size;
        float strokeWidth;
        /** A rolling digit is cut to this window in y (the clip is a rectangle, never a path, H1a) while {@link #clipped}. */
        float clipTop;
        float clipBottom;
        private boolean windowed;

        boolean clipped() {
            return windowed;
        }

        private void reset(int kind, int paint) {
            this.kind = kind;
            this.paint = paint;
            rail = false;
            width = 0;
            opacity = 1;
            alpha = -1;
            close = false;
            segs = 0;
            text = null;
            windowed = false;
        }

        private void move(float x, float y) {
            type[segs] = MOVE;
            v[segs * SEG_VALUES] = x;
            v[segs * SEG_VALUES + 1] = y;
            segs++;
        }

        private void line(float x, float y) {
            type[segs] = LINE;
            v[segs * SEG_VALUES] = x;
            v[segs * SEG_VALUES + 1] = y;
            segs++;
        }

        private void arc(float centreX, float centreY, float radius, float start, float sweep) {
            int at = segs * SEG_VALUES;
            type[segs] = ARC;
            v[at] = centreX - radius;
            v[at + 1] = centreY - radius;
            v[at + 2] = centreX + radius;
            v[at + 3] = centreY + radius;
            v[at + 4] = start;
            v[at + 5] = sweep;
            segs++;
        }
    }

    final Op[] ops = new Op[MAX_OPS];
    int count;
    private final SignRoll.Frame frame = new SignRoll.Frame();

    TabPlan() {
        for (int i = 0; i < MAX_OPS; i++) {
            ops[i] = new Op();
        }
    }

    private Op next(int kind, int paint) {
        Op o = ops[count++];
        o.reset(kind, paint);
        return o;
    }

    /** The outline of the look at {@code off} into {@code o}: the Flag's D, or the box's whole outline. */
    private static void outline(Op o, boolean box, float w, float h, float off, boolean right, float corner) {
        if (!box) {
            float[] f = SignRenderer.tabOutline(w, h, off, right);
            o.move(f[0], f[1]);
            o.line(f[3], f[1]);
            o.arc(f[4], f[5], f[6], Theme.TAB_ARC_START_DEG, right ? -Theme.TAB_ARC_SWEEP_DEG : Theme.TAB_ARC_SWEEP_DEG);
            o.line(f[0], f[2]);
            return;
        }
        float[] b = SignRenderer.boxOutline(w, h, off, right, corner);
        float sweep = SignRenderer.tabSweep(right);
        o.move(b[0], b[1]);
        o.line(b[3], b[1]);
        o.arc(b[3], b[5], b[7], Theme.TAB_ARC_START_DEG, sweep);
        o.arc(b[3], b[6], b[7], Theme.TAB_ARC_START_DEG + sweep, sweep);
        o.line(b[0], b[2]);
    }

    /**
     * The Plate's stripe (H4a): a filled shape along the box's inner side. Its outer edge is the box's own outline; its inner edge is the same
     * corner arc one {@code stripe} in, lifted by the share of the stripe that {@link Theme#TAB_STRIPE_END_SHARE} takes away, so the stripe is whole over
     * the middle and narrows smoothly along each corner to that share of its width at the very end. {@code width} keeps the full width.
     */
    private static void stripe(TabPlan p, int paint, float opacity, float stripe, float w, float h, boolean right, float corner) {
        float[] b = SignRenderer.boxOutline(w, h, 0, right, corner);
        float sweep = SignRenderer.tabSweep(right);
        float inner = b[7] - stripe;
        float lift = stripe * (1 - Theme.TAB_STRIPE_END_SHARE);
        float end = stripe * Theme.TAB_STRIPE_END_SHARE;
        Op o = p.next(FILL, paint);
        o.width = stripe;
        o.opacity = opacity;
        o.close = true;
        o.move(b[3], b[1]);
        o.arc(b[3], b[5], b[7], Theme.TAB_ARC_START_DEG, sweep);
        o.arc(b[3], b[6], b[7], Theme.TAB_ARC_START_DEG + sweep, sweep);
        o.line(b[3], b[2] - end);
        o.arc(b[3], b[6] + lift, inner, -Theme.TAB_ARC_START_DEG, -sweep);
        o.arc(b[3], b[5] - lift, inner, Theme.TAB_ARC_START_DEG + sweep, -sweep);
    }

    /**
     * Makes the plan of the tab {@code tabLook} for a window of {@code w} x {@code h} pixels on the docked edge, from the sign {@code s}, every part faded
     * by {@code opacity}. It follows the sign's colours, blink, glow and warning, and leaves out shake, larger sign, marks and badge.
     */
    static void build(TabPlan p, int tabLook, boolean right, float w, float h, SignState s, float opacity, boolean hud, int glowPct, boolean thick, Ink ink) {
        build(p, tabLook, right, w, h, s, opacity, hud, glowPct, thick, ink, null);
    }

    /** As above; with a {@code rollFace} and a roll on the sign the number rolls: its digits are text operations with a window, in the tab's own number box. */
    static void build(TabPlan p, int tabLook, boolean right, float w, float h, SignState s, float opacity, boolean hud, int glowPct, boolean thick, Ink ink,
            SignRoll.Face rollFace) {
        boolean box = tabLook == Theme.TAB_PILL || tabLook == Theme.TAB_PLATE;
        boolean plate = tabLook == Theme.TAB_PLATE;
        float corner = SignRenderer.tabCorner(tabLook);
        WarningLook look = s.look;
        float warn = SignRenderer.unit(s.warn);
        float effect = SignRenderer.effect(look, warn, s.pulse);
        float blink = SignRenderer.blinkOpacity(look, hud, warn, s.pulse, s.pair);
        float k = blink * opacity;
        // A faded tab keeps its number stronger than its ring and face (RT3)
        float kInk = blink * inkOpacity(opacity);
        float stroke = plate ? SignRenderer.tabStripe(h) : SignRenderer.tabRing(h, effect);
        float glowNow = SignRenderer.tabGlow(look, h, effect, glowPct);
        p.count = 0;
        if (glowNow > 0) {
            int n = Theme.GLOW_STEPS;
            float step = glowNow / n;
            for (int i = 0; i < n; i++) {
                Op o = p.next(STROKE, GLOW);
                o.width = step;
                o.alpha = SignRenderer.glowAlpha(i, n, effect * k, glowPct);
                outline(o, box, w, h, (i + 0.5f) * step, right, corner);
            }
        }
        Op face = p.next(FILL, FACE);
        face.rail = box;
        face.opacity = k;
        face.close = true;
        outline(face, box, w, h, 0, right, corner);
        // The face that turns red: the box's whole face (the Plate with any colour effect, the pill as Inverted), the Flag's disc as Inverted
        boolean red = box ? SignRenderer.tabRed(tabLook, look, effect) : look.colour == WarningLook.Colour.INVERTED && effect > 0;
        if (box && red) {
            redFace(p, effect * k, w, h, right, corner, box);
        }
        if (plate) {
            stripe(p, RING_IDLE, k, stroke, w, h, right, corner);
        } else {
            ring(p, RING_IDLE, k, stroke, box, w, h, right, corner);
        }
        float amber = look.colour == WarningLook.Colour.AMBER_RED ? SignRenderer.amberOpacity(s.caution, warn) : 0;
        if (amber > 0) {
            if (plate) {
                stripe(p, RING_AMBER, amber * k, stroke, w, h, right, corner);
            } else {
                ring(p, RING_AMBER, amber * k, stroke, box, w, h, right, corner);
            }
        }
        boolean redRing = look.colour == WarningLook.Colour.RED || look.colour == WarningLook.Colour.AMBER_RED;
        if (redRing && effect > 0 && !plate) {
            ring(p, RING_RED, effect * k, stroke, box, w, h, right, corner);
        }
        if (!box && red) {
            redFace(p, effect * k, w, h, right, corner, box);
        }
        float[] span = box ? SignRenderer.tabNumberBox(w, h, tabLook) : SignRenderer.tabNumberBox(w, h);
        float x = SignRenderer.tabNumberX(w, span, right);
        float size = SignRenderer.tabNumberSize(h);
        float shown = SignRenderer.numberFit(size, ink.width(box, size, s.text), span[1], thick);
        float y = h / 2 - ink.middle(box, shown);
        float strokeWidth = thick ? shown * Theme.NUMBER_STROKE : 0;
        SignRoll.Row row = rollFace != null && s.roll != null ? tabRow(rollFace, s, size, span[1], thick) : null;
        if (row != null) {
            s.roll.frame(rollFace, row, x, h / 2, p.frame);
            glyphs(p, p.frame, box, thick, SignRenderer.tabInkOpacity(red, effect, kInk), NUMBER);
            if (red) {
                glyphs(p, p.frame, box, thick, effect * kInk, NUMBER_RED);
            }
            return;
        }
        Op number = p.next(TEXT, NUMBER);
        number.rail = box;
        text(number, s.text, x, y, shown, strokeWidth, SignRenderer.tabInkOpacity(red, effect, kInk));
        if (red) {
            text(p.next(TEXT, NUMBER_RED), s.text, x, y, shown, strokeWidth, effect * kInk);
        }
    }

    /**
     * The tab's row: the cells of the widest digit at the number's own fit, with no digit scale: the number box already keeps clear of the ring, the stripe
     * and the corners at the full text size, which the row never exceeds. Null for a number that cannot roll.
     */
    static SignRoll.Row tabRow(SignRoll.Face face, SignState s, float size, float widest, boolean thick) {
        if (SignRoll.number(s.roll.from) < 0 || SignRoll.number(s.text) < 0) {
            return null;
        }
        SignRoll.Row r = new SignRoll.Row();
        r.cells = Math.max(s.roll.from.length(), s.text.length());
        r.scale = 1;
        r.oldSize = SignRenderer.numberFit(size, face.width(s.roll.from) * size, widest, thick);
        r.newSize = SignRenderer.numberFit(size, face.width(s.text) * size, widest, thick);
        r.size = SignRenderer.numberFit(size, r.cells * face.adv() * size, widest, thick);
        return r;
    }

    /** One text operation for each glyph of the roll's moment, in the given ink, cut to the window while it moves. */
    private static void glyphs(TabPlan p, SignRoll.Frame f, boolean box, boolean thick, float opacity, int paint) {
        for (int i = 0; i < f.count; i++) {
            Op o = p.next(TEXT, paint);
            o.rail = box;
            text(o, f.text[i], f.x[i], f.base[i], f.size[i], thick ? f.size[i] * Theme.NUMBER_STROKE : 0, opacity);
            if (f.clipped()) {
                o.windowed = true;
                o.clipTop = f.clipTop;
                o.clipBottom = f.clipBottom;
            }
        }
    }

    /**
     * The opacity of the tab's number when the whole tab is faded to {@code opacity}: a tab faded as far as the no-limit dim
     * (Theme.RAIL_DIM_ALPHA) or less far keeps its number at no less than the no-limit ink opacity; one faded further, or not at all, is unchanged.
     */
    static float inkOpacity(float opacity) {
        return opacity >= Theme.RAIL_DIM_ALPHA && opacity < 1 ? Math.max(opacity, Theme.TAB_NO_LIMIT_INK_ALPHA) : opacity;
    }

    private static void redFace(TabPlan p, float opacity, float w, float h, boolean right, float corner, boolean box) {
        Op o = p.next(FILL, DISC);
        o.opacity = opacity;
        o.close = true;
        outline(o, box, w, h, 0, right, corner);
    }

    private static void ring(TabPlan p, int paint, float opacity, float stroke, boolean box, float w, float h, boolean right, float corner) {
        Op o = p.next(STROKE, paint);
        o.width = stroke;
        o.opacity = opacity;
        outline(o, box, w, h, -stroke / 2, right, corner);
    }

    private static void text(Op o, String text, float x, float y, float size, float strokeWidth, float opacity) {
        o.text = text;
        o.x = x;
        o.y = y;
        o.size = size;
        o.strokeWidth = strokeWidth;
        o.opacity = opacity;
    }
}
