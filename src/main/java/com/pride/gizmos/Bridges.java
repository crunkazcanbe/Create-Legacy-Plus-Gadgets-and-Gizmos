package com.pride.gizmos;

import net.minecraft.tileentity.TileEntity;
import nl.melonstudios.create.aerodyne.AerodyneBridge;
import nl.melonstudios.create.aeronautics.GizmoBridge;

import javax.annotation.Nullable;

/** status / control of other mods' engines (Create Legacy+ Aeronautics, Aerodyne) for holograms + flight computer */
final class Bridges {
    private Bridges() { }

    @Nullable
    static String status(TileEntity te) {
        try {
            String s = GizmoBridge.burnerStatus(te);
            if (s == null) s = GizmoBridge.bearingStatus(te);
            if (s == null) s = AerodyneBridge.status(te);
            return s;
        } catch (Throwable t) {        // an older Create Legacy+ without a field we read: just no status
            return null;
        }
    }

    /** an engine the flight computer can throttle 0..1 (true = it took the command) */
    static boolean command(TileEntity te, double power) {
        try {
            if (GizmoBridge.setBurner(te, (int) Math.round(power * 15))) return true;
            if (AerodyneBridge.isEngine(te)) { AerodyneBridge.throttle(te, power); return true; }
        } catch (Throwable ignored) { }
        return false;
    }

    static void release(TileEntity te) {
        try { if (AerodyneBridge.isEngine(te)) AerodyneBridge.throttle(te, Double.NaN); } catch (Throwable ignored) { }
    }

    /** 0..1 value of another mod's engine, -1 unknown */
    static float value(TileEntity te) {
        try {
            float b = GizmoBridge.burnerLevel(te);
            if (b >= 0) return b;
            float s = AerodyneBridge.spool(te);
            if (s >= 0) return s;
        } catch (Throwable ignored) { }
        return -1;
    }
}
