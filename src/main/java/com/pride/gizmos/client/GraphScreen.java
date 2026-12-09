package com.pride.gizmos.client;

import com.pride.gizmos.Cfg;
import com.pride.gizmos.Control;
import com.pride.gizmos.Gizmos;
import com.pride.gizmos.Graph;
import com.pride.gizmos.Net;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Advanced Contraption Controller's editor, laid out like G&G's (written new): top bar (Save / Apply, title,
 * Templates / Linker / Grid), graph tabs (Main Graph, SCM Graph), node library with a search box and collapsible
 * coloured categories, a dotted canvas you pan (drag) and zoom (wheel), nodes with tinted headers, ".0" precision
 * button, inline sliders / toggles / dropdowns, orthogonal wires coloured by value type, minimap, zoom / node pill,
 * graph search; the SCM tab shows live ship numbers, an orbitable 3D ship and the autopilot settings.
 */
public class GraphScreen extends GuiScreen {
    // ---------------------------------------------------------------- library categories (G&G-like names, our own grouping)
    enum Lib {
        SYSTEM(0xFF8A939A, 0xFF2C3237), SENSORS(0xFF4A90E0, 0xFF1E2C42), FLOW(0xFFE59A3B, 0xFF3E2A1C), MATH(0xFF5AD28F, 0xFF1E3A2C),
        CURVES(0xFF5BC8D8, 0xFF1C3438), FLIGHT(0xFF7ED36A, 0xFF24402A), OUTPUTS(0xFFE25A68, 0xFF3C2228), EVENTS(0xFFE8E8E8, 0xFF34343C);
        final int bar, head;

        Lib(int bar, int head) { this.bar = bar; this.head = head; }
    }

    static Lib lib(Graph.Type t) {
        switch (t) {
            case CONST: return Lib.SYSTEM;
            case KEY: case AXIS: case SENSOR: case COMPONENT: case REDSTONE_IN: case LINK_IN: return Lib.SENSORS;
            case COMPARE: case AND: case OR: case NOT: case SWITCH: case TOGGLE: return Lib.FLOW;
            case PID: case SMOOTH: return Lib.CURVES;
            case RISING: case FALLING: case ON_CHANGE: case TIMER: case DELAY: case LATCH: case COUNTER: return Lib.EVENTS;
            case FLIGHT: case THRUSTERS: return Lib.FLIGHT;
            case COMPONENT_OUT: case LINK_OUT: case REDSTONE_OUT: case DISPLAY: return Lib.OUTPUTS;
            default: return Lib.MATH;
        }
    }

    static boolean boolOut(Graph.Type t) {
        return t == Graph.Type.KEY || t == Graph.Type.COMPARE || t == Graph.Type.AND || t == Graph.Type.OR || t == Graph.Type.NOT || t == Graph.Type.TOGGLE
                || t == Graph.Type.RISING || t == Graph.Type.FALLING || t == Graph.Type.ON_CHANGE || t == Graph.Type.TIMER || t == Graph.Type.DELAY || t == Graph.Type.LATCH;
    }

    static boolean boolIn(Graph.Type t, int i) {
        return t == Graph.Type.AND || t == Graph.Type.OR || t == Graph.Type.NOT || t == Graph.Type.TOGGLE || (t == Graph.Type.SWITCH && i == 0) || (t == Graph.Type.FLIGHT && i == 0)
                || t == Graph.Type.RISING || t == Graph.Type.FALLING || t == Graph.Type.DELAY || t == Graph.Type.LATCH || t == Graph.Type.TIMER || t == Graph.Type.COUNTER;
    }

    static final int NW = 150, HEAD = 16, ROW = 14, BAR = 20, TABS = 15;

    final BlockPos pos;
    Graph g = new Graph();
    int tab;
    // view
    double ox = 30, oy = 20, zoom = 1;
    boolean grid = true, sidebar = true;
    int side = 124;
    // interaction
    Graph.Node drag, selected;
    double dragDx, dragDy;
    boolean panning;
    int lastX, lastY;
    Graph.Node linkFrom;
    int linkPort;
    Graph.Node slideNode;
    int slideKind, slideIndex;          // 0 = input default, 1 = param
    double slideStart, slideRange;
    int slideX;
    long lastClick;
    GuiTextField edit, search, graphSearch;
    Graph.Node editNode;
    int editKind, editIndex;            // 0 input default, 1 param, 2 text
    // dropdown popup
    Graph.Node dropNode;
    String[] dropItems;
    int dropX, dropY;
    // modals
    int modal;                          // 0 none, 1 templates, 2 linker, 3 shortcuts
    final Map<Lib, Boolean> open = new EnumMap<>(Lib.class);
    int libScroll;
    // SCM view
    ShipModel model;
    float yaw = 35, pitch = 25, shipZoom = 1;
    boolean orbit;
    GuiTextField vehicle;
    String toast = "";
    long toastAt;
    long hoverStart;
    Graph.Type hoverType;

    public GraphScreen(BlockPos pos) {
        this.pos = pos;
        for (Lib l : Lib.values()) this.open.put(l, l != Lib.CURVES && l != Lib.OUTPUTS);
    }

    Control.AccTE acc() {
        TileEntity te = this.mc.world.getTileEntity(this.pos);
        return te instanceof Control.AccTE ? (Control.AccTE) te : null;
    }

    @Override
    public void initGui() {
        Control.AccTE a = this.acc();
        if (a == null) { this.mc.displayGuiScreen(null); return; }
        if (this.g.nodes.isEmpty() && !a.graph.nodes.isEmpty()) this.g = Graph.read(a.graph.write());
        Keyboard.enableRepeatEvents(true);
        this.search = new GuiTextField(1, this.fontRenderer, 5, BAR + 4, this.side - 12, 12);
        this.search.setEnableBackgroundDrawing(false);
        this.search.setMaxStringLength(32);
        this.graphSearch = new GuiTextField(2, this.fontRenderer, this.width - 96, BAR + TABS + 6, 80, 12);
        this.graphSearch.setEnableBackgroundDrawing(false);
        this.vehicle = new GuiTextField(3, this.fontRenderer, this.width - 150, BAR + TABS + 46, 138, 12);
        this.vehicle.setText(a.cfg().text("vehicle"));
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        if (this.model != null) this.model.free();
    }

    // ---------------------------------------------------------------- geometry
    int cx0() { return this.sidebar ? this.side : 6; }

    int cy0() { return BAR + TABS; }

    double sx(double gx) { return this.cx0() + (gx + this.ox) * this.zoom; }

    double sy(double gy) { return this.cy0() + (gy + this.oy) * this.zoom; }

    double gx(double sx) { return (sx - this.cx0()) / this.zoom - this.ox; }

    double gy(double sy) { return (sy - this.cy0()) / this.zoom - this.oy; }

    static int rows(Graph.Node n) { return n.type.in.length + n.type.params.length + (n.type.text != null ? 1 : 0) + n.type.out.length; }

    static int height(Graph.Node n) { return HEAD + 6 + rows(n) * ROW + 6; }

    /** node-space y of row r (0 = first row under the header) */
    static int rowY(int r) { return HEAD + 6 + r * ROW; }

    int inRow(Graph.Node n, int i) { return i; }

    int paramRow(Graph.Node n, int j) { return n.type.in.length + j; }

    int textRow(Graph.Node n) { return n.type.in.length + n.type.params.length; }

    int outRow(Graph.Node n, int o) { return n.type.in.length + n.type.params.length + (n.type.text != null ? 1 : 0) + o; }

    double[] inPort(Graph.Node n, int i) { return new double[]{n.x, n.y + rowY(this.inRow(n, i)) + ROW / 2.0}; }

    double[] outPort(Graph.Node n, int o) { return new double[]{n.x + NW, n.y + rowY(this.outRow(n, o)) + ROW / 2.0}; }

    boolean wired(Graph.Node n, int i) {
        for (Graph.Link l : this.g.links) if (l.to == n.id && l.toPort == i) return true;
        return false;
    }

    double[] live(Graph.Node n) {
        Control.AccTE a = this.acc();
        if (a == null) return n.live;
        Graph.Node t = a.graph.node(n.id);
        return t != null && t.type == n.type ? t.live : n.live;
    }

    String num(Graph.Node n, double v) {
        if (n.precise) return Double.toString(v);
        if (Math.abs(v - Math.rint(v)) < 1e-9 && Math.abs(v) < 1e7) return Long.toString(Math.round(v));
        return Math.abs(v) >= 100 ? String.format(Locale.ROOT, "%.1f", v) : String.format(Locale.ROOT, "%.2f", v);
    }

    /** slider span for a value: 0..1 for small values, else the next power of ten (negative values get a two-sided span) */
    static double span(double v) {
        double a = Math.abs(v), r = 1;
        while (r < a && r < 1e6) r *= 10;
        return r;
    }

    static double frac(double v) {
        double r = span(v);
        return v < 0 ? (v + r) / (2 * r) : v / r;
    }

    String[] enumItems(Graph.Node n) {
        switch (n.type) {
            case KEY: return Graph.KEYS;
            case AXIS: return Graph.AXES;
            case SENSOR: return Graph.SENSORS;
            case COMPONENT: case COMPONENT_OUT: {
                Control.AccTE a = this.acc();
                int c = a == null ? 0 : a.comps.size();
                String[] s = new String[Math.max(1, c)];
                if (c == 0) s[0] = "#1 -";
                for (int i = 0; i < c; i++) s[i] = "#" + (i + 1) + " " + this.mc.world.getBlockState(this.pos.add(a.comps.get(i))).getBlock().getLocalizedName();
                return s;
            }
            default: return null;
        }
    }

    boolean isEnum(Graph.Node n, int j) { return j == 0 && this.enumItems(n) != null; }

    // ---------------------------------------------------------------- drawing
    @Override
    public void drawScreen(int mx, int my, float pt) {
        Gui.drawRect(0, 0, this.width, this.height, Look.BG);
        if (this.tab == 0) this.drawCanvas(mx, my);
        else this.drawScm(mx, my);
        if (this.sidebar && this.tab == 0) this.drawLibrary(mx, my);
        this.drawTabs(mx, my);
        this.drawBar(mx, my);
        if (this.dropItems != null) this.drawDrop(mx, my);
        if (this.modal != 0) this.drawModal(mx, my);
        if (this.edit != null) { Look.round(this.edit.x - 3, this.edit.y - 3, this.edit.x + this.edit.width + 3, this.edit.y + this.edit.height, Look.FIELD, Look.ORANGE); this.edit.drawTextBox(); }
        if (!this.toast.isEmpty() && System.currentTimeMillis() - this.toastAt < 2500) {
            int w = this.fontRenderer.getStringWidth(this.toast) + 12;
            Look.round(this.width / 2 - w / 2, this.height - 46, this.width / 2 + w / 2, this.height - 32, 0xEE222A30, Look.ORANGE);
            this.fontRenderer.drawString(this.toast, this.width / 2 - w / 2 + 6, this.height - 43, Look.TEXT);
        }
        this.drawTooltip(mx, my);
    }

    void drawBar(int mx, int my) {
        Gui.drawRect(0, 0, this.width, BAR, Look.BAR);
        Gui.drawRect(0, BAR - 1, this.width, BAR, Look.PANEL_LINE);
        int x = 4;
        Look.button(this.fontRenderer, x, 3, x + 36, BAR - 3, I18n.format("gizmos.gui.save"), true, this.in(mx, my, x, 3, x + 36, BAR - 3));
        x += 40;
        Look.button(this.fontRenderer, x, 3, x + 38, BAR - 3, I18n.format("gizmos.gui.apply"), false, this.in(mx, my, x, 3, x + 38, BAR - 3));
        int left = x + 42;
        String[] right = this.rightButtons();
        int rx = this.width - 4;
        int[] rx0 = new int[right.length];
        for (int i = right.length - 1; i >= 0; i--) {
            int w = this.fontRenderer.getStringWidth(right[i]) + 14;
            rx0[i] = rx - w;
            rx -= w + 4;
        }
        for (int i = 0; i < right.length; i++) {
            int w = this.fontRenderer.getStringWidth(right[i]) + 14;
            Look.button(this.fontRenderer, rx0[i], 3, rx0[i] + w, BAR - 3, right[i], false, this.in(mx, my, rx0[i], 3, rx0[i] + w, BAR - 3));
        }
        // title only when it fits between the left and right buttons (small windows: no overlap)
        String title = I18n.format("tile.createlegacygizmos.advanced_contraption_controller.name");
        Control.AccTE a = this.acc();
        String status = a == null || a.status.isEmpty() ? "" : "  -  " + a.status;
        String full = title + status;
        int room = rx - left;
        String shown = this.fontRenderer.getStringWidth(full) + 8 <= room ? full : this.fontRenderer.getStringWidth(title) + 8 <= room ? title : "";
        if (!shown.isEmpty()) this.fontRenderer.drawString(shown, left + room / 2 - this.fontRenderer.getStringWidth(shown) / 2, 6, Look.TEXT);
    }

    String[] rightButtons() {
        return new String[]{I18n.format("gizmos.gui.grid", this.grid ? 16 : 0), I18n.format("gizmos.gui.templates"), I18n.format("gizmos.gui.linker")};
    }

    int rightButtonAt(int mx, int my) {
        if (my < 3 || my > BAR - 3) return -1;
        String[] right = this.rightButtons();
        int rx = this.width - 4;
        for (int i = right.length - 1; i >= 0; i--) {
            int w = this.fontRenderer.getStringWidth(right[i]) + 14;
            if (mx >= rx - w && mx < rx) return i;
            rx -= w + 4;
        }
        return -1;
    }

    void drawTabs(int mx, int my) {
        int y0 = BAR, y1 = BAR + TABS;
        Gui.drawRect(this.tab == 0 && this.sidebar ? this.side : 0, y0, this.width, y1, Look.PANEL);
        Gui.drawRect(this.tab == 0 && this.sidebar ? this.side : 0, y1 - 1, this.width, y1, Look.PANEL_LINE);
        int x = (this.tab == 0 && this.sidebar ? this.side : 0) + 4;
        String[] tabs = {I18n.format("gizmos.gui.main_graph"), I18n.format("gizmos.gui.scm_graph")};
        for (int i = 0; i < 2; i++) {
            int w = this.fontRenderer.getStringWidth(tabs[i]) + 16;
            boolean on = this.tab == i;
            Look.round(x, y0 + 2, x + w, y1 - 1, on ? 0xFF3A2C1C : 0xFF222A30, on ? Look.ORANGE : 0xFF3A464E);
            this.fontRenderer.drawString(tabs[i], x + 8, y0 + 4, on ? Look.TEXT : Look.DIM);
            x += w + 3;
        }
    }

    int tabAt(int mx, int my) {
        if (my < BAR || my > BAR + TABS) return -1;
        int x = (this.tab == 0 && this.sidebar ? this.side : 0) + 4;
        String[] tabs = {I18n.format("gizmos.gui.main_graph"), I18n.format("gizmos.gui.scm_graph")};
        for (int i = 0; i < 2; i++) {
            int w = this.fontRenderer.getStringWidth(tabs[i]) + 16;
            if (mx >= x && mx < x + w) return i;
            x += w + 3;
        }
        return -1;
    }

    // ---------------- node library
    List<Object> libRows() {
        List<Object> rows = new ArrayList<>();
        String q = this.search.getText().trim().toLowerCase(Locale.ROOT);
        for (Lib l : Lib.values()) {
            List<Graph.Type> ts = new ArrayList<>();
            for (Graph.Type t : Graph.Type.values())
                if (lib(t) == l && (q.isEmpty() || I18n.format("gizmos.node." + t.name().toLowerCase(Locale.ROOT)).toLowerCase(Locale.ROOT).contains(q))) ts.add(t);
            if (ts.isEmpty()) continue;
            rows.add(l);
            if (this.open.get(l) || !q.isEmpty()) rows.addAll(ts);
        }
        return rows;
    }

    void drawLibrary(int mx, int my) {
        int w = this.side;
        Gui.drawRect(0, BAR, w, this.height, Look.PANEL);
        Gui.drawRect(w - 1, BAR, w, this.height, Look.PANEL_LINE);
        // search box
        if (this.search.getText().isEmpty() && !this.search.isFocused()) this.fontRenderer.drawString(I18n.format("gizmos.gui.search_nodes"), 6, BAR + 6, Look.DIM);
        this.search.drawTextBox();
        Gui.drawRect(4, BAR + 17, w - 6, BAR + 18, Look.PANEL_LINE);
        this.fontRenderer.drawString(I18n.format("gizmos.gui.node_library"), 6, BAR + 23, Look.DIM);
        int y = BAR + 36 - this.libScroll;
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        this.scissor(0, BAR + 34, w, this.height - BAR - 34);
        for (Object o : this.libRows()) {
            if (o instanceof Lib) {
                Lib l = (Lib) o;
                Gui.drawRect(2, y, 4, y + 12, l.bar);
                this.fontRenderer.drawString((this.open.get(l) ? "v  " : ">  ") + I18n.format("gizmos.cat." + l.name().toLowerCase(Locale.ROOT)), 8, y + 2, Look.TEXT);
                y += 15;
            } else {
                Graph.Type t = (Graph.Type) o;
                boolean hover = mx < w - 6 && my >= y && my < y + 12 && my > BAR + 34;
                if (hover) Look.round(8, y - 1, w - 8, y + 12, 0xFF3A2C1C, Look.ORANGE);
                Gui.drawRect(12, y + 1, 14, y + 10, lib(t).bar);
                this.fontRenderer.drawString(I18n.format("gizmos.node." + t.name().toLowerCase(Locale.ROOT)).toUpperCase(Locale.ROOT), 18, y + 2, hover ? Look.TEXT : 0xFFC8CFD4);
                if (hover) this.fontRenderer.drawString("+", w - 16, y + 2, Look.ORANGE);
                y += 13;
            }
        }
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        // collapse handle
        Look.round(w - 4, this.height / 2 - 14, w + 6, this.height / 2 + 14, 0xFF222A30, 0xFF3A464E);
        this.fontRenderer.drawString("<", w - 1, this.height / 2 - 4, Look.DIM);
    }

    Object libAt(int mx, int my) {
        if (!this.sidebar || mx >= this.side - 6 || my < BAR + 34) return null;
        int y = BAR + 36 - this.libScroll;
        for (Object o : this.libRows()) {
            int h = o instanceof Lib ? 15 : 13;
            if (my >= y && my < y + h) return o;
            y += h;
        }
        return null;
    }

    // ---------------- canvas
    void drawCanvas(int mx, int my) {
        int x0 = this.cx0(), y0 = this.cy0();
        double step = 16 * this.zoom;
        if (step >= 6) {
            double sx = x0 + ((this.ox * this.zoom) % step + step) % step, sy = y0 + ((this.oy * this.zoom) % step + step) % step;
            for (double x = sx; x < this.width; x += step)
                for (double y = sy; y < this.height; y += step) Gui.drawRect((int) x, (int) y, (int) x + 1, (int) y + 1, Look.DOT);
        }
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        this.scissor(x0, y0, this.width - x0, this.height - y0);
        GlStateManager.pushMatrix();
        GlStateManager.translate(x0 + this.ox * this.zoom, y0 + this.oy * this.zoom, 0);
        GlStateManager.scale(this.zoom, this.zoom, 1);
        int gmx = (int) Math.floor(this.gx(mx)), gmy = (int) Math.floor(this.gy(my));
        // wires under nodes
        for (Graph.Link l : this.g.links) {
            Graph.Node a = this.g.node(l.from), c = this.g.node(l.to);
            if (a == null || c == null) continue;
            double[] p0 = this.outPort(a, l.fromPort), p1 = this.inPort(c, l.toPort);
            double[] lv = this.live(a);
            boolean hot = l.fromPort < lv.length && Math.abs(lv[l.fromPort]) > 1e-6;
            int col = boolOut(a.type) ? Look.RED : Look.GREEN;
            Look.wire(p0[0], p0[1], p1[0], p1[1], hot ? col : Look.darker(col, 0.6f), (float) (2 * this.zoom));
        }
        if (this.linkFrom != null) {
            double[] p0 = this.outPort(this.linkFrom, this.linkPort);
            Look.wire(p0[0], p0[1], gmx, gmy, 0xFFFFFFFF, (float) (2 * this.zoom));
        }
        String q = this.graphSearch.getText().trim().toLowerCase(Locale.ROOT);
        for (Graph.Node n : this.g.nodes) this.drawNode(n, gmx, gmy, !q.isEmpty() && I18n.format("gizmos.node." + n.type.name().toLowerCase(Locale.ROOT)).toLowerCase(Locale.ROOT).contains(q));
        GlStateManager.popMatrix();
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        // graph search (top right), zoom pill + help buttons (bottom left), minimap (bottom right)
        int gx0 = this.width - 100;
        Look.round(gx0, y0 + 3, this.width - 6, y0 + 17, Look.FIELD, Look.FIELD_EDGE);
        if (this.graphSearch.getText().isEmpty() && !this.graphSearch.isFocused()) this.fontRenderer.drawString(I18n.format("gizmos.gui.search_graph"), gx0 + 4, y0 + 6, Look.DIM);
        this.graphSearch.x = gx0 + 4;
        this.graphSearch.y = y0 + 6;
        this.graphSearch.drawTextBox();
        int by = this.height - 18;
        Look.round(x0 + 4, by, x0 + 18, by + 14, 0xFF222A30, 0xFF46535C);
        this.fontRenderer.drawString("?", x0 + 9, by + 3, Look.TEXT);
        String pill = I18n.format("gizmos.gui.zoom") + "  " + Math.round(this.zoom * 100) + "%   |   " + I18n.format("gizmos.gui.nodes") + ": " + this.g.nodes.size();
        int pw = this.fontRenderer.getStringWidth(pill) + 14;
        Look.round(x0 + 22, by, x0 + 22 + pw, by + 14, 0xFF1A2025, 0xFF46535C);
        this.fontRenderer.drawString(pill, x0 + 29, by + 3, Look.DIM);
        this.drawMinimap(mx, my);
    }

    void drawNode(Graph.Node n, int gmx, int gmy, boolean found) {
        int x = n.x, y = n.y, h = height(n);
        Lib l = lib(n.type);
        int edge = n == this.selected || n == this.drag ? Look.NODE_SEL : found ? Look.CYAN : Look.NODE_EDGE;
        if (n == this.selected) Look.round(x - 2, y - 2, x + NW + 2, y + h + 2, 0x403A2C1C, Look.ORANGE_DARK);
        Look.round(x, y, x + NW, y + h, Look.NODE, edge);
        Gui.drawRect(x + 1, y + 1, x + NW - 1, y + HEAD, l.head);
        Gui.drawRect(x + 1, y + HEAD, x + NW - 1, y + HEAD + 1, Look.darker(l.head, 0.7f));
        // star glyph, ".0" precision button, title
        Gui.drawRect(x + 6, y + 7, x + 9, y + 8, l.bar);
        Gui.drawRect(x + 7, y + 6, x + 8, y + 9, l.bar);
        Look.round(x + 13, y + 3, x + 27, y + 13, n.precise ? 0xFF3A2C1C : 0xFF1A2025, n.precise ? Look.ORANGE : 0xFF4A565E);
        this.fontRenderer.drawString(".0", x + 15, y + 4, Look.TEXT);
        this.fontRenderer.drawString(this.fontRenderer.trimStringToWidth(I18n.format("gizmos.node." + n.type.name().toLowerCase(Locale.ROOT)), NW - 36), x + 31, y + 4, Look.TEXT);
        double[] live = this.live(n);
        // inputs
        for (int i = 0; i < n.type.in.length; i++) {
            int ry = y + rowY(this.inRow(n, i));
            int col = boolIn(n.type, i) ? Look.RED : Look.GREEN;
            Look.port(x, ry + ROW / 2, col);
            String label = n.type.in[i];
            this.fontRenderer.drawString(label, x + 7, ry + 3, Look.TEXT);
            int lx = x + 10 + this.fontRenderer.getStringWidth(label);
            if (this.wired(n, i)) {
                if (n.type.cat == Graph.Cat.OUTPUT && i < live.length) {
                    String v = this.num(n, live[i]);
                    this.fontRenderer.drawString(v, x + NW - 6 - this.fontRenderer.getStringWidth(v), ry + 3, Look.DIM);
                }
            } else if (boolIn(n.type, i)) Look.toggle(x + NW - 34, ry + 1, x + NW - 5, ry + ROW - 1, n.d[i] > 0.5);
            else Look.slider(this.fontRenderer, Math.max(lx, x + 46), ry + 1, x + NW - 5, ry + ROW - 1, frac(n.d[i]), this.num(n, n.d[i]), Look.GREEN);
        }
        // parameters
        for (int j = 0; j < n.type.params.length; j++) {
            int ry = y + rowY(this.paramRow(n, j));
            String label = n.type.params[j];
            if (this.isEnum(n, j)) {
                String[] items = this.enumItems(n);
                int k = Math.max(0, Math.min(items.length - 1, (int) n.p[0] - (n.type == Graph.Type.COMPONENT || n.type == Graph.Type.COMPONENT_OUT ? 1 : 0)));
                Gui.drawRect(x + 5, ry + 2, x + 7, ry + ROW - 2, Look.BLUE);
                Look.dropdown(this.fontRenderer, x + 9, ry + 1, x + NW - 5, ry + ROW - 1, label, items[k]);
            } else {
                this.fontRenderer.drawString(label, x + 7, ry + 3, Look.TEXT);
                int lx = x + 10 + this.fontRenderer.getStringWidth(label);
                Look.slider(this.fontRenderer, Math.max(lx, x + 46), ry + 1, x + NW - 5, ry + ROW - 1, frac(n.p[j]), this.num(n, n.p[j]), Look.GREEN);
            }
        }
        if (n.type.text != null) {
            int ry = y + rowY(this.textRow(n));
            Look.round(x + 5, ry + 1, x + NW - 5, ry + ROW - 1, Look.FIELD, Look.FIELD_EDGE);
            String s = n.s.isEmpty() ? n.type.text : n.s;
            this.fontRenderer.drawString(this.fontRenderer.trimStringToWidth(s, NW - 16), x + 9, ry + 3, n.s.isEmpty() ? Look.DIM : Look.TEXT);
        }
        // outputs
        for (int o = 0; o < n.type.out.length; o++) {
            int ry = y + rowY(this.outRow(n, o));
            int col = boolOut(n.type) ? Look.RED : Look.GREEN;
            String label = n.type.out[o];
            String v = o < live.length ? this.num(n, live[o]) : "";
            this.fontRenderer.drawString(label, x + NW - 8 - this.fontRenderer.getStringWidth(label), ry + 3, Look.TEXT);
            this.fontRenderer.drawString(v, x + 7, ry + 3, Look.DIM);
            Look.port(x + NW, ry + ROW / 2, col);
        }
    }

    void drawMinimap(int mx, int my) {
        int w = Math.min(96, this.width / 6), h = Math.min(64, this.height / 5), x1 = this.width - 6, y1 = this.height - 6, x0 = x1 - w, y0 = y1 - h;
        Look.round(x0, y0, x1, y1, 0xEE1A2025, 0xFF46535C);
        String reset = I18n.format("gizmos.gui.reset");
        // small windows: the title gives way to RESET instead of running into it
        this.fontRenderer.drawString(this.fontRenderer.trimStringToWidth(I18n.format("gizmos.gui.minimap"), Math.max(0, w - 12 - this.fontRenderer.getStringWidth(reset))), x0 + 4, y0 + 3, Look.DIM);
        this.fontRenderer.drawString(reset, x1 - 4 - this.fontRenderer.getStringWidth(reset), y0 + 3, Look.TEXT);
        if (this.g.nodes.isEmpty()) return;
        int ax = Integer.MAX_VALUE, ay = Integer.MAX_VALUE, bx = Integer.MIN_VALUE, by = Integer.MIN_VALUE;
        for (Graph.Node n : this.g.nodes) { ax = Math.min(ax, n.x); ay = Math.min(ay, n.y); bx = Math.max(bx, n.x + NW); by = Math.max(by, n.y + height(n)); }
        double vx0 = this.gx(this.cx0()), vy0 = this.gy(this.cy0()), vx1 = this.gx(this.width), vy1 = this.gy(this.height);
        ax = (int) Math.min(ax, vx0); ay = (int) Math.min(ay, vy0); bx = (int) Math.max(bx, vx1); by = (int) Math.max(by, vy1);
        double s = Math.min((w - 8) / (double) Math.max(1, bx - ax), (h - 16) / (double) Math.max(1, by - ay));
        int ix = x0 + 4, iy = y0 + 13;
        for (Graph.Node n : this.g.nodes)
            Gui.drawRect(ix + (int) ((n.x - ax) * s), iy + (int) ((n.y - ay) * s), ix + (int) ((n.x + NW - ax) * s) + 1, iy + (int) ((n.y + height(n) - ay) * s) + 1, lib(n.type).bar);
        int rx0 = ix + (int) ((vx0 - ax) * s), ry0 = iy + (int) ((vy0 - ay) * s), rx1 = ix + (int) ((vx1 - ax) * s), ry1 = iy + (int) ((vy1 - ay) * s);
        Gui.drawRect(rx0, ry0, rx1, ry0 + 1, Look.ORANGE);
        Gui.drawRect(rx0, ry1 - 1, rx1, ry1, Look.ORANGE);
        Gui.drawRect(rx0, ry0, rx0 + 1, ry1, Look.ORANGE);
        Gui.drawRect(rx1 - 1, ry0, rx1, ry1, Look.ORANGE);
    }

    void drawDrop(int mx, int my) {
        int w = 120, h = this.dropItems.length * 12 + 4;
        int x0 = Math.min(this.dropX, this.width - w - 4), y0 = Math.min(this.dropY, this.height - h - 4);
        Look.round(x0, y0, x0 + w, y0 + h, 0xF0161C20, Look.FIELD_EDGE);
        for (int i = 0; i < this.dropItems.length; i++) {
            int y = y0 + 2 + i * 12;
            if (mx >= x0 && mx < x0 + w && my >= y && my < y + 12) Gui.drawRect(x0 + 1, y, x0 + w - 1, y + 12, 0xFF3A2C1C);
            this.fontRenderer.drawString(this.fontRenderer.trimStringToWidth(this.dropItems[i], w - 8), x0 + 4, y + 2, Look.TEXT);
        }
    }

    /** the G&G-style modal: yellow title bar, dark checkered body, buttons, grey footer hint */
    void drawModal(int mx, int my) {
        Gui.drawRect(0, 0, this.width, this.height, 0x90000000);
        String title, foot;
        List<String> items = new ArrayList<>();
        if (this.modal == 1) {
            title = I18n.format("gizmos.gui.templates").toUpperCase(Locale.ROOT);
            foot = I18n.format("gizmos.gui.template_hint");
            items.addAll(Arrays.asList(I18n.format("gizmos.gui.template_blank"), I18n.format("gizmos.gui.template_alt"), I18n.format("gizmos.gui.template_groups"), I18n.format("gizmos.gui.template_hover")));
        } else if (this.modal == 2) {
            title = I18n.format("gizmos.gui.linker").toUpperCase(Locale.ROOT);
            foot = I18n.format("gizmos.gui.no_components");
            Control.AccTE a = this.acc();
            if (a != null) for (int i = 0; i < a.comps.size(); i++)
                items.add("#" + (i + 1) + "  " + this.mc.world.getBlockState(this.pos.add(a.comps.get(i))).getBlock().getLocalizedName());
        } else {
            title = I18n.format("gizmos.gui.shortcuts").toUpperCase(Locale.ROOT);
            foot = "";
            for (int i = 1; i <= 8; i++) items.add(I18n.format("gizmos.gui.shortcut" + i));
        }
        int w = Math.min(this.width - 20, 230), rowsH = Math.max(1, items.size()) * 22 + 12;
        int x0 = this.width / 2 - w / 2, y0 = Math.max(8, this.height / 2 - (rowsH + 34) / 2), x1 = x0 + w, y1 = y0 + rowsH + 34;
        Gui.drawRect(x0 - 1, y0 - 1, x1 + 1, y1 + 1, 0xFF0A0A0A);
        Gui.drawRect(x0, y0, x1, y0 + 14, 0xFFE2B866);
        Gui.drawRect(x0, y0 + 14, x1, y0 + 15, 0xFF8E6A2A);
        this.fontRenderer.drawString(title, (x0 + x1) / 2 - this.fontRenderer.getStringWidth(title) / 2, y0 + 3, 0xFFFFFFFF);
        this.fontRenderer.drawString("x", x1 - 9, y0 + 3, 0xFFFFFFFF);
        Gui.drawRect(x0, y0 + 15, x1, y1 - 12, 0xFF2A2A2A);
        for (int yy = y0 + 17; yy < y1 - 13; yy += 2) for (int xx = x0 + ((yy / 2) % 2) * 2; xx < x1; xx += 4) Gui.drawRect(xx, yy, xx + 1, yy + 1, 0xFF323232);
        for (int i = 0; i < items.size(); i++) {
            int y = y0 + 21 + i * 22;
            boolean hover = mx >= x0 + 20 && mx < x1 - 20 && my >= y && my < y + 18;
            Gui.drawRect(x0 + 20, y, x1 - 20, y + 18, 0xFF161616);
            Gui.drawRect(x0 + 21, y + 1, x1 - 21, y + 17, hover && this.modal == 1 ? 0xFF3C3C3C : 0xFF2E2E2E);
            String s = this.fontRenderer.trimStringToWidth(items.get(i), w - 48);
            this.fontRenderer.drawString(s, (x0 + x1) / 2 - this.fontRenderer.getStringWidth(s) / 2, y + 5, Look.TEXT);
        }
        if (items.isEmpty()) this.fontRenderer.drawString(foot, x0 + 22, y0 + 26, Look.DIM);
        Gui.drawRect(x0, y1 - 12, x1, y1, 0xFFB4B4B4);
        String f = this.fontRenderer.trimStringToWidth(foot, w - 6);
        if (!items.isEmpty()) this.fontRenderer.drawString(f, (x0 + x1) / 2 - this.fontRenderer.getStringWidth(f) / 2, y1 - 10, 0xFF202020);
    }

    int modalItemAt(int mx, int my) {
        int n = this.modal == 1 ? 4 : 0;
        int w = Math.min(this.width - 20, 230), rowsH = Math.max(1, n) * 22 + 12;
        int x0 = this.width / 2 - w / 2, y0 = Math.max(8, this.height / 2 - (rowsH + 34) / 2);
        if (mx > x0 + w - 12 && mx < x0 + w && my >= y0 && my < y0 + 14) return -2;      // the x
        for (int i = 0; i < n; i++) {
            int y = y0 + 21 + i * 22;
            if (mx >= x0 + 20 && mx < x0 + w - 20 && my >= y && my < y + 18) return i;
        }
        return -1;
    }

    // ---------------- SCM tab
    void drawScm(int mx, int my) {
        Control.AccTE a = this.acc();
        NBTTagCompound t = a == null ? new NBTTagCompound() : a.tele;
        int top = BAR + TABS, lw = Math.min(150, this.width / 4), rw = Math.min(160, this.width / 3);
        // left: simulation list
        Gui.drawRect(0, top, lw, this.height, Look.PANEL);
        Gui.drawRect(lw - 1, top, lw, this.height, Look.PANEL_LINE);
        this.fontRenderer.drawString(I18n.format("gizmos.gui.simulation"), 6, top + 5, Look.TEXT);
        String[][] rows = {
                {"gizmos.scm.attached", Boolean.toString(t.getBoolean("Attached"))}, {"gizmos.scm.on_ship", Boolean.toString(t.getBoolean("OnShip"))},
                {"gizmos.scm.running", Boolean.toString(t.getBoolean("Running"))}, {"gizmos.scm.thrusters", "" + t.getInteger("Thrusters")},
                {"gizmos.scm.rcs", "" + t.getInteger("Rcs")}, {"gizmos.scm.bearings", "" + t.getInteger("Bearings")},
                {"gizmos.scm.engines", "" + t.getInteger("Engines")}, {"gizmos.scm.mass", f2(t.getDouble("Mass")) + " t"},
                {"gizmos.scm.weight", f2(t.getDouble("Weight")) + " kN"}, {"gizmos.scm.lift", f2(t.getDouble("Lift")) + " kN"},
                {"gizmos.scm.alt", f2(t.getDouble("Alt"))}, {"gizmos.scm.speed", f2(t.getDouble("Speed"))}, {"gizmos.scm.vs", f2(t.getDouble("VS"))},
                {"gizmos.scm.yaw", f2(t.getDouble("Heading"))}, {"gizmos.scm.pitch", f2(t.getDouble("Pitch"))}, {"gizmos.scm.roll", f2(t.getDouble("Roll"))},
                {"gizmos.scm.com_x", f2(t.getDouble("ComX"))}, {"gizmos.scm.com_y", f2(t.getDouble("ComY"))}, {"gizmos.scm.com_z", f2(t.getDouble("ComZ"))},
                {"gizmos.scm.alt_hold", t.getBoolean("AltHold") ? f2(t.getDouble("AltTarget")) : "off"},
                {"gizmos.scm.stop", t.getString("Stop") + " (" + t.getInteger("Stops") + ")"}};
        int y = top + 20;
        for (String[] r : rows) {
            if (y > this.height - 12) break;
            String v = this.fontRenderer.trimStringToWidth(r[1], lw / 2 - 4);
            int vw = this.fontRenderer.getStringWidth(v);
            this.fontRenderer.drawString(this.fontRenderer.trimStringToWidth(I18n.format(r[0]), lw - 18 - vw), 6, y, Look.DIM);
            this.fontRenderer.drawString(v, lw - 8 - vw, y, Look.TEXT);
            y += 11;
        }
        // centre: live 3D ship
        int cx0 = lw + 4, cx1 = this.width - rw - 4, cy0 = top + 4, cy1 = this.height - 16;
        Look.round(cx0, cy0, cx1, cy1, 0xFF06090C, Look.PANEL_LINE);
        if (this.model == null) this.model = ShipModel.build(this.mc.world, this.pos, 12, BlockPos.ORIGIN.down(100000));
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GlStateManager.pushMatrix();
        GlStateManager.translate((cx0 + cx1) / 2.0, (cy0 + cy1) / 2.0, 200);
        float sc = Math.min(cx1 - cx0, cy1 - cy0) / 26f * this.shipZoom;
        GlStateManager.scale(sc, -sc, sc);
        GlStateManager.rotate(this.pitch, 1, 0, 0);
        GlStateManager.rotate(this.yaw, 0, 1, 0);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        this.scissor(cx0 + 1, cy0 + 1, cx1 - cx0 - 2, cy1 - cy0 - 2);
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
        GlStateManager.enableDepth();
        RenderHelper.disableStandardItemLighting();
        this.mc.entityRenderer.disableLightmap();
        this.model.draw(-1, 1);
        this.mc.entityRenderer.enableLightmap();
        if (a != null) for (int i = 0; i < a.comps.size(); i++) this.model.marker(a.comps.get(i), i + 1);
        this.model.marker(BlockPos.ORIGIN, 0);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GlStateManager.popMatrix();
        GL11.glPopAttrib();
        GlStateManager.enableTexture2D();
        GlStateManager.disableDepth();
        GlStateManager.color(1, 1, 1, 1);
        this.fontRenderer.drawString(this.fontRenderer.trimStringToWidth(I18n.format("gizmos.gui.scm_hint"), cx1 - cx0 - 6), cx0 + 4, this.height - 12, Look.DIM);
        // right: configuration card
        int rx0 = this.width - rw, rx1 = this.width - 6;
        Gui.drawRect(rx0 - 2, top, this.width, this.height, Look.PANEL);
        Look.round(rx0, top + 4, rx1, top + 30, 0xFF1A2025, 0xFF46535C);
        Gui.drawRect(rx0 + 4, top + 8, rx0 + 6, top + 26, Look.CYAN);
        this.fontRenderer.drawString(this.fontRenderer.trimStringToWidth(I18n.format("gizmos.gui.scm_config"), rw - 18), rx0 + 10, top + 8, Look.TEXT);
        this.fontRenderer.drawString(this.fontRenderer.trimStringToWidth(I18n.format("gizmos.gui.scm_sub"), rw - 18), rx0 + 10, top + 18, Look.DIM);
        this.fontRenderer.drawString(I18n.format("gizmos.gui.vehicle_name"), rx0 + 2, top + 35, Look.DIM);
        Look.round(rx0, top + 44, rx1, top + 58, 0xFF050505, 0xFFCCCCCC);
        this.vehicle.x = rx0 + 4; this.vehicle.y = top + 47; this.vehicle.width = rw - 14;
        this.vehicle.drawTextBox();
        Cfg c = a == null ? null : a.cfg();
        int by = top + 62;
        Look.button(this.fontRenderer, rx0, by, rx1, by + 14, I18n.format("gizmos.gui.apply_name"), false, this.in(mx, my, rx0, by, rx1, by + 14));
        by += 20;
        this.fontRenderer.drawString(I18n.format("gizmos.cfg.autopilot"), rx0 + 2, by + 3, Look.TEXT);
        Look.toggle(rx1 - 30, by, rx1, by + 14, c != null && c.on("autopilot"));
        by += 18;
        this.fontRenderer.drawString(I18n.format("gizmos.cfg.computer"), rx0 + 2, by + 3, Look.TEXT);
        Look.toggle(rx1 - 30, by, rx1, by + 14, c != null && c.on("computer"));
        by += 18;
        if (c != null) {
            Look.slider(this.fontRenderer, rx0, by, rx1, by + 14, (c.get("cruise") - 8) / 112.0, I18n.format("gizmos.cfg.cruise") + " " + c.get("cruise"), Look.GREEN);
            by += 18;
            Look.slider(this.fontRenderer, rx0, by, rx1, by + 14, (c.get("speed") - 2) / 38.0, I18n.format("gizmos.cfg.speed") + " " + c.get("speed"), Look.GREEN);
            by += 20;
        }
        this.fontRenderer.drawString(I18n.format("gizmos.gui.schedule"), rx0 + 2, by, Look.DIM);
        by += 11;
        Look.round(rx0, by, rx1, Math.min(this.height - 20, by + 12 * Math.max(1, a == null ? 1 : a.stops.size()) + 4), 0xFF101418, Look.PANEL_LINE);
        if (a != null) for (int i = 0; i < a.stops.size() && by + 14 + i * 12 < this.height - 20; i++) {
            boolean cur = i == Math.floorMod(a.stop, a.stops.size());
            this.fontRenderer.drawString((cur ? "> " : "  ") + a.stops.get(i) + "  " + a.waits.get(i) + " s", rx0 + 4, by + 3 + i * 12, cur ? Look.ORANGE : Look.TEXT);
        }
        String saved = I18n.format("gizmos.gui.saved_with");
        this.fontRenderer.drawString(this.fontRenderer.trimStringToWidth(saved, rw - 4), rx0 + 2, this.height - 12, Look.DIM);
    }

    static String f2(double v) { return Double.isNaN(v) ? "-" : String.format(Locale.ROOT, "%.2f", v); }

    void drawTooltip(int mx, int my) {
        Object o = this.tab == 0 && this.modal == 0 ? this.libAt(mx, my) : null;
        Graph.Type t = o instanceof Graph.Type ? (Graph.Type) o : null;
        if (t != this.hoverType) { this.hoverType = t; this.hoverStart = System.currentTimeMillis(); }
        if (t != null && System.currentTimeMillis() - this.hoverStart > 400) {
            String k = "gizmos.node." + t.name().toLowerCase(Locale.ROOT);
            this.drawHoveringText(Arrays.asList(I18n.format(k), "§7" + I18n.format(k + ".tip")), mx, my);
        }
    }

    // ---------------------------------------------------------------- input
    boolean in(int mx, int my, int x0, int y0, int x1, int y1) { return mx >= x0 && mx < x1 && my >= y0 && my < y1; }

    void scissor(int x, int y, int w, int h) {
        ScaledResolution sr = new ScaledResolution(this.mc);
        int f = sr.getScaleFactor();
        GL11.glScissor(x * f, this.mc.displayHeight - (y + h) * f, Math.max(0, w * f), Math.max(0, h * f));
    }

    Graph.Node nodeAt(double gx, double gy) {
        for (int i = this.g.nodes.size() - 1; i >= 0; i--) {
            Graph.Node n = this.g.nodes.get(i);
            if (gx >= n.x - 5 && gx < n.x + NW + 5 && gy >= n.y && gy < n.y + height(n)) return n;
        }
        return null;
    }

    void toast(String key, Object... args) { this.toast = I18n.format(key, args); this.toastAt = System.currentTimeMillis(); }

    void save(boolean close) {
        Gizmos.NET.sendToServer(new Net.GraphSave(this.pos, this.g.write()));
        this.toast("gizmos.gui.saved", this.g.nodes.size());
        if (close) this.mc.displayGuiScreen(null);
    }

    void setCfg(String key, String value) {
        Control.AccTE a = this.acc();
        if (a != null) a.cfg().set(key, value);
        Gizmos.NET.sendToServer(new Net.CfgSet(this.pos, key, value));
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) throws IOException {
        if (this.edit != null) {
            if (this.edit.mouseClicked(mx, my, button)) return;
            this.commitEdit();
        }
        if (this.modal != 0) {
            int i = this.modalItemAt(mx, my);
            if (i >= 0 && this.modal == 1) { this.g = Graph.template(i); this.ox = 30; this.oy = 20; this.zoom = 1; this.toast("gizmos.gui.template_loaded"); }
            this.modal = 0;
            return;
        }
        if (this.dropItems != null) {
            int w = 120, x0 = Math.min(this.dropX, this.width - w - 4), y0 = Math.min(this.dropY, this.height - this.dropItems.length * 12 - 8);
            if (mx >= x0 && mx < x0 + w && my >= y0 + 2 && my < y0 + 2 + this.dropItems.length * 12) {
                int k = (my - y0 - 2) / 12;
                this.dropNode.p[0] = k + (this.dropNode.type == Graph.Type.COMPONENT || this.dropNode.type == Graph.Type.COMPONENT_OUT ? 1 : 0);
            }
            this.dropItems = null;
            return;
        }
        // top bar
        if (my < BAR) {
            if (this.in(mx, my, 4, 3, 40, BAR - 3)) this.save(false);
            else if (this.in(mx, my, 44, 3, 82, BAR - 3)) this.save(false);
            else {
                int r = this.rightButtonAt(mx, my);
                if (r == 0) this.grid = !this.grid;
                else if (r == 1) this.modal = 1;
                else if (r == 2) this.modal = 2;
            }
            return;
        }
        int t = this.tabAt(mx, my);
        if (t >= 0) { this.tab = t; return; }
        if (this.tab == 1) { this.scmClick(mx, my, button); return; }
        // library
        if (this.sidebar && mx >= this.side - 4 && mx < this.side + 6 && Math.abs(my - this.height / 2) < 14) { this.sidebar = false; return; }
        if (!this.sidebar && mx < 8 && Math.abs(my - this.height / 2) < 14) { this.sidebar = true; return; }
        if (this.sidebar && mx < this.side) {
            this.search.mouseClicked(mx, my, button);
            Object o = this.libAt(mx, my);
            if (o instanceof Lib) this.open.put((Lib) o, !this.open.get(o));
            else if (o instanceof Graph.Type) {
                double gx = this.gx((this.cx0() + this.width) / 2.0) - NW / 2.0, gy = this.gy((this.cy0() + this.height) / 2.0) - 30;
                Graph.Node n = this.g.add((Graph.Type) o, (int) this.snap(gx), (int) this.snap(gy));
                this.selected = n;
            }
            return;
        }
        // graph search / help / minimap reset
        this.graphSearch.mouseClicked(mx, my, button);
        if (this.in(mx, my, this.width - 100, this.cy0() + 3, this.width - 6, this.cy0() + 17)) return;
        int by = this.height - 18;
        if (this.in(mx, my, this.cx0() + 4, by, this.cx0() + 18, by + 14)) { this.modal = 3; return; }
        int mw = Math.min(96, this.width / 6), mh = Math.min(64, this.height / 5);
        if (this.in(mx, my, this.width - 6 - mw, this.height - 6 - mh, this.width - 6, this.height - 6)) {
            if (my < this.height - 6 - mh + 12) { this.ox = 30; this.oy = 20; this.zoom = 1; }
            return;
        }
        double gx = this.gx(mx), gy = this.gy(my);
        Graph.Node n = this.nodeAt(gx, gy);
        if (n == null) {
            this.selected = null;
            this.panning = true;
            this.lastX = mx; this.lastY = my;
            return;
        }
        this.selected = n;
        // ports
        for (int o = 0; o < n.type.out.length; o++) {
            double[] p = this.outPort(n, o);
            if (Math.abs(gx - p[0]) <= 6 && Math.abs(gy - p[1]) <= 6) { this.linkFrom = n; this.linkPort = o; return; }
        }
        for (int i = 0; i < n.type.in.length; i++) {
            double[] p = this.inPort(n, i);
            if (Math.abs(gx - p[0]) <= 6 && Math.abs(gy - p[1]) <= 6) {
                final int port = i;
                if (button == 1) this.g.links.removeIf(l -> l.to == n.id && l.toPort == port);
                return;
            }
        }
        double ly = gy - n.y;
        if (ly < HEAD) {
            if (button == 1) { this.g.remove(n); this.selected = null; return; }
            if (gx - n.x >= 13 && gx - n.x < 27) { n.precise = !n.precise; return; }
            this.drag = n;
            this.dragDx = gx - n.x;
            this.dragDy = gy - n.y;
            this.g.nodes.remove(n);
            this.g.nodes.add(n);
            return;
        }
        int r = (int) Math.floor((ly - HEAD - 6) / ROW);
        boolean dbl = System.currentTimeMillis() - this.lastClick < 300;
        this.lastClick = System.currentTimeMillis();
        if (r >= 0 && r < n.type.in.length && !this.wired(n, r)) {
            if (boolIn(n.type, r)) { n.d[r] = n.d[r] > 0.5 ? 0 : 1; return; }
            if (dbl) { this.startEdit(n, 0, r, this.num(n, n.d[r])); return; }
            this.startSlide(n, 0, r, n.d[r], mx);
            return;
        }
        int j = r - n.type.in.length;
        if (j >= 0 && j < n.type.params.length) {
            if (this.isEnum(n, j)) { this.dropNode = n; this.dropItems = this.enumItems(n); this.dropX = mx; this.dropY = my + 4; return; }
            if (dbl) { this.startEdit(n, 1, j, this.num(n, n.p[j])); return; }
            this.startSlide(n, 1, j, n.p[j], mx);
            return;
        }
        if (j == n.type.params.length && n.type.text != null) this.startEdit(n, 2, 0, n.s);
    }

    void startSlide(Graph.Node n, int kind, int index, double v, int mx) {
        this.slideNode = n;
        this.slideKind = kind;
        this.slideIndex = index;
        this.slideStart = v;
        this.slideRange = v < 0 ? 2 * span(v) : span(v);
        this.slideX = mx;
    }

    double snap(double v) { return this.grid ? Math.round(v / 16.0) * 16 : Math.round(v); }

    void startEdit(Graph.Node n, int kind, int index, String text) {
        int row = kind == 0 ? this.inRow(n, index) : kind == 1 ? this.paramRow(n, index) : this.textRow(n);
        int x = (int) this.sx(n.x + 6), y = (int) this.sy(n.y + rowY(row) + 2);
        this.edit = new GuiTextField(9, this.fontRenderer, x, y, (int) ((NW - 12) * this.zoom), 12);
        this.edit.setMaxStringLength(64);
        this.edit.setText(text);
        this.edit.setFocused(true);
        this.editNode = n;
        this.editKind = kind;
        this.editIndex = index;
    }

    void commitEdit() {
        if (this.edit == null) return;
        String t = this.edit.getText().trim();
        try {
            if (this.editKind == 2) this.editNode.s = t;
            else if (this.editKind == 1) this.editNode.p[this.editIndex] = Double.parseDouble(t);
            else this.editNode.d[this.editIndex] = Double.parseDouble(t);
        } catch (NumberFormatException ignored) { }
        this.edit = null;
    }

    void scmClick(int mx, int my, int button) {
        int top = BAR + TABS, lw = Math.min(150, this.width / 4), rw = Math.min(160, this.width / 3);
        int rx0 = this.width - rw, rx1 = this.width - 6;
        this.vehicle.mouseClicked(mx, my, button);
        int by = top + 62;
        if (this.in(mx, my, rx0, by, rx1, by + 14)) { this.setCfg("vehicle", this.vehicle.getText()); this.toast("gizmos.gui.name_applied"); return; }
        by += 20;
        Control.AccTE a = this.acc();
        Cfg c = a == null ? null : a.cfg();
        if (c == null) return;
        if (this.in(mx, my, rx1 - 30, by, rx1, by + 14)) { this.setCfg("autopilot", c.on("autopilot") ? "0" : "1"); return; }
        by += 18;
        if (this.in(mx, my, rx1 - 30, by, rx1, by + 14)) { this.setCfg("computer", c.on("computer") ? "0" : "1"); return; }
        by += 18;
        if (this.in(mx, my, rx0, by, rx1, by + 14)) { this.setCfg("cruise", Integer.toString(8 + (int) Math.round((mx - rx0) / (double) (rx1 - rx0) * 112))); return; }
        by += 18;
        if (this.in(mx, my, rx0, by, rx1, by + 14)) { this.setCfg("speed", Integer.toString(2 + (int) Math.round((mx - rx0) / (double) (rx1 - rx0) * 38))); return; }
        if (mx > lw && mx < rx0) { this.orbit = true; this.lastX = mx; this.lastY = my; }
    }

    @Override
    protected void mouseClickMove(int mx, int my, int button, long time) {
        if (this.orbit) {
            this.yaw += (mx - this.lastX) * 1.2f;
            this.pitch = Math.max(-89, Math.min(89, this.pitch + (my - this.lastY) * 1.2f));
            this.lastX = mx; this.lastY = my;
            return;
        }
        if (this.slideNode != null) {
            double w = (NW - 50) * this.zoom;
            double v = this.slideStart + (mx - this.slideX) / w * this.slideRange * (isShiftKeyDown() ? 0.1 : 1);
            v = Math.round(v * 1000) / 1000.0;
            if (this.slideKind == 0) this.slideNode.d[this.slideIndex] = v; else this.slideNode.p[this.slideIndex] = v;
            return;
        }
        if (this.drag != null) {
            this.drag.x = (int) this.snap(this.gx(mx) - this.dragDx);
            this.drag.y = (int) this.snap(this.gy(my) - this.dragDy);
        } else if (this.panning) {
            this.ox += (mx - this.lastX) / this.zoom;
            this.oy += (my - this.lastY) / this.zoom;
            this.lastX = mx; this.lastY = my;
        }
    }

    @Override
    protected void mouseReleased(int mx, int my, int state) {
        if (this.linkFrom != null) {
            double gx = this.gx(mx), gy = this.gy(my);
            Graph.Node n = this.nodeAt(gx, gy);
            if (n != null && n != this.linkFrom) {
                for (int i = 0; i < n.type.in.length; i++) {
                    double[] p = this.inPort(n, i);
                    if (Math.abs(gx - p[0]) <= 10 && Math.abs(gy - p[1]) <= 7) { this.g.link(this.linkFrom.id, this.linkPort, n.id, i); break; }
                }
            }
        }
        this.linkFrom = null;
        this.drag = null;
        this.panning = false;
        this.slideNode = null;
        this.orbit = false;
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int w = Mouse.getEventDWheel();
        if (w == 0) return;
        int mx = Mouse.getEventX() * this.width / this.mc.displayWidth;
        int my = this.height - Mouse.getEventY() * this.height / this.mc.displayHeight - 1;
        if (this.tab == 1) { this.shipZoom = Math.max(0.3f, Math.min(4f, this.shipZoom * (w > 0 ? 1.15f : 1 / 1.15f))); return; }
        if (this.sidebar && mx < this.side) { this.libScroll = Math.max(0, this.libScroll - Integer.signum(w) * 24); return; }
        double gx = this.gx(mx), gy = this.gy(my);
        this.zoom = Math.max(0.4, Math.min(2.0, this.zoom * (w > 0 ? 1.12 : 1 / 1.12)));
        this.ox = (mx - this.cx0()) / this.zoom - gx;                // zoom about the mouse
        this.oy = (my - this.cy0()) / this.zoom - gy;
    }

    @Override
    protected void keyTyped(char ch, int key) throws IOException {
        if (this.edit != null) {
            if (key == Keyboard.KEY_RETURN) { this.commitEdit(); return; }
            if (key == Keyboard.KEY_ESCAPE) { this.edit = null; return; }
            this.edit.textboxKeyTyped(ch, key);
            return;
        }
        if (this.modal != 0 && key == Keyboard.KEY_ESCAPE) { this.modal = 0; return; }
        if (this.search.isFocused()) { if (key == Keyboard.KEY_ESCAPE) this.search.setFocused(false); else this.search.textboxKeyTyped(ch, key); return; }
        if (this.graphSearch.isFocused()) {
            if (key == Keyboard.KEY_RETURN) this.centerOnSearch();
            else if (key == Keyboard.KEY_ESCAPE) this.graphSearch.setFocused(false);
            else this.graphSearch.textboxKeyTyped(ch, key);
            return;
        }
        if (this.vehicle.isFocused()) { if (key == Keyboard.KEY_RETURN) this.setCfg("vehicle", this.vehicle.getText()); else this.vehicle.textboxKeyTyped(ch, key); return; }
        if (key == Keyboard.KEY_S && isCtrlKeyDown()) { this.save(false); return; }
        if ((key == Keyboard.KEY_DELETE || key == Keyboard.KEY_BACK) && this.selected != null) { this.g.remove(this.selected); this.selected = null; return; }
        if (key == Keyboard.KEY_D && isCtrlKeyDown() && this.selected != null) {
            Graph.Node c = this.g.add(this.selected.type, this.selected.x + 16, this.selected.y + 16);
            c.p = this.selected.p.clone(); c.d = this.selected.d.clone(); c.s = this.selected.s;
            this.selected = c;
            return;
        }
        if (key == Keyboard.KEY_HOME) { this.ox = 30; this.oy = 20; this.zoom = 1; return; }
        super.keyTyped(ch, key);
    }

    void centerOnSearch() {
        String q = this.graphSearch.getText().trim().toLowerCase(Locale.ROOT);
        for (Graph.Node n : this.g.nodes)
            if (I18n.format("gizmos.node." + n.type.name().toLowerCase(Locale.ROOT)).toLowerCase(Locale.ROOT).contains(q)) {
                this.ox = (this.width - this.cx0()) / 2.0 / this.zoom - n.x - NW / 2.0;
                this.oy = (this.height - this.cy0()) / 2.0 / this.zoom - n.y - 30;
                this.selected = n;
                return;
            }
    }

    @Override
    public void updateScreen() {
        this.search.updateCursorCounter();
        this.graphSearch.updateCursorCounter();
        this.vehicle.updateCursorCounter();
        if (this.edit != null) this.edit.updateCursorCounter();
    }

    @Override
    public boolean doesGuiPauseGame() { return false; }
}
