package starchroma;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.io.File;
import java.util.*;
import java.util.List;
import javax.imageio.*;
import javax.imageio.metadata.*;
import javax.imageio.stream.*;

/**
 * Animated previews: plays scripted scenes through the mod's own Renderer and draws the result on a
 * full-size keyboard and a mouse. Writes docs/campaign.gif, combat.gif and systems.gif.
 *
 * Needs a JDK (the mod itself doesn't): sh build.sh gif
 */
public class EffectGif {

    static final int W = 800, H = 296, STEP = 70; // ms per frame; the mod itself sends one every 66 ms
    static final float U = 28.6f;                 // one key unit
    static final float KX = 17, KY = 78;

    interface Script { void at(float s, float len, long now); }

    static class Scene {
        final String title, note;
        final float len;
        final Script script;
        Scene(String title, String note, float len, Script script) { this.title = title; this.note = note; this.len = len; this.script = script; }
    }

    // ------------------------------------------------------------------ devices

    static class Key {
        final int led; final float x, y, w, h; final String label;
        Key(int led, float x, float y, float w, float h, String label) { this.led = led; this.x = x; this.y = y; this.w = w; this.h = h; this.label = label; }
    }
    static final List<Key> KEYS = new ArrayList<>();

    static void row(int row, float x, float y, Object... k) { // column, width, label ...
        for (int i = 0; i < k.length; i += 3) {
            float w = ((Number) k[i + 1]).floatValue();
            if (k[i] != null) KEYS.add(new Key(row * 22 + (Integer) k[i], x, y, w, 1, (String) k[i + 2]));
            x += w;
        }
    }

    static {
        float n = 15.25f, p = 18.5f;
        row(0, 0, 0, 1, 1, "Esc", null, 1, "", 3, 1, "F1", 4, 1, "F2", 5, 1, "F3", 6, 1, "F4", null, .5f, "", 7, 1, "F5", 8, 1, "F6", 9, 1, "F7", 10, 1, "F8",
            null, .5f, "", 11, 1, "F9", 12, 1, "F10", 13, 1, "F11", 14, 1, "F12");
        row(0, n, 0, 15, 1, "Prt", 16, 1, "Scr", 17, 1, "Pse");
        row(1, 0, 1.25f, 1, 1, "`", 2, 1, "1", 3, 1, "2", 4, 1, "3", 5, 1, "4", 6, 1, "5", 7, 1, "6", 8, 1, "7", 9, 1, "8", 10, 1, "9", 11, 1, "0", 12, 1, "-", 13, 1, "=", 14, 2, "Back");
        row(1, n, 1.25f, 15, 1, "Ins", 16, 1, "Hm", 17, 1, "PU");
        row(1, p, 1.25f, 18, 1, "Num", 19, 1, "/", 20, 1, "*", 21, 1, "-");
        row(2, 0, 2.25f, 1, 1.5f, "Tab", 2, 1, "Q", 3, 1, "W", 4, 1, "E", 5, 1, "R", 6, 1, "T", 7, 1, "Y", 8, 1, "U", 9, 1, "I", 10, 1, "O", 11, 1, "P", 12, 1, "[", 13, 1, "]", 14, 1.5f, "\\");
        row(2, n, 2.25f, 15, 1, "Del", 16, 1, "End", 17, 1, "PD");
        row(2, p, 2.25f, 18, 1, "7", 19, 1, "8", 20, 1, "9");
        KEYS.add(new Key(2 * 22 + 21, p + 3, 2.25f, 1, 2, "+"));
        row(3, 0, 3.25f, 1, 1.75f, "Caps", 2, 1, "A", 3, 1, "S", 4, 1, "D", 5, 1, "F", 6, 1, "G", 7, 1, "H", 8, 1, "J", 9, 1, "K", 10, 1, "L", 11, 1, ";", 12, 1, "'", 14, 2.25f, "Enter");
        row(3, p, 3.25f, 18, 1, "4", 19, 1, "5", 20, 1, "6");
        row(4, 0, 4.25f, 1, 2.25f, "Shift", 3, 1, "Z", 4, 1, "X", 5, 1, "C", 6, 1, "V", 7, 1, "B", 8, 1, "N", 9, 1, "M", 10, 1, ",", 11, 1, ".", 12, 1, "/", 14, 2.75f, "Shift");
        row(4, n + 1, 4.25f, 16, 1, "\u2191");
        row(4, p, 4.25f, 18, 1, "1", 19, 1, "2", 20, 1, "3");
        KEYS.add(new Key(4 * 22 + 21, p + 3, 4.25f, 1, 2, "Ent"));
        row(5, 0, 5.25f, 1, 1.25f, "Ctrl", 2, 1.25f, "Win", 3, 1.25f, "Alt", 7, 6.25f, "", 11, 1.25f, "Alt", 12, 1.25f, "Fn", 13, 1.25f, "Menu", 14, 1.25f, "Ctrl");
        row(5, n, 5.25f, 15, 1, "\u2190", 16, 1, "\u2193", 17, 1, "\u2192");
        row(5, p, 5.25f, 19, 2, "0", 20, 1, ".");
    }

    static Color rgb(int c) { return new Color(c); }
    static int lum(int c) { return (((c >> 16) & 255) * 3 + ((c >> 8) & 255) * 6 + (c & 255)) / 10; }

    static void lit(Graphics2D g, Shape s, int c) {
        g.setColor(rgb(Renderer.lerp(0x17181D, c, 0.93f)));
        g.fill(s);
    }

    static void halo(Graphics2D g, float x, float y, float w, float h, int c) {
        if (lum(c) < 6) return;
        for (int i = 3; i >= 1; i--) {
            g.setColor(new Color((c >> 16) & 255, (c >> 8) & 255, c & 255, 26));
            float e = i * 1.5f;
            g.fill(new RoundRectangle2D.Float(x - e, y - e, w + 2 * e, h + 2 * e, 8 + e, 8 + e));
        }
    }

    /** blunter ends than a plain ellipse */
    static double round(double c) { return Math.signum(c) * Math.pow(Math.abs(c), 0.72); }

    static Path2D shell(float cx, float cy, float hw, float hh, int steps) {
        Path2D p = new Path2D.Float();
        for (int i = 0; i < steps; i++) {
            double a = i * 2 * Math.PI / steps, s = Math.sin(a), taper = 1 - 0.18 * Math.max(0, -s);
            if (i == 0) p.moveTo(cx + round(Math.cos(a)) * hw * taper, cy + s * hh); else p.lineTo(cx + round(Math.cos(a)) * hw * taper, cy + s * hh);
        }
        p.closePath();
        return p;
    }

    /** one LED of a side strip, following the edge of the shell; k = 1 (front) .. 7 (back) */
    static Path2D strip(float cx, float cy, float hw, float hh, int side, int k) {
        Path2D p = new Path2D.Float();
        for (int i = 0; i <= 6; i++) {
            double s = Math.sin(-0.95 + (k - 1 + 0.04 + 0.92 * i / 6.0) * 1.9 / 7), c = round(Math.sqrt(1 - s * s)) * (1 - 0.18 * Math.max(0, -s));
            double x = cx + (side == 0 ? -1 : 1) * c * hw, y = cy + s * hh;
            if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
        }
        return p;
    }

    static BufferedImage draw(int[][] f, String kind, Scene sc, int index, int count, float progress) {
        int ss = 2;
        BufferedImage big = new BufferedImage(W * ss, H * ss, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = big.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.scale(ss, ss);
        g.setColor(new Color(0x0B0C10));
        g.fillRect(0, 0, W, H);

        // caption
        g.setFont(new Font("Bahnschrift", Font.PLAIN, 24));
        g.setColor(new Color(0xF2F4F8));
        g.drawString(sc.title, KX - 1, 33);
        g.setFont(new Font("Segoe UI", Font.PLAIN, 15));
        g.setColor(new Color(0x9AA3B2));
        g.drawString(sc.note, KX, 55);
        g.setFont(new Font("Bahnschrift", Font.PLAIN, 14));
        g.setColor(new Color(0x55C8FF));
        g.drawString(kind, W - 17 - g.getFontMetrics().stringWidth(kind), 29);
        float bw = 150f / count;
        for (int i = 0; i < count; i++) {
            float x = W - 17 - 150 + i * bw;
            g.setColor(new Color(0x2A2E38));
            g.fill(new Rectangle2D.Float(x, 45, bw - 3, 3));
            float done = i < index ? 1 : i == index ? progress : 0;
            g.setColor(new Color(0x55C8FF));
            g.fill(new Rectangle2D.Float(x, 45, (bw - 3) * done, 3));
        }

        // keyboard
        g.setColor(new Color(0x15161B));
        g.fill(new RoundRectangle2D.Float(KX - 9, KY - 9, 22.5f * U + 18, 6.25f * U + 18, 14, 14));
        g.setColor(new Color(0x2B2D35));
        g.draw(new RoundRectangle2D.Float(KX - 9, KY - 9, 22.5f * U + 18, 6.25f * U + 18, 14, 14));
        int[] kb = f[Devices.KEYBOARD];
        for (Key k : KEYS) halo(g, KX + k.x * U + 2, KY + k.y * U + 2, k.w * U - 4, k.h * U - 4, kb[k.led]);
        for (Key k : KEYS) {
            float x = KX + k.x * U + 1.5f, y = KY + k.y * U + 1.5f, w = k.w * U - 3, h = k.h * U - 3;
            int c = kb[k.led];
            lit(g, new RoundRectangle2D.Float(x, y, w, h, 7, 7), c);
            g.setFont(new Font("Segoe UI Semibold", Font.PLAIN, k.label.length() > 1 ? 9 : 12));
            FontMetrics m = g.getFontMetrics();
            g.setColor(rgb(lum(c) > 105 ? Renderer.lerp(c, 0x000000, 0.78f) : Renderer.lerp(c, 0xFFFFFF, 0.42f)));
            g.drawString(k.label, x + (w - m.stringWidth(k.label)) / 2, y + (h + m.getAscent() - m.getDescent()) / 2);
        }

        // mouse, seen from above: the shell Polychrome draws, egg shaped and narrower at the front
        int[] ms = f[Devices.MOUSE];
        float hw = 45, hh = 6.25f * U / 2 + 7, cx = W - 17 - hw, cy = KY + 6.25f * U / 2;
        Path2D body = shell(cx, cy, hw, hh, 72);
        for (int side = 0; side < 2; side++) for (int k = 1; k <= 7; k++) {
            int c = ms[k * 7 + side * 6];
            if (lum(c) < 6) continue;
            for (int e = 1; e <= 3; e++) {
                g.setStroke(new BasicStroke(3 + e * 3, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
                g.setColor(new Color((c >> 16) & 255, (c >> 8) & 255, c & 255, 34));
                g.draw(strip(cx, cy, hw, hh, side, k));
            }
        }
        g.setColor(new Color(0x18181E));
        g.fill(body);
        g.setStroke(new BasicStroke(5.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
        for (int side = 0; side < 2; side++) for (int k = 1; k <= 7; k++) {
            g.setColor(rgb(Renderer.lerp(0x24262D, ms[k * 7 + side * 6], 0.93f)));
            g.draw(strip(cx, cy, hw - 5, hh - 5, side, k));
        }
        g.setStroke(new BasicStroke(1));
        g.setColor(new Color(0x464646));
        g.draw(body);
        g.setColor(new Color(0x343434));
        float split = cy - hh * 0.22f;
        g.draw(new Line2D.Float(cx, cy - hh + 1, cx, split + 9));
        g.draw(new QuadCurve2D.Float(cx - hw * .74f, split, cx, split + 18, cx + hw * .74f, split));
        g.setColor(new Color(0x0D0E11));
        g.fill(new RoundRectangle2D.Float(cx - 9, cy - hh * .80f, 18, 42, 18, 18));
        int wheel = ms[Renderer.MOUSE_WHEEL], logo = ms[Renderer.MOUSE_LOGO];
        lit(g, new RoundRectangle2D.Float(cx - 5.5f, cy - hh * .80f + 4, 11, 34, 11, 11), wheel);
        if (lum(logo) >= 6) for (int e = 3; e >= 1; e--) {
            g.setColor(new Color((logo >> 16) & 255, (logo >> 8) & 255, logo & 255, 30));
            g.fill(new Ellipse2D.Float(cx - 11 - e * 2, cy + hh * .42f - e * 2, 22 + e * 4, 22 + e * 4));
        }
        lit(g, new Ellipse2D.Float(cx - 11, cy + hh * .42f, 22, 22), logo);
        g.dispose();

        BufferedImage out = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int r = 0, gr = 0, b = 0;
            for (int i = 0; i < 4; i++) { int c = big.getRGB(x * 2 + (i & 1), y * 2 + (i >> 1)); r += (c >> 16) & 255; gr += (c >> 8) & 255; b += c & 255; }
            out.setRGB(x, y, (r / 4) << 16 | (gr / 4) << 8 | (b / 4));
        }
        return out;
    }

    // ------------------------------------------------------------------ scenes

    static float ramp(float s, float from, float to) { return Math.max(0, Math.min(1, (s - from) / (to - from))); }

    static void resetCampaign() {
        LightState.resetCombat();
        LightState.mode = LightState.CAMPAIGN;
        LightState.slots = new int[] {3, 1, 1, 1, 1, 1, 1, 0, 0, 0};
        LightState.move = LightState.MOVE_NORMAL;
        LightState.neutrino = LightState.slowMoving = false;
        LightState.sensorCharge = LightState.pulseCharge = LightState.jumpCharge = LightState.abyss = LightState.burnLevel = 0;
        LightState.supplies = 0.8f; LightState.fuel = 0.65f; LightState.fleetCR = 0.9f; LightState.fleetHull = 1f; LightState.supplyDays = 40;
    }
    static void slot(int key, int state) { int[] s = LightState.slots.clone(); s[key - 1] = state; LightState.slots = s; }

    static List<Scene> campaign() {
        List<Scene> l = new ArrayList<>();
        l.add(new Scene("Travelling", "Keys 1-0 match your ability bar. The numpad shows supplies, fuel and readiness.", 2.8f, (s, n, now) -> resetCampaign()));
        l.add(new Scene("Go Dark", "Dim purple wave while you run silent", 2.4f, (s, n, now) -> { resetCampaign(); LightState.move = LightState.MOVE_SILENT; slot(2, 3); slot(1, 1); }));
        l.add(new Scene("Sustained Burn", "The star field speeds up with your fleet", 2.8f, (s, n, now) -> { resetCampaign(); LightState.move = LightState.MOVE_SUSTAINED; LightState.burnLevel = 1; slot(3, 3); }));
        l.add(new Scene("Emergency Burn", "Darker, redder and much faster", 2.1f, (s, n, now) -> { resetCampaign(); LightState.move = LightState.MOVE_EMERGENCY; LightState.burnLevel = 1; slot(4, 2); }));
        l.add(new Scene("Neutrino Detector", "A weaving blue outline with twinkling stars", 3.0f, (s, n, now) -> { resetCampaign(); LightState.neutrino = s < n - .4f; slot(5, 3); }));
        l.add(new Scene("Active Sensor Burst", "Charges up, then a white ring sweeps out", 2.6f, (s, n, now) -> { resetCampaign(); slot(6, 2); fire(s, 1.1f, now, true); }));
        l.add(new Scene("Interdiction Pulse", "The ring closes in, then goes off", 2.8f, (s, n, now) -> { resetCampaign(); slot(7, 2); fire(s, 1.5f, now, false); }));
        l.add(new Scene("Transverse Jump", "Purple tendrils close in until you jump", 2.6f, (s, n, now) -> { resetCampaign(); slot(8, 2); LightState.jumpCharge = s < 1.8f ? Math.max(.01f, s / 1.8f) : 0;
            if (s < .01f) LightState.jumpDoneAt = 0; if (s >= 2.0f && LightState.jumpDoneAt == 0) LightState.jumpDoneAt = now; }));
        l.add(new Scene("Holding S", "Red waves while you move slowly", 2.8f, (s, n, now) -> { resetCampaign(); LightState.slowMoving = s < 1.5f; }));
        l.add(new Scene("Low on supplies and fuel", "Yellow for supplies, red for fuel, on the keyboard and mouse", 3.2f, (s, n, now) -> { resetCampaign(); LightState.supplies = .12f; LightState.supplyDays = 4; LightState.fuel = .15f; }));
        l.add(new Scene("Deep space", "The board goes black, and a button stutters now and then", 3.6f, (s, n, now) -> { resetCampaign(); LightState.abyss = s < n - .5f ? 1 : 0; }));
        return l;
    }
    static void fire(float s, float at, long now, boolean sensor) {
        float c = s < at ? Math.max(.01f, s / at) : 0;
        if (sensor) { LightState.sensorCharge = c; if (s < .01f) LightState.sensorAt = 0; if (s >= at && LightState.sensorAt == 0) LightState.sensorAt = now; }
        else { LightState.pulseCharge = c; if (s < .01f) LightState.pulseAt = 0; if (s >= at && LightState.pulseAt == 0) LightState.pulseAt = now; }
    }

    static void ship(int type, long now) {
        LightState.mode = LightState.COMBAT;
        LightState.hasShip = true;
        LightState.combatAt = now;
        LightState.systemType = type;
    }

    static List<Scene> combat() {
        List<Scene> l = new ArrayList<>();
        int sys = LightState.SYS_CHARGE;
        l.add(new Scene("Battle starts", "F is your ship system. Numpad and mouse sides: ammo and system.", 2.0f, (s, n, now) -> { LightState.resetCombat(); ship(sys, now); LightState.systemReady = true; LightState.ammo = 1; }));
        l.add(new Scene("Shields up", "Blue fills every device from the bottom", 2.4f, (s, n, now) -> { ship(sys, now); LightState.shieldOn = true; LightState.ammo = 1 - .2f * s / n; }));
        l.add(new Scene("Flux building", "Blue heats up to violet, then red-orange", 2.8f, (s, n, now) -> { ship(sys, now); LightState.flux = ramp(s, 0, n - .3f); LightState.ammo = .8f - .35f * s / n; }));
        l.add(new Scene("Overloaded", "Electric crackle that calms down as the ship recovers", 3.4f, (s, n, now) -> { ship(sys, now); LightState.shieldOn = false; LightState.overloaded = s < n - .2f; LightState.overloadTotal = n; LightState.overloadLeft = Math.max(0, n - s); LightState.flux = 1 - .9f * ramp(s, .3f, n); }));
        l.add(new Scene("Venting", "Fast pulsing while flux drains", 1.6f, (s, n, now) -> { ship(sys, now); LightState.overloaded = false; LightState.venting = true; LightState.flux = .5f * (1 - s / n); }));
        l.add(new Scene("Taking hull damage", "Red flash on every hit, and keys start dying", 3.4f, (s, n, now) -> { ship(sys, now); LightState.venting = false; LightState.flux = .05f; LightState.hull = s < .3f ? 1 : s < .9f ? .85f : s < 1.6f ? .65f : s < 2.3f ? .45f : .3f; LightState.ammo = .45f - .3f * s / n; }));
        l.add(new Scene("Low combat readiness", "The outline blinks yellow, then red when critical", 2.8f, (s, n, now) -> { ship(sys, now); LightState.hull = .75f; LightState.cr = s < 1.4f ? .25f : .1f; }));
        l.add(new Scene("Engine flameout", "The bottom corners take turns glowing red", 3.2f, (s, n, now) -> { ship(sys, now); LightState.cr = 1; LightState.hull = .9f; LightState.flamedOut = true; }));
        l.add(new Scene("Flagship destroyed", "A ring of fire, embers, then only Tab and X stay lit", 4.2f, (s, n, now) -> { ship(sys, now); if (!LightState.dead) { LightState.dead = true; LightState.deathAt = now; } }));
        return l;
    }

    static Scene system(String title, String note, int type, int charges, float len, float on, float off) {
        return new Scene(title, note, len, (s, n, now) -> {
            if (s < .01f) LightState.resetCombat();
            ship(type, now);
            boolean was = LightState.systemOn, is = s >= on && s < off;
            LightState.systemOn = is;
            LightState.systemLevel = is ? 1 : 0;
            if (is && !was) LightState.systemAt = now;
            if (!is && was) LightState.systemEndAt = now;
            LightState.systemMaxCharges = charges;
            LightState.systemCharges = charges == 0 ? 0 : s < on ? charges : charges - 1;
            LightState.systemRecharge = s < on ? 1 : is ? 0 : ramp(s, off, n + .8f);
            LightState.systemReady = !is && (s < on || charges > 1);
            LightState.phased = type == LightState.SYS_PHASE && is;
            LightState.ammo = type == LightState.SYS_FEEDER ? 1 - .8f * ramp(s, on, off) : .8f;
        });
    }

    static List<Scene> systems() {
        List<Scene> l = new ArrayList<>();
        l.add(system("Burn Drive, Plasma Jets...", "Hot streaks race across the board", LightState.SYS_CHARGE, 0, 3.2f, .5f, 2.4f));
        l.add(system("Phase Skimmer, Teleporter...", "The light collapses, then bursts back somewhere else", LightState.SYS_TELEPORT, 3, 3.0f, .5f, 1.4f));
        l.add(system("Phase Cloak", "Ghostly violet bands and glints", LightState.SYS_PHASE, 0, 3.6f, .4f, 2.8f));
        l.add(system("Ammo Feeder, Missile Racks...", "Brass belts and muzzle flashes, while the ammo gauge drains", LightState.SYS_FEEDER, 0, 3.2f, .5f, 2.5f));
        l.add(system("Damper Field, modded systems...", "Teal rings roll out from the middle", LightState.SYS_OTHER, 0, 3.2f, .5f, 2.5f));
        return l;
    }

    // ------------------------------------------------------------------ gif

    static void make(File file, String kind, List<Scene> scenes) throws Exception {
        List<int[]> frames = new ArrayList<>();
        Renderer r = new Renderer();
        long now = 36000000L;
        scenes.get(0).script.at(0, scenes.get(0).len, now); // settle before the first frame
        for (int i = 0; i < 8; i++) r.render(now += STEP);
        for (int i = 0; i < scenes.size(); i++) {
            Scene sc = scenes.get(i);
            int n = Math.round(sc.len * 1000 / STEP);
            if (i > 0 && "SHIP SYSTEMS".equals(kind)) r.resetCombat();
            for (int k = 0; k < n; k++) {
                now += STEP;
                sc.script.at(k * STEP / 1000f, sc.len, now);
                BufferedImage img = draw(r.render(now), kind, sc, i, scenes.size(), (k + 1f) / n);
                frames.add(img.getRGB(0, 0, W, H, null, 0, W));
            }
        }
        write(file, frames);
        System.out.println(file + "  " + frames.size() + " frames, " + frames.size() * STEP / 1000 + " s, " + file.length() / 1024 + " KB");
    }

    /** median cut over every frame's colours (15-bit), 255 colours + 1 transparent */
    static int[] palette(List<int[]> frames) {
        final long[] count = new long[32768];
        for (int[] f : frames) for (int c : f) count[(c >> 9 & 0x7C00) | (c >> 6 & 0x3E0) | (c >> 3 & 31)]++;
        List<int[]> boxes = new ArrayList<>();
        int m = 0;
        for (long c : count) if (c > 0) m++;
        int[] all = new int[m];
        m = 0;
        for (int i = 0; i < 32768; i++) if (count[i] > 0) all[m++] = i;
        boxes.add(all);
        while (boxes.size() < 255) {
            int best = -1, axis = 0;
            double score = 0;
            for (int b = 0; b < boxes.size(); b++) {
                int[] box = boxes.get(b);
                if (box.length < 2) continue;
                double w = 0;
                for (int c : box) w += Math.sqrt(count[c]);
                for (int a = 0; a < 3; a++) {
                    int lo = 31, hi = 0;
                    for (int c : box) { int v = c >> (a * 5) & 31; lo = Math.min(lo, v); hi = Math.max(hi, v); }
                    double sc = (hi - lo) * (hi - lo) * Math.sqrt(w);
                    if (sc > score) { score = sc; best = b; axis = a; }
                }
            }
            if (best < 0) break;
            final int sh = axis * 5;
            Integer[] s = Arrays.stream(boxes.get(best)).boxed().toArray(Integer[]::new);
            Arrays.sort(s, Comparator.comparingInt(c -> c >> sh & 31));
            double total = 0, run = 0;
            for (int c : s) total += Math.sqrt(count[c]);
            int cut = 1;
            for (int i = 0; i < s.length - 1; i++) { run += Math.sqrt(count[s[i]]); cut = i + 1; if (run >= total / 2) break; }
            int[] a = new int[cut], b = new int[s.length - cut];
            for (int i = 0; i < s.length; i++) if (i < cut) a[i] = s[i]; else b[i - cut] = s[i];
            boxes.set(best, a);
            boxes.add(b);
        }
        int[] pal = new int[256];
        for (int b = 0; b < boxes.size(); b++) {
            double w = 0, x = 0, y = 0, z = 0;
            for (int c : boxes.get(b)) { double k = count[c]; w += k; x += k * (c >> 10 & 31); y += k * (c >> 5 & 31); z += k * (c & 31); }
            pal[b] = to8(x / w) << 16 | to8(y / w) << 8 | to8(z / w);
        }
        return pal;
    }
    static int to8(double v) { return (int) Math.round(v * 255 / 31); }

    static void write(File file, List<int[]> frames) throws Exception {
        int[] pal = palette(frames);
        pal[nearest(pal, 0x18, 0x18, 0x1E)] = 0x18181E; // keep the mouse shell a neutral grey
        byte[] r = new byte[256], g = new byte[256], b = new byte[256];
        for (int i = 0; i < 256; i++) { r[i] = (byte) (pal[i] >> 16); g[i] = (byte) (pal[i] >> 8); b[i] = (byte) pal[i]; }
        IndexColorModel cm = new IndexColorModel(8, 256, r, g, b, 255);
        int[] near = new int[32768];
        Arrays.fill(near, -1);
        ImageWriter w = ImageIO.getImageWritersByFormatName("gif").next();
        file.delete();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(file)) {
            w.setOutput(out);
            w.prepareWriteSequence(null);
            int[] last = null;
            for (int n = 0; n < frames.size(); n++) {
                int[] f = frames.get(n), idx = new int[f.length];
                int x0 = W, y0 = H, x1 = -1, y1 = -1;
                for (int i = 0; i < f.length; i++) {
                    int c = f[i], k = (c >> 9 & 0x7C00) | (c >> 6 & 0x3E0) | (c >> 3 & 31);
                    if (near[k] < 0) near[k] = nearest(pal, to8(k >> 10 & 31), to8(k >> 5 & 31), to8(k & 31));
                    idx[i] = near[k];
                    if (last == null || idx[i] != last[i]) { x0 = Math.min(x0, i % W); x1 = Math.max(x1, i % W); y0 = Math.min(y0, i / W); y1 = Math.max(y1, i / W); }
                }
                if (x1 < 0) { x0 = y0 = x1 = y1 = 0; }
                BufferedImage img = new BufferedImage(x1 - x0 + 1, y1 - y0 + 1, BufferedImage.TYPE_BYTE_INDEXED, cm);
                WritableRaster ra = img.getRaster();
                for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) { // unchanged pixels stay transparent: much smaller
                    int i = y * W + x;
                    ra.setSample(x - x0, y - y0, 0, last != null && idx[i] == last[i] ? 255 : idx[i]);
                }
                last = idx;
                IIOMetadata meta = w.getDefaultImageMetadata(new ImageTypeSpecifier(img), null);
                String fmt = meta.getNativeMetadataFormatName();
                IIOMetadataNode root = (IIOMetadataNode) meta.getAsTree(fmt);
                node(root, "ImageDescriptor", "imageLeftPosition", "" + x0, "imageTopPosition", "" + y0);
                node(root, "GraphicControlExtension", "disposalMethod", "doNotDispose", "userInputFlag", "FALSE", "transparentColorFlag", "TRUE", "transparentColorIndex", "255", "delayTime", "" + STEP / 10);
                if (n == 0) {
                    IIOMetadataNode app = new IIOMetadataNode("ApplicationExtension");
                    app.setAttribute("applicationID", "NETSCAPE");
                    app.setAttribute("authenticationCode", "2.0");
                    app.setUserObject(new byte[] {1, 0, 0});
                    node(root, "ApplicationExtensions").appendChild(app);
                }
                meta.setFromTree(fmt, root);
                w.writeToSequence(new IIOImage(img, null, meta), null);
            }
            w.endWriteSequence();
        }
    }
    static IIOMetadataNode node(IIOMetadataNode root, String name, String... kv) {
        IIOMetadataNode n = null;
        for (int i = 0; i < root.getLength(); i++) if (root.item(i).getNodeName().equals(name)) n = (IIOMetadataNode) root.item(i);
        if (n == null) { n = new IIOMetadataNode(name); root.appendChild(n); }
        for (int i = 0; i < kv.length; i += 2) n.setAttribute(kv[i], kv[i + 1]);
        return n;
    }
    static int nearest(int[] pal, int r, int g, int b) {
        int best = 0; long bd = Long.MAX_VALUE;
        for (int i = 0; i < 255; i++) {
            int dr = (pal[i] >> 16 & 255) - r, dg = (pal[i] >> 8 & 255) - g, db = (pal[i] & 255) - b;
            long d = 3L * dr * dr + 6L * dg * dg + 2L * db * db;
            if (d < bd) { bd = d; best = i; }
        }
        return best;
    }

    public static void main(String[] a) throws Exception {
        File out = new File(a[0]);
        if (a.length > 1) { sheet(out, a[1]); return; }
        make(new File(out, "campaign.gif"), "CAMPAIGN", campaign());
        make(new File(out, "combat.gif"), "COMBAT", combat());
        make(new File(out, "systems.gif"), "SHIP SYSTEMS", systems());
    }

    /** a contact sheet of a finished gif, read back frame by frame the way a browser composites it */
    static void sheet(File gif, String png) throws Exception {
        ImageReader rd = ImageIO.getImageReadersByFormatName("gif").next();
        rd.setInput(ImageIO.createImageInputStream(gif));
        int n = rd.getNumImages(true), cells = 24, cols = 3;
        BufferedImage canvas = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        BufferedImage s = new BufferedImage(W * cols * 4 / 5, H * (cells / cols) * 4 / 5, BufferedImage.TYPE_INT_RGB);
        Graphics2D sg = s.createGraphics();
        sg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        int c = 0;
        for (int i = 0; i < n; i++) {
            IIOMetadataNode t = (IIOMetadataNode) rd.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0");
            IIOMetadataNode d = (IIOMetadataNode) t.getElementsByTagName("ImageDescriptor").item(0);
            canvas.createGraphics().drawImage(rd.read(i), Integer.parseInt(d.getAttribute("imageLeftPosition")), Integer.parseInt(d.getAttribute("imageTopPosition")), null);
            if (c < cells && i >= (c + .7f) * n / cells) { sg.drawImage(canvas, c % cols * W * 4 / 5, c / cols * H * 4 / 5, W * 4 / 5, H * 4 / 5, null); c++; }
        }
        ImageIO.write(s, "png", new File(png));
    }
}
