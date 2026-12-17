package com.pride.gizmos.client;

import com.pride.gizmos.Cfg;
import com.pride.gizmos.FlightControl;
import com.pride.gizmos.Gizmos;
import com.pride.gizmos.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.I18n;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Flight Control screens, drawn after the two GUI families seen in FC (our own drawing, no textures of theirs):
 * (a) compact brass controller panels (orange title tab, dark-brown inset, P/D spinners, red/blue default square,
 * preset wrench, green confirm tick) and (b) flat light-grey config screens (dark title bar, full-width slider / toggle
 * buttons, Apply / Cancel). Plus the computer, proxy, navigation, trail colour picker and calculator screens.
 */
public final class FcScreens {
    private FcScreens() { }

    static final Minecraft MC = Minecraft.getMinecraft();
    // flat family
    static final int F_BG = 0xFFC6C6C6, F_EDGE = 0xFF555555, F_TITLE = 0xFF373737, F_BTN = 0xFF5A5A5A, F_BTN_HI = 0xFF7A7A7A, F_BTN_EDGE = 0xFF2A2A2A,
            F_FILL = 0xFF8FA7C8, F_TEXT = 0xFFFFFFFF, F_DARK = 0xFF3F3F3F;
    // brass family
    static final int B_TAB = 0xFFE3962E, B_TAB_DARK = 0xFF9A5A14, B_BODY = 0xFF8A6A40, B_INSET = 0xFF3B2A1E, B_INSET_EDGE = 0xFF1E140E, B_TEXT = 0xFFF3E2C4;

    public static void open(BlockPos pos) {
        TileEntity te = MC.world.getTileEntity(pos);
        GuiScreen s;
        if (te instanceof FlightControl.CtlTE) s = new BrassScreen(pos);
        else if (te instanceof FlightControl.FccTE) s = new FccScreen(pos);
        else if (te instanceof FlightControl.ProxyTE) s = new ProxyScreen(pos);
        else if (te instanceof FlightControl.NavTermTE) s = new NavTermScreen(pos);
        else if (te instanceof FlightControl.TrailTE) s = new TrailScreen(pos);
        else s = new FlatScreen(pos);
        MC.displayGuiScreen(s);
    }

    static String tr(String k, Object... a) { return I18n.format("gizmos.fc." + k, a); }

    static void click() { MC.getSoundHandler().playSound(PositionedSoundRecord.getMasterRecord(SoundEvents.UI_BUTTON_CLICK, 1.0F)); }

    static boolean in(int mx, int my, int x0, int y0, int x1, int y1) { return mx >= x0 && mx < x1 && my >= y0 && my < y1; }

    static void send(BlockPos pos, String key, String v) { Gizmos.NET.sendToServer(new Net.CfgSet(pos, key, v)); }

    /** display divisors for settings stored as integers (P 50 = 5.0) */
    static float div(TileEntity te, String key) {
        if (te instanceof FlightControl.TrailTE) return key.equals("thick") ? 10 : 1;
        if (te instanceof FlightControl.SvtTE) return key.equals("length") || key.equals("volume") ? 100 : 1;
        switch (key) {
            case "p": case "d": case "xmax": case "ymax": case "zmax": case "lower": case "upper": case "delay": case "height": case "scale": case "size": case "ground": case "brake":
                return 10;
            case "offset": return 100;
            default: return 1;
        }
    }

    static String unit(TileEntity te, String key) {
        switch (key) {
            case "deflect": case "idleyaw": case "idlepitch": case "maxbank": case "fullbank": return "°";
            case "nspeed": return " deg/s";
            case "maxthrust": return " kN";
            case "length": return te instanceof FlightControl.SvtTE ? "x" : "";
            case "size": return "x";
            case "xhair": return " blocks";
            case "boomspeed": case "max": case "minspeed": return " m/s";
            default: return "";
        }
    }

    static String value(TileEntity te, Cfg c, Cfg.Opt o) {
        switch (o.kind) {
            case BOOL: return c.on(o.key) ? tr("on") : tr("off");
            case ENUM: return tr("cfg." + o.key + "." + o.names[c.get(o.key)]);
            case TEXT: return c.text(o.key).isEmpty() ? "-" : c.text(o.key);
            default:
                float d = div(te, o.key);
                String v = d == 1 ? Integer.toString(c.get(o.key)) : d == 10 ? String.format("%.1f", c.get(o.key) / 10f) : String.format("%.2f", c.get(o.key) / 100f);
                return v + unit(te, o.key);
        }
    }

    static String label(String key) { return tr("cfg." + key); }

    // ================================================================== (b) flat config screen with Apply / Cancel
    static class FlatScreen extends GuiScreen {
        final BlockPos pos;
        Cfg local;
        int left, top, w = 210, h;
        final List<Cfg.Opt> rows = new ArrayList<>();
        final Map<Cfg.Opt, GuiTextField> texts = new HashMap<>();
        Cfg.Opt dragging;

        FlatScreen(BlockPos pos) { this.pos = pos; }

        TileEntity te() { return MC.world.getTileEntity(this.pos); }

        Cfg real() { TileEntity te = this.te(); return te instanceof Cfg.Holder ? ((Cfg.Holder) te).cfg() : null; }

        /** settings shown (in FC's order); hidden keys stay as they are */
        List<String> keys() {
            TileEntity te = this.te();
            if (te instanceof FlightControl.SvtTE) {
                boolean small = ((FlightControl.SvtTE) te).small();
                List<String> l = new ArrayList<>(java.util.Arrays.asList("default", "flame"));
                if (small) { l.add("idleyaw"); l.add("idlepitch"); } else l.add("deflect");
                l.addAll(java.util.Arrays.asList("nspeed", "length", "volume", "maxthrust", "svmode"));
                return l;
            }
            if (te instanceof FlightControl.HudProjTE) return java.util.Arrays.asList("height", "offset", "size", "nose");
            if (te instanceof FlightControl.AttDisplayTE) return java.util.Arrays.asList("height", "scale", "ground", "plane", "axes");
            if (te instanceof FlightControl.SailTE) return java.util.Arrays.asList("default");
            if (te instanceof FlightControl.HookTE) return java.util.Arrays.asList("default", "brake");
            if (te instanceof FlightControl.CreativeFccTE) return java.util.Arrays.asList("att", "alt", "altset", "vel", "ang", "gravity", "default");
            List<String> l = new ArrayList<>();
            for (Cfg.Opt o : this.real().schema) l.add(o.key);
            return l;
        }

        static final int ROW = 17;

        int extra() { return this.te() instanceof FlightControl.SvtTE ? 2 * ROW : this.te() instanceof FlightControl.CreativeFccTE ? 54 : 0; }

        @Override
        public void initGui() {
            Cfg r = this.real();
            if (r == null) { this.mc.displayGuiScreen(null); return; }
            if (this.local == null) { this.local = new Cfg(r.schema); this.local.read(r.write()); }
            this.rows.clear();
            this.texts.clear();
            for (String k : this.keys()) { Cfg.Opt o = r.opt(k); if (o != null) this.rows.add(o); }
            this.h = 22 + this.extra() + this.rows.size() * ROW + 24;
            this.left = (this.width - this.w) / 2;
            this.top = Math.max(2, (this.height - this.h) / 2);
            int y = this.top + 22 + this.extra();
            for (Cfg.Opt o : this.rows) {
                if (o.kind == Cfg.Kind.TEXT) {
                    GuiTextField f = new GuiTextField(0, this.fontRenderer, this.left + 100, y + 3, this.w - 110, 10);
                    f.setText(this.local.text(o.key));
                    f.setMaxStringLength(16);
                    this.texts.put(o, f);
                }
                y += ROW;
            }
        }

        @Override
        public boolean doesGuiPauseGame() { return false; }

        void frame(String title) {
            Gui.drawRect(this.left - 1, this.top - 1, this.left + this.w + 1, this.top + this.h + 1, F_EDGE);
            Gui.drawRect(this.left, this.top, this.left + this.w, this.top + this.h, F_BG);
            Gui.drawRect(this.left, this.top, this.left + this.w, this.top + 16, F_TITLE);
            this.fontRenderer.drawString(title, this.left + 6, this.top + 4, F_TEXT);
        }

        static void button(FontRenderer fr, int x0, int y0, int x1, int y1, String s, boolean hover) {
            Gui.drawRect(x0, y0, x1, y1, F_BTN_EDGE);
            Gui.drawRect(x0 + 1, y0 + 1, x1 - 1, y1 - 1, hover ? F_BTN_HI : F_BTN);
            Gui.drawRect(x0 + 1, y0 + 1, x1 - 1, y0 + 2, 0x30FFFFFF);
            String t = fr.trimStringToWidth(s, x1 - x0 - 6);
            fr.drawStringWithShadow(t, (x0 + x1) / 2f - fr.getStringWidth(t) / 2f, (y0 + y1) / 2f - 4, F_TEXT);
        }

        static void slider(FontRenderer fr, int x0, int y0, int x1, int y1, float frac, String s, boolean hover) {
            Gui.drawRect(x0, y0, x1, y1, F_BTN_EDGE);
            Gui.drawRect(x0 + 1, y0 + 1, x1 - 1, y1 - 1, F_DARK);
            // value as a fill under the text + a thin handle on the bottom edge: the label always stays readable
            int kx = x0 + 1 + (int) ((x1 - x0 - 4) * Math.max(0, Math.min(1, frac)));
            Gui.drawRect(x0 + 1, y0 + 1, kx, y1 - 1, hover ? 0xFF4C6A94 : 0xFF3C5878);
            Gui.drawRect(kx - 1, y1 - 4, kx + 2, y1 - 1, hover ? 0xFFF0F0F0 : 0xFFC8C8C8);
            fr.drawStringWithShadow(s, (x0 + x1) / 2f - fr.getStringWidth(s) / 2f, (y0 + y1) / 2f - 4, F_TEXT);
        }

        void drawExtra(int mx, int my) {
            TileEntity te = this.te();
            int x0 = this.left + 6, x1 = this.left + this.w - 6, y = this.top + 22;
            if (te instanceof FlightControl.SvtTE) {
                FlightControl.SvtTE s = (FlightControl.SvtTE) te;
                int c = s.dye >= 0 ? s.dye : s.electric() ? 0x5AA8FF : 0xFFB040;
                Gui.drawRect(x0, y, x0 + 18, y + 15, 0xFF000000 | c);
                button(this.fontRenderer, x0 + 22, y, x1, y + 15, tr("reset_flame"), in(mx, my, x0 + 22, y, x1, y + 15));
                y += ROW;
                button(this.fontRenderer, x0, y, x1, y + 15, tr("supply_panel") + (s.electric() ? "  (FE)" : "  (" + s.burner.tank.getFluidAmount() + " mB)"), in(mx, my, x0, y, x1, y + 15));
            } else if (te instanceof FlightControl.CreativeFccTE) {
                NBTTagCompound l = ((FlightControl.CreativeFccTE) te).live;
                this.fontRenderer.drawString(tr("controller_summary"), x0, y, 0xFF2040A0);
                String[] n = {"att", "alt", "vel", "ang"};
                for (int i = 0; i < 4; i++) {
                    boolean on = this.real().get(n[i]) > 0;
                    this.fontRenderer.drawString(label(n[i]) + ": " + (on && l.getBoolean("S") ? "§2Active" : "§cInactive"), x0 + (i % 2) * 100, y + 11 + (i / 2) * 10, 0xFF202020);
                }
                double[] t = arr(l, "T");
                this.fontRenderer.drawString(String.format("Total Force: (%.0f, %.0f, %.0f) N", t[0], t[1], t[2]), x0, y + 33, 0xFF2040A0);
                this.fontRenderer.drawString(String.format("Total Torque: (%.0f, %.0f, %.0f) N·m", t[3], t[4], t[5]), x0, y + 43, 0xFF2040A0);
            }
        }

        @Override
        public void drawScreen(int mx, int my, float pt) {
            this.drawDefaultBackground();
            TileEntity te = this.te();
            if (te == null || this.local == null) return;
            if (this.dragging != null && Mouse.isButtonDown(0)) this.drag(mx);
            else this.dragging = null;
            this.frame(te.getBlockType().getLocalizedName());
            this.drawExtra(mx, my);
            int x0 = this.left + 6, x1 = this.left + this.w - 6, y = this.top + 22 + this.extra();
            for (Cfg.Opt o : this.rows) {
                boolean hov = in(mx, my, x0, y, x1, y + 15);
                String s = label(o.key) + ": " + value(te, this.local, o);
                if (o.kind == Cfg.Kind.INT) slider(this.fontRenderer, x0, y, x1, y + 15, (this.local.get(o.key) - o.min) / (float) Math.max(1, o.max - o.min), s, hov);
                else if (o.kind == Cfg.Kind.TEXT) {
                    this.fontRenderer.drawString(label(o.key), x0, y + 5, F_DARK);
                    Gui.drawRect(this.left + 98, y + 2, x1, y + 16, 0xFF000000);
                    this.texts.get(o).drawTextBox();
                } else button(this.fontRenderer, x0, y, x1, y + 15, s, hov);
                y += ROW;
            }
            int by = this.top + this.h - 20, mid = this.left + this.w / 2;
            button(this.fontRenderer, x0, by, mid - 2, by + 15, tr("apply"), in(mx, my, x0, by, mid - 2, by + 15));
            button(this.fontRenderer, mid + 2, by, x1, by + 15, tr("cancel"), in(mx, my, mid + 2, by, x1, by + 15));
            super.drawScreen(mx, my, pt);
        }

        void drag(int mx) {
            Cfg.Opt o = this.dragging;
            int x0 = this.left + 6, x1 = this.left + this.w - 6;
            float f = Math.max(0, Math.min(1, (mx - x0 - 3) / (float) (x1 - x0 - 8)));
            this.local.setInt(o.key, Math.round(o.min + f * (o.max - o.min)));
        }

        @Override
        public void handleMouseInput() throws IOException {
            super.handleMouseInput();
            int dw = Mouse.getEventDWheel();
            if (dw == 0) return;
            int mx = Mouse.getEventX() * this.width / this.mc.displayWidth, my = this.height - Mouse.getEventY() * this.height / this.mc.displayHeight - 1;
            int y = this.top + 22 + this.extra();
            for (Cfg.Opt o : this.rows) {
                if (o.kind == Cfg.Kind.INT && in(mx, my, this.left, y, this.left + this.w, y + 15))
                    this.local.setInt(o.key, this.local.get(o.key) + (dw > 0 ? 1 : -1) * (isShiftKeyDown() ? 10 : 1));
                y += ROW;
            }
        }

        @Override
        protected void mouseClicked(int mx, int my, int b) throws IOException {
            super.mouseClicked(mx, my, b);
            for (GuiTextField f : this.texts.values()) f.mouseClicked(mx, my, b);
            TileEntity te = this.te();
            int x0 = this.left + 6, x1 = this.left + this.w - 6, y = this.top + 22;
            if (te instanceof FlightControl.SvtTE) {
                if (in(mx, my, x0 + 22, y, x1, y + 15)) { send(this.pos, "resetdye", "1"); click(); return; }
                if (in(mx, my, x0, y + ROW, x1, y + ROW + 15)) { click(); this.mc.displayGuiScreen(new SupplyScreen(this.pos)); return; }
            }
            y = this.top + 22 + this.extra();
            for (Cfg.Opt o : this.rows) {
                if (in(mx, my, x0, y, x1, y + 15)) {
                    if (o.kind == Cfg.Kind.INT) { this.dragging = o; this.drag(mx); }
                    else if (o.kind == Cfg.Kind.BOOL) this.local.setInt(o.key, this.local.on(o.key) ? 0 : 1);
                    else if (o.kind == Cfg.Kind.ENUM) this.local.setInt(o.key, (this.local.get(o.key) + (b == 1 ? o.max : 1)) % (o.max + 1));
                    if (o.kind != Cfg.Kind.TEXT) click();
                }
                y += ROW;
            }
            int by = this.top + this.h - 20, mid = this.left + this.w / 2;
            if (in(mx, my, x0, by, mid - 2, by + 15)) { click(); this.apply(); this.mc.displayGuiScreen(null); }
            if (in(mx, my, mid + 2, by, x1, by + 15)) { click(); this.mc.displayGuiScreen(null); }
        }

        void apply() {
            Cfg r = this.real();
            if (r == null) return;
            for (Map.Entry<Cfg.Opt, GuiTextField> e : this.texts.entrySet()) this.local.set(e.getKey().key, e.getValue().getText());
            for (Cfg.Opt o : r.schema) {
                String v = o.kind == Cfg.Kind.TEXT ? this.local.text(o.key) : Integer.toString(this.local.get(o.key));
                String old = o.kind == Cfg.Kind.TEXT ? r.text(o.key) : Integer.toString(r.get(o.key));
                if (!v.equals(old)) send(this.pos, o.key, v);
            }
        }

        @Override
        protected void keyTyped(char ch, int key) throws IOException {
            for (GuiTextField f : this.texts.values()) if (f.isFocused()) { if (key == Keyboard.KEY_ESCAPE) f.setFocused(false); else f.textboxKeyTyped(ch, key); return; }
            if (key == Keyboard.KEY_RETURN) { this.apply(); this.mc.displayGuiScreen(null); return; }
            super.keyTyped(ch, key);
        }
    }

    static double[] arr(NBTTagCompound l, String k) {
        double[] r = new double[6];
        NBTTagList t = l.getTagList(k, 6);
        for (int i = 0; i < Math.min(6, t.tagCount()); i++) r[i] = t.getDoubleAt(i);
        return r;
    }

    // ================================================================== (a) brass controller panel
    static class BrassScreen extends GuiScreen {
        final BlockPos pos;
        Cfg local;
        int left, top;
        static final int W = 196;
        GuiTextField alt;

        BrassScreen(BlockPos pos) { this.pos = pos; }

        FlightControl.CtlTE te() { TileEntity t = MC.world.getTileEntity(this.pos); return t instanceof FlightControl.CtlTE ? (FlightControl.CtlTE) t : null; }

        /** spinner settings in the panel (the mode selector, text and default square are drawn on their own) */
        List<Cfg.Opt> spinners() {
            List<Cfg.Opt> l = new ArrayList<>();
            for (Cfg.Opt o : this.local.schema) if (o.kind == Cfg.Kind.INT) l.add(o);
            return l;
        }

        List<Cfg.Opt> selectors() {
            List<Cfg.Opt> l = new ArrayList<>();
            for (Cfg.Opt o : this.local.schema) if ((o.kind == Cfg.Kind.ENUM || o.kind == Cfg.Kind.BOOL) && !o.key.equals("default")) l.add(o);
            return l;
        }

        int h() { return 34 + ((this.spinners().size() + 1) / 2) * 20 + this.selectors().size() * 18 + (this.local.opt("alt") != null ? 18 : 0) + 30 + 28; }

        @Override
        public void initGui() {
            FlightControl.CtlTE te = this.te();
            if (te == null) { this.mc.displayGuiScreen(null); return; }
            if (this.local == null) { this.local = new Cfg(te.cfg().schema); this.local.read(te.cfg().write()); }
            this.left = (this.width - W) / 2;
            this.top = Math.max(14, (this.height - this.h()) / 2);
            if (this.local.opt("alt") != null) {
                int y = this.altY();
                this.alt = new GuiTextField(0, this.fontRenderer, this.left + 100, y + 3, 80, 10);
                this.alt.setEnableBackgroundDrawing(false);
                this.alt.setText(this.local.text("alt"));
                this.alt.setTextColor(B_TEXT);
            }
        }

        int altY() { return this.top + 16 + ((this.spinners().size() + 1) / 2) * 20 + this.selectors().size() * 18; }

        @Override
        public boolean doesGuiPauseGame() { return false; }

        @Override
        public void drawScreen(int mx, int my, float pt) {
            this.drawDefaultBackground();
            FlightControl.CtlTE te = this.te();
            if (te == null) { this.mc.displayGuiScreen(null); return; }
            int x0 = this.left, x1 = x0 + W, y0 = this.top, y1 = y0 + this.h();
            FontRenderer fr = this.fontRenderer;
            // orange title tab + brass body + dark inset
            String title = te.getBlockType().getLocalizedName();
            int tw = fr.getStringWidth(title) + 16;
            Gui.drawRect(x0 + 8, y0 - 12, x0 + 8 + tw, y0 + 2, B_TAB_DARK);
            Gui.drawRect(x0 + 9, y0 - 11, x0 + 7 + tw, y0 + 2, B_TAB);
            fr.drawString(title, x0 + 16, y0 - 8, 0xFF3A2008);
            Gui.drawRect(x0 - 2, y0, x1 + 2, y1, 0xFF4A3420);
            Gui.drawRect(x0, y0 + 2, x1, y1 - 2, B_BODY);
            for (int yy = y0 + 4; yy < y1 - 2; yy += 4) Gui.drawRect(x0, yy, x1, yy + 1, 0x14000000);
            Gui.drawRect(x0 + 6, y0 + 8, x1 - 6, y1 - 30, B_INSET_EDGE);
            Gui.drawRect(x0 + 7, y0 + 9, x1 - 7, y1 - 31, B_INSET);
            // spinners, two per row: [label][value ⇅]
            List<Cfg.Opt> sp = this.spinners();
            int y = y0 + 14;
            for (int i = 0; i < sp.size(); i++) {
                Cfg.Opt o = sp.get(i);
                int cx = x0 + 12 + (i % 2) * 90;
                if (i % 2 == 0 && i > 0) y += 20;
                String lab = tr("short." + o.key);
                Gui.drawRect(cx, y, cx + 32, y + 14, 0xFF6A4A2A);
                fr.drawString(fr.trimStringToWidth(lab, 30), cx + 3, y + 3, B_TEXT);
                boolean hov = in(mx, my, cx + 34, y, cx + 84, y + 14);
                Gui.drawRect(cx + 34, y, cx + 84, y + 14, hov ? 0xFF2E2018 : 0xFF1A120C);
                fr.drawString(value(te, this.local, o) + " ⇅", cx + 38, y + 3, 0xFFFFE0A0);
            }
            y += 22;
            // selectors (mode / nose / toggles): scroll or click to cycle, "> " like FC's scroll popup
            for (Cfg.Opt o : this.selectors()) {
                boolean hov = in(mx, my, x0 + 10, y, x1 - 10, y + 14);
                fr.drawString(label(o.key), x0 + 12, y + 3, 0xFF8FB8FF);
                Gui.drawRect(x0 + 96, y, x1 - 10, y + 14, hov ? 0xFF2E2018 : 0xFF1A120C);
                fr.drawString("> " + value(te, this.local, o), x0 + 100, y + 3, B_TEXT);
                y += 18;
            }
            if (this.alt != null) {
                fr.drawString(label("alt"), x0 + 12, y + 3, 0xFF8FB8FF);
                Gui.drawRect(x0 + 96, y, x1 - 10, y + 14, 0xFF1A120C);
                this.alt.drawTextBox();
                if (this.alt.getText().isEmpty() && !this.alt.isFocused()) fr.drawString(tr("capture"), x0 + 100, y + 3, 0xFF8A7A6A);
                y += 18;
            }
            // read-outs
            String a = te.active ? "↕ " + te.status2 : "↕ --  (" + te.status + ")";
            fr.drawString(fr.trimStringToWidth(a, W - 24), x0 + 12, y + 2, te.active ? 0xFF9CFF9C : 0xFFB0A090);
            fr.drawString("↻ " + String.format("%.0f RPM", Math.abs(te.getSpeed())) + (te.overstressed ? "  OVERSTRESSED" : ""), x0 + 12, y + 13, 0xFFB0A090);
            // bottom strip: default square, preset wrench, confirm tick
            int by = y1 - 25;
            boolean def = this.local.on("default");
            Gui.drawRect(x0 + 8, by, x0 + 26, by + 18, 0xFF000000);
            Gui.drawRect(x0 + 9, by + 1, x0 + 25, by + 17, def ? 0xFF3A6AE0 : 0xFFD03030);
            fr.drawString(tr(this.local.opt("default") != null && te.kind >= 2 && te.kind <= 4 ? "default_coupling" : "default_enabled", def ? tr("on") : tr("off")), x0 + 30, by + 5, B_TEXT);
            boolean wh = in(mx, my, x1 - 48, by, x1 - 28, by + 18);
            Look.brass(fr, x1 - 48, by, x1 - 28, by + 18, "⚒", wh);
            boolean ok = in(mx, my, x1 - 24, by, x1 - 6, by + 18);
            Gui.drawRect(x1 - 24, by, x1 - 6, by + 18, ok ? 0xFF4FD04F : 0xFF2FA02F);
            fr.drawString("✔", x1 - 18, by + 5, 0xFFFFFFFF);
            if (wh) this.drawHoveringText(java.util.Arrays.asList(tr("presets"), "§7" + tr("presets_tip")), mx, my);
            super.drawScreen(mx, my, pt);
        }

        void bump(Cfg.Opt o, int dir) {
            if (o.kind == Cfg.Kind.INT) this.local.setInt(o.key, this.local.get(o.key) + dir * (isShiftKeyDown() ? 10 : 1));
            else if (o.kind == Cfg.Kind.BOOL) this.local.setInt(o.key, this.local.on(o.key) ? 0 : 1);
            else this.local.setInt(o.key, (this.local.get(o.key) + (dir > 0 ? 1 : o.max)) % (o.max + 1));
        }

        Cfg.Opt at(int mx, int my) {
            List<Cfg.Opt> sp = this.spinners();
            int y = this.top + 14;
            for (int i = 0; i < sp.size(); i++) {
                int cx = this.left + 12 + (i % 2) * 90;
                if (i % 2 == 0 && i > 0) y += 20;
                if (in(mx, my, cx + 34, y, cx + 84, y + 14)) return sp.get(i);
            }
            y += 22;
            for (Cfg.Opt o : this.selectors()) { if (in(mx, my, this.left + 10, y, this.left + W - 10, y + 14)) return o; y += 18; }
            return null;
        }

        @Override
        public void handleMouseInput() throws IOException {
            super.handleMouseInput();
            int dw = Mouse.getEventDWheel();
            if (dw == 0) return;
            int mx = Mouse.getEventX() * this.width / this.mc.displayWidth, my = this.height - Mouse.getEventY() * this.height / this.mc.displayHeight - 1;
            Cfg.Opt o = this.at(mx, my);
            if (o != null) { this.bump(o, dw > 0 ? 1 : -1); click(); }
        }

        @Override
        protected void mouseClicked(int mx, int my, int b) throws IOException {
            super.mouseClicked(mx, my, b);
            if (this.alt != null) this.alt.mouseClicked(mx, my, b);
            Cfg.Opt o = this.at(mx, my);
            if (o != null) {
                int cx = mx;
                boolean upper = o.kind != Cfg.Kind.INT || cx > this.left + 12 + (this.spinners().indexOf(o) % 2) * 90 + 59;
                this.bump(o, b == 1 ? -1 : o.kind == Cfg.Kind.INT ? (upper ? 1 : -1) : 1);
                click();
                return;
            }
            int x0 = this.left, x1 = x0 + W, by = this.top + this.h() - 25;
            if (in(mx, my, x0 + 8, by, x0 + 26, by + 18)) { this.local.setInt("default", this.local.on("default") ? 0 : 1); click(); }
            if (in(mx, my, x1 - 48, by, x1 - 28, by + 18)) { this.preset(); click(); }
            if (in(mx, my, x1 - 24, by, x1 - 6, by + 18)) { click(); this.apply(); this.mc.displayGuiScreen(null); }
        }

        int presetIndex = 1;

        /** Weak / Medium / Strong P and D (FC's preset row), around this controller's defaults */
        void preset() {
            this.presetIndex = (this.presetIndex + 1) % 3;
            Cfg.Opt p = this.local.opt("p"), d = this.local.opt("d");
            double k = new double[]{0.5, 1, 2}[this.presetIndex];
            if (p != null) this.local.setInt("p", (int) Math.round(p.def * k));
            if (d != null) this.local.setInt("d", (int) Math.round(d.def * k));
            this.mc.player.sendStatusMessage(new net.minecraft.util.text.TextComponentString(tr("preset." + this.presetIndex)), true);
        }

        void apply() {
            FlightControl.CtlTE te = this.te();
            if (te == null) return;
            if (this.alt != null) this.local.set("alt", this.alt.getText());
            for (Cfg.Opt o : te.cfg().schema) {
                String v = o.kind == Cfg.Kind.TEXT ? this.local.text(o.key) : Integer.toString(this.local.get(o.key));
                String old = o.kind == Cfg.Kind.TEXT ? te.cfg().text(o.key) : Integer.toString(te.cfg().get(o.key));
                if (!v.equals(old)) send(this.pos, o.key, v);
            }
        }

        @Override
        protected void keyTyped(char ch, int key) throws IOException {
            if (this.alt != null && this.alt.isFocused()) { if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_ESCAPE) this.alt.setFocused(false); else this.alt.textboxKeyTyped(ch, key); return; }
            super.keyTyped(ch, key);
        }
    }

    // ================================================================== Flight Control Computer
    static class FccScreen extends GuiScreen {
        final BlockPos pos;
        int tab, left, top;
        static final int W = 280, H = 214;
        static final String[] TABS = {"work", "debug", "wing", "sonic"};

        FccScreen(BlockPos pos) { this.pos = pos; }

        FlightControl.FccTE te() { TileEntity t = MC.world.getTileEntity(this.pos); return t instanceof FlightControl.FccTE ? (FlightControl.FccTE) t : null; }

        @Override
        public void initGui() { this.left = (this.width - W) / 2; this.top = Math.max(6, (this.height - H) / 2); }

        @Override
        public boolean doesGuiPauseGame() { return false; }

        void set(String k, int v) { send(this.pos, k, Integer.toString(v)); FlightControl.FccTE te = this.te(); if (te != null) te.cfg().setInt(k, v); click(); }

        @Override
        public void drawScreen(int mx, int my, float pt) {
            this.drawDefaultBackground();
            FlightControl.FccTE te = this.te();
            if (te == null) { this.mc.displayGuiScreen(null); return; }
            Cfg c = te.cfg();
            NBTTagCompound l = te.live;
            FontRenderer fr = this.fontRenderer;
            int x0 = this.left, x1 = x0 + W, y0 = this.top, y1 = y0 + H;
            Gui.drawRect(x0 - 1, y0 - 1, x1 + 1, y1 + 1, F_EDGE);
            Gui.drawRect(x0, y0, x1, y1, F_BG);
            Gui.drawRect(x0, y0, x1, y0 + 16, F_TITLE);
            fr.drawString(te.getBlockType().getLocalizedName(), x0 + 6, y0 + 4, F_TEXT);
            FlatScreen.button(fr, x1 - 78, y0 + 1, x1 - 2, y0 + 15, tr("default_short", c.on("default") ? "ON" : "OFF"), in(mx, my, x1 - 78, y0 + 1, x1 - 2, y0 + 15));
            int tx = x0 + 4;
            for (int i = 0; i < TABS.length; i++) {
                String s = tr("tab." + TABS[i]);
                int w = fr.getStringWidth(s) + 10;
                Gui.drawRect(tx, y0 + 19, tx + w, y0 + 33, this.tab == i ? F_BG : F_BTN);
                Gui.drawRect(tx, y0 + 19, tx + w, y0 + 20, F_BTN_EDGE);
                fr.drawString(s, tx + 5, y0 + 23, this.tab == i ? F_DARK : F_TEXT);
                tx += w + 2;
            }
            int[] n = l.getIntArray("N");
            if (n.length < 5) n = new int[5];
            double[] t = arr(l, "T"), a = arr(l, "A");
            int y = y0 + 38, bx0 = x0 + 6, bx1 = x1 - 6;
            if (!l.getBoolean("P") && l.hasKey("P")) { fr.drawString(tr("no_power"), bx0, y, 0xFFC02020); y += 10; }
            if (this.tab == 0 || this.tab == 1) {
                fr.drawString(tr("counts", n[0], n[2], n[4]), bx0, y, 0xFF303030); y += 11;
                if (this.tab == 0) {
                    fr.drawString(tr("controllers", n[0], n[1]), bx0, y, 0xFF8030B0); y += 10;
                    NBTTagList names = l.getTagList("C", 8);
                    if (names.tagCount() == 0) { fr.drawString(tr("no_controllers"), bx0 + 6, y, 0xFF707070); y += 10; }
                    for (int i = 0; i < Math.min(4, names.tagCount()); i++) {
                        String[] p = names.getStringTagAt(i).split("\\|");
                        fr.drawString("- " + p[0] + (p.length > 1 && p[1].equals("1") ? " §2Active" : " §cInactive"), bx0 + 6, y, 0xFF404040); y += 10;
                    }
                    fr.drawString(tr("engines", n[2], n[3]), bx0, y, 0xFF208080); y += 10;
                    if (n[2] == 0) { fr.drawString(tr("no_engines"), bx0 + 6, y, 0xFF707070); y += 10; }
                } else {
                    for (int i = 0; i < 12; i++) {                          // the 12 preset wrench directions
                        int bxx = bx0 + (i % 6) * 44, byy = y + (i / 6) * 16;
                        String s = new String[]{"+Fx", "-Fx", "+Fy", "-Fy", "+Fz", "-Fz", "+τx", "-τx", "+τy", "-τy", "+τz", "-τz"}[i];
                        boolean sel = c.get("preset") == i;
                        FlatScreen.button(fr, bxx, byy, bxx + 42, byy + 14, (sel ? "§e" : "") + s, in(mx, my, bxx, byy, bxx + 42, byy + 14));
                    }
                    y += 34;
                }
                fr.drawString(String.format("Target: F:(%.0f,%.0f,%.0f)N τ:(%.0f,%.0f,%.0f)N·m", t[0], t[1], t[2], t[3], t[4], t[5]), bx0, y, 0xFF2040C0); y += 10;
                fr.drawString(String.format("Actual: F:(%.0f,%.0f,%.0f)N τ:(%.0f,%.0f,%.0f)N·m", a[0], a[1], a[2], a[3], a[4], a[5]), bx0, y, 0xFF208020); y += 10;
                double err = Math.sqrt(sq(t[0] - a[0]) + sq(t[1] - a[1]) + sq(t[2] - a[2]));
                boolean bad = n[3] == 0 && Math.abs(t[0]) + Math.abs(t[1]) + Math.abs(t[2]) > 1;
                fr.drawString(bad ? tr("cannot_apply") : String.format("Error: |F| %.0f N", err), bx0, y, bad ? 0xFFC02020 : 0xFF606060); y += 13;
                if (this.tab == 0) {
                    FlatScreen.button(fr, bx0, y, bx1, y + 16, tr("gravity", c.on("gravity") ? "ON" : "OFF"), in(mx, my, bx0, y, bx1, y + 16)); y += 19;
                    fr.drawString(tr("iterations"), bx0, y + 4, F_DARK);
                    for (int i = 0; i < 3; i++) {
                        int bxx = bx0 + 100 + i * 52;
                        FlatScreen.button(fr, bxx, y, bxx + 48, y + 16, (c.get("iter") == i ? "§e" : "") + new int[]{30, 60, 120}[i], in(mx, my, bxx, y, bxx + 48, y + 16));
                    }
                } else {
                    int mid = (bx0 + bx1) / 2;
                    boolean dbg = c.on("debug"), ap = c.on("apply");
                    FlatScreen.button(fr, bx0, y, mid - 2, y + 16, (dbg && !ap ? "§e" : "") + tr("preview"), in(mx, my, bx0, y, mid - 2, y + 16));
                    FlatScreen.button(fr, mid + 2, y, bx1, y + 16, (dbg && ap ? "§c" : "") + tr("apply_thrust"), in(mx, my, mid + 2, y, bx1, y + 16));
                    y += 19;
                    FlatScreen.button(fr, bx0, y, bx1, y + 16, tr("debug_stop"), in(mx, my, bx0, y, bx1, y + 16));
                }
            } else if (this.tab == 2) {
                fr.drawString(tr("sails", n[4]), bx0, y, 0xFF208080); y += 10;
                fr.drawString(tr("sails_note"), bx0, y, 0xFF606060); y += 14;
                FlatScreen.button(fr, bx0, y, bx1, y + 16, tr("wings", c.on("wings") ? "ON" : "OFF"), in(mx, my, bx0, y, bx1, y + 16));
            } else {
                fr.drawString(String.format(tr("speed_now"), l.getDouble("Spd")), bx0, y, 0xFF303030); y += 14;
                FlatScreen.button(fr, bx0, y, bx1, y + 16, tr("boom", c.on("boom") ? "ON" : "OFF"), in(mx, my, bx0, y, bx1, y + 16)); y += 19;
                FlatScreen.slider(fr, bx0, y, bx1, y + 16, (c.get("boomspeed") - 10) / 190f, tr("boomspeed", c.get("boomspeed")), in(mx, my, bx0, y, bx1, y + 16));
            }
            FlatScreen.button(fr, x0 + W / 2 - 40, y1 - 22, x0 + W / 2 + 40, y1 - 6, tr("exit"), in(mx, my, x0 + W / 2 - 40, y1 - 22, x0 + W / 2 + 40, y1 - 6));
            super.drawScreen(mx, my, pt);
        }

        static double sq(double v) { return v * v; }

        @Override
        protected void mouseClicked(int mx, int my, int b) throws IOException {
            super.mouseClicked(mx, my, b);
            FlightControl.FccTE te = this.te();
            if (te == null) return;
            Cfg c = te.cfg();
            FontRenderer fr = this.fontRenderer;
            int x0 = this.left, x1 = x0 + W, y0 = this.top, y1 = y0 + H, bx0 = x0 + 6, bx1 = x1 - 6;
            if (in(mx, my, x1 - 78, y0 + 1, x1 - 2, y0 + 15)) { this.set("default", c.on("default") ? 0 : 1); return; }
            int tx = x0 + 4;
            for (int i = 0; i < TABS.length; i++) {
                int w = fr.getStringWidth(tr("tab." + TABS[i])) + 10;
                if (in(mx, my, tx, y0 + 19, tx + w, y0 + 33)) { this.tab = i; click(); return; }
                tx += w + 2;
            }
            if (in(mx, my, x0 + W / 2 - 40, y1 - 22, x0 + W / 2 + 40, y1 - 6)) { click(); this.mc.displayGuiScreen(null); return; }
            NBTTagCompound l = te.live;
            int y = y0 + 38 + (!l.getBoolean("P") && l.hasKey("P") ? 10 : 0) + 11;
            if (this.tab == 0) {
                int[] n = l.getIntArray("N");
                int rows = 2 + Math.max(1, Math.min(4, l.getTagList("C", 8).tagCount())) + (n.length > 2 && n[2] == 0 ? 1 : 0);
                y += rows * 10 + 33;
                if (in(mx, my, bx0, y, bx1, y + 16)) { this.set("gravity", c.on("gravity") ? 0 : 1); return; }
                y += 19;
                for (int i = 0; i < 3; i++) if (in(mx, my, bx0 + 100 + i * 52, y, bx0 + 148 + i * 52, y + 16)) this.set("iter", i);
            } else if (this.tab == 1) {
                for (int i = 0; i < 12; i++) {
                    int bxx = bx0 + (i % 6) * 44, byy = y + (i / 6) * 16;
                    if (in(mx, my, bxx, byy, bxx + 42, byy + 14)) { this.set("preset", i); return; }
                }
                y += 34 + 33;
                int mid = (bx0 + bx1) / 2;
                if (in(mx, my, bx0, y, mid - 2, y + 16)) { this.set("debug", 1); this.set("apply", 0); }
                if (in(mx, my, mid + 2, y, bx1, y + 16)) { this.set("debug", 1); this.set("apply", 1); }
                if (in(mx, my, bx0, y + 19, bx1, y + 35)) { this.set("debug", 0); this.set("apply", 0); }
            } else if (this.tab == 2) {
                y = y0 + 38 + (!l.getBoolean("P") && l.hasKey("P") ? 10 : 0) + 24;
                if (in(mx, my, bx0, y, bx1, y + 16)) this.set("wings", c.on("wings") ? 0 : 1);
            } else {
                y = y0 + 38 + (!l.getBoolean("P") && l.hasKey("P") ? 10 : 0) + 14;
                if (in(mx, my, bx0, y, bx1, y + 16)) this.set("boom", c.on("boom") ? 0 : 1);
                y += 19;
                if (in(mx, my, bx0, y, bx1, y + 16)) this.set("boomspeed", 10 + Math.round((mx - bx0) / (float) (bx1 - bx0) * 190));
            }
        }
    }

    // ================================================================== Redstone Proxy
    static class ProxyScreen extends GuiScreen {
        final BlockPos pos;
        int left, top, tab;
        static final int W = 300, H = 176;
        int[] local;
        static final String[] FACES = {"front", "back", "left", "right", "top", "bottom"};
        static final int[] COLORS = {0xFFC03030, 0xFF9040C0, 0xFF3060D0, 0xFF30A040, 0xFF30B0C0, 0xFFC0A030};

        ProxyScreen(BlockPos pos) { this.pos = pos; }

        FlightControl.ProxyTE te() { TileEntity t = MC.world.getTileEntity(this.pos); return t instanceof FlightControl.ProxyTE ? (FlightControl.ProxyTE) t : null; }

        @Override
        public void initGui() {
            this.left = (this.width - W) / 2;
            this.top = Math.max(6, (this.height - H) / 2);
            FlightControl.ProxyTE te = this.te();
            if (te == null) { this.mc.displayGuiScreen(null); return; }
            if (this.local == null) { this.local = new int[6]; for (int i = 0; i < 6; i++) this.local[i] = te.cfg().get("f" + i); }
        }

        @Override
        public boolean doesGuiPauseGame() { return false; }

        @Override
        public void drawScreen(int mx, int my, float pt) {
            this.drawDefaultBackground();
            FlightControl.ProxyTE te = this.te();
            if (te == null) return;
            FontRenderer fr = this.fontRenderer;
            int x0 = this.left, x1 = x0 + W, y0 = this.top, y1 = y0 + H;
            Gui.drawRect(x0 - 1, y0 - 1, x1 + 1, y1 + 1, 0xFF101010);
            Gui.drawRect(x0, y0, x1, y1, 0xFF262A30);
            Gui.drawRect(x0, y0, x1, y0 + 16, 0xFF15181C);
            fr.drawString(te.getBlockType().getLocalizedName(), x0 + 6, y0 + 4, F_TEXT);
            // left: linked blocks
            Gui.drawRect(x0 + 4, y0 + 20, x0 + 112, y1 - 28, 0xFF1A1D22);
            fr.drawString(tr("linked_blocks"), x0 + 8, y0 + 24, 0xFFE0E0E0);
            List<BlockPos> links = te.links(0);
            if (links.isEmpty()) fr.drawString(tr("no_links"), x0 + 8, y0 + 36, 0xFF808080);
            for (int i = 0; i < Math.min(10, links.size()); i++)
                fr.drawString(fr.trimStringToWidth(MC.world.getBlockState(this.pos.add(links.get(i))).getBlock().getLocalizedName(), 100), x0 + 8, y0 + 36 + i * 10, 0xFFB0D0FF);
            // right: tabs + face rows
            int rx = x0 + 118;
            for (int i = 0; i < 2; i++) {
                String s = tr(i == 0 ? "face_input" : "channel_input");
                int bx = rx + i * 88;
                Gui.drawRect(bx, y0 + 20, bx + 86, y0 + 33, this.tab == i ? 0xFF3A4048 : 0xFF1A1D22);
                fr.drawString(s, bx + 43 - fr.getStringWidth(s) / 2, y0 + 23, F_TEXT);
            }
            if (this.tab == 0) {
                for (int i = 0; i < 6; i++) {
                    int y = y0 + 37 + i * 18;
                    Gui.drawRect(rx, y, rx + 60, y + 15, COLORS[i]);
                    fr.drawString(tr("face." + FACES[i]) + " " + te.faces[i], rx + 3, y + 4, F_TEXT);
                    boolean hov = in(mx, my, rx + 62, y, x1 - 4, y + 15);
                    Gui.drawRect(rx + 62, y, x1 - 4, y + 15, hov ? 0xFF4A5058 : 0xFF33383F);
                    String v = this.local[i] == 0 ? "--- " + tr("act.none") + " ---" : tr("act." + FlightControl.ACTIONS[this.local[i]]);
                    fr.drawString(v + " ▾", rx + 66, y + 4, 0xFFE8E8E8);
                }
            } else fr.drawSplitString(tr("channel_note"), rx + 4, y0 + 40, W - 126, 0xFFB0B0B0);
            int by = y1 - 22, mid = x0 + W / 2;
            FlatScreen.button(fr, x0 + 6, by, mid - 2, by + 16, tr("confirm"), in(mx, my, x0 + 6, by, mid - 2, by + 16));
            FlatScreen.button(fr, mid + 2, by, x1 - 6, by + 16, tr("cancel"), in(mx, my, mid + 2, by, x1 - 6, by + 16));
            super.drawScreen(mx, my, pt);
        }

        @Override
        protected void mouseClicked(int mx, int my, int b) throws IOException {
            super.mouseClicked(mx, my, b);
            int x0 = this.left, x1 = x0 + W, y0 = this.top, rx = x0 + 118;
            for (int i = 0; i < 2; i++) if (in(mx, my, rx + i * 88, y0 + 20, rx + i * 88 + 86, y0 + 33)) { this.tab = i; click(); }
            if (this.tab == 0) for (int i = 0; i < 6; i++) {
                int y = y0 + 37 + i * 18;
                if (in(mx, my, rx + 62, y, x1 - 4, y + 15)) { int n = FlightControl.ACTIONS.length; this.local[i] = (this.local[i] + (b == 1 ? n - 1 : 1)) % n; click(); }
            }
            int by = this.top + H - 22, mid = x0 + W / 2;
            if (in(mx, my, x0 + 6, by, mid - 2, by + 16)) {
                FlightControl.ProxyTE te = this.te();
                if (te != null) for (int i = 0; i < 6; i++) if (te.cfg().get("f" + i) != this.local[i]) send(this.pos, "f" + i, Integer.toString(this.local[i]));
                click();
                this.mc.displayGuiScreen(null);
            }
            if (in(mx, my, mid + 2, by, x1 - 6, by + 16)) { click(); this.mc.displayGuiScreen(null); }
        }
    }

    // ================================================================== Navigation Terminal
    static class NavTermScreen extends GuiScreen {
        final BlockPos pos;
        int left, top;
        static final int W = 240, H = 140;

        NavTermScreen(BlockPos pos) { this.pos = pos; }

        FlightControl.NavTermTE te() { TileEntity t = MC.world.getTileEntity(this.pos); return t instanceof FlightControl.NavTermTE ? (FlightControl.NavTermTE) t : null; }

        @Override
        public void initGui() { this.left = (this.width - W) / 2; this.top = (this.height - H) / 2; }

        @Override
        public boolean doesGuiPauseGame() { return false; }

        @Override
        public void drawScreen(int mx, int my, float pt) {
            this.drawDefaultBackground();
            FlightControl.NavTermTE te = this.te();
            if (te == null) return;
            FontRenderer fr = this.fontRenderer;
            Cfg c = te.cfg();
            int x0 = this.left, x1 = x0 + W, y0 = this.top, y1 = y0 + H;
            Gui.drawRect(x0 - 1, y0 - 1, x1 + 1, y1 + 1, F_EDGE);
            Gui.drawRect(x0, y0, x1, y1, F_BG);
            Gui.drawRect(x0, y0, x1, y0 + 16, F_TITLE);
            fr.drawString(te.getBlockType().getLocalizedName(), x0 + 6, y0 + 4, F_TEXT);
            FlatScreen.button(fr, x1 - 64, y0 + 1, x1 - 2, y0 + 15, tr("redstone"), in(mx, my, x1 - 64, y0 + 1, x1 - 2, y0 + 15));
            fr.drawSplitString(tr("nav_auto"), x0 + 6, y0 + 22, W - 12, F_DARK);
            int y = y0 + 46, mid = x0 + W / 2;
            FlatScreen.button(fr, x0 + 6, y, mid - 2, y + 16, tr("default_nav", c.on("default") ? tr("enabled") : tr("disabled")), in(mx, my, x0 + 6, y, mid - 2, y + 16));
            FlatScreen.button(fr, mid + 2, y, x1 - 6, y + 16, tr("pathaa", c.on("pathaa") ? "On" : "Off"), in(mx, my, mid + 2, y, x1 - 6, y + 16));
            y += 22;
            boolean on = c.on("default");
            fr.drawString(on ? tr("terminal_enabled") : tr("terminal_disabled"), x0 + 6, y, 0xFFD07010); y += 11;
            fr.drawString("Task: " + te.task, x0 + 6, y, 0xFFD07010); y += 11;
            fr.drawString("Profile: " + (te.profile.isEmpty() ? "Empty" : te.profile.hasTagCompound() ? te.profile.getTagCompound().getString("Name") : "(unnamed)"), x0 + 6, y, 0xFFD07010); y += 11;
            if (!te.reason.isEmpty()) {
                fr.drawString(tr("block_reason"), x0 + 6, y, 0xFF606060); y += 10;
                fr.drawString(te.reason, x0 + 12, y, 0xFFB03030);
            }
            if (in(mx, my, x1 - 64, y0 + 1, x1 - 2, y0 + 15)) this.drawHoveringText(java.util.Arrays.asList(tr("redstone_tip").split("\\\\n")), mx, my);
            super.drawScreen(mx, my, pt);
        }

        @Override
        protected void mouseClicked(int mx, int my, int b) throws IOException {
            super.mouseClicked(mx, my, b);
            FlightControl.NavTermTE te = this.te();
            if (te == null) return;
            int x0 = this.left, x1 = x0 + W, y = this.top + 46, mid = x0 + W / 2;
            if (in(mx, my, x0 + 6, y, mid - 2, y + 16)) { int v = te.cfg().on("default") ? 0 : 1; send(this.pos, "default", Integer.toString(v)); te.cfg().setInt("default", v); click(); }
            if (in(mx, my, mid + 2, y, x1 - 6, y + 16)) { int v = te.cfg().on("pathaa") ? 0 : 1; send(this.pos, "pathaa", Integer.toString(v)); te.cfg().setInt("pathaa", v); click(); }
        }
    }

    // ================================================================== Navigation Profile Builder (edits the profile in the other hand)
    public static class NavBuilderScreen extends GuiScreen {
        final EnumHand hand;
        NBTTagCompound tag;
        int wp, left, top;
        static final int W = 300, H = 200;
        GuiTextField name, fx, fy, fz, yaw;

        public NavBuilderScreen(EnumHand hand) { this.hand = hand; }

        ItemStack stack() { return MC.player.getHeldItem(this.hand); }

        NBTTagList wps() {
            if (!this.tag.hasKey("Wps")) this.tag.setTag("Wps", new NBTTagList());
            return this.tag.getTagList("Wps", 10);
        }

        @Override
        public void initGui() {
            ItemStack s = this.stack();
            if (s.getItem() != FlightControl.NAV_PROFILE) { this.mc.displayGuiScreen(null); return; }
            if (this.tag == null) {
                this.tag = s.hasTagCompound() ? s.getTagCompound().copy() : new NBTTagCompound();
                if (!this.tag.hasKey("Lin")) this.tag.setInteger("Lin", 15);
                if (!this.tag.hasKey("Ang")) this.tag.setInteger("Ang", 15);
            }
            this.left = (this.width - W) / 2;
            this.top = Math.max(4, (this.height - H) / 2);
            this.name = new GuiTextField(0, this.fontRenderer, this.left + 80, this.top + 22, 120, 12);
            this.name.setText(this.tag.getString("Name"));
            this.name.setMaxStringLength(24);
            this.fx = new GuiTextField(1, this.fontRenderer, this.left + 40, this.top + 78, 50, 12);
            this.fy = new GuiTextField(2, this.fontRenderer, this.left + 40, this.top + 94, 50, 12);
            this.fz = new GuiTextField(3, this.fontRenderer, this.left + 40, this.top + 110, 50, 12);
            this.yaw = new GuiTextField(4, this.fontRenderer, this.left + 150, this.top + 142, 40, 12);
            this.yaw.setText(String.format("%.0f", this.tag.getDouble("Yaw")));
            this.loadWp();
        }

        void loadWp() {
            NBTTagList l = this.wps();
            this.wp = Math.max(0, Math.min(this.wp, l.tagCount() - 1));
            NBTTagCompound c = l.tagCount() == 0 ? new NBTTagCompound() : l.getCompoundTagAt(this.wp);
            this.fx.setText(fmt(c.getDouble("X")));
            this.fy.setText(fmt(c.getDouble("Y")));
            this.fz.setText(fmt(c.getDouble("Z")));
        }

        static String fmt(double v) { return v == Math.rint(v) ? Long.toString((long) v) : String.format("%.1f", v); }

        void storeWp() {
            NBTTagList l = this.wps();
            if (l.tagCount() == 0) return;
            NBTTagCompound c = l.getCompoundTagAt(this.wp);
            c.setDouble("X", num(this.fx.getText()));
            c.setDouble("Y", num(this.fy.getText()));
            c.setDouble("Z", num(this.fz.getText()));
        }

        static double num(String s) { try { return Double.parseDouble(s.trim()); } catch (NumberFormatException e) { return 0; } }

        @Override
        public boolean doesGuiPauseGame() { return false; }

        @Override
        public void drawScreen(int mx, int my, float pt) {
            this.drawDefaultBackground();
            if (this.tag == null) return;
            FontRenderer fr = this.fontRenderer;
            int x0 = this.left, x1 = x0 + W, y0 = this.top, y1 = y0 + H;
            Gui.drawRect(x0 - 1, y0 - 1, x1 + 1, y1 + 1, F_EDGE);
            Gui.drawRect(x0, y0, x1, y1, F_BG);
            Gui.drawRect(x0, y0, x1, y0 + 16, F_TITLE);
            fr.drawString(tr("builder_title"), x0 + 6, y0 + 4, F_TEXT);
            fr.drawString(tr("profile_name"), x0 + 6, y0 + 24, F_DARK);
            Gui.drawRect(x0 + 78, y0 + 20, x0 + 202, y0 + 36, this.name.getText().isEmpty() ? 0xFFD02020 : 0xFF000000);
            this.name.drawTextBox();
            int n = this.wps().tagCount();
            fr.drawString(tr("path_mode"), x0 + 6, y0 + 42, F_DARK);
            FlatScreen.button(fr, x0 + 80, y0 + 40, x0 + 160, y0 + 54, "‹ Direct ›", false);
            fr.drawString(tr("waypoint") + " " + (n == 0 ? 0 : this.wp + 1) + " / " + n, x0 + 6, y0 + 62, F_DARK);
            String[] b = {"◀", "▶", "+", "✖"};
            for (int i = 0; i < 4; i++) FlatScreen.button(fr, x0 + 110 + i * 22, y0 + 58, x0 + 130 + i * 22, y0 + 72, b[i], in(mx, my, x0 + 110 + i * 22, y0 + 58, x0 + 130 + i * 22, y0 + 72));
            String[] ax = {"X", "Y", "Z"};
            GuiTextField[] fs = {this.fx, this.fy, this.fz};
            for (int i = 0; i < 3; i++) {
                int y = y0 + 78 + i * 16;
                fr.drawString(ax[i], x0 + 28, y + 2, F_DARK);
                Gui.drawRect(x0 + 38, y - 2, x0 + 92, y + 12, 0xFF000000);
                fs[i].drawTextBox();
                FlatScreen.button(fr, x0 + 96, y - 2, x0 + 114, y + 12, "-", in(mx, my, x0 + 96, y - 2, x0 + 114, y + 12));
                FlatScreen.button(fr, x0 + 116, y - 2, x0 + 134, y + 12, "+", in(mx, my, x0 + 116, y - 2, x0 + 134, y + 12));
            }
            FlatScreen.button(fr, x0 + 6, y0 + 126, x0 + 134, y0 + 140, tr("frame", this.tag.getInteger("Frame") == 1 ? tr("frame_rel") : tr("frame_world")), in(mx, my, x0 + 6, y0 + 126, x0 + 134, y0 + 140));
            int att = this.tag.getInteger("Att");
            FlatScreen.button(fr, x0 + 6, y0 + 142, x0 + 134, y0 + 156, tr("attitude", tr("att." + att)), in(mx, my, x0 + 6, y0 + 142, x0 + 134, y0 + 156));
            if (att == 1) { fr.drawString(tr("yaw_deg"), x0 + 140, y0 + 130, F_DARK); Gui.drawRect(x0 + 148, y0 + 140, x0 + 192, y0 + 156, 0xFF000000); this.yaw.drawTextBox(); }
            FlatScreen.slider(fr, x0 + 6, y0 + 160, x1 - 6, y0 + 174, (this.tag.getInteger("Lin") - 1) / 14f, tr("lin", this.tag.getInteger("Lin")), in(mx, my, x0 + 6, y0 + 160, x1 - 6, y0 + 174));
            // right column: what the expressions would offer (we take plain numbers; "use mine" fills in where you stand)
            fr.drawString(tr("vars"), x0 + 206, y0 + 22, 0xFF2040A0);
            String[] v = {"self.x", "self.y", "self.z", "self.x_static", "self.y_static", "self.z_static"};
            for (int i = 0; i < v.length; i++) fr.drawString(v[i], x0 + 210, y0 + 34 + i * 10, 0xFF404040);
            FlatScreen.button(fr, x0 + 206, y0 + 100, x1 - 6, y0 + 116, tr("use_here"), in(mx, my, x0 + 206, y0 + 100, x1 - 6, y0 + 116));
            int mid = x0 + W / 2;
            FlatScreen.button(fr, x0 + 6, y1 - 22, mid - 2, y1 - 6, tr("save"), in(mx, my, x0 + 6, y1 - 22, mid - 2, y1 - 6));
            FlatScreen.button(fr, mid + 2, y1 - 22, x1 - 6, y1 - 6, tr("cancel"), in(mx, my, mid + 2, y1 - 22, x1 - 6, y1 - 6));
            super.drawScreen(mx, my, pt);
        }

        @Override
        protected void mouseClicked(int mx, int my, int bt) throws IOException {
            super.mouseClicked(mx, my, bt);
            for (GuiTextField f : new GuiTextField[]{this.name, this.fx, this.fy, this.fz, this.yaw}) f.mouseClicked(mx, my, bt);
            int x0 = this.left, x1 = x0 + W, y0 = this.top, y1 = y0 + H;
            NBTTagList l = this.wps();
            for (int i = 0; i < 4; i++) if (in(mx, my, x0 + 110 + i * 22, y0 + 58, x0 + 130 + i * 22, y0 + 72)) {
                this.storeWp();
                if (i == 0) this.wp--;
                if (i == 1) this.wp++;
                if (i == 2) {
                    NBTTagCompound c = new NBTTagCompound();
                    c.setDouble("X", Math.floor(MC.player.posX)); c.setDouble("Y", Math.floor(MC.player.posY) + 10); c.setDouble("Z", Math.floor(MC.player.posZ));
                    l.appendTag(c);
                    this.wp = l.tagCount() - 1;
                }
                if (i == 3 && l.tagCount() > 0) l.removeTag(this.wp);
                this.loadWp();
                click();
            }
            GuiTextField[] fs = {this.fx, this.fy, this.fz};
            for (int i = 0; i < 3; i++) {
                int y = y0 + 78 + i * 16;
                int step = isShiftKeyDown() ? 10 : 1;
                if (in(mx, my, x0 + 96, y - 2, x0 + 114, y + 12)) { fs[i].setText(fmt(num(fs[i].getText()) - step)); click(); }
                if (in(mx, my, x0 + 116, y - 2, x0 + 134, y + 12)) { fs[i].setText(fmt(num(fs[i].getText()) + step)); click(); }
            }
            if (in(mx, my, x0 + 6, y0 + 126, x0 + 134, y0 + 140)) { this.tag.setInteger("Frame", 1 - this.tag.getInteger("Frame")); click(); }
            if (in(mx, my, x0 + 6, y0 + 142, x0 + 134, y0 + 156)) { this.tag.setInteger("Att", (this.tag.getInteger("Att") + 1) % 3); click(); }
            if (in(mx, my, x0 + 6, y0 + 160, x1 - 6, y0 + 174)) this.tag.setInteger("Lin", 1 + Math.round((mx - x0 - 6) / (float) (W - 12) * 14));
            if (in(mx, my, x0 + 206, y0 + 100, x1 - 6, y0 + 116)) {
                this.fx.setText(fmt(Math.floor(MC.player.posX))); this.fy.setText(fmt(Math.floor(MC.player.posY))); this.fz.setText(fmt(Math.floor(MC.player.posZ)));
                if (l.tagCount() == 0) { l.appendTag(new NBTTagCompound()); this.wp = 0; }
                click();
            }
            int mid = x0 + W / 2;
            if (in(mx, my, x0 + 6, y1 - 22, mid - 2, y1 - 6)) {
                this.storeWp();
                this.tag.setString("Name", this.name.getText());
                this.tag.setDouble("Yaw", num(this.yaw.getText()));
                Gizmos.NET.sendToServer(new Net.ItemTag(this.hand, this.tag));
                this.stack().setTagCompound(this.tag.copy());
                click();
                this.mc.displayGuiScreen(null);
            }
            if (in(mx, my, mid + 2, y1 - 22, x1 - 6, y1 - 6)) { click(); this.mc.displayGuiScreen(null); }
        }

        @Override
        protected void keyTyped(char ch, int key) throws IOException {
            for (GuiTextField f : new GuiTextField[]{this.name, this.fx, this.fy, this.fz, this.yaw})
                if (f.isFocused()) { if (key == Keyboard.KEY_ESCAPE) f.setFocused(false); else f.textboxKeyTyped(ch, key); return; }
            super.keyTyped(ch, key);
        }
    }

    // ================================================================== Aerodynamic Trail Creator (HSV picker)
    static class TrailScreen extends GuiScreen {
        final BlockPos pos;
        int left, top;
        static final int W = 236, H = 196;
        float hue, sat, val;
        GuiTextField hex;
        boolean dragSV, dragH;

        TrailScreen(BlockPos pos) { this.pos = pos; }

        FlightControl.TrailTE te() { TileEntity t = MC.world.getTileEntity(this.pos); return t instanceof FlightControl.TrailTE ? (FlightControl.TrailTE) t : null; }

        @Override
        public void initGui() {
            FlightControl.TrailTE te = this.te();
            if (te == null) { this.mc.displayGuiScreen(null); return; }
            this.left = (this.width - W) / 2;
            this.top = Math.max(4, (this.height - H) / 2);
            int c = te.cfg().get("rgb");
            float[] hsv = java.awt.Color.RGBtoHSB(c >> 16 & 255, c >> 8 & 255, c & 255, null);
            this.hue = hsv[0]; this.sat = hsv[1]; this.val = hsv[2];
            this.hex = new GuiTextField(0, this.fontRenderer, this.left + 150, this.top + 156, 60, 12);
            this.hex.setText(String.format("#%06x", c));
        }

        @Override
        public boolean doesGuiPauseGame() { return false; }

        static final String[] ROWS = {"length", "thick", "minspeed", "density"};

        @Override
        public void drawScreen(int mx, int my, float pt) {
            this.drawDefaultBackground();
            FlightControl.TrailTE te = this.te();
            if (te == null) return;
            if (Mouse.isButtonDown(0)) this.drag(mx, my); else this.dragSV = this.dragH = false;
            FontRenderer fr = this.fontRenderer;
            Cfg c = te.cfg();
            int x0 = this.left, x1 = x0 + W, y0 = this.top, y1 = y0 + H;
            Gui.drawRect(x0 - 1, y0 - 1, x1 + 1, y1 + 1, 0xFF0A0A0A);
            Gui.drawRect(x0, y0, x1, y1, 0xFF2B2E33);
            fr.drawString(te.getBlockType().getLocalizedName(), x0 + 6, y0 + 5, F_TEXT);
            FlatScreen.button(fr, x1 - 46, y0 + 2, x1 - 4, y0 + 16, tr("reset"), in(mx, my, x1 - 46, y0 + 2, x1 - 4, y0 + 16));
            for (int i = 0; i < 4; i++) {
                int y = y0 + 22 + i * 16;
                Cfg.Opt o = c.opt(ROWS[i]);
                fr.drawString(tr("cfg.trail." + ROWS[i]), x0 + 6, y + 3, 0xFFD0D0D0);
                FlatScreen.button(fr, x0 + 120, y, x0 + 134, y + 14, "-", in(mx, my, x0 + 120, y, x0 + 134, y + 14));
                String v = ROWS[i].equals("density") ? c.get("density") + "%" : value(te, c, o) + (ROWS[i].equals("length") ? ".0" : "");
                fr.drawString(v, x0 + 168 - fr.getStringWidth(v) / 2, y + 3, F_TEXT);
                FlatScreen.button(fr, x0 + 202, y, x0 + 216, y + 14, "+", in(mx, my, x0 + 202, y, x0 + 216, y + 14));
            }
            int y = y0 + 88;
            fr.drawString(tr("default_behavior"), x0 + 6, y + 3, 0xFFD0D0D0);
            FlatScreen.button(fr, x0 + 140, y, x0 + 216, y + 14, c.on("default") ? tr("default_on") : tr("default_off"), in(mx, my, x0 + 140, y, x0 + 216, y + 14));
            // SV square + hue bar + preview
            int sx = x0 + 6, sy = y0 + 108, ss = 80;
            int hc = java.awt.Color.HSBtoRGB(this.hue, 1, 1);
            gradient(sx, sy, sx + ss, sy + ss, 0xFFFFFFFF, hc | 0xFF000000, 0xFF000000, 0xFF000000);
            int px = sx + (int) (this.sat * ss), py = sy + (int) ((1 - this.val) * ss);
            Gui.drawRect(px - 2, py - 2, px + 2, py + 2, 0xFFFFFFFF);
            int hx = sx + ss + 6;
            for (int i = 0; i < ss; i++) Gui.drawRect(hx, sy + i, hx + 10, sy + i + 1, java.awt.Color.HSBtoRGB(i / (float) ss, 1, 1));
            int hy = sy + (int) (this.hue * ss);
            Gui.drawRect(hx - 2, hy, hx + 12, hy + 1, 0xFFFFFFFF);
            int rgb = java.awt.Color.HSBtoRGB(this.hue, this.sat, this.val) & 0xFFFFFF;
            Gui.drawRect(x0 + 150, sy, x0 + 210, sy + 40, (c.get("alpha") << 24) | rgb);
            fr.drawString("HEX", x0 + 120, y0 + 158, 0xFFD0D0D0);
            Gui.drawRect(x0 + 148, y0 + 154, x0 + 212, y0 + 170, 0xFF000000);
            this.hex.drawTextBox();
            fr.drawString(tr("alpha") + " " + c.get("alpha"), x0 + 120, y0 + 178, 0xFFD0D0D0);
            FlatScreen.button(fr, x0 + 180, y0 + 174, x0 + 194, y0 + 188, "-", in(mx, my, x0 + 180, y0 + 174, x0 + 194, y0 + 188));
            FlatScreen.button(fr, x0 + 198, y0 + 174, x0 + 212, y0 + 188, "+", in(mx, my, x0 + 198, y0 + 174, x0 + 212, y0 + 188));
            super.drawScreen(mx, my, pt);
        }

        /** four-corner colour quad (top-left, top-right, bottom-left, bottom-right) */
        static void gradient(int x0, int y0, int x1, int y1, int tl, int trc, int bl, int br) {
            GlStateManager.disableTexture2D();
            GlStateManager.enableBlend();
            GlStateManager.shadeModel(GL11.GL_SMOOTH);
            BufferBuilder b = Tessellator.getInstance().getBuffer();
            b.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
            col(b.pos(x1, y0, 0), trc).endVertex();
            col(b.pos(x0, y0, 0), tl).endVertex();
            col(b.pos(x0, y1, 0), bl).endVertex();
            col(b.pos(x1, y1, 0), br).endVertex();
            Tessellator.getInstance().draw();
            GlStateManager.shadeModel(GL11.GL_FLAT);
            GlStateManager.enableTexture2D();
        }

        static BufferBuilder col(BufferBuilder b, int c) { return b.color(c >> 16 & 255, c >> 8 & 255, c & 255, c >>> 24); }

        void drag(int mx, int my) {
            int sx = this.left + 6, sy = this.top + 108, ss = 80;
            if (!this.dragSV && !this.dragH) {
                if (in(mx, my, sx, sy, sx + ss, sy + ss)) this.dragSV = true;
                else if (in(mx, my, sx + ss + 4, sy, sx + ss + 18, sy + ss)) this.dragH = true;
                else return;
            }
            if (this.dragSV) { this.sat = Math.max(0, Math.min(1, (mx - sx) / (float) ss)); this.val = 1 - Math.max(0, Math.min(1, (my - sy) / (float) ss)); }
            else this.hue = Math.max(0, Math.min(0.999f, (my - sy) / (float) ss));
            int rgb = java.awt.Color.HSBtoRGB(this.hue, this.sat, this.val) & 0xFFFFFF;
            this.hex.setText(String.format("#%06x", rgb));
            FlightControl.TrailTE te = this.te();
            if (te != null && te.cfg().get("rgb") != rgb && MC.world.getTotalWorldTime() % 2 == 0) { send(this.pos, "rgb", Integer.toString(rgb)); te.cfg().setInt("rgb", rgb); }
        }

        @Override
        protected void mouseClicked(int mx, int my, int b) throws IOException {
            super.mouseClicked(mx, my, b);
            this.hex.mouseClicked(mx, my, b);
            FlightControl.TrailTE te = this.te();
            if (te == null) return;
            Cfg c = te.cfg();
            int x0 = this.left, x1 = x0 + W, y0 = this.top;
            int step = isShiftKeyDown() ? 10 : 1;
            for (int i = 0; i < 4; i++) {
                int y = y0 + 22 + i * 16;
                if (in(mx, my, x0 + 120, y, x0 + 134, y + 14)) this.set(c, ROWS[i], c.get(ROWS[i]) - step);
                if (in(mx, my, x0 + 202, y, x0 + 216, y + 14)) this.set(c, ROWS[i], c.get(ROWS[i]) + step);
            }
            if (in(mx, my, x0 + 140, y0 + 88, x0 + 216, y0 + 102)) this.set(c, "default", c.on("default") ? 0 : 1);
            if (in(mx, my, x0 + 180, y0 + 174, x0 + 194, y0 + 188)) this.set(c, "alpha", c.get("alpha") - step * 5);
            if (in(mx, my, x0 + 198, y0 + 174, x0 + 212, y0 + 188)) this.set(c, "alpha", c.get("alpha") + step * 5);
            if (in(mx, my, x1 - 46, y0 + 2, x1 - 4, y0 + 16)) for (Cfg.Opt o : c.schema) this.set(c, o.key, o.def);
        }

        void set(Cfg c, String k, int v) { c.setInt(k, v); send(this.pos, k, Integer.toString(c.get(k))); click(); }

        @Override
        protected void keyTyped(char ch, int key) throws IOException {
            if (this.hex.isFocused()) {
                if (key == Keyboard.KEY_RETURN) {
                    try {
                        int rgb = Integer.parseInt(this.hex.getText().replace("#", "").trim(), 16) & 0xFFFFFF;
                        FlightControl.TrailTE te = this.te();
                        if (te != null) this.set(te.cfg(), "rgb", rgb);
                        float[] hsv = java.awt.Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null);
                        this.hue = hsv[0]; this.sat = hsv[1]; this.val = hsv[2];
                    } catch (NumberFormatException ignored) { }
                    this.hex.setFocused(false);
                } else if (key == Keyboard.KEY_ESCAPE) this.hex.setFocused(false);
                else this.hex.textboxKeyTyped(ch, key);
                return;
            }
            super.keyTyped(ch, key);
        }
    }

    // ================================================================== Calculator
    public static class CalcScreen extends GuiScreen {
        final EnumHand hand;

        public CalcScreen(EnumHand hand) { this.hand = hand; }

        @Override
        public boolean doesGuiPauseGame() { return false; }

        @Override
        public void drawScreen(int mx, int my, float pt) {
            FontRenderer fr = this.fontRenderer;                       // no darkening: read it over the craft you are looking at
            ItemStack s = MC.player.getHeldItem(this.hand);
            NBTTagList l = s.hasTagCompound() ? s.getTagCompound().getTagList("Crafts", 10) : new NBTTagList();
            int W = 300, H = 28 + Math.max(1, l.tagCount()) * 34, x0 = (this.width - W) / 2, y0 = 6;
            Gui.drawRect(x0 - 1, y0 - 1, x0 + W + 1, y0 + H + 1, F_EDGE);
            Gui.drawRect(x0, y0, x0 + W, y0 + H, F_BG);
            Gui.drawRect(x0, y0, x0 + W, y0 + 16, F_TITLE);
            fr.drawString(tr("calc_title") + "  (" + l.tagCount() + ")", x0 + 6, y0 + 4, F_TEXT);
            if (l.tagCount() == 0) fr.drawString(tr("calc_empty"), x0 + 6, y0 + 22, F_DARK);
            for (int i = 0; i < l.tagCount(); i++) {
                NBTTagCompound c = l.getCompoundTagAt(i);
                int y = y0 + 20 + i * 34;
                double m = c.getDouble("Mass"), lift = c.getDouble("Lift");
                fr.drawString(String.format("#%d  mass %.1f t   speed %.1f m/s", i + 1, m / 1000, c.getDouble("Speed")), x0 + 6, y, 0xFF202020);
                fr.drawString(String.format("CoM (%.1f, %.1f, %.1f)  pitch %.1f yaw %.1f roll %.1f", c.getDouble("X"), c.getDouble("Y"), c.getDouble("Z"),
                        c.getDouble("Pitch"), c.getDouble("Yaw"), c.getDouble("Roll")), x0 + 6, y + 10, 0xFF404040);
                fr.drawString(String.format("lift thrust %.0f kN  T/W %.2f  total %.0f kN", lift / 1000, m <= 0 ? 0 : lift / (m * 9.81), c.getDouble("Thrust") / 1000),
                        x0 + 6, y + 20, lift >= m * 9.81 ? 0xFF207020 : 0xFFA02020);
            }
            super.drawScreen(mx, my, pt);
        }
    }
}
