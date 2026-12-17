package com.pride.gizmos;

import com.pride.gizmos.Base.GTE;
import com.pride.gizmos.Base.Line;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.common.util.Constants;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import nl.melonstudios.create.aeronautics.AeroBlocks;
import nl.melonstudios.create.aeronautics.GizmoBridge;
import nl.melonstudios.create.savedata.WorldRedstoneSignals.LinkFrequency;
import nl.melonstudios.create.util.ShipSpace;
import org.valkyrienskies.mod.common.ships.ship_world.PhysicsObject;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Control blocks: Contraption Controller + Joystick (pilot seats built on Create Legacy+'s helm), Advanced Contraption
 * Controller (node-graph flight computer, + Ship Control Module autopilot with Shipping Schedules and Ship Docks),
 * Advanced Data Link, Double Button, Holographic Display, ACC Display + Universal Display Adaptor.
 */
public final class Control {
    private Control() { }

    // ================================================================== Contraption Controller / Joystick
    /**
     * A helm-like seat: on a ship VS pilots it (W/S/A/D, Space/X, Ctrl boost). It switches the ship's flight computer on
     * (hover when idle, level, heading hold - all in its settings) and sends a Redstone Link frequency per key (DAC:
     * each key has an analog level). The joystick also gives 0-15 redstone per side as its stick tilts, and works on the
     * ground too (you sit on it; the keys go out as redstone / links).
     */
    public static class ControllerBlock extends AeroBlocks.Helm {
        final boolean joystick;

        public ControllerBlock(boolean joystick) {
            this.joystick = joystick;
            this.setHardness(2F);
        }

        @Override
        public TileEntity createNewTileEntity(World world, int meta) { return new ControllerTE(); }

        @Override
        public boolean onBlockActivated(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            if (hand != EnumHand.MAIN_HAND) return false;
            ItemStack held = p.getHeldItem(hand);
            TileEntity te = w.getTileEntity(pos);
            if (!(te instanceof ControllerTE)) return false;
            ControllerTE c = (ControllerTE) te;
            if (held.getItem() instanceof GItems.Remote || held.getItem() == GItems.LINKER || held.getItem() == GItems.CLIPBOARD) return false;
            if (p.isSneaking()) {
                if (w.isRemote) Gizmos.proxy.openCfg(pos);
                return true;
            }
            if (!held.isEmpty()) {           // DAC: a held item binds the next key you press... simpler: binds the key you look at in the settings
                if (!w.isRemote) Gizmos.openGhost(p, pos);
                return true;
            }
            if (GizmoBridge.ship(w, pos) != null) return super.onBlockActivated(w, pos, s, p, hand, side, hx, hy, hz);
            if (!w.isRemote) GItems.Seat.sit(p, pos, s.getValue(AeroBlocks.HFACING));
            return true;
        }

        @Override
        public boolean canProvidePower(IBlockState state) { return true; }

        @Override
        public int getWeakPower(IBlockState s, net.minecraft.world.IBlockAccess w, BlockPos pos, EnumFacing side) {
            TileEntity te = w.getTileEntity(pos);
            return te instanceof ControllerTE ? ((ControllerTE) te).sidePower(s.getValue(AeroBlocks.HFACING), side.getOpposite()) : 0;
        }

        @Override
        public void addInformation(ItemStack stack, @Nullable World world, List<String> tip, net.minecraft.client.util.ITooltipFlag flag) {
            tip.add(net.minecraft.client.resources.I18n.format(this.joystick ? "gizmos.tip.joystick" : "gizmos.tip.controller"));
        }
    }

    public static class ControllerTE extends AeroBlocks.HelmTE implements Cfg.Holder, Base.Readable, Ghost.Holder, Supply.Host {
        public final Cfg cfg = new Cfg(Cfg.b("hover", true), Cfg.b("level", true), Cfg.b("heading", true), Cfg.b("altitude", false),
                Cfg.i("speed", 2, 60, 14), Cfg.i("climb", 1, 30, 6), Cfg.i("dac", 1, 15, 15), Cfg.b("trails", false),
                Cfg.i("priority", 0, 3, 3), Cfg.i("breaker", 0, 400, 0), Cfg.b("tripped", false));
        /** the flight computer runs on the ship's bus (150 W); without power it stops flying the ship */
        public final Supply.Elec elec = new Supply.Elec(3000, 24);
        public boolean computerPowered = true;

        @Override
        public boolean hasCapability(net.minecraftforge.common.capabilities.Capability<?> cap, @javax.annotation.Nullable EnumFacing f) {
            return cap == net.minecraftforge.energy.CapabilityEnergy.ENERGY || super.hasCapability(cap, f);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(net.minecraftforge.common.capabilities.Capability<T> cap, @javax.annotation.Nullable EnumFacing f) {
            return cap == net.minecraftforge.energy.CapabilityEnergy.ENERGY ? (T) this.elec : super.getCapability(cap, f);
        }

        @Override
        public Supply.Burner burner() { return null; }

        @Override
        public Supply.Elec elec() { return this.elec; }

        @Override
        public double output() { return this.computerPowered ? 1 : 0; }

        @Override
        public String rating() { return Supply.fmt(Gizmos.Conf.computerWatts, "W"); }
        /** DAC: per key (W S A D Space X Boost) two frequency items */
        public final ItemStack[] ghosts = new ItemStack[14];
        final Base.LinkOut links = new Base.LinkOut();
        /** keys from a remote / ground seat and when they came */
        volatile int remoteKeys;
        volatile long remoteTick = -100;
        /** stick: smoothed -1..1 forward / right / up, server + client */
        public float stickF, stickR, stickU, prevF, prevR;

        public ControllerTE() { java.util.Arrays.fill(this.ghosts, ItemStack.EMPTY); }

        public void remote(int keys) { this.remoteKeys = keys; this.remoteTick = this.world.getTotalWorldTime(); }

        public int keysNow() {
            int k = GizmoBridge.keys(this);
            if (k < 0 && this.world.getTotalWorldTime() - this.remoteTick < 6) k = this.remoteKeys;
            return k;
        }

        @Override
        public void update() {
            super.update();
            this.prevF = this.stickF;
            this.prevR = this.stickR;
            int k = this.world.isRemote ? GizmoBridge.keys(this) : this.keysNow();
            if (this.world.isRemote && k < 0 && this.world.getTotalWorldTime() - this.remoteTick < 6) k = this.remoteKeys;
            float f = k < 0 ? 0 : ((k & GizmoBridge.FORWARD) != 0 ? 1 : 0) - ((k & GizmoBridge.BACK) != 0 ? 1 : 0);
            float r = k < 0 ? 0 : ((k & GizmoBridge.RIGHT) != 0 ? 1 : 0) - ((k & GizmoBridge.LEFT) != 0 ? 1 : 0);
            float u = k < 0 ? 0 : ((k & GizmoBridge.UP) != 0 ? 1 : 0) - ((k & GizmoBridge.DOWN) != 0 ? 1 : 0);
            this.stickF += MathHelper.clamp(f - this.stickF, -0.25f, 0.25f);
            this.stickR += MathHelper.clamp(r - this.stickR, -0.25f, 0.25f);
            this.stickU += MathHelper.clamp(u - this.stickU, -0.25f, 0.25f);
            if (this.world.isRemote) return;
            long t = this.world.getTotalWorldTime();
            PhysicsObject ship = GizmoBridge.ship(this.world, this.pos);
            this.elec.tick(this.world, this.pos, ship, this.cfg, Gizmos.Conf.computerWatts);
            boolean was = this.computerPowered;
            this.computerPowered = !this.elec.needed() || this.elec.draw(Gizmos.Conf.computerWatts) > 0.9;
            if (was != this.computerPowered) {
                this.world.playSound(null, this.pos, this.computerPowered ? net.minecraft.init.SoundEvents.BLOCK_NOTE_CHIME : net.minecraft.init.SoundEvents.BLOCK_NOTE_BASS,
                        net.minecraft.util.SoundCategory.BLOCKS, 1.0F, this.computerPowered ? 1.5F : 0.5F);
                this.sync();
            }
            if (ship != null) {
                if (GizmoBridge.keys(this) < 0 && t - this.remoteTick < 6) GizmoBridge.reportKeys(ship, t, this.remoteKeys);
                Flight fc = Flight.of(ship, t);
                if (!this.computerPowered) fc.noPowerTick = t;
                fc.controllerTick = this.cfg.on("hover") || k >= 0 ? t : fc.controllerTick;
                fc.keys = GizmoBridge.shipKeys(ship, t);
                fc.hover = this.cfg.on("hover");
                fc.levelOn = this.cfg.on("level");
                fc.holdHeading = this.cfg.on("heading");
                if (this.cfg.on("altitude") && !fc.holdAlt) fc.altTarget = Double.NaN;
                fc.holdAlt = this.cfg.on("altitude");
                fc.maxSpeed = this.cfg.get("speed");
                fc.climbRate = this.cfg.get("climb");
                fc.trails = this.cfg.on("trails");
                java.util.UUID pid = GizmoBridge.pilot(this);
                if (t % 4 == 0 && pid != null) {
                    EntityPlayer pl = this.world.getPlayerEntityByUUID(pid);
                    if (pl instanceof net.minecraft.entity.player.EntityPlayerMP) Gizmos.NET.sendTo(new Net.Hud(hudData(fc, ship)), (net.minecraft.entity.player.EntityPlayerMP) pl);
                }
            }
            int[] bits = {GizmoBridge.FORWARD, GizmoBridge.BACK, GizmoBridge.LEFT, GizmoBridge.RIGHT, GizmoBridge.UP, GizmoBridge.DOWN, GizmoBridge.SPRINT};
            for (int i = 0; i < 7; i++)
                if (k >= 0 && (k & bits[i]) != 0) this.links.set(Base.freq(this.ghosts[i * 2], this.ghosts[i * 2 + 1]), this.cfg.get("dac"));
            this.links.flush(this.world, this.pos);
            if (t % 2 == 0) this.world.notifyNeighborsOfStateChange(this.pos, this.getBlockType(), false);
        }

        /** joystick redstone: front = forward tilt, back = back, sides = turn, top = up, bottom = down (0..15) */
        int sidePower(EnumFacing facing, EnumFacing face) {
            float v;
            if (face == facing) v = this.stickF;
            else if (face == facing.getOpposite()) v = -this.stickF;
            else if (face == facing.rotateY()) v = this.stickR;
            else if (face == facing.rotateYCCW()) v = -this.stickR;
            else if (face == EnumFacing.UP) v = this.stickU;
            else v = -this.stickU;
            return Math.round(Math.max(0, v) * 15);
        }

        @Override
        public void invalidate() {
            super.invalidate();
            if (this.world != null && !this.world.isRemote) this.links.clear(this.world, this.pos);
        }

        @Override
        public Cfg cfg() { return this.cfg; }

        @Override
        public BlockPos cfgPos() { return this.pos; }

        @Override
        public void cfgChanged() { this.sync(); }

        @Override
        public ItemStack[] ghosts() { return this.ghosts; }

        @Override
        public String ghostLabel(int row) { return Graph.KEYS[row]; }

        @Override
        public void ghostsChanged() { this.markDirty(); }

        @Override
        public void readout(List<Line> out) {
            int k = this.keysNow();
            out.add(new Line("gizmos.read.pilot", k < 0 ? "-" : keyNames(k), -1));
            out.add(new Line("gizmos.read.computer", this.computerPowered ? (this.elec.grandfathered ? "on (no bus)" : "on " + Supply.fmt(this.elec.gotW, "W")) : "NO POWER", (float) this.elec.met));
        }

        @Override
        protected void save(NBTTagCompound tag) {
            super.save(tag);
            tag.setTag("Cfg", this.cfg.write());
            for (int i = 0; i < this.ghosts.length; i++) Base.writeStack(tag, "G" + i, this.ghosts[i]);
            tag.setInteger("RemoteKeys", this.remoteKeys);
            this.elec.save(tag);
            this.elec.saveHistory(tag);
            tag.setBoolean("CompOn", this.computerPowered);
        }

        @Override
        protected void load(NBTTagCompound tag) {
            super.load(tag);
            this.cfg.read(tag.getCompoundTag("Cfg"));
            for (int i = 0; i < this.ghosts.length; i++) this.ghosts[i] = Base.readStack(tag, "G" + i);
            this.elec.load(tag);
            this.computerPowered = !tag.hasKey("CompOn") || tag.getBoolean("CompOn");
        }
    }

    /** the pilot HUD numbers (see Net.Hud) */
    static float[] hudData(Flight f, PhysicsObject ship) {
        double thrust = 0, cap = 0, fuel = 0;
        int n = 0, flameouts = 0, low = 0, starved = 0, unpowered = 0;
        boolean computer = true;
        for (TileEntity te : nl.melonstudios.create.aeronautics.AeroShips.shipTiles(ship)) {
            if (te instanceof ControllerTE && !((ControllerTE) te).computerPowered) computer = false;
            if (te instanceof FlightControl.FccTE && !((FlightControl.FccTE) te).powered) computer = false;
            if (!(te instanceof Propulsion.ThrusterTE)) continue;
            Propulsion.ThrusterTE th = (Propulsion.ThrusterTE) te;
            thrust += th.newtonsNow();
            cap += th.maxNewtons();
            if (!th.electric()) {
                double liquid = th.burner.tank.getFluidAmount() / (double) th.burner.tank.getCapacity();
                fuel += Math.max(liquid, Math.min(1, (th.fuel + th.fuelSlot.getCount() * 1600.0) / (64 * 1600.0)));
                n++;
                if (th.burner.state == Supply.BurnState.FLAMEOUT) flameouts++;
                else if (th.burner.state == Supply.BurnState.LOW) low++;
                else if (th.burner.state == Supply.BurnState.STARVED) starved++;
            } else if (th.elec.met < 0.5 && th.out > 0) unpowered++;
        }
        return new float[]{(float) f.alt, (float) f.speed, (float) f.vs, (float) ((f.heading + 360) % 360), (float) f.pitch, (float) f.roll,
                (float) (cap <= 0 ? 0 : thrust / cap * 100), (float) (n == 0 ? -1 : fuel / n * 100), f.holdAlt ? 1 : 0, (float) f.altTarget, f.running ? 1 : 0, f.autoVel != null ? 1 : 0,
                flameouts, low, starved, unpowered, computer ? 1 : 0};
    }

    static String keyNames(int k) {
        StringBuilder s = new StringBuilder();
        int[] bits = {GizmoBridge.FORWARD, GizmoBridge.BACK, GizmoBridge.LEFT, GizmoBridge.RIGHT, GizmoBridge.UP, GizmoBridge.DOWN, GizmoBridge.SPRINT};
        for (int i = 0; i < 7; i++) if ((k & bits[i]) != 0) s.append(Graph.KEYS[i]).append(' ');
        return s.length() == 0 ? "idle" : s.toString().trim();
    }

    // ================================================================== components (Linker tool targets)
    /** a tile with a list of linked machines (ACC, hologram) */
    public interface Linked {
        /** linked machines as offsets from this block (offsets survive a ship being built / landed) */
        List<BlockPos> components();

        void componentsChanged();
    }

    static NBTTagList writePositions(List<BlockPos> l) {
        NBTTagList t = new NBTTagList();
        for (BlockPos p : l) t.appendTag(new net.minecraft.nbt.NBTTagLong(p.toLong()));
        return t;
    }

    static void readPositions(NBTTagList t, List<BlockPos> into) {
        into.clear();
        for (int i = 0; i < t.tagCount(); i++) into.add(BlockPos.fromLong(((net.minecraft.nbt.NBTTagLong) t.get(i)).getLong()));
    }

    // ================================================================== Advanced Contraption Controller
    public static final Map<Integer, Map<String, BlockPos>> DOCKS = new ConcurrentHashMap<>();

    /**
     * The flight computer you program: a node graph (sneak + use opens the editor, which also shows the whole ship),
     * run every tick. Mounted on a Ship Control Module it also flies Shipping Schedules between Ship Docks: climb to a
     * safe height, turn, cruise (climbing over anything ahead), descend onto the dock, wait, refuel, next stop.
     */
    public static class AccTE extends GTE implements Linked, Graph.Io {
        public Graph graph = new Graph();
        public final List<BlockPos> comps = new ArrayList<>();
        /** schedule: dock name + wait seconds */
        public final List<String> stops = new ArrayList<>();
        public final List<Integer> waits = new ArrayList<>();
        public int stop, phase, waited;
        /** synced display values from DISPLAY nodes */
        public final Map<String, Double> shown = new LinkedHashMap<>();
        private final Map<String, Double> shownNext = new LinkedHashMap<>();
        final Base.LinkOut links = new Base.LinkOut();
        int redstoneOut;
        int keys = -1;
        @Nullable
        PhysicsObject shipNow;
        @Nullable
        Flight fc;
        /** status line for the editor / goggles */
        public String status = "";
        /** program size / CPU budget (Compute Modules raise the budget) */
        public float load;
        /** live numbers for the editor's SCM view (synced) */
        public NBTTagCompound tele = new NBTTagCompound();

        private NBTTagCompound telemetry() {
            NBTTagCompound t = new NBTTagCompound();
            Flight f = this.fc;
            t.setBoolean("Attached", this.onModule());
            t.setBoolean("OnShip", this.shipNow != null);
            if (f != null) {
                t.setBoolean("Running", f.running);
                t.setDouble("Mass", f.mass / 1000);
                t.setDouble("Alt", f.alt);
                t.setDouble("Speed", f.speed);
                t.setDouble("VS", f.vs);
                t.setDouble("Heading", (f.heading + 360) % 360);
                t.setDouble("Pitch", f.pitch);
                t.setDouble("Roll", f.roll);
                t.setDouble("ComX", f.comX); t.setDouble("ComY", f.comY); t.setDouble("ComZ", f.comZ);
                t.setBoolean("AltHold", f.holdAlt);
                t.setDouble("AltTarget", f.altTarget);
                t.setInteger("Engines", f.engines.size());
                double up = f.cap[net.minecraft.util.EnumFacing.UP.getIndex()];
                t.setDouble("Lift", up / 1000);
                t.setDouble("Weight", f.mass * 9.81 / 1000);
            }
            if (this.shipNow != null) {
                int th = 0, rcs = 0, brg = 0, dock = 0;
                for (TileEntity te : nl.melonstudios.create.aeronautics.AeroShips.shipTiles(this.shipNow)) {
                    if (te instanceof Propulsion.ThrusterTE) th++;
                    else if (te instanceof Propulsion.RcsTE) rcs++;
                    else if (te instanceof Actuators.ServoTE || te instanceof Actuators.VectorTE) brg++;
                }
                t.setInteger("Thrusters", th);
                t.setInteger("Rcs", rcs);
                t.setInteger("Bearings", brg);
            }
            t.setString("Stop", this.stops.isEmpty() ? "-" : this.stops.get(Math.floorMod(this.stop, this.stops.size())));
            t.setInteger("Stops", this.stops.size());
            t.setInteger("Phase", this.phase);
            return t;
        }
        private double parkDrop = Double.NaN;

        public AccTE() {
            super(Cfg.b("computer", true), Cfg.b("autopilot", false), Cfg.i("cruise", 8, 120, 24), Cfg.i("speed", 2, 40, 12), Cfg.t("vehicle", "Airship"));
        }

        boolean onModule() { return this.world.getBlockState(this.pos.down()).getBlock() == GBlocks.SHIP_CONTROL_MODULE; }

        @Override
        protected void serverTick() {
            long t = this.world.getTotalWorldTime();
            this.shipNow = this.ship();
            this.fc = this.shipNow == null ? null : Flight.of(this.shipNow, t);
            this.keys = this.shipNow == null ? -1 : GizmoBridge.shipKeys(this.shipNow, t);
            if (this.fc != null) {
                this.fc.keys = this.keys;
                if (this.cfg.on("computer")) this.fc.controllerTick = t;
            }
            this.shownNext.clear();
            this.redstoneOut = 0;
            if (this.cfg.on("computer")) {
                double dt = Parity.schedule(this, t);
                if (dt > 0) try { this.graph.run(this, dt); } catch (RuntimeException e) { this.status = "graph error: " + e; }
            }
            this.links.flush(this.world, this.pos);
            if (this.fc != null && this.onModule() && this.cfg.on("autopilot")) this.autopilot(t);
            else if (this.fc != null) { this.fc.autoVel = null; this.fc.autoHeading = Double.NaN; }
            if (t % 10 == 0) {
                this.tele = this.telemetry();
                this.shown.clear();
                this.shown.putAll(this.shownNext);
                this.sync();
                this.world.notifyNeighborsOfStateChange(this.pos, this.getBlockType(), false);
            }
        }

        // ---------------- autopilot (Ship Control Module)
        private void autopilot(long t) {
            Flight fc = this.fc;
            if (this.stops.isEmpty()) { this.status = "autopilot: no schedule"; fc.autoVel = null; return; }
            this.stop = Math.floorMod(this.stop, this.stops.size());
            String name = this.stops.get(this.stop);
            BlockPos dock = dock(this.world, name);
            if (dock == null) { this.status = "autopilot: no dock '" + name + "'"; fc.autoVel = null; return; }
            Vec3d me = ShipSpace.center(this.world, this.pos);
            if (Double.isNaN(this.parkDrop)) this.parkDrop = this.measureDrop();
            // park point: the module sits right above the dock, the ship's bottom one block over the dock's top
            Vec3d park = new Vec3d(dock.getX() + 0.5, dock.getY() + 1 + this.parkDrop + 0.5, dock.getZ() + 0.5);
            double dx = park.x - me.x, dz = park.z - me.z, dist = Math.sqrt(dx * dx + dz * dz);
            double cruise = Math.max(park.y, Math.max(me.y, this.world.getHeight(new BlockPos(me.x, 0, me.z)).getY() + this.parkDrop + 4)) ;
            cruise = Math.max(cruise, park.y + this.cfg.get("cruise") * (dist > 12 ? 1 : 0));
            double speed = this.cfg.get("speed");
            double[] v = new double[3];
            double heading = Math.toDegrees(Math.atan2(-dx, dz));
            switch (this.phase) {
                case 0:      // climb
                    this.status = "climbing to " + Math.round(cruise);
                    v[1] = MathHelper.clamp((cruise - me.y) * 0.5, -6, 6);
                    if (Math.abs(cruise - me.y) < 1.5 || dist < 12) this.phase = 1;
                    break;
                case 1: {    // turn + cruise, climb over obstacles ahead
                    this.status = "flying to " + name + " (" + Math.round(dist) + " m)";
                    fc.autoHeading = dist > 3 ? heading : Double.NaN;
                    double turnErr = Math.abs(MathHelper.wrapDegrees(heading - fc.heading));
                    double sp = Math.min(speed, dist * 0.35 + 0.5) * (turnErr > 45 && dist > 6 ? 0.2 : 1);
                    v[0] = dx / Math.max(dist, 1e-3) * sp;
                    v[2] = dz / Math.max(dist, 1e-3) * sp;
                    double want = dist > 12 ? cruise : Math.max(park.y + 3, me.y - 0.5);
                    if (this.blockedAhead(me, v)) want = me.y + 6;
                    v[1] = MathHelper.clamp((want - me.y) * 0.5, -5, 5);
                    if (dist < 0.6) this.phase = 2;
                    break;
                }
                case 2:      // descend onto the dock
                    this.status = "docking at " + name;
                    v[0] = dx * 0.8;
                    v[2] = dz * 0.8;
                    v[1] = MathHelper.clamp((park.y - me.y) * 0.6, -3, 3);
                    // docked: on the park point, or sat down (stopped sinking) right over the dock
                    boolean still = Math.abs(fc.vs) < 0.08 && fc.speed < 0.2;
                    this.settle = still && dist < 0.8 && me.y - park.y < 2.5 ? this.settle + 1 : 0;
                    if ((Math.abs(park.y - me.y) < 0.4 && dist < 0.5) || this.settle > 30) { this.phase = 3; this.waited = 0; this.settle = 0; this.dockArrived(dock); }
                    break;
                default:     // docked: hold, wait, next stop
                    v[0] = dx * 0.8;
                    v[2] = dz * 0.8;
                    v[1] = (park.y - me.y) * 0.6;
                    int wait = this.stop < this.waits.size() ? this.waits.get(this.stop) : 5;
                    this.status = "docked at " + name + " (" + Math.max(0, wait - this.waited / 20) + " s)";
                    TileEntity d = this.world.getTileEntity(dock);
                    if (d instanceof DockTE) ((DockTE) d).docked = t;
                    if (++this.waited >= wait * 20 && !(d instanceof DockTE && ((DockTE) d).holding())) {
                        this.stop = (this.stop + 1) % this.stops.size();
                        this.phase = 0;
                    }
                    break;
            }
            fc.autoVel = v;
        }

        /** blocks from the module straight down to the ship's bottom (stops at the first non-ship gap) */
        private double measureDrop() {
            // the lowest ship block anywhere near the module (thrusters hang under a deck): that one must clear the dock
            int n = 0;
            PhysicsObject ship = this.shipNow;
            for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) for (int i = 1; i < 24; i++) {
                BlockPos q = this.pos.add(dx, -i, dz);
                if (!this.world.isAirBlock(q) && (ship == null || GizmoBridge.ship(this.world, q) == ship)) n = Math.max(n, i);
            }
            return n;
        }

        private int settle;

        private boolean blockedAhead(Vec3d me, double[] v) {
            double h = Math.sqrt(v[0] * v[0] + v[2] * v[2]);
            if (h < 0.5) return false;
            for (double d = 3; d <= 14; d += 1.5) {
                for (double yo = -this.parkDrop; yo <= 1; yo += 1) {
                    BlockPos b = new BlockPos(me.x + v[0] / h * d, me.y + yo, me.z + v[2] / h * d);
                    if (!this.world.isAirBlock(b) && GizmoBridge.ship(this.world, b) == null) return true;
                }
            }
            return false;
        }

        private void dockArrived(BlockPos dock) {
            TileEntity d = this.world.getTileEntity(dock);
            if (d instanceof DockTE && ((DockTE) d).cfg.on("refuel") && this.shipNow != null) ((DockTE) d).refuel(this.shipNow);
            if (d instanceof DockTE && this.shipNow != null) {
                String c = Extras.cargo((DockTE) d, this.shipNow, this.stops);
                if (!c.isEmpty()) ((DockTE) d).lastCargo = c;
            }
        }

        // ---------------- Graph.Io
        private static final int[] BITS = {GizmoBridge.FORWARD, GizmoBridge.BACK, GizmoBridge.LEFT, GizmoBridge.RIGHT, GizmoBridge.UP, GizmoBridge.DOWN, GizmoBridge.SPRINT};

        @Override
        public boolean key(int k) { return this.keys >= 0 && k >= 0 && k < 7 && (this.keys & BITS[k]) != 0; }

        @Override
        public double sensor(int what) {
            Flight f = this.fc;
            Vec3d me = ShipSpace.center(this.world, this.pos);
            switch (what) {
                case 0: return f == null ? me.y : f.alt;
                case 1: return f == null ? 0 : f.speed;
                case 2: return f == null ? 0 : f.vs;
                case 3: return f == null ? 0 : f.heading;
                case 4: return f == null ? 0 : f.pitch;
                case 5: return f == null ? 0 : f.roll;
                case 6: return f == null ? 0 : f.mass / 1000;
                case 7: return this.fuelPercent();
                case 8: return this.shipNow == null ? 0 : GizmoBridge.throttle(this.shipNow);
                default: return 0;
            }
        }

        private double fuelPercent() {
            if (this.shipNow == null) return 0;
            double sum = 0;
            int n = 0;
            for (TileEntity te : nl.melonstudios.create.aeronautics.AeroShips.shipTiles(this.shipNow)) {
                if (te instanceof Propulsion.ThrusterTE && !((Propulsion.ThrusterTE) te).electric()) {
                    Propulsion.ThrusterTE th = (Propulsion.ThrusterTE) te;
                    sum += Math.min(1, (th.fuel + th.fuelSlot.getCount() * 1600.0) / (64 * 1600.0));
                    n++;
                }
            }
            return n == 0 ? 0 : sum / n * 100;
        }

        @Nullable
        TileEntity comp(int index) {
            if (index < 1 || index > this.comps.size()) return null;
            return this.world.getTileEntity(this.pos.add(this.comps.get(index - 1)));
        }

        @Override
        public double component(int index) {
            TileEntity te = this.comp(index);
            if (te == null) return 0;
            float v = Bridges.value(te);
            if (v >= 0) return v;
            float b = Base.firstBar(Base.readout(te));
            return Math.max(0, b);
        }

        @Override
        public double redstoneIn() { return this.redstone(); }

        @Override
        public double link(String freq) { return Base.signal(this.world, this.pos, parseFreq(freq)); }

        @Override
        public void thrusters(String group, double level) {
            if (this.fc == null || group.isEmpty()) return;
            this.fc.groups.put(group, MathHelper.clamp(level, 0, 1));
            this.fc.groupsTick = this.world.getTotalWorldTime();
        }

        @Override
        public void component(int index, double level) {
            TileEntity te = this.comp(index);
            if (te == null) return;
            if (te instanceof Command) ((Command) te).command(level, this.world.getTotalWorldTime());
            else Bridges.command(te, MathHelper.clamp(level, 0, 1));
        }

        @Override
        public void flight(double[] in, boolean[] con) {
            Flight f = this.fc;
            if (f == null) return;
            f.controllerTick = this.world.getTotalWorldTime();
            if (con[0]) {
                boolean hold = in[0] > 0.5;
                if (hold && !f.holdAlt) f.altTarget = Double.NaN;      // the computer captures the altitude it is at
                f.holdAlt = hold;
            }
            if (con[1]) f.altTarget = in[1];
            if (con[2]) f.headingTarget = in[2];
            f.pitchTarget = con[3] ? MathHelper.clamp(in[3], -30, 30) : 0;
            f.rollTarget = con[4] ? MathHelper.clamp(in[4], -30, 30) : 0;
            if (con[5]) f.maxSpeed = MathHelper.clamp(in[5], 1, 60);
        }

        @Override
        public void linkOut(String freq, int level) { this.links.set(parseFreq(freq), level); }

        @Override
        public void redstoneOut(int level) { this.redstoneOut = Math.max(this.redstoneOut, level); }

        @Override
        public void display(String label, double value) { this.shownNext.put(label, value); }

        @Override
        protected int power(EnumFacing face) { return this.redstoneOut; }

        // ---------------- interaction / data
        @Override
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) {
            if (held.getItem() == GItems.SCHEDULE) {
                if (!this.world.isRemote) {
                    NBTTagCompound t = held.getTagCompound();
                    this.stops.clear();
                    this.waits.clear();
                    if (t != null) {
                        NBTTagList l = t.getTagList("Stops", Constants.NBT.TAG_COMPOUND);
                        for (int i = 0; i < l.tagCount(); i++) {
                            this.stops.add(l.getCompoundTagAt(i).getString("Dock"));
                            this.waits.add(l.getCompoundTagAt(i).getInteger("Wait"));
                        }
                    }
                    this.stop = 0;
                    this.phase = 0;
                    this.parkDrop = Double.NaN;
                    this.sync();
                    Base.say(p, "gizmos.msg.schedule_set", this.stops.size());
                }
                return 1;
            }
            if (held.isEmpty() && p.isSneaking()) {
                if (this.world.isRemote) Gizmos.proxy.openGraph(this.pos);
                return 1;
            }
            return 0;
        }

        @Override
        public List<BlockPos> components() { return this.comps; }

        @Override
        public void componentsChanged() { this.sync(); }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.graph", this.graph.nodes.size() + " nodes, " + this.comps.size() + " linked", -1));
            if (!this.status.isEmpty()) out.add(new Line("gizmos.read.status", this.status, -1));
            for (Map.Entry<String, Double> e : this.shown.entrySet()) out.add(new Line(e.getKey(), String.format("%.2f", e.getValue()), -1));
        }

        @Override
        protected void saveMore(NBTTagCompound t) {
            t.setTag("Graph", this.graph.write());
            t.setTag("Comps", writePositions(this.comps));
            NBTTagList l = new NBTTagList();
            for (int i = 0; i < this.stops.size(); i++) {
                NBTTagCompound c = new NBTTagCompound();
                c.setString("Dock", this.stops.get(i));
                c.setInteger("Wait", i < this.waits.size() ? this.waits.get(i) : 5);
                l.appendTag(c);
            }
            t.setTag("Stops", l);
            t.setInteger("Stop", this.stop);
            t.setInteger("Phase", this.phase);
            t.setString("Status", this.status);
            t.setTag("Tele", this.tele);
            NBTTagCompound sh = new NBTTagCompound();
            for (Map.Entry<String, Double> e : this.shown.entrySet()) sh.setDouble(e.getKey(), e.getValue());
            t.setTag("Shown", sh);
        }

        @Override
        protected void loadMore(NBTTagCompound t) {
            this.graph = Graph.read(t.getCompoundTag("Graph"));
            readPositions(t.getTagList("Comps", Constants.NBT.TAG_LONG), this.comps);
            this.stops.clear();
            this.waits.clear();
            NBTTagList l = t.getTagList("Stops", Constants.NBT.TAG_COMPOUND);
            for (int i = 0; i < l.tagCount(); i++) { this.stops.add(l.getCompoundTagAt(i).getString("Dock")); this.waits.add(l.getCompoundTagAt(i).getInteger("Wait")); }
            this.stop = t.getInteger("Stop");
            this.phase = t.getInteger("Phase");
            this.status = t.getString("Status");
            this.tele = t.getCompoundTag("Tele");
            this.shown.clear();
            NBTTagCompound sh = t.getCompoundTag("Shown");
            for (String k : sh.getKeySet()) this.shown.put(k, sh.getDouble(k));
        }

        @Override
        public void invalidate() {
            super.invalidate();
            if (this.world != null && !this.world.isRemote) this.links.clear(this.world, this.pos);
        }
    }

    /** a machine the graph / flight computer can command directly (0..1 or angle etc.) */
    public interface Command {
        void command(double value, long tick);
    }

    /** "minecraft:redstone+minecraft:gold_ingot" -> a Create Legacy+ link frequency */
    static LinkFrequency parseFreq(String s) {
        String[] parts = s.split("\\+");
        ItemStack a = stackOf(parts.length > 0 ? parts[0] : ""), b = stackOf(parts.length > 1 ? parts[1] : "");
        return Base.freq(a, b);
    }

    static ItemStack stackOf(String id) {
        id = id.trim();
        if (id.isEmpty()) return ItemStack.EMPTY;
        Item i = ForgeRegistries.ITEMS.getValue(new ResourceLocation(id.contains(":") ? id : "minecraft:" + id));
        return i == null || i == Items.AIR ? ItemStack.EMPTY : new ItemStack(i);
    }

    @Nullable
    static BlockPos dock(World w, String name) {
        Map<String, BlockPos> m = DOCKS.get(w.provider.getDimension());
        if (m == null) return null;
        BlockPos p = m.get(name);
        if (p != null && w.isBlockLoaded(p) && !(w.getTileEntity(p) instanceof DockTE)) { m.remove(name); return null; }
        return p;
    }

    // ================================================================== Ship Dock
    /** a named destination: redstone while a ship is docked, refuels docked thrusters from a chest next to it, can hold the ship */
    public static class DockTE extends GTE {
        long docked = -100;
        /** a Shipping Manifest put into the dock (cargo rules for ships docking here) */
        ItemStack manifest = ItemStack.EMPTY;
        String lastCargo = "";

        public DockTE() { super(Cfg.t("name", "Dock"), Cfg.b("refuel", true), Cfg.b("hold_redstone", false)); }

        @Override
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) {
            if (held.getItem() == Extras.MANIFEST) {
                if (!this.world.isRemote) {
                    ItemStack old = this.manifest;
                    this.manifest = held.copy();
                    p.setHeldItem(EnumHand.MAIN_HAND, old);
                    this.sync();
                    Base.say(p, "gizmos.msg.manifest_in");
                }
                return 1;
            }
            if (held.isEmpty() && p.isSneaking() && !this.manifest.isEmpty()) {
                if (!this.world.isRemote) { p.setHeldItem(EnumHand.MAIN_HAND, this.manifest); this.manifest = ItemStack.EMPTY; this.sync(); }
                return 1;
            }
            return 0;
        }

        @Override
        protected void broken() { if (!this.manifest.isEmpty()) net.minecraft.block.Block.spawnAsEntity(this.world, this.pos, this.manifest); }

        @Override
        protected void saveMore(NBTTagCompound t) { Base.writeStack(t, "Manifest", this.manifest); t.setString("Cargo", this.lastCargo); }

        @Override
        protected void loadMore(NBTTagCompound t) { this.manifest = Base.readStack(t, "Manifest"); this.lastCargo = t.getString("Cargo"); }

        @Override
        protected void serverTick() {
            if (this.world.getTotalWorldTime() % 20 == 0)
                DOCKS.computeIfAbsent(this.world.provider.getDimension(), k -> new ConcurrentHashMap<>()).put(this.cfg.text("name"), this.pos);
            boolean d = this.isDocked();
            if (d != (this.world.getTotalWorldTime() - this.docked < 4)) this.world.notifyNeighborsOfStateChange(this.pos, this.getBlockType(), false);
        }

        boolean isDocked() { return this.world.getTotalWorldTime() - this.docked < 3; }

        /** a redstone signal into the dock keeps a docked ship waiting (with "hold_redstone") */
        boolean holding() { return this.cfg.on("hold_redstone") && this.redstone() > 0; }

        @Override
        protected int power(EnumFacing face) { return this.isDocked() ? 15 : 0; }

        void refuel(PhysicsObject ship) {
            List<IItemHandler> sources = new ArrayList<>();
            for (EnumFacing f : EnumFacing.VALUES) {
                TileEntity te = this.world.getTileEntity(this.pos.offset(f));
                if (te != null && te.hasCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, f.getOpposite()))
                    sources.add(te.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, f.getOpposite()));
            }
            for (TileEntity te : nl.melonstudios.create.aeronautics.AeroShips.shipTiles(ship)) {
                if (!(te instanceof Propulsion.ThrusterTE)) continue;
                Propulsion.ThrusterTE th = (Propulsion.ThrusterTE) te;
                for (IItemHandler src : sources) for (int s = 0; s < src.getSlots(); s++) {
                    ItemStack can = src.extractItem(s, 64, true);
                    if (can.isEmpty()) continue;
                    ItemStack left = th.insertItem(0, can, true);
                    int moved = can.getCount() - left.getCount();
                    if (moved > 0) th.insertItem(0, src.extractItem(s, moved, false), false);
                }
            }
        }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.dock", this.cfg.text("name") + (this.isDocked() ? " (docked)" : ""), this.isDocked() ? 1 : 0));
            if (!this.manifest.isEmpty()) out.add(new Line("gizmos.read.manifest", (Extras.Manifest.collect(this.manifest) ? "collect " : "deliver ") + Extras.Manifest.list(this.manifest).size() + " kinds", -1));
            if (!this.lastCargo.isEmpty()) out.add(new Line("gizmos.read.cargo", this.lastCargo, -1));
        }
    }

    // ================================================================== Advanced Data Link
    /**
     * Wireless analog data: TX reads what is behind it (redstone, a comparator-readable block, or any machine's read-out
     * bar) and sends it on its frequency; RX gives the received level out of every face. Frequency = the two items set
     * by sneak-clicking it with an item (top half = 1st, bottom = 2nd).
     */
    public static class DataLinkTE extends GTE {
        ItemStack f1 = ItemStack.EMPTY, f2 = ItemStack.EMPTY;
        int level;
        final Base.LinkOut out = new Base.LinkOut();

        public DataLinkTE() { super(Cfg.e("mode", 0, "transmit", "receive"), Cfg.e("source", 0, "redstone", "comparator", "readout")); }

        @Override
        protected void serverTick() {
            LinkFrequency f = Base.freq(this.f1, this.f2);
            int old = this.level;
            if (this.cfg.get("mode") == 0) {
                EnumFacing back = this.facing().getOpposite();
                BlockPos b = this.pos.offset(back);
                int src = this.cfg.get("source");
                IBlockState s = this.world.getBlockState(b);
                if (src == 1 && s.hasComparatorInputOverride()) this.level = s.getComparatorInputOverride(this.world, b);
                else if (src == 2) this.level = Math.round(Math.max(0, Base.firstBar(Base.readout(this.world.getTileEntity(b)))) * 15);
                else this.level = this.world.getRedstonePower(b, back);
                this.out.set(f, this.level);
                this.out.flush(this.world, this.pos);
            } else {
                this.out.clear(this.world, this.pos);
                this.level = Base.signal(this.world, this.pos, f);
                if (this.level != old) this.world.notifyNeighborsOfStateChange(this.pos, this.getBlockType(), false);
            }
            if (this.level != old) this.sync();
        }

        @Override
        protected int power(EnumFacing face) { return this.cfg.get("mode") == 1 ? this.level : 0; }

        @Override
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) {
            if (held.isEmpty() || !p.isSneaking()) return 0;
            if (!this.world.isRemote) {
                if (hy >= 0.5) this.f1 = held.copy().splitStack(1); else this.f2 = held.copy().splitStack(1);
                this.sync();
                Base.say(p, "gizmos.msg.freq_set", held.getDisplayName());
            }
            return 1;
        }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.link", (this.cfg.get("mode") == 0 ? "TX " : "RX ") + this.level + "  [" + this.f1.getDisplayName() + " + " + this.f2.getDisplayName() + "]", this.level / 15f));
        }

        @Override
        public void invalidate() {
            super.invalidate();
            if (this.world != null && !this.world.isRemote) this.out.clear(this.world, this.pos);
        }

        @Override
        protected void saveMore(NBTTagCompound t) { Base.writeStack(t, "F1", this.f1); Base.writeStack(t, "F2", this.f2); t.setInteger("Level", this.level); }

        @Override
        protected void loadMore(NBTTagCompound t) { this.f1 = Base.readStack(t, "F1"); this.f2 = Base.readStack(t, "F2"); this.level = t.getInteger("Level"); }
    }

    // ================================================================== Double Button
    /**
     * Two wireless buttons (red = left, blue = right as you face it). Click a button with an item to give it that
     * frequency; empty hand presses it; sneak + empty hand cycles the response mode (pulse / toggle / hold 2 s).
     * Each button also powers the block it sits on while on.
     */
    public static class DoubleButtonTE extends GTE {
        final ItemStack[] freq = {ItemStack.EMPTY, ItemStack.EMPTY};
        public final int[] on = new int[2];
        final boolean[] latched = new boolean[2];
        final Base.LinkOut out = new Base.LinkOut();

        public DoubleButtonTE() { super(Cfg.e("mode_red", 0, "pulse", "toggle", "hold"), Cfg.e("mode_blue", 0, "pulse", "toggle", "hold")); }

        @Override
        protected void serverTick() {
            boolean changed = false;
            for (int i = 0; i < 2; i++) {
                if (this.on[i] > 0 && !this.latched[i]) { this.on[i]--; if (this.on[i] == 0) changed = true; }
                if (this.on[i] > 0) this.out.set(Base.freq(this.freq[i], ItemStack.EMPTY), 15);
            }
            this.out.flush(this.world, this.pos);
            if (changed) { this.sync(); this.world.notifyNeighborsOfStateChange(this.pos, this.getBlockType(), false); this.world.notifyNeighborsOfStateChange(this.pos.down(), this.getBlockType(), false); }
        }

        @Override
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) {
            EnumFacing f = this.facing();
            // which half: left / right along the block's own right axis
            EnumFacing right = f.rotateY();
            double along = right.getAxis() == EnumFacing.Axis.X ? hx : hz;
            if (right.getAxisDirection() == EnumFacing.AxisDirection.NEGATIVE) along = 1 - along;
            int b = along < 0.5 ? 1 : 0;
            if (this.world.isRemote) return 1;
            if (!held.isEmpty()) {
                this.freq[b] = held.copy().splitStack(1);
                Base.say(p, "gizmos.msg.freq_set", held.getDisplayName());
            } else if (p.isSneaking()) {
                String key = b == 0 ? "mode_red" : "mode_blue";
                this.cfg.setInt(key, (this.cfg.get(key) + 1) % 3);
                Base.say(p, "gizmos.msg.button_mode", net.minecraft.util.text.translation.I18n.translateToLocal("gizmos.cfg." + key + "." + this.cfg.opt(key).names[this.cfg.get(key)]));
            } else {
                int mode = this.cfg.get(b == 0 ? "mode_red" : "mode_blue");
                if (mode == 1) { this.latched[b] = !this.latched[b]; this.on[b] = this.latched[b] ? 1 : 0; }
                else { this.latched[b] = false; this.on[b] = mode == 2 ? 40 : 10; }
                this.world.playSound(null, this.pos, net.minecraft.init.SoundEvents.BLOCK_STONE_BUTTON_CLICK_ON, net.minecraft.util.SoundCategory.BLOCKS, 0.3F, b == 0 ? 0.6F : 0.7F);
                this.world.notifyNeighborsOfStateChange(this.pos, this.getBlockType(), false);
                this.world.notifyNeighborsOfStateChange(this.pos.down(), this.getBlockType(), false);
            }
            this.sync();
            return 1;
        }

        @Override
        protected int power(EnumFacing face) { return this.on[0] > 0 || this.on[1] > 0 ? 15 : 0; }

        @Override
        public void readout(List<Line> out) {
            for (int i = 0; i < 2; i++) out.add(new Line(i == 0 ? "gizmos.read.red" : "gizmos.read.blue", (this.on[i] > 0 ? "ON " : "off ") + this.freq[i].getDisplayName(), this.on[i] > 0 ? 1 : 0));
        }

        @Override
        public void invalidate() {
            super.invalidate();
            if (this.world != null && !this.world.isRemote) this.out.clear(this.world, this.pos);
        }

        @Override
        protected void saveMore(NBTTagCompound t) {
            Base.writeStack(t, "F0", this.freq[0]);
            Base.writeStack(t, "F1", this.freq[1]);
            t.setIntArray("On", this.on);
            t.setBoolean("L0", this.latched[0]);
            t.setBoolean("L1", this.latched[1]);
        }

        @Override
        protected void loadMore(NBTTagCompound t) {
            this.freq[0] = Base.readStack(t, "F0");
            this.freq[1] = Base.readStack(t, "F1");
            int[] o = t.getIntArray("On");
            if (o.length == 2) { this.on[0] = o[0]; this.on[1] = o[1]; }
            this.latched[0] = t.getBoolean("L0");
            this.latched[1] = t.getBoolean("L1");
        }
    }

    // ================================================================== Holographic Display + ACC Display
    /**
     * Holographic Display: projects a small 3D model of the ship it stands on (or of what is around it) above itself,
     * with floating status tags for every machine linked to it with the Contraption Network Linker (fuel, RPM, thrust,
     * burner level, tanks...). Server sends the read-outs every half second.
     */
    public static class HologramTE extends GTE implements Linked {
        public final List<BlockPos> comps = new ArrayList<>();
        public final Map<BlockPos, List<Line>> lines = new HashMap<>();
        /** client: cached ship model */
        public Object model;
        public long modelTime;

        public HologramTE() { super(Cfg.i("radius", 3, 16, 8), Cfg.i("size", 1, 6, 4), Cfg.i("height", 1, 6, 2), Cfg.b("spin", true), Cfg.b("labels", true), Cfg.e("tint", 0, "cyan", "green", "amber", "white")); }

        @Override
        protected void serverTick() {
            if (this.world.getTotalWorldTime() % 10 != 0) return;
            this.lines.clear();
            for (BlockPos p : this.comps) this.lines.put(p, Base.readout(this.world.getTileEntity(this.pos.add(p))));
            this.sync();
        }

        @Override
        public List<BlockPos> components() { return this.comps; }

        @Override
        public void componentsChanged() { this.sync(); this.model = null; }

        @Override
        public void readout(List<Line> out) { out.add(new Line("gizmos.read.hologram", this.comps.size() + " linked", -1)); }

        @Override
        public net.minecraft.util.math.AxisAlignedBB getRenderBoundingBox() { return new net.minecraft.util.math.AxisAlignedBB(this.pos).grow(8); }

        @Override
        public double getMaxRenderDistanceSquared() { return 96 * 96; }

        @Override
        protected void saveMore(NBTTagCompound t) {
            t.setTag("Comps", writePositions(this.comps));
            NBTTagList l = new NBTTagList();
            for (Map.Entry<BlockPos, List<Line>> e : this.lines.entrySet()) {
                NBTTagCompound c = new NBTTagCompound();
                c.setLong("P", e.getKey().toLong());
                NBTTagList ls = new NBTTagList();
                for (Line ln : e.getValue()) ls.appendTag(ln.write());
                c.setTag("L", ls);
                l.appendTag(c);
            }
            t.setTag("Lines", l);
        }

        @Override
        protected void loadMore(NBTTagCompound t) {
            readPositions(t.getTagList("Comps", Constants.NBT.TAG_LONG), this.comps);
            this.lines.clear();
            NBTTagList l = t.getTagList("Lines", Constants.NBT.TAG_COMPOUND);
            for (int i = 0; i < l.tagCount(); i++) {
                NBTTagCompound c = l.getCompoundTagAt(i);
                List<Line> ls = new ArrayList<>();
                NBTTagList x = c.getTagList("L", Constants.NBT.TAG_COMPOUND);
                for (int k = 0; k < x.tagCount(); k++) ls.add(Line.read(x.getCompoundTagAt(k)));
                this.lines.put(BlockPos.fromLong(c.getLong("P")), ls);
            }
        }
    }

    /**
     * ACC Display: a screen (joins with neighbours facing the same way into one big screen). Pages: flight telemetry of
     * its ship, the ACC graph's DISPLAY values, or - with a Universal Display Adaptor touching it - the read-out of the
     * machine on the adaptor's other side (any tank / battery / inventory / engine / kinetic block / computer).
     */
    public static class DisplayTE extends GTE {
        public final List<Line> lines = new ArrayList<>();
        /** plotter: the last 60 samples (every half second) of altitude, or of the first ACC value */
        public final java.util.ArrayDeque<Float> plot = new java.util.ArrayDeque<>();
        public String plotName = "";
        /** client: the screen's size when this one is the master (bottom-left), 0 = drawn by another */
        public int w = 1, h = 1;
        public boolean master = true;

        public DisplayTE() { super(Cfg.e("page", 0, "telemetry", "graph", "adaptor", "plotter", "camera"), Cfg.e("color", 0, "green", "amber", "cyan", "white")); }

        /** camera page: the nearest Camera's ray-cast picture (RGB, Parity.CameraTE.W x H) */
        public byte[] cam;

        @Override
        protected void serverTick() {
            if (this.world.getTotalWorldTime() % 10 != 0) return;
            this.lines.clear();
            int page = this.cfg.get("page");
            {   // the plotter samples always, so switching to it shows history at once
                Flight pf = Flight.get(this.ship());
                AccTE pa = pf == null ? this.nearestAcc() : null;
                float v = Float.NaN;
                if (pf != null) { v = (float) pf.alt; this.plotName = "altitude"; }
                else if (pa != null && !pa.shown.isEmpty()) { java.util.Map.Entry<String, Double> e = pa.shown.entrySet().iterator().next(); v = e.getValue().floatValue(); this.plotName = e.getKey(); }
                if (!Float.isNaN(v)) { this.plot.addLast(v); while (this.plot.size() > 60) this.plot.removeFirst(); }
            }
            TileEntity src = this.adaptorSource();
            if (page == 4) {
                Parity.CameraTE c = Parity.nearestCamera(this.world, this.pos);
                this.cam = c == null ? null : c.frame().clone();
                this.lines.add(new Line("gizmos.read.camera", c == null ? "no camera within 16 m" : c.seen, -1));
            } else if (page == 3) {
                this.lines.add(new Line("gizmos.read.plot", this.plotName.isEmpty() ? "-" : this.plotName + (this.plot.isEmpty() ? "" : String.format("  %.2f", this.plot.peekLast())), -1));
            } else if (page == 2 || src != null) {
                if (src != null) {
                    this.lines.add(new Line("gizmos.read.source", src.getBlockType().getLocalizedName(), -1));
                    this.lines.addAll(Base.readout(src));
                } else this.lines.add(new Line("gizmos.read.status", "no adaptor", -1));
            } else if (page == 1) {
                AccTE acc = this.nearestAcc();
                if (acc == null) this.lines.add(new Line("gizmos.read.status", "no ACC on this ship", -1));
                else {
                    for (Map.Entry<String, Double> e : acc.shown.entrySet()) this.lines.add(new Line(e.getKey(), String.format("%.2f", e.getValue()), -1));
                    if (!acc.status.isEmpty()) this.lines.add(new Line("gizmos.read.status", acc.status, -1));
                }
            } else {
                PhysicsObject ship = this.ship();
                Flight f = Flight.get(ship);
                if (f == null) this.lines.add(new Line("gizmos.read.status", ship == null ? "not on a ship" : "flight computer idle", -1));
                else {
                    this.lines.add(new Line("gizmos.read.alt", String.format("%.1f m", f.alt), -1));
                    this.lines.add(new Line("gizmos.read.speed", String.format("%.1f m/s  vs %+.1f", f.speed, f.vs), (float) Math.min(1, f.speed / 30)));
                    this.lines.add(new Line("gizmos.read.heading", String.format("%03.0f  p %+.0f  r %+.0f", (f.heading + 360) % 360, f.pitch, f.roll), -1));
                    this.lines.add(new Line("gizmos.read.mass", String.format("%.1f t", f.mass / 1000), -1));
                    this.lines.add(new Line("gizmos.read.computer", (f.running ? "ON" : "off") + (f.holdAlt ? String.format("  alt %.0f", f.altTarget) : "") + (f.autoVel != null ? "  AUTO" : ""), -1));
                }
            }
            this.sync();
        }

        @Nullable
        TileEntity adaptorSource() {
            for (EnumFacing f : EnumFacing.VALUES) {
                BlockPos a = this.pos.offset(f);
                if (this.world.getBlockState(a).getBlock() != GBlocks.DISPLAY_ADAPTOR) continue;
                for (EnumFacing g : EnumFacing.VALUES) {
                    BlockPos s = a.offset(g);
                    if (s.equals(this.pos)) continue;
                    TileEntity te = this.world.getTileEntity(s);
                    if (te != null && !(te instanceof DisplayTE)) return te;
                }
            }
            return null;
        }

        @Nullable
        AccTE nearestAcc() {
            for (BlockPos p : BlockPos.getAllInBoxMutable(this.pos.add(-12, -6, -12), this.pos.add(12, 6, 12))) {
                TileEntity te = this.world.getTileEntity(p);
                if (te instanceof AccTE) return (AccTE) te;
            }
            return null;
        }

        @Override
        public void readout(List<Line> out) { out.addAll(this.lines); }

        @Override
        protected void saveMore(NBTTagCompound t) {
            NBTTagList l = new NBTTagList();
            for (Line ln : this.lines) l.appendTag(ln.write());
            t.setTag("Lines", l);
            NBTTagList p = new NBTTagList();
            for (Float f : this.plot) p.appendTag(new net.minecraft.nbt.NBTTagFloat(f));
            t.setTag("Plot", p);
            t.setString("PlotName", this.plotName);
            if (this.cam != null && this.cfg.get("page") == 4) t.setByteArray("Cam", this.cam);
        }

        @Override
        protected void loadMore(NBTTagCompound t) {
            this.lines.clear();
            NBTTagList l = t.getTagList("Lines", Constants.NBT.TAG_COMPOUND);
            for (int i = 0; i < l.tagCount(); i++) this.lines.add(Line.read(l.getCompoundTagAt(i)));
            this.plot.clear();
            NBTTagList p = t.getTagList("Plot", Constants.NBT.TAG_FLOAT);
            for (int i = 0; i < p.tagCount(); i++) this.plot.add(p.getFloatAt(i));
            this.plotName = t.getString("PlotName");
            this.cam = t.hasKey("Cam") ? t.getByteArray("Cam") : null;
        }
    }
}
