package com.pride.gizmos;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;

/**
 * The settings of one gizmo block: a small typed schema (per block type) over an NBT compound. One generic settings
 * screen edits every gizmo, the Configuration Clipboard copies the compound between blocks of the same type.
 */
public final class Cfg {
    public enum Kind { INT, ENUM, BOOL, TEXT }

    public static final class Opt {
        public final String key;
        public final Kind kind;
        public final int min, max, def;
        public final String sdef;
        public final String[] names;

        Opt(String key, Kind kind, int min, int max, int def, String sdef, String... names) {
            this.key = key; this.kind = kind; this.min = min; this.max = max; this.def = def; this.sdef = sdef; this.names = names;
        }
    }

    public static Opt i(String key, int min, int max, int def) { return new Opt(key, Kind.INT, min, max, def, null); }

    public static Opt e(String key, int def, String... names) { return new Opt(key, Kind.ENUM, 0, names.length - 1, def, null, names); }

    public static Opt b(String key, boolean def) { return new Opt(key, Kind.BOOL, 0, 1, def ? 1 : 0, null); }

    public static Opt t(String key, String def) { return new Opt(key, Kind.TEXT, 0, 0, 0, def); }

    public final Opt[] schema;
    public NBTTagCompound tag = new NBTTagCompound();

    public Cfg(Opt... schema) { this.schema = schema; }

    public Opt opt(String key) {
        for (Opt o : this.schema) if (o.key.equals(key)) return o;
        return null;
    }

    public int get(String key) {
        Opt o = this.opt(key);
        if (o == null) return 0;
        return this.tag.hasKey(key) ? MathHelper.clamp(this.tag.getInteger(key), o.min, o.max) : o.def;
    }

    public boolean on(String key) { return this.get(key) != 0; }

    public String text(String key) {
        Opt o = this.opt(key);
        if (o == null) return "";
        return this.tag.hasKey(key) ? this.tag.getString(key) : o.sdef;
    }

    /** from the settings screen / clipboard: validated, false = nothing changed */
    public boolean set(String key, String value) {
        Opt o = this.opt(key);
        if (o == null) return false;
        if (o.kind == Kind.TEXT) {
            String v = value.length() > 64 ? value.substring(0, 64) : value;
            if (v.equals(this.text(key))) return false;
            this.tag.setString(key, v);
            return true;
        }
        int v;
        try { v = Integer.parseInt(value.trim()); } catch (NumberFormatException ex) { return false; }
        v = MathHelper.clamp(v, o.min, o.max);
        if (v == this.get(key)) return false;
        this.tag.setInteger(key, v);
        return true;
    }

    public void setInt(String key, int v) { this.set(key, Integer.toString(v)); }

    /** shown value (enum name key / number / text) */
    public String shown(Opt o) {
        switch (o.kind) {
            case ENUM: return "gizmos.cfg." + o.key + "." + o.names[this.get(o.key)];
            case BOOL: return this.on(o.key) ? "gizmos.cfg.on" : "gizmos.cfg.off";
            case TEXT: return this.text(o.key);
            default: return Integer.toString(this.get(o.key));
        }
    }

    public NBTTagCompound write() { return this.tag.copy(); }

    public void read(NBTTagCompound t) { this.tag = t == null ? new NBTTagCompound() : t.copy(); }

    /** a tile with gizmo settings */
    public interface Holder {
        Cfg cfg();

        /** server, after the settings changed (save + sync) */
        void cfgChanged();

        BlockPos cfgPos();
    }
}
