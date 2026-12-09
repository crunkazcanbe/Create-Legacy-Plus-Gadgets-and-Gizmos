package com.pride.gizmos;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.math.MathHelper;
import net.minecraftforge.common.util.Constants;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Advanced Contraption Controller's program: a node graph (blueprint style). Nodes have numbered inputs / outputs
 * (doubles), numeric parameters and one text parameter; links join an output to an input. The same class is the editor's
 * model (client) and the evaluator (server, once a tick, with per-node memory for PID / smoothing / latches).
 */
public final class Graph {
    public enum Cat { INPUT, MATH, LOGIC, OUTPUT }

    /** type: category, input names, output names, parameter names (+ defaults), text parameter name or null */
    public enum Type {
        KEY(Cat.INPUT, new String[0], new String[]{"held"}, new String[]{"key"}, new double[]{0}, null),
        AXIS(Cat.INPUT, new String[0], new String[]{"value"}, new String[]{"axis"}, new double[]{0}, null),
        SENSOR(Cat.INPUT, new String[0], new String[]{"value"}, new String[]{"what"}, new double[]{0}, null),
        COMPONENT(Cat.INPUT, new String[0], new String[]{"value"}, new String[]{"component"}, new double[]{1}, null),
        REDSTONE_IN(Cat.INPUT, new String[0], new String[]{"level"}, new String[0], new double[0], null),
        LINK_IN(Cat.INPUT, new String[0], new String[]{"level"}, new String[0], new double[0], "frequency"),
        CONST(Cat.INPUT, new String[0], new String[]{"value"}, new String[]{"value"}, new double[]{1}, null),
        ADD(Cat.MATH, new String[]{"a", "b"}, new String[]{"a+b"}, new String[0], new double[0], null),
        SUB(Cat.MATH, new String[]{"a", "b"}, new String[]{"a-b"}, new String[0], new double[0], null),
        MUL(Cat.MATH, new String[]{"a", "b"}, new String[]{"a*b"}, new String[0], new double[0], null),
        DIV(Cat.MATH, new String[]{"a", "b"}, new String[]{"a/b"}, new String[0], new double[0], null),
        MIN(Cat.MATH, new String[]{"a", "b"}, new String[]{"min"}, new String[0], new double[0], null),
        MAX(Cat.MATH, new String[]{"a", "b"}, new String[]{"max"}, new String[0], new double[0], null),
        ABS(Cat.MATH, new String[]{"in"}, new String[]{"|in|"}, new String[0], new double[0], null),
        CLAMP(Cat.MATH, new String[]{"in"}, new String[]{"out"}, new String[]{"min", "max"}, new double[]{0, 1}, null),
        MAP(Cat.MATH, new String[]{"in"}, new String[]{"out"}, new String[]{"in lo", "in hi", "out lo", "out hi"}, new double[]{0, 15, 0, 1}, null),
        PID(Cat.MATH, new String[]{"set", "measured"}, new String[]{"out"}, new String[]{"kP", "kI", "kD"}, new double[]{0.1, 0.01, 0.05}, null),
        SMOOTH(Cat.MATH, new String[]{"in"}, new String[]{"out"}, new String[]{"seconds"}, new double[]{1}, null),
        COMPARE(Cat.LOGIC, new String[]{"a", "b"}, new String[]{"a>b"}, new String[0], new double[0], null),
        AND(Cat.LOGIC, new String[]{"a", "b"}, new String[]{"and"}, new String[0], new double[0], null),
        OR(Cat.LOGIC, new String[]{"a", "b"}, new String[]{"or"}, new String[0], new double[0], null),
        NOT(Cat.LOGIC, new String[]{"in"}, new String[]{"not"}, new String[0], new double[0], null),
        SWITCH(Cat.LOGIC, new String[]{"if", "then", "else"}, new String[]{"out"}, new String[0], new double[0], null),
        TOGGLE(Cat.LOGIC, new String[]{"pulse"}, new String[]{"state"}, new String[0], new double[0], null),
        // events: one-tick pulses (G&G-style triggers, carried on ordinary wires)
        RISING(Cat.LOGIC, new String[]{"in"}, new String[]{"pulse"}, new String[0], new double[0], null),
        FALLING(Cat.LOGIC, new String[]{"in"}, new String[]{"pulse"}, new String[0], new double[0], null),
        ON_CHANGE(Cat.LOGIC, new String[]{"in"}, new String[]{"pulse"}, new String[]{"by"}, new double[]{0.05}, null),
        TIMER(Cat.LOGIC, new String[]{"run"}, new String[]{"pulse"}, new String[]{"seconds"}, new double[]{1}, null),
        DELAY(Cat.LOGIC, new String[]{"pulse"}, new String[]{"pulse"}, new String[]{"seconds"}, new double[]{1}, null),
        LATCH(Cat.LOGIC, new String[]{"set", "reset"}, new String[]{"state"}, new String[0], new double[0], null),
        COUNTER(Cat.LOGIC, new String[]{"pulse", "reset"}, new String[]{"count"}, new String[0], new double[0], null),
        THRUSTERS(Cat.OUTPUT, new String[]{"level"}, new String[0], new String[0], new double[0], "group"),
        COMPONENT_OUT(Cat.OUTPUT, new String[]{"level"}, new String[0], new String[]{"component"}, new double[]{1}, null),
        FLIGHT(Cat.OUTPUT, new String[]{"alt hold", "altitude", "heading", "pitch", "roll", "max speed"}, new String[0], new String[0], new double[0], null),
        LINK_OUT(Cat.OUTPUT, new String[]{"level"}, new String[0], new String[0], new double[0], "frequency"),
        REDSTONE_OUT(Cat.OUTPUT, new String[]{"level"}, new String[0], new String[0], new double[0], null),
        DISPLAY(Cat.OUTPUT, new String[]{"value"}, new String[0], new String[0], new double[0], "label");

        public final Cat cat;
        public final String[] in, out, params;
        public final double[] defs;
        public final String text;

        Type(Cat cat, String[] in, String[] out, String[] params, double[] defs, String text) {
            this.cat = cat; this.in = in; this.out = out; this.params = params; this.defs = defs; this.text = text;
        }
    }

    public static final String[] KEYS = {"W", "S", "A", "D", "Space", "X", "Boost"};
    public static final String[] AXES = {"forward (W-S)", "turn (A-D)", "lift (Space-X)"};
    public static final String[] SENSORS = {"altitude", "speed", "vertical speed", "heading", "pitch", "roll", "mass t", "fuel %", "throttle"};

    public static final class Node {
        public int id;
        public Type type;
        public int x, y;
        public double[] p;
        public String s = "";
        /** inline values of the inputs (used while an input has no wire) */
        public double[] d;
        /** editor: show full-precision numbers on this node (the ".0" button) */
        public boolean precise;
        /** server memory (PID integral / last error / smoothed value / toggle) */
        public transient double m0, m1, m2;
        /** last values of the outputs (inputs for OUTPUT nodes), for the editor's live read-out */
        public double[] live;

        public Node(int id, Type type, int x, int y) {
            this.id = id; this.type = type; this.x = x; this.y = y;
            this.p = type.defs.clone();
            this.live = new double[Math.max(type.out.length, type.in.length)];
            this.d = new double[type.in.length];
        }
    }

    public static final class Link {
        public int from, fromPort, to, toPort;

        public Link(int from, int fromPort, int to, int toPort) { this.from = from; this.fromPort = fromPort; this.to = to; this.toPort = toPort; }
    }

    public final List<Node> nodes = new ArrayList<>();
    public final List<Link> links = new ArrayList<>();
    private int nextId = 1;

    public Node add(Type t, int x, int y) {
        Node n = new Node(this.nextId++, t, x, y);
        this.nodes.add(n);
        return n;
    }

    public Node node(int id) {
        for (Node n : this.nodes) if (n.id == id) return n;
        return null;
    }

    public void remove(Node n) {
        this.nodes.remove(n);
        this.links.removeIf(l -> l.from == n.id || l.to == n.id);
    }

    /** one link per input: a new one replaces the old */
    public void link(int from, int fromPort, int to, int toPort) {
        if (from == to) return;
        this.links.removeIf(l -> l.to == to && l.toPort == toPort);
        this.links.add(new Link(from, fromPort, to, toPort));
    }

    // ================================================================== NBT
    public NBTTagCompound write() {
        NBTTagCompound t = new NBTTagCompound();
        NBTTagList ns = new NBTTagList();
        for (Node n : this.nodes) {
            NBTTagCompound c = new NBTTagCompound();
            c.setInteger("Id", n.id);
            c.setString("T", n.type.name());
            c.setInteger("X", n.x);
            c.setInteger("Y", n.y);
            NBTTagList ps = new NBTTagList();
            for (double d : n.p) ps.appendTag(new net.minecraft.nbt.NBTTagDouble(d));
            c.setTag("P", ps);
            c.setString("S", n.s);
            NBTTagList ds = new NBTTagList();
            for (double v : n.d) ds.appendTag(new net.minecraft.nbt.NBTTagDouble(v));
            c.setTag("D", ds);
            c.setBoolean("Pr", n.precise);
            NBTTagList lv = new NBTTagList();
            for (double d : n.live) lv.appendTag(new net.minecraft.nbt.NBTTagFloat((float) d));
            c.setTag("Live", lv);
            ns.appendTag(c);
        }
        t.setTag("Nodes", ns);
        NBTTagList ls = new NBTTagList();
        for (Link l : this.links) ls.appendTag(new net.minecraft.nbt.NBTTagIntArray(new int[]{l.from, l.fromPort, l.to, l.toPort}));
        t.setTag("Links", ls);
        t.setInteger("Next", this.nextId);
        return t;
    }

    public static Graph read(NBTTagCompound t) {
        Graph g = new Graph();
        NBTTagList ns = t.getTagList("Nodes", Constants.NBT.TAG_COMPOUND);
        for (int i = 0; i < ns.tagCount() && i < 200; i++) {
            NBTTagCompound c = ns.getCompoundTagAt(i);
            Type ty;
            try { ty = Type.valueOf(c.getString("T")); } catch (IllegalArgumentException e) { continue; }
            Node n = new Node(c.getInteger("Id"), ty, c.getInteger("X"), c.getInteger("Y"));
            NBTTagList ps = c.getTagList("P", Constants.NBT.TAG_DOUBLE);
            for (int k = 0; k < Math.min(ps.tagCount(), n.p.length); k++) n.p[k] = ps.getDoubleAt(k);
            n.s = c.getString("S");
            NBTTagList ds = c.getTagList("D", Constants.NBT.TAG_DOUBLE);
            for (int k = 0; k < Math.min(ds.tagCount(), n.d.length); k++) n.d[k] = ds.getDoubleAt(k);
            n.precise = c.getBoolean("Pr");
            NBTTagList lv = c.getTagList("Live", Constants.NBT.TAG_FLOAT);
            for (int k = 0; k < Math.min(lv.tagCount(), n.live.length); k++) n.live[k] = lv.getFloatAt(k);
            g.nodes.add(n);
        }
        NBTTagList ls = t.getTagList("Links", Constants.NBT.TAG_INT_ARRAY);
        for (int i = 0; i < ls.tagCount() && i < 400; i++) {
            int[] a = ls.getIntArrayAt(i);
            if (a.length == 4) g.links.add(new Link(a[0], a[1], a[2], a[3]));
        }
        g.nextId = Math.max(t.getInteger("Next"), 1);
        for (Node n : g.nodes) g.nextId = Math.max(g.nextId, n.id + 1);
        return g;
    }

    // ================================================================== evaluation
    /** what the graph reads from / writes to the world (the ACC tile) */
    public interface Io {
        boolean key(int k);

        double sensor(int what);

        double component(int index);

        double redstoneIn();

        double link(String freq);

        void thrusters(String group, double level);

        void component(int index, double level);

        void flight(double[] in, boolean[] connected);

        void linkOut(String freq, int level);

        void redstoneOut(int level);

        void display(String label, double value);
    }

    private final Map<Integer, double[]> values = new HashMap<>();

    public void run(Io io, double dt) {
        this.values.clear();
        for (Node n : this.nodes) if (n.type.cat == Cat.OUTPUT) this.eval(n, io, dt, 0);
        for (Node n : this.nodes) if (n.type.cat != Cat.OUTPUT && !this.values.containsKey(n.id)) this.eval(n, io, dt, 0);   // live values of loose nodes
    }

    private double in(Node n, int port, Io io, double dt, int depth, double def) {
        for (Link l : this.links) {
            if (l.to != n.id || l.toPort != port) continue;
            Node src = this.node(l.from);
            if (src == null) return def;
            double[] o = this.eval(src, io, dt, depth + 1);
            return l.fromPort < o.length ? o[l.fromPort] : def;
        }
        return port < n.d.length ? n.d[port] : def;          // an unwired input uses its inline value
    }

    private boolean connected(Node n, int port) {
        for (Link l : this.links) if (l.to == n.id && l.toPort == port) return true;
        return false;
    }

    private double[] eval(Node n, Io io, double dt, int depth) {
        double[] cached = this.values.get(n.id);
        if (cached != null) return cached;
        double[] out = new double[n.type.out.length];
        if (depth > 64) return out;                          // a loop: no value this tick
        this.values.put(n.id, out);                          // (also breaks cycles)
        double a = n.type.in.length > 0 ? this.in(n, 0, io, dt, depth, 0) : 0;
        double b = n.type.in.length > 1 ? this.in(n, 1, io, dt, depth, 0) : 0;
        switch (n.type) {
            case KEY: out[0] = io.key((int) n.p[0]) ? 1 : 0; break;
            case AXIS: {
                int ax = (int) n.p[0];
                int[][] pairs = {{0, 1}, {3, 2}, {4, 5}};
                int[] pr = pairs[MathHelper.clamp(ax, 0, 2)];
                out[0] = (io.key(pr[0]) ? 1 : 0) - (io.key(pr[1]) ? 1 : 0);
                break;
            }
            case SENSOR: out[0] = io.sensor((int) n.p[0]); break;
            case COMPONENT: out[0] = io.component((int) n.p[0]); break;
            case REDSTONE_IN: out[0] = io.redstoneIn(); break;
            case LINK_IN: out[0] = io.link(n.s); break;
            case CONST: out[0] = n.p[0]; break;
            case ADD: out[0] = a + b; break;
            case SUB: out[0] = a - b; break;
            case MUL: out[0] = a * b; break;
            case DIV: out[0] = Math.abs(b) < 1e-9 ? 0 : a / b; break;
            case MIN: out[0] = Math.min(a, b); break;
            case MAX: out[0] = Math.max(a, b); break;
            case ABS: out[0] = Math.abs(a); break;
            case CLAMP: out[0] = MathHelper.clamp(a, Math.min(n.p[0], n.p[1]), Math.max(n.p[0], n.p[1])); break;
            case MAP: {
                double span = n.p[1] - n.p[0];
                double f = Math.abs(span) < 1e-9 ? 0 : (a - n.p[0]) / span;
                out[0] = n.p[2] + MathHelper.clamp(f, 0, 1) * (n.p[3] - n.p[2]);
                break;
            }
            case PID: {
                double err = a - b;
                n.m0 = MathHelper.clamp(n.m0 + err * dt, -1000, 1000);
                double d = (err - n.m1) / dt;
                n.m1 = err;
                out[0] = n.p[0] * err + n.p[1] * n.m0 + n.p[2] * d;
                break;
            }
            case SMOOTH: {
                double k = n.p[0] <= 0 ? 1 : Math.min(1, dt / n.p[0]);
                n.m0 += (a - n.m0) * k;
                out[0] = n.m0;
                break;
            }
            case COMPARE: out[0] = a > b ? 1 : 0; break;
            case AND: out[0] = a > 0.5 && b > 0.5 ? 1 : 0; break;
            case OR: out[0] = a > 0.5 || b > 0.5 ? 1 : 0; break;
            case NOT: out[0] = a > 0.5 ? 0 : 1; break;
            case SWITCH: out[0] = a > 0.5 ? b : this.in(n, 2, io, dt, depth, 0); break;
            case TOGGLE: {
                boolean high = a > 0.5;
                if (high && n.m1 < 0.5) n.m0 = n.m0 > 0.5 ? 0 : 1;
                n.m1 = high ? 1 : 0;
                out[0] = n.m0;
                break;
            }
            case RISING: { boolean h = a > 0.5; out[0] = h && n.m1 < 0.5 ? 1 : 0; n.m1 = h ? 1 : 0; break; }
            case FALLING: { boolean h = a > 0.5; out[0] = !h && n.m1 > 0.5 ? 1 : 0; n.m1 = h ? 1 : 0; break; }
            case ON_CHANGE: if (Math.abs(a - n.m0) > Math.max(1e-6, n.p[0])) { out[0] = n.m2 > 0 ? 1 : 0; n.m0 = a; } n.m2 = 1; break;
            case TIMER: {
                boolean run = !this.connected(n, 0) || a > 0.5;      // unwired: always running
                n.m0 = run ? n.m0 + dt : 0;
                if (run && n.m0 >= Math.max(0.05, n.p[0])) { out[0] = 1; n.m0 = 0; }
                break;
            }
            case DELAY: {
                boolean h = a > 0.5;
                if (h && n.m1 < 0.5) n.m0 = Math.max(0.05, n.p[0]);    // a rising edge arms the timer
                n.m1 = h ? 1 : 0;
                if (n.m0 > 0) { n.m0 -= dt; if (n.m0 <= 0) out[0] = 1; }
                break;
            }
            case LATCH: if (b > 0.5) n.m0 = 0; else if (a > 0.5) n.m0 = 1; out[0] = n.m0; break;
            case COUNTER: {
                boolean h = a > 0.5;
                if (b > 0.5) n.m0 = 0; else if (h && n.m1 < 0.5) n.m0++;
                n.m1 = h ? 1 : 0;
                out[0] = n.m0;
                break;
            }
            case THRUSTERS: io.thrusters(n.s, a); n.live[0] = a; break;
            case COMPONENT_OUT: io.component((int) n.p[0], a); n.live[0] = a; break;
            case FLIGHT: {
                double[] vals = new double[6];
                boolean[] con = new boolean[6];
                for (int i = 0; i < 6; i++) { con[i] = this.connected(n, i); vals[i] = con[i] ? this.in(n, i, io, dt, depth, 0) : 0; n.live[i] = vals[i]; }
                io.flight(vals, con);
                break;
            }
            case LINK_OUT: io.linkOut(n.s, (int) Math.round(MathHelper.clamp(a, 0, 15))); n.live[0] = a; break;
            case REDSTONE_OUT: io.redstoneOut((int) Math.round(MathHelper.clamp(a, 0, 15))); n.live[0] = a; break;
            case DISPLAY: io.display(n.s.isEmpty() ? "value" : n.s, a); n.live[0] = a; break;
            default: break;
        }
        if (n.type.cat != Cat.OUTPUT) System.arraycopy(out, 0, n.live, 0, Math.min(out.length, n.live.length));
        return out;
    }

    // ================================================================== templates (the editor's "new graph" menu)
    public static Graph template(int which) {
        Graph g = new Graph();
        switch (which) {
            case 1: {   // altitude hold: engaged by the constant, Space / X move the held altitude (the computer re-captures it)
                Node fl = g.add(Type.FLIGHT, 380, 50);
                Node on = g.add(Type.CONST, 60, 40);
                g.link(on.id, 0, fl.id, 0);
                Node alt = g.add(Type.SENSOR, 60, 130);
                Node d = g.add(Type.DISPLAY, 380, 200);
                d.s = "altitude";
                g.link(alt.id, 0, d.id, 0);
                Node spd = g.add(Type.SENSOR, 60, 200);
                spd.p[0] = 1;
                Node d2 = g.add(Type.DISPLAY, 380, 260);
                d2.s = "speed";
                g.link(spd.id, 0, d2.id, 0);
                break;
            }
            case 2: {   // thruster group "main" on W (Ctrl = full, W alone = 60 %), "lift" on Space, altitude hold, fuel + altitude shown
                Node w = g.add(Type.KEY, 40, 30);
                Node boost = g.add(Type.KEY, 40, 90);
                boost.p[0] = 6;
                Node mix = g.add(Type.MAP, 200, 90);
                mix.p[1] = 1; mix.p[2] = 0.6; mix.p[3] = 1;
                Node mul = g.add(Type.MUL, 360, 40);
                g.link(boost.id, 0, mix.id, 0);
                g.link(w.id, 0, mul.id, 0);
                g.link(mix.id, 0, mul.id, 1);
                Node tg = g.add(Type.THRUSTERS, 520, 30);
                tg.s = "main";
                g.link(mul.id, 0, tg.id, 0);
                Node sp = g.add(Type.KEY, 40, 170);
                sp.p[0] = 4;
                Node lg = g.add(Type.THRUSTERS, 520, 150);
                lg.s = "lift";
                g.link(sp.id, 0, lg.id, 0);
                Node on = g.add(Type.CONST, 360, 230);
                Node fl = g.add(Type.FLIGHT, 520, 230);
                g.link(on.id, 0, fl.id, 0);
                Node fuel = g.add(Type.SENSOR, 40, 260);
                fuel.p[0] = 7;
                Node d = g.add(Type.DISPLAY, 200, 330);
                d.s = "fuel %";
                g.link(fuel.id, 0, d.id, 0);
                Node alt = g.add(Type.SENSOR, 40, 340);
                Node d2 = g.add(Type.DISPLAY, 360, 380);
                d2.s = "altitude";
                g.link(alt.id, 0, d2.id, 0);
                break;
            }
            case 3: {   // hover drone: hold altitude from a Redstone Link analog level (x 8 blocks)
                Node fl = g.add(Type.FLIGHT, 420, 60);
                Node on = g.add(Type.CONST, 60, 40);
                g.link(on.id, 0, fl.id, 0);
                Node rs = g.add(Type.REDSTONE_IN, 60, 120);
                Node map = g.add(Type.MAP, 230, 120);
                map.p[2] = 64; map.p[3] = 184;
                g.link(rs.id, 0, map.id, 0);
                g.link(map.id, 0, fl.id, 1);
                break;
            }
            default: break;
        }
        return g;
    }
}
