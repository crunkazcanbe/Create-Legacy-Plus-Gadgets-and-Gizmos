package com.pride.gizmos.client;

import com.pride.gizmos.Base;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;

import java.util.List;

/** flight HUD for pilots (artificial horizon, heading tape, speed / altitude, thrust + fuel) and the goggles panel */
final class Hud {
    private Hud() { }

    static final int GREEN = 0xFF5BFF7A, DIM = 0x905BFF7A, AMBER = 0xFFFFB43A;

    /** v = alt, speed, vs, heading, pitch, roll, thrust %, fuel %, alt hold, alt target, computer on, auto */
    static void flight(FontRenderer fr, ScaledResolution sr, float[] v) {
        int W = sr.getScaledWidth(), H = sr.getScaledHeight();
        int cx = W / 2, cy = H / 2;
        // ---- artificial horizon (pitch ladder + roll) around the crosshair
        GlStateManager.pushMatrix();
        GlStateManager.translate(cx, cy, 0);
        GlStateManager.rotate(-v[5], 0, 0, 1);
        float pp = v[4] * 2.5f;
        for (int deg = -30; deg <= 30; deg += 10) {
            int y = (int) (pp + deg * 2.5f);
            if (Math.abs(y) > 70) continue;
            int w = deg == 0 ? 60 : 22;
            Gui.drawRect(-w - 14, y, -14, y + 1, deg == 0 ? GREEN : DIM);
            Gui.drawRect(14, y, w + 14, y + 1, deg == 0 ? GREEN : DIM);
            if (deg != 0) fr.drawString(Integer.toString(-deg), w + 17, y - 4, DIM);
        }
        GlStateManager.popMatrix();
        Gui.drawRect(cx - 8, cy, cx - 3, cy + 1, AMBER);
        Gui.drawRect(cx + 3, cy, cx + 8, cy + 1, AMBER);
        // ---- heading tape
        int ty = 14;
        Gui.drawRect(cx - 90, ty - 2, cx + 90, ty + 11, 0x60000000);
        for (int d = -60; d <= 60; d += 5) {
            float hd = ((Math.round(v[3] / 5f) * 5 + d) % 360 + 360) % 360;
            int x = (int) (cx + (hd - v[3] + (hd - v[3] > 180 ? -360 : hd - v[3] < -180 ? 360 : 0)) * 1.4f);
            if (x < cx - 88 || x > cx + 88) continue;
            boolean major = hd % 15 == 0;
            Gui.drawRect(x, ty + (major ? 0 : 4), x + 1, ty + 9, DIM);
            if (hd % 45 == 0) {
                String n = new String[]{"S", "SW", "W", "NW", "N", "NE", "E", "SE"}[(int) (hd / 45) % 8];
                fr.drawString(n, x - fr.getStringWidth(n) / 2, ty + 12, GREEN);
            }
        }
        String hdg = String.format("%03.0f", v[3]);
        Gui.drawRect(cx - 12, ty - 3, cx + 12, ty + 10, 0xC0000000);
        fr.drawString(hdg, cx - fr.getStringWidth(hdg) / 2, ty, AMBER);
        // ---- speed (left) / altitude (right) boxes
        box(fr, cx - 130, cy + 52, String.format("%.0f km/h", v[1] * 3.6f), I18n.format("gizmos.hud.speed"));
        box(fr, cx + 82, cy + 52, String.format("%.1f m", v[0]), I18n.format("gizmos.hud.alt"));
        fr.drawString(String.format("%+.1f m/s", v[2]), cx + 84, cy + 68, v[2] < -3 ? AMBER : DIM);
        if (v[8] > 0.5f) fr.drawString(I18n.format("gizmos.hud.alt_hold", Math.round(v[9])), cx + 84, cy + 78, AMBER);
        // ---- bottom-left: thrust + fuel bars, computer state
        int bx = 8, by = H - 60;
        bar(fr, bx, by, I18n.format("gizmos.hud.thrust"), v[6] / 100f, GREEN);
        if (v[7] >= 0) bar(fr, bx, by + 14, I18n.format("gizmos.hud.fuel"), v[7] / 100f, v[7] < 15 ? AMBER : GREEN);
        String st = (v[10] > 0.5f ? I18n.format("gizmos.hud.fc_on") : I18n.format("gizmos.hud.fc_off")) + (v[11] > 0.5f ? "  " + I18n.format("gizmos.hud.auto") : "");
        fr.drawStringWithShadow(st, bx, by + 30, v[10] > 0.5f ? GREEN : DIM);
        GlStateManager.color(1, 1, 1, 1);
    }

    static void box(FontRenderer fr, int x, int y, String value, String label) {
        Gui.drawRect(x, y - 2, x + 48, y + 11, 0xA0000000);
        Gui.drawRect(x, y - 2, x + 48, y - 1, GREEN);
        fr.drawString(value, x + 24 - fr.getStringWidth(value) / 2, y + 1, GREEN);
        fr.drawString(label, x + 24 - fr.getStringWidth(label) / 2, y - 11, DIM);
    }

    static void bar(FontRenderer fr, int x, int y, String label, float f, int color) {
        fr.drawStringWithShadow(label, x, y, color);
        Gui.drawRect(x + 40, y + 1, x + 140, y + 8, 0x80000000);
        Gui.drawRect(x + 40, y + 1, x + 40 + (int) (100 * Math.max(0, Math.min(1, f))), y + 8, color);
    }

    /** Smart Goggles: what you look at, as a Create-style tooltip panel */
    static void goggles(FontRenderer fr, ScaledResolution sr, String title, List<Base.Line> lines) {
        int w = fr.getStringWidth(title);
        for (Base.Line l : lines) w = Math.max(w, fr.getStringWidth(GClient.label(l.label) + ": " + l.value));
        w += 10;
        int x = sr.getScaledWidth() / 2 + 14, y = sr.getScaledHeight() / 2 - 10;
        int h = 14 + lines.size() * 12;
        Gui.drawRect(x - 3, y - 3, x + w, y + h, 0xE0100818);
        Gui.drawRect(x - 3, y - 3, x + w, y - 2, 0xFF7A5AC8);
        Gui.drawRect(x - 3, y + h - 1, x + w, y + h, 0xFF4A3A88);
        fr.drawStringWithShadow(title, x, y, 0xFFF0C060);
        for (int i = 0; i < lines.size(); i++) {
            Base.Line l = lines.get(i);
            int ly = y + 13 + i * 12;
            fr.drawStringWithShadow("§7" + GClient.label(l.label) + ": §f" + l.value, x, ly, 0xFFFFFF);
            if (l.bar >= 0) {
                Gui.drawRect(x, ly + 9, x + w - 8, ly + 10, 0x60FFFFFF);
                Gui.drawRect(x, ly + 9, x + (int) ((w - 8) * Math.min(1, l.bar)), ly + 10, 0xFF6BD0FF);
            }
        }
        GlStateManager.color(1, 1, 1, 1);
    }
}
