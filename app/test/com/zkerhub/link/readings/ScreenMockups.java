package com.zkerhub.link.readings;

import io.nayuki.qrcodegen.QrCode;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Draws pictures of the probe's screens for the report, on the desktop JVM, because no emulator is available.
 * The content is produced by the app's own code (ResultBoard, Highlights, GuidedSession steps, VehicleSignals,
 * QrFrames and the vendored QR encoder) fed with the synthetic sample capture from FixtureGen. The layout copies
 * MainActivity's colours, text sizes and order at the car's assumed density (240 dpi, 1.5 px per dp). Android's own
 * widgets are approximated, so these are drawings, not device screenshots.
 * Usage: java -cp <classes>;<test-classes>;<android.jar> com.zkerhub.link.readings.ScreenMockups <out dir>
 */
public final class ScreenMockups {
    private static final float DP = 1.5f;
    private static final int W = 1920;
    private static final Color BG = new Color(18, 20, 24);
    private static final Color INK = new Color(235, 238, 242);
    private static final Color MUTED = new Color(154, 164, 178);
    private static final Color YELLOW = new Color(255, 214, 102);
    private static final Color BLUE = new Color(143, 176, 255);
    private static final Color RED = new Color(255, 138, 128);
    private static final Color BUTTON = new Color(58, 62, 70);

    private final BufferedImage img;
    private final Graphics2D g;
    private final int pad = px(20);
    private int y;
    private int x;
    private int rowHeight;

    private ScreenMockups(int height) {
        img = new BufferedImage(W, height, BufferedImage.TYPE_INT_RGB);
        g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(BG);
        g.fillRect(0, 0, W, height);
        y = pad;
    }

    private static int px(float dp) {
        return Math.round(dp * DP);
    }

    private static Font font(int sp, boolean bold, boolean mono) {
        return new Font(mono ? Font.MONOSPACED : Font.SANS_SERIF, bold ? Font.BOLD : Font.PLAIN, px(TextScale.size(sp, TextScale.DEFAULT)));
    }

    /** MainActivity.titleRow: the title on the left, "A−", the size and "A+" on the right. */
    private void titleRow(String title) {
        int top = y;
        g.setFont(font(18, false, false));
        int buttonW = g.getFontMetrics().stringWidth("A+") + px(32);
        g.setFont(font(16, false, false));
        String size = TextScale.DEFAULT + "%";
        int sizeW = g.getFontMetrics().stringWidth(size) + px(12);
        x = W - pad - (buttonW + px(12)) * 2 - sizeW;
        rowHeight = 0;
        button("A−");
        g.setFont(font(16, false, false));
        g.setColor(INK);
        g.drawString(size, x, top + px(4) + (px(64) + g.getFontMetrics().getAscent()) / 2);
        x += sizeW;
        button("A+");
        int buttonsBottom = top + rowHeight;
        text(title, 26, true, INK);
        y = Math.max(y, buttonsBottom);
    }

    private void introAndSafety() {
        text("Read-only. Opens no camera, changes no car setting, sends nothing over the network, "
                + "saves nothing. Close the app at any time.", 16, false, INK);
        text("Before you start:\n• Park in P with the parking brake on.\n• Close the car's 360 camera view.\n"
                + "• If anything on the car looks wrong, close this app, lock the car and walk away until "
                + "the screen goes dark (a few minutes), then come back. Note what you saw.", 16, false, YELLOW);
    }

    /** A TextView: 6 dp padding above and below, wrapped to the screen width. */
    private void text(String s, int sp, boolean bold, Color color) {
        text(s, sp, bold, false, color, pad);
    }

    private void text(String s, int sp, boolean bold, boolean mono, Color color, int left) {
        g.setFont(font(sp, bold, mono));
        g.setColor(color);
        FontMetrics fm = g.getFontMetrics();
        y += px(6);
        for (String para : s.split("\n", -1)) {
            for (String line : wrap(para, fm, W - left - pad)) {
                y += fm.getAscent();
                g.drawString(line, left, y);
                y += fm.getDescent() + fm.getLeading();
            }
        }
        y += px(6);
    }

    private static List<String> wrap(String text, FontMetrics fm, int width) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ", -1)) {
            String next = line.length() == 0 ? word : line + " " + word;
            if (fm.stringWidth(next) > width && line.length() > 0) {
                out.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(next);
            }
        }
        out.add(line.toString());
        return out;
    }

    private void rowStart() {
        x = pad;
        rowHeight = 0;
    }

    /** A Button: 64 dp minimum height, 18 sp label, 4 dp margins above and below, 12 dp to the right. */
    private void button(String label) {
        g.setFont(font(18, false, false));
        FontMetrics fm = g.getFontMetrics();
        int h = px(64);
        int w = fm.stringWidth(label) + px(32);
        int top = y + px(4);
        g.setColor(BUTTON);
        g.fillRoundRect(x, top, w, h, px(8), px(8));
        g.setColor(INK);
        g.drawString(label, x + px(16), top + (h + fm.getAscent() - fm.getDescent()) / 2);
        x += w + px(12);
        rowHeight = Math.max(rowHeight, h + px(8));
    }

    private void rowEnd() {
        y += rowHeight;
    }

    private void versionLine() {
        text("Version " + BuildInfo.VERSION_NAME + " · build " + BuildInfo.VERSION_CODE + " · " + BuildInfo.COMMIT
                + (BuildInfo.DIRTY ? " (uncommitted changes)" : ""), 14, false, MUTED);
    }

    private void save(File dir, String name) throws Exception {
        g.dispose();
        BufferedImage out = img.getSubimage(0, 0, W, Math.min(img.getHeight(), y + pad));
        ImageIO.write(out, "png", new File(dir, name));
        System.out.println("wrote " + name + " (" + out.getWidth() + "x" + out.getHeight() + ")");
    }

    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]);
        dir.mkdirs();
        Capture sample = FixtureGen.sample(false);

        // 1. Home after "Run all checks" and a few guided steps: readings grouped by section
        ScreenMockups home = new ScreenMockups(7000);
        home.titleRow("Zker Hub Link · Car probe");
        home.versionLine();
        home.rowStart();
        home.button("1. Run all checks");
        home.button("2. Camera details");
        home.button("3. Guided steps");
        home.rowEnd();
        home.rowStart();
        home.button("Send to phone (summary)");
        home.button("Send to phone (full)");
        home.rowEnd();
        ResultBoard board = new ResultBoard();
        long[] ms = {182, 64, 41, 230, 18, 35, 2400};
        String[] names = {"platform", "device", "cameras", "codecs", "gl", "vehicle", "catalogue"};
        for (int i = 0; i < names.length; i++) {
            board.finished(names[i], MainActivity.sectionTitle(names[i]), true, ms[i], Highlights.of(names[i], sample.summaryOf(names[i])));
        }
        board.step("gear", GuidedSession.STEPS.get(0).title, "Yes", 4);
        board.step("factory360", GuidedSession.STEPS.get(1).title, "Yes", 2);
        board.step("sentry", GuidedSession.STEPS.get(2).title, "stopped after its time limit", 0);
        board.step("acLimit", GuidedSession.STEPS.get(4).title, "32-16-8-32", 3);
        board.status("Done. Next: 2. Camera details, then 3. Guided steps, then Send to phone.");
        home.text(board.status(), 18, true, BLUE);
        home.introAndSafety();
        for (ResultBoard.Group group : board.groups()) {
            home.y += px(8);
            home.text(group.header(), 18, true, false, group.state == ResultBoard.State.ERROR ? RED
                    : group.state == ResultBoard.State.RUNNING ? BLUE : INK, home.pad);
            home.y -= px(10);
            home.text(String.join("\n", group.lines), 15, false, true, INK, home.pad + px(16));
        }
        home.save(dir, "01-home-grouped-readings.png");

        // 2. While "Run all checks" is running: the current section shows "reading…"
        ScreenMockups running = new ScreenMockups(2600);
        running.titleRow("Zker Hub Link · Car probe");
        running.versionLine();
        running.rowStart();
        running.button("1. Run all checks");
        running.button("2. Camera details");
        running.button("3. Guided steps");
        running.rowEnd();
        ResultBoard partial = new ResultBoard();
        for (int i = 0; i < 2; i++) {
            partial.finished(names[i], MainActivity.sectionTitle(names[i]), true, ms[i], Highlights.of(names[i], sample.summaryOf(names[i])));
        }
        partial.running("cameras", MainActivity.sectionTitle("cameras"), "(3 of 7)");
        running.text(partial.status(), 18, true, BLUE);
        running.introAndSafety();
        for (ResultBoard.Group group : partial.groups()) {
            running.y += px(8);
            running.text(group.header(), 18, true, false, group.state == ResultBoard.State.RUNNING ? BLUE : INK, running.pad);
            running.y -= px(10);
            if (!group.lines.isEmpty()) {
                running.text(String.join("\n", group.lines), 15, false, true, INK, running.pad + px(16));
            }
        }
        running.save(dir, "02-checks-running.png");

        // 3. Guided steps list
        ScreenMockups steps = new ScreenMockups(2600);
        steps.titleRow("Guided steps");
        steps.versionLine();
        steps.text("You do each action with the car's own controls; the probe only watches. "
                + "Tap Start, do the action, then answer. Each step stops by itself after a few minutes.", 16, false, INK);
        for (int i = 0; i < GuidedSession.STEPS.size(); i++) {
            steps.rowStart();
            steps.button((i + 1) + ". " + GuidedSession.STEPS.get(i).title);
            steps.rowEnd();
        }
        steps.rowStart();
        steps.button("Back");
        steps.rowEnd();
        steps.save(dir, "03-guided-steps.png");

        // 4. A guided step while watching: live changes with meanings
        GuidedSession.Step gear = GuidedSession.STEPS.get(0);
        ScreenMockups step = new ScreenMockups(2600);
        step.text(gear.title, 26, true, INK);
        step.versionLine();
        step.text(gear.instruction, 20, false, INK);
        step.text("Watching 21 values · 12 s · 4 changes seen", 16, false, INK);
        step.rowStart();
        step.button("Start watching");
        step.rowEnd();
        step.text(gear.question, 18, true, INK);
        step.rowStart();
        for (String a : gear.answers) {
            step.button(a);
        }
        step.rowEnd();
        String g = "ecarx:sensorEvent:0x00200200";
        String f = "ecarx:function:0x2031FE00";
        String[][] changes = {{"9.7", f, "1", "2"}, {"9.6", g, "2097728", "2097712"}, {"4.1", f, "2", "1"}, {"4.1", g, "2097712", "2097728"}};
        StringBuilder sb = new StringBuilder("Changes seen (newest first):");
        for (String[] c : changes) {
            sb.append('\n').append(String.format("+%5s s  %s: %s → %s", c[0], VehicleSignals.nameFor(c[1]),
                    VehicleSignals.describe(c[1], c[2]), VehicleSignals.describe(c[1], c[3])));
        }
        step.text(sb.toString(), 15, false, true, INK, step.pad);
        step.rowStart();
        step.button("Cancel");
        step.rowEnd();
        step.save(dir, "04-step-live-changes.png");

        // 5. Send to phone: the looping QR code (frame 1 of the real summary transfer)
        String text = sample.toJsonLines(Capture.Profile.SUMMARY, 1_792_200_420_000L);
        List<String> frames = QrFrames.encode(text, "S0K1", QrFrames.DEFAULT_CHUNK_CHARS);
        QrCode qr = QrCode.encodeText(frames.get(0), QrCode.Ecc.MEDIUM);
        ScreenMockups send = new ScreenMockups(1080);
        send.text("Open Zker Hub → Reading Lab → Scan car probe, and point the phone at this code.", 18, true, INK);
        send.versionLine();
        send.text(String.format("Summary · %.1f KB · frame 1 of %d · QR version %d", QrFrames.gzip(text).length / 1024.0,
                frames.size(), qr.version), 16, false, INK);
        int bottomRow = 1080 - send.pad - px(72);
        int side = bottomRow - send.y - px(8);
        int left = (W - side) / 2;
        send.g.setColor(Color.WHITE);
        send.g.fillRect(0, send.y, W, side);
        int modules = qr.size + 8;
        float cell = side / (float) modules;
        send.g.setColor(Color.BLACK);
        for (int yy = 0; yy < qr.size; yy++) {
            for (int xx = 0; xx < qr.size; xx++) {
                if (qr.getModule(xx, yy)) {
                    send.g.fillRect(Math.round(left + (xx + 4) * cell), Math.round(send.y + (yy + 4) * cell),
                            Math.round(cell + 0.5f), Math.round(cell + 0.5f));
                }
            }
        }
        send.y = bottomRow - px(4);
        send.rowStart();
        send.button("Slower");
        send.button("Done");
        send.rowEnd();
        send.save(dir, "05-send-to-phone-qr.png");
        System.out.println("Drawings from the app's own text and layout code with synthetic readings; not device screenshots.");
    }
}
