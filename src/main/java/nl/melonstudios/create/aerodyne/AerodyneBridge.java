package nl.melonstudios.create.aerodyne;

import net.minecraft.tileentity.TileEntity;

import javax.annotation.Nullable;

/** Gadgets & Gizmos add-on: read / command Create: Aerodyne Propulsion engines (same runtime package, no core edit) */
public final class AerodyneBridge {
    private AerodyneBridge() { }

    public static boolean isEngine(TileEntity te) { return te instanceof EngineTE; }

    @Nullable
    public static String status(TileEntity te) {
        if (!(te instanceof EngineTE)) return null;
        EngineTE e = (EngineTE) te;
        return e.kind.name().toLowerCase() + "  spool " + Math.round(e.spool * 100) + "%  " + Math.round(e.thrustN / 1000) + " kN  heat " + Math.round(e.heat * 100) + "%";
    }

    public static float spool(TileEntity te) { return te instanceof EngineTE ? ((EngineTE) te).spool : -1; }

    /** own throttle (like an OpenComputers program); NaN = follow ship / redstone again */
    public static void throttle(TileEntity te, double t) { if (te instanceof EngineTE) ((EngineTE) te).ocThrottle = t; }
}
