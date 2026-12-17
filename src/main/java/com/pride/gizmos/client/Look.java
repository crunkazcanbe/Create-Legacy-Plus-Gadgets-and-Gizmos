package com.pride.gizmos.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;

/**
 * The look of our screens, drawn in code (no texture files): two families matched to the G&G screens by eye -
 * the dark "computer" UI of the Advanced Contraption Controller (slate panels, tinted node headers, green sliders, grey
 * toggles, orange accents) and the warm Create-style block panels (red-brown body, grey frame, cream title banner, brass
 * buttons, dark value wells). Colours picked by us from screenshots; nothing is copied from the original's files.
 */
final class Look {
    private Look() { }

    // ---------------------------------------------------------------- computer UI
    static final int BG = 0xFF0D1114, DOT = 0xFF1F272C, PANEL = 0xFF161C20, PANEL_LINE = 0xFF2A343B, BAR = 0xFF1A2025,
            NODE = 0xFF1F272D, NODE_EDGE = 0xFF3A464E, NODE_SEL = 0xFFE09A3A, FIELD = 0xFF141A1E, FIELD_EDGE = 0xFF3B4750,
            TEXT = 0xFFE6E9EC, DIM = 0xFF9AA4AB, ORANGE = 0xFFE59A3B, ORANGE_DARK = 0xFF8A5A22, GREEN = 0xFF5AD28F, TRACK = 0xFF2C373E,
            RED = 0xFFE25A68, PURPLE = 0xFF9A8CF0, PINK = 0xFFE69AD0, CYAN = 0xFF5BC8D8, BLUE = 0xFF4A90E0;

    /** a box with its corner pixels cut (the soft pixel-rounded look), filled + 1 px edge */
    static void round(int x0, int y0, int x1, int y1, int fill, int edge) {
        Gui.drawRect(x0 + 1, y0, x1 - 1, y0 + 1, edge);
        Gui.drawRect(x0 + 1, y1 - 1, x1 - 1, y1, edge);
        Gui.drawRect(x0, y0 + 1, x0 + 1, y1 - 1, edge);
        Gui.drawRect(x1 - 1, y0 + 1, x1, y1 - 1, edge);
        Gui.drawRect(x0 + 1, y0 + 1, x1 - 1, y1 - 1, fill);
    }

    /** computer button: dark pill, orange when primary / pressed */
    static void button(FontRenderer fr, int x0, int y0, int x1, int y1, String s, boolean primary, boolean hover) {
        int fill = primary ? (hover ? 0xFFF0AC50 : ORANGE) : (hover ? 0xFF2E3940 : 0xFF222A30);
        round(x0, y0, x1, y1, fill, primary ? 0xFFF5C27A : 0xFF46535C);
        fr.drawString(s, (x0 + x1) / 2 - fr.getStringWidth(s) / 2, (y0 + y1) / 2 - 4, primary ? 0xFF2A1A08 : TEXT);
    }

    /** slider well: label left (optional), green track + thumb, value right */
    static void slider(FontRenderer fr, int x0, int y0, int x1, int y1, double frac, String value, int color) {
        round(x0, y0, x1, y1, FIELD, FIELD_EDGE);
        int vw = fr.getStringWidth(value);
        int t0 = x0 + 4, t1 = Math.max(t0 + 8, x1 - vw - 10);
        int ty = (y0 + y1) / 2;
        Gui.drawRect(t0, ty - 1, t1, ty + 1, TRACK);
        int tx = t0 + (int) Math.round((t1 - t0) * Math.max(0, Math.min(1, frac)));
        Gui.drawRect(t0, ty - 1, tx, ty + 1, color);
        Gui.drawRect(t0, y0 + 2, t0 + 2, y1 - 2, color);                 // the start notch
        Gui.drawRect(tx - 2, ty - 3, tx + 2, ty + 3, color);              // thumb
        fr.drawString(value, x1 - vw - 4, (y0 + y1) / 2 - 4, TEXT);
    }

    /** on/off switch well: grey knob left (off) or right (on) */
    static void toggle(int x0, int y0, int x1, int y1, boolean on) {
        round(x0, y0, x1, y1, FIELD, FIELD_EDGE);
        int kw = 8;
        int kx = on ? x1 - kw - 3 : x0 + 3;
        Gui.drawRect(kx, y0 + 3, kx + kw, y1 - 3, on ? 0xFFB8C4CC : 0xFF6A767E);
        if (on) Gui.drawRect(x0 + 3, y0 + 3, kx - 2, y1 - 3, 0x3A5AD28F);
    }

    /** dropdown well: value right, "v" at the end */
    static void dropdown(FontRenderer fr, int x0, int y0, int x1, int y1, String label, String value) {
        round(x0, y0, x1, y1, FIELD, FIELD_EDGE);
        if (label != null) fr.drawString(label, x0 + 4, (y0 + y1) / 2 - 4, TEXT);
        String v = fr.trimStringToWidth(value, x1 - x0 - 24 - (label == null ? 0 : fr.getStringWidth(label)));
        fr.drawString(v, x1 - 14 - fr.getStringWidth(v), (y0 + y1) / 2 - 4, TEXT);
        Gui.drawRect(x1 - 11, y0 + 2, x1 - 10, y1 - 2, FIELD_EDGE);
        fr.drawString("v", x1 - 8, (y0 + y1) / 2 - 5, TEXT);
    }

    /** a round port dot with a darker rim (pixel circle) */
    static void port(int cx, int cy, int color) {
        int rim = darker(color, 0.55f);
        Gui.drawRect(cx - 2, cy - 4, cx + 2, cy + 4, rim);
        Gui.drawRect(cx - 4, cy - 2, cx + 4, cy + 2, rim);
        Gui.drawRect(cx - 3, cy - 3, cx + 3, cy + 3, rim);
        Gui.drawRect(cx - 2, cy - 3, cx + 2, cy + 3, color);
        Gui.drawRect(cx - 3, cy - 2, cx + 3, cy + 2, color);
    }

    static int darker(int c, float f) {
        int r = (int) ((c >> 16 & 255) * f), g = (int) ((c >> 8 & 255) * f), b = (int) ((c & 255) * f);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** wire as G&G draws it: horizontal out, vertical at the middle, horizontal in (square corners), 2 px */
    static void wire(double x0, double y0, double x1, double y1, int color, float width) {
        double mx = x0 + Math.max(12, (x1 - x0) / 2);
        if (x1 < x0 + 24) mx = x0 + 12;
        GlStateManager.disableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.glLineWidth(width);
        BufferBuilder b = Tessellator.getInstance().getBuffer();
        float r = (color >> 16 & 255) / 255f, g = (color >> 8 & 255) / 255f, bl = (color & 255) / 255f;
        b.begin(GL11.GL_LINE_STRIP, DefaultVertexFormats.POSITION_COLOR);
        if (x1 >= x0 + 24) {
            b.pos(x0, y0, 0).color(r, g, bl, 1f).endVertex();
            b.pos(mx, y0, 0).color(r, g, bl, 1f).endVertex();
            b.pos(mx, y1, 0).color(r, g, bl, 1f).endVertex();
            b.pos(x1, y1, 0).color(r, g, bl, 1f).endVertex();
        } else {                                         // going back: out, down / up round the node, in
            double my = (y0 + y1) / 2;
            b.pos(x0, y0, 0).color(r, g, bl, 1f).endVertex();
            b.pos(x0 + 12, y0, 0).color(r, g, bl, 1f).endVertex();
            b.pos(x0 + 12, my, 0).color(r, g, bl, 1f).endVertex();
            b.pos(x1 - 12, my, 0).color(r, g, bl, 1f).endVertex();
            b.pos(x1 - 12, y1, 0).color(r, g, bl, 1f).endVertex();
            b.pos(x1, y1, 0).color(r, g, bl, 1f).endVertex();
        }
        Tessellator.getInstance().draw();
        GlStateManager.enableTexture2D();
    }

    // ---------------------------------------------------------------- Create-style block panels
    static final int BROWN = 0xFF8C5444, BROWN_DARK = 0xFF6E3F33, FRAME = 0xFF8E979A, FRAME_DARK = 0xFF5D6669, CREAM = 0xFFEADBC3,
            BRASS = 0xFFD9A24E, BRASS_LIGHT = 0xFFF2C878, BRASS_DARK = 0xFF8E6127, WELL = 0xFF2A1C18, WELL_TEXT = 0xFFDCE8F5, LABEL = 0xFFE8D2BE, DIM_CREAM = 0xFFC8B29E;

    /** grey frame, red-brown body with a faint weave, cream title banner across the top */
    static void blockPanel(FontRenderer fr, int x0, int y0, int x1, int y1, String title) {
        Gui.drawRect(x0 - 3, y0 - 3, x1 + 3, y1 + 3, FRAME_DARK);
        Gui.drawRect(x0 - 2, y0 - 2, x1 + 2, y1 + 2, FRAME);
        Gui.drawRect(x0, y0, x1, y1, BROWN);
        for (int y = y0 + 1; y < y1; y += 3) Gui.drawRect(x0, y, x1, y + 1, 0x10000000);     // our own subtle weave lines
        // banner
        int bx0 = x0 - 6, bx1 = x1 + 6, by0 = y0 - 10, by1 = y0 + 4;
        Gui.drawRect(bx0, by0, bx1, by1, CREAM);
        Gui.drawRect(bx0, by1, bx1, by1 + 1, 0xFFB8A58A);
        Gui.drawRect(bx0 - 2, by0 + 2, bx0, by1 - 2, 0xFFCDBB9D);
        Gui.drawRect(bx1, by0 + 2, bx1 + 2, by1 - 2, 0xFFCDBB9D);
        fr.drawString(title, (x0 + x1) / 2 - fr.getStringWidth(title) / 2, by0 + 3, 0xFF3A2A20);
    }

    /** a brass rule across the panel */
    static void rule(int x0, int x1, int y) {
        Gui.drawRect(x0, y, x1, y + 1, BRASS);
        Gui.drawRect(x0, y + 1, x1, y + 2, BRASS_DARK);
    }

    /** brass button (Create's wooden/brass buttons, redrawn) */
    static void brass(FontRenderer fr, int x0, int y0, int x1, int y1, String s, boolean hover) {
        Gui.drawRect(x0, y0, x1, y1, BRASS_DARK);
        Gui.drawRect(x0 + 1, y0 + 1, x1 - 1, y1 - 1, hover ? BRASS_LIGHT : BRASS);
        Gui.drawRect(x0 + 1, y0 + 1, x1 - 1, y0 + 2, 0x60FFFFFF);
        Gui.drawRect(x0 + 2, y1 - 2, x1 - 2, y1 - 1, 0x40000000);
        fr.drawString(s, (x0 + x1) / 2 - fr.getStringWidth(s) / 2, (y0 + y1) / 2 - 4, 0xFF3A2410);
    }

    /** dark value well with centred light text */
    static void well(FontRenderer fr, int x0, int y0, int x1, int y1, String s) {
        Gui.drawRect(x0, y0, x1, y1, WELL);
        Gui.drawRect(x0, y0, x1, y0 + 1, 0xFF140C0A);
        String v = fr.trimStringToWidth(s, x1 - x0 - 4);
        fr.drawString(v, (x0 + x1) / 2 - fr.getStringWidth(v) / 2, (y0 + y1) / 2 - 4, WELL_TEXT);
    }

    static FontRenderer font() { return Minecraft.getMinecraft().fontRenderer; }
}
