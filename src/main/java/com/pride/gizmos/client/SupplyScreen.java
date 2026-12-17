package com.pride.gizmos.client;

import com.pride.gizmos.Cfg;
import com.pride.gizmos.Gizmos;
import com.pride.gizmos.Net;
import com.pride.gizmos.Supply;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fluids.FluidStack;

/**
 * Engine / power panel (our own layout, Create block-panel look): three tabs.
 * FUEL - tank gauge in the fuel's colour, fuel name + stats, burner state lamp, flow + endurance, mixture / flow limit /
 * tank source / igniter settings. POWER - bus volts / amps / watts, buffer, demand met, priority, breaker + reset.
 * GRAPHS - the last 60 s of thrust, fuel flow, fuel level, power and voltage. "Settings" opens the classic list.
 */
public class SupplyScreen extends GuiScreen {
    final BlockPos pos;
    int tab;
    int left, top;
    static final int W = 260, H = 196;
    static final String[] TABS = {"fuel", "power", "graphs"};

    public SupplyScreen(BlockPos pos) { this.pos = pos; }

    Supply.Host host() {
        TileEntity te = this.mc.world.getTileEntity(this.pos);
        return te instanceof Supply.Host ? (Supply.Host) te : null;
    }

    @Override
    public void initGui() {
        this.left = (this.width - W) / 2;
        this.top = Math.max(14, (this.height - H) / 2);
        Supply.Host h = this.host();
        if (h != null && h.burner() == null && this.tab == 0) this.tab = 1;
    }

    @Override
    public boolean doesGuiPauseGame() { return false; }

    boolean in(int mx, int my, int x0, int y0, int x1, int y1) { return mx >= x0 && mx < x1 && my >= y0 && my < y1; }

    static String t(String k, Object... a) { return I18n.format("gizmos.supply." + k, a); }

    @Override
    public void drawScreen(int mx, int my, float pt) {
        this.drawDefaultBackground();
        Supply.Host h = this.host();
        if (h == null) { this.mc.displayGuiScreen(null); return; }
        TileEntity te = (TileEntity) h;
        int x0 = this.left, y0 = this.top, x1 = x0 + W, y1 = y0 + H;
        Look.blockPanel(this.fontRenderer, x0, y0, x1, y1, te.getBlockType().getLocalizedName());
        // tabs
        int tx = x0 + 6;
        for (int i = 0; i < TABS.length; i++) {
            boolean off = i == 0 && h.burner() == null;
            int w = 62;
            boolean sel = this.tab == i;
            Gui.drawRect(tx, y0 + 8, tx + w, y0 + 22, sel ? Look.BRASS : off ? 0xFF5A3A30 : Look.BROWN_DARK);
            Gui.drawRect(tx, y0 + 21, tx + w, y0 + 22, sel ? Look.BRASS_DARK : 0xFF000000);
            this.fontRenderer.drawString(t("tab." + TABS[i]), tx + w / 2 - this.fontRenderer.getStringWidth(t("tab." + TABS[i])) / 2, y0 + 11,
                    sel ? 0xFF3A2410 : off ? 0xFF8A6A60 : Look.LABEL);
            tx += w + 3;
        }
        Look.brass(this.fontRenderer, x1 - 62, y0 + 8, x1 - 6, y0 + 22, t("settings"), this.in(mx, my, x1 - 62, y0 + 8, x1 - 6, y0 + 22));
        // output strip
        int oy = y0 + 28;
        this.fontRenderer.drawString(t("output"), x0 + 8, oy + 2, Look.LABEL);
        meter(x0 + 50, oy, x1 - 100, oy + 10, (float) h.output(), 0xFF6BD06B);
        Look.well(this.fontRenderer, x1 - 96, oy - 1, x1 - 6, oy + 11, Math.round(h.output() * 100) + "% / " + h.rating());
        Look.rule(x0 + 6, x1 - 6, oy + 15);
        int cy = oy + 22;
        if (this.tab == 0 && h.burner() != null) this.fuel(h, h.burner(), mx, my, x0, cy, x1);
        else if (this.tab == 1) this.power(h, h.elec(), mx, my, x0, cy, x1);
        else this.graphs(h, x0, cy, x1);
        super.drawScreen(mx, my, pt);
    }

    // ---------------------------------------------------------------- FUEL
    void fuel(Supply.Host h, Supply.Burner b, int mx, int my, int x0, int y, int x1) {
        Cfg c = h.cfg();
        // tank gauge (left)
        int gx0 = x0 + 8, gx1 = gx0 + 26, gy0 = y, gy1 = y + 112;
        Gui.drawRect(gx0 - 1, gy0 - 1, gx1 + 1, gy1 + 1, Look.FRAME_DARK);
        Gui.drawRect(gx0, gy0, gx1, gy1, Look.WELL);
        FluidStack fs = b.tank.getFluid();
        Supply.Fuel f = fs == null ? null : Supply.fuel(fs.getFluid());
        float lvl = b.tank.getFluidAmount() / (float) b.tank.getCapacity();
        int col = f == null ? 0xFF808080 : 0xFF000000 | f.flame;
        int top = gy1 - Math.round((gy1 - gy0) * lvl);
        Gui.drawRect(gx0 + 1, top, gx1 - 1, gy1 - 1, darker(col, 0.75f));
        Gui.drawRect(gx0 + 1, top, gx0 + 4, gy1 - 1, col);
        for (int i = 1; i < 4; i++) Gui.drawRect(gx1 - 6, gy0 + (gy1 - gy0) * i / 4, gx1, gy0 + (gy1 - gy0) * i / 4 + 1, 0xFFB0A090);
        Gui.drawRect(gx0, gy0 + Math.round((gy1 - gy0) * 0.9f), gx1, gy0 + Math.round((gy1 - gy0) * 0.9f) + 1, 0xFFE05050);   // 10 % low mark
        this.fontRenderer.drawString(b.tank.getFluidAmount() + "", gx0 + 13 - this.fontRenderer.getStringWidth(b.tank.getFluidAmount() + "") / 2, gy1 + 3, Look.LABEL);
        // status lamp + fuel info (middle)
        int ix = gx1 + 10;
        int lamp;
        switch (b.state) {
            case RUNNING: lamp = 0xFF50D060; break;
            case LOW: case STARVED: lamp = 0xFFE0A030; break;
            case FLAMEOUT: lamp = 0xFFE04040; break;
            case IGNITING: lamp = 0xFF60A0FF; break;
            default: lamp = 0xFF606060;
        }
        Gui.drawRect(ix, y, ix + 10, y + 10, 0xFF201010);
        Gui.drawRect(ix + 1, y + 1, ix + 9, y + 9, lamp);
        this.fontRenderer.drawString(t("state." + b.state.name().toLowerCase(java.util.Locale.ROOT)), ix + 14, y + 1, lamp);
        String name = f != null ? f.name : b.lastFuel != null ? b.lastFuel + " " + t("empty") : t("no_fuel");
        line(ix, y + 14, t("fuel"), name);
        line(ix, y + 25, t("impulse"), f == null ? "-" : String.format("%.2fx", f.impulse));
        line(ix, y + 36, t("energy"), f == null ? "-" : String.format("%.0f MJ/B", f.mj));
        line(ix, y + 47, t("flow"), String.format("%.1f mB/s", b.flow * 20));
        double secs = b.flow <= 1e-6 ? -1 : b.tank.getFluidAmount() / (b.flow * 20);
        line(ix, y + 58, t("endurance"), secs < 0 ? "-" : secs > 3600 ? ">1 h" : String.format("%d:%02d", (int) secs / 60, (int) secs % 60));
        line(ix, y + 69, t("supplied"), Math.round(Math.min(1, b.supplied) * 100) + "%");
        // settings (right column + bottom)
        int sx = x0 + 150, sw = x1 - 8 - sx;
        this.slider(c, "mixture", t("mixture"), sx, y, sw, mx, my, "%");
        this.fontRenderer.drawString(c.get("mixture") < 90 ? t("lean") : c.get("mixture") > 110 ? t("rich") : t("stoich"), sx, y + 27, Look.DIM_CREAM);
        this.slider(c, "flow", t("flow_limit"), sx, y + 38, sw, mx, my, " mB/s");
        this.cycle(c, "source", t("source"), sx, y + 76, sw, mx, my, new String[]{t("src.engine"), t("src.ship"), t("src.both")});
        this.cycle(c, "igniter", t("igniter"), sx, y + 100, sw, mx, my, new String[]{t("off"), t("electric")});
        // mixture curve hint
        double m = c.get("mixture") / 100.0;
        this.fontRenderer.drawString(t("mix_effect", Math.round(Supply.Burner.mixThrust(m) * 100), Math.round(m * 100)), x0 + 8, y + 126, Look.DIM_CREAM);
    }

    // ---------------------------------------------------------------- POWER
    void power(Supply.Host h, Supply.Elec e, int mx, int my, int x0, int y, int x1) {
        Cfg c = h.cfg();
        if (e == null) { this.fontRenderer.drawString(t("no_elec"), x0 + 8, y, Look.LABEL); return; }
        // dial: volts
        dial(x0 + 40, y + 34, 30, (float) (e.volts / Math.max(1, e.ratedV * 1.25)), String.format("%.0f V", e.volts), t("volts"));
        dial(x0 + 112, y + 34, 30, (float) Math.min(1, e.gotW / Math.max(1, e.demandW * 1.25)), Supply.fmt(e.gotW, "W"), t("power"));
        int ix = x0 + 156;
        line(ix, y, t("rated"), String.format("%.0f V", e.ratedV));
        line(ix, y + 11, t("amps"), String.format("%.2f A", e.amps));
        line(ix, y + 22, t("demand"), Supply.fmt(e.demandW, "W"));
        line(ix, y + 33, t("met"), Math.round(e.met * 100) + "%");
        line(ix, y + 44, t("buffer"), Supply.fmt(e.buffer, "J"));
        meter(ix, y + 56, x1 - 8, y + 62, (float) (e.buffer / Math.max(1, e.capacity)), 0xFF60B0FF);
        if (e.grandfathered) this.fontRenderer.drawString(t("grandfathered"), x0 + 8, y + 72, 0xFFE0C070);
        else if (c.on("tripped")) this.fontRenderer.drawString(t("tripped"), x0 + 8, y + 72, 0xFFFF6060);
        else if (e.met < 0.5 && e.demandW > 0) this.fontRenderer.drawString(t("brownout"), x0 + 8, y + 72, 0xFFFFA040);
        else this.fontRenderer.drawString(t("ok"), x0 + 8, y + 72, 0xFF70E070);
        this.cycle(c, "priority", t("priority"), x0 + 8, y + 86, 110, mx, my, new String[]{t("prio.0"), t("prio.1"), t("prio.2"), t("prio.3")});
        this.slider(c, "breaker", t("breaker"), x0 + 130, y + 86, x1 - 8 - (x0 + 130), mx, my, " A");
        boolean trip = c.on("tripped");
        Look.brass(this.fontRenderer, x0 + 130, y + 116, x1 - 8, y + 130, trip ? t("reset") : t("trip"), this.in(mx, my, x0 + 130, y + 116, x1 - 8, y + 130));
    }

    // ---------------------------------------------------------------- GRAPHS
    void graphs(Supply.Host h, int x0, int y, int x1) {
        int gw = (x1 - x0 - 24) / 2, gh = 54;
        Supply.Burner b = h.burner();
        Supply.Elec e = h.elec();
        if (b != null) {
            graph(x0 + 8, y, gw, gh, b.hThrust, 1, 0xFF6BD06B, t("g.thrust"), "%");
            graph(x0 + 16 + gw, y, gw, gh, b.hFlow, max(b.hFlow), 0xFFFFB050, t("g.flow"), "mB/s");
            graph(x0 + 8, y + gh + 18, gw, gh, b.hFuel, 1, 0xFFE0A060, t("g.fuel"), "%");
        }
        if (e != null) {
            graph(x0 + (b != null ? 16 + gw : 8), y + (b != null ? gh + 18 : 0), gw, gh, e.hPower, max(e.hPower), 0xFF60B0FF, t("g.power"), "W");
            if (b == null) graph(x0 + 16 + gw, y, gw, gh, e.hVolts, (float) Math.max(1, e.ratedV * 1.25), 0xFFD070FF, t("g.volts"), "V");
        }
    }

    static float max(float[] a) { float m = 1e-3f; for (float f : a) m = Math.max(m, f); return m * 1.15f; }

    void graph(int x, int y, int w, int h, float[] data, float max, int color, String title, String unit) {
        this.fontRenderer.drawString(title, x, y, Look.LABEL);
        int gy = y + 10;
        Gui.drawRect(x - 1, gy - 1, x + w + 1, gy + h + 1, Look.FRAME_DARK);
        Gui.drawRect(x, gy, x + w, gy + h, Look.WELL);
        for (int i = 1; i < 4; i++) Gui.drawRect(x, gy + h * i / 4, x + w, gy + h * i / 4 + 1, 0x20FFFFFF);
        int n = data.length;
        int prevY = -1;
        for (int i = 0; i < n; i++) {
            float v = data[i] / max;
            int px = x + i * w / n, ph = Math.round(Math.max(0, Math.min(1, v)) * (h - 2));
            int py = gy + h - 1 - ph;
            Gui.drawRect(px, py, px + Math.max(1, w / n), gy + h - 1, darker(color, 0.45f));
            Gui.drawRect(px, py, px + Math.max(1, w / n), py + 1, color);
            if (prevY >= 0 && Math.abs(prevY - py) > 1) Gui.drawRect(px, Math.min(prevY, py), px + 1, Math.max(prevY, py), color);
            prevY = py;
        }
        float last = data[n - 1];
        String v = unit.equals("%") ? Math.round(last * 100) + "%" : unit.equals("W") ? Supply.fmt(last, "W") : String.format("%.1f %s", last, unit);
        this.fontRenderer.drawString(v, x + w - this.fontRenderer.getStringWidth(v), y, color);
    }

    // ---------------------------------------------------------------- widgets
    void line(int x, int y, String label, String value) {
        this.fontRenderer.drawString(label, x, y, Look.DIM_CREAM);
        this.fontRenderer.drawString(this.fontRenderer.trimStringToWidth(value, this.tab == 0 ? 46 : 80), x + 62, y, Look.WELL_TEXT);
    }

    static void meter(int x0, int y0, int x1, int y1, float f, int color) {
        Gui.drawRect(x0 - 1, y0 - 1, x1 + 1, y1 + 1, Look.FRAME_DARK);
        Gui.drawRect(x0, y0, x1, y1, Look.WELL);
        Gui.drawRect(x0, y0, x0 + Math.round((x1 - x0) * Math.max(0, Math.min(1, f))), y1, color);
    }

    /** a half-round gauge with a needle (Create's gauges, our drawing) */
    void dial(int cx, int cy, int r, float f, String value, String label) {
        for (int a = 0; a <= 180; a += 3) {
            double rad = Math.toRadians(180 + a);
            int px = cx + (int) Math.round(Math.cos(rad) * r), py = cy + (int) Math.round(Math.sin(rad) * r);
            int c = a < 120 ? 0xFF50C060 : a < 155 ? 0xFFE0A030 : 0xFFE04040;
            Gui.drawRect(px - 1, py - 1, px + 1, py + 1, c);
        }
        double rad = Math.toRadians(180 + 180 * Math.max(0, Math.min(1, f)));
        for (int i = 0; i < r - 4; i++) {
            int px = cx + (int) Math.round(Math.cos(rad) * i), py = cy + (int) Math.round(Math.sin(rad) * i);
            Gui.drawRect(px, py, px + 1, py + 1, 0xFFF0E0C0);
        }
        Gui.drawRect(cx - 2, cy - 2, cx + 2, cy + 2, Look.BRASS);
        this.fontRenderer.drawString(value, cx - this.fontRenderer.getStringWidth(value) / 2, cy + 5, Look.WELL_TEXT);
        this.fontRenderer.drawString(label, cx - this.fontRenderer.getStringWidth(label) / 2, cy + 15, Look.DIM_CREAM);
    }

    void slider(Cfg c, String key, String label, int x, int y, int w, int mx, int my, String unit) {
        Cfg.Opt o = c.opt(key);
        if (o == null) return;
        this.fontRenderer.drawString(label, x, y, Look.LABEL);
        int v = c.get(key);
        Look.brass(this.fontRenderer, x, y + 10, x + 12, y + 24, "-", this.in(mx, my, x, y + 10, x + 12, y + 24));
        int t0 = x + 15, t1 = x + w - 15;
        Gui.drawRect(t0, y + 10, t1, y + 24, Look.WELL);
        float f = (v - o.min) / (float) Math.max(1, o.max - o.min);
        Gui.drawRect(t0 + 2, y + 21, t0 + 2 + Math.round((t1 - t0 - 4) * f), y + 23, Look.BRASS);
        String s = (key.equals("breaker") && v == 0) ? t("none") : v + unit;
        this.fontRenderer.drawString(s, (t0 + t1) / 2 - this.fontRenderer.getStringWidth(s) / 2, y + 12, Look.WELL_TEXT);
        Look.brass(this.fontRenderer, x + w - 12, y + 10, x + w, y + 24, "+", this.in(mx, my, x + w - 12, y + 10, x + w, y + 24));
    }

    void cycle(Cfg c, String key, String label, int x, int y, int w, int mx, int my, String[] names) {
        this.fontRenderer.drawString(label, x, y, Look.LABEL);
        int v = c.get(key);
        Look.brass(this.fontRenderer, x, y + 10, x + 12, y + 22, "<", this.in(mx, my, x, y + 10, x + 12, y + 22));
        Look.well(this.fontRenderer, x + 15, y + 10, x + w - 15, y + 22, names[Math.max(0, Math.min(names.length - 1, v))]);
        Look.brass(this.fontRenderer, x + w - 12, y + 10, x + w, y + 22, ">", this.in(mx, my, x + w - 12, y + 10, x + w, y + 22));
    }

    static int darker(int c, float f) {
        int r = (int) (((c >> 16) & 255) * f), g = (int) (((c >> 8) & 255) * f), b = (int) ((c & 255) * f);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    // ---------------------------------------------------------------- clicks
    void send(String key, int v) { Gizmos.NET.sendToServer(new Net.CfgSet(this.pos, key, Integer.toString(v))); }

    void step(Cfg c, String key, int dir, boolean shift) {
        Cfg.Opt o = c.opt(key);
        if (o == null) return;
        int stepBy = key.equals("mixture") ? 5 : key.equals("flow") || key.equals("breaker") ? (shift ? 50 : 10) : 1;
        int v = c.get(key) + dir * stepBy;
        if (o.kind == Cfg.Kind.ENUM || o.kind == Cfg.Kind.BOOL) v = ((c.get(key) + dir) % (o.max + 1) + o.max + 1) % (o.max + 1);
        v = Math.max(o.min, Math.min(o.max, v));
        c.setInt(key, v);
        this.send(key, v);
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) throws java.io.IOException {
        super.mouseClicked(mx, my, button);
        Supply.Host h = this.host();
        if (h == null) return;
        int x0 = this.left, y0 = this.top, x1 = x0 + W;
        int tx = x0 + 6;
        for (int i = 0; i < TABS.length; i++, tx += 65)
            if (this.in(mx, my, tx, y0 + 8, tx + 62, y0 + 22) && !(i == 0 && h.burner() == null)) { this.tab = i; click(); return; }
        if (this.in(mx, my, x1 - 62, y0 + 8, x1 - 6, y0 + 22)) { this.mc.displayGuiScreen(new Screens.CfgScreen(this.pos)); return; }
        Cfg c = h.cfg();
        boolean shift = isShiftKeyDown();
        int y = y0 + 50;
        if (this.tab == 0) {
            int sx = x0 + 150, sw = x1 - 8 - sx;
            this.stepper(c, "mixture", sx, y, sw, mx, my, shift, 24);
            this.stepper(c, "flow", sx, y + 38, sw, mx, my, shift, 24);
            this.stepper(c, "source", sx, y + 76, sw, mx, my, shift, 22);
            this.stepper(c, "igniter", sx, y + 100, sw, mx, my, shift, 22);
        } else if (this.tab == 1) {
            this.stepper(c, "priority", x0 + 8, y + 86, 110, mx, my, shift, 22);
            this.stepper(c, "breaker", x0 + 130, y + 86, x1 - 8 - (x0 + 130), mx, my, shift, 24);
            if (this.in(mx, my, x0 + 130, y + 116, x1 - 8, y + 130)) { int v = c.on("tripped") ? 0 : 1; c.setInt("tripped", v); this.send("tripped", v); click(); }
        }
    }

    void stepper(Cfg c, String key, int x, int y, int w, int mx, int my, boolean shift, int bottom) {
        if (this.in(mx, my, x, y + 10, x + 12, y + bottom)) { this.step(c, key, -1, shift); click(); }
        else if (this.in(mx, my, x + w - 12, y + 10, x + w, y + bottom)) { this.step(c, key, 1, shift); click(); }
    }

    static void click() {
        net.minecraft.client.Minecraft.getMinecraft().getSoundHandler().playSound(
                net.minecraft.client.audio.PositionedSoundRecord.getMasterRecord(net.minecraft.init.SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }
}
