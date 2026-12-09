package nl.melonstudios.create.aeronautics;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import nl.melonstudios.create.util.ShipSpace;
import org.valkyrienskies.mod.common.ships.ship_world.PhysicsObject;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Create Legacy+: Gadgets & Gizmos - the one class that sits in Create Legacy+'s aeronautics package (same runtime
 * package = may read its package-private helm / rope state). Everything else of the add-on only talks to this.
 * No core file is changed by the add-on.
 */
public final class GizmoBridge {
    private GizmoBridge() { }

    public static final int UP = AeroContent.UP, DOWN = AeroContent.DOWN, FORWARD = AeroContent.FORWARD, BACK = AeroContent.BACK,
            LEFT = AeroContent.LEFT, RIGHT = AeroContent.RIGHT, SPRINT = AeroContent.SPRINT;

    /** keys of whoever sits at this helm-like block (-1 = nobody) */
    public static int keys(AeroBlocks.HelmTE te) { return te.pilot == null ? -1 : te.keys; }

    public static void setKeys(AeroBlocks.HelmTE te, int keys) { te.keys = keys; }

    @Nullable
    public static UUID pilot(AeroBlocks.HelmTE te) { return te.pilot; }

    /** keys steering this ship right now (helm, joystick, controller, remote, /aeroships pilot) or -1 */
    public static int shipKeys(@Nullable PhysicsObject ship, long tick) { return AeroContent.helmKeys(ship, tick); }

    /** a remote / autopilot steers the ship as if a pilot sat at a helm */
    public static void reportKeys(PhysicsObject ship, long tick, int keys) { AeroContent.reportHelm(ship, tick, keys); }

    @Nullable
    public static PhysicsObject ship(World w, BlockPos p) { return AeroContent.ship(w, p); }

    public static double throttle(@Nullable PhysicsObject ship) { return AeroForces.throttle(ship); }

    /** every live core rope (winch to connector) as {ax, ay, az, bx, by, bz} in world space */
    public static List<double[]> ropes(World world) {
        List<double[]> out = new ArrayList<>();
        int side = world.isRemote ? 1 : 0;
        for (AeroParts.WinchTE w : AeroParts.WINCHES[side].values()) {
            if (w.isInvalid() || w.getWorld() != world) continue;
            AeroParts.ConnectorTE c = w.connector();
            if (c == null || c.isInvalid()) continue;
            org.joml.Vector3d a = w.attach();
            Vec3d wa = world(world, a.x, a.y, a.z);
            BlockPos cp = c.getPos();
            Vec3d wb = world(world, cp.getX() + 0.5, cp.getY() + 0.6, cp.getZ() + 0.5);
            out.add(new double[]{wa.x, wa.y, wa.z, wb.x, wb.y, wb.z});
        }
        return out;
    }

    static Vec3d world(World w, double x, double y, double z) {
        ShipSpace.Hooks h = ShipSpace.hooks;
        Vec3d v = h == null ? null : h.toWorld(w, x, y, z);
        return v != null ? v : new Vec3d(x, y, z);
    }

    public static boolean isHelm(TileEntity te) { return te instanceof AeroBlocks.HelmTE; }

    /** hot air burner / steam vent: "level/15 heat% fuel" (null = not one) */
    @Nullable
    public static String burnerStatus(TileEntity te) {
        if (!(te instanceof AeroBlocks.BurnerTE)) return null;
        AeroBlocks.BurnerTE b = (AeroBlocks.BurnerTE) te;
        String s = "lvl " + b.output() + "/15  heat " + Math.round(b.heat * 100) + "%  fuel " + b.fuel + "t  lift " + Math.round(b.lift / 1000) + " kN";
        if (te instanceof AeroParts.VentTE) s += "  jet " + Math.round(((AeroParts.VentTE) te).jet / 1000) + " kN";
        return s;
    }

    /** 0..1 burner output (for bars / node graph), -1 = not a burner */
    public static float burnerLevel(TileEntity te) { return te instanceof AeroBlocks.BurnerTE ? ((AeroBlocks.BurnerTE) te).output() / 15F : -1; }

    /** flight computer / node graph: set a burner's own level 0..15 */
    public static boolean setBurner(TileEntity te, int level) {
        if (!(te instanceof AeroBlocks.BurnerTE)) return false;
        AeroBlocks.BurnerTE b = (AeroBlocks.BurnerTE) te;
        int l = Math.max(0, Math.min(15, level));
        if (b.level != l) { b.level = l; b.markDirty(); }
        return true;
    }

    /** gyroscopic / propeller bearing (core): its RPM-driven state */
    @Nullable
    public static String bearingStatus(TileEntity te) {
        if (!(te instanceof AeroParts.PropBearingTE)) return null;
        AeroParts.PropBearingTE b = (AeroParts.PropBearingTE) te;
        return (b.gyro ? "gyro " : "") + "sails " + b.sails + "  " + Math.round(b.getSpeed()) + " rpm";
    }

    /** the tiles a Physics Assembler click at `pos` is about to move: the ship's own (take apart) or the ship-to-be (build) */
    public static List<net.minecraft.tileentity.TileEntity> tilesForAssembly(World world, BlockPos pos) {
        PhysicsObject ship = ship(world, pos);
        return ship != null ? AeroShips.shipTiles(ship) : AeroShips.tilesAround(world, pos, 8192);
    }
}
