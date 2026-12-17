package com.pride.gizmos;

import com.pride.gizmos.Base.GTE;
import com.pride.gizmos.Base.Line;
import io.netty.buffer.ByteBuf;
import net.minecraft.block.Block;
import net.minecraft.block.ITileEntityProvider;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTUtil;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityFurnace;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fml.common.registry.IEntityAdditionalSpawnData;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import nl.melonstudios.create.aeronautics.AeroForces;
import nl.melonstudios.create.aeronautics.GizmoBridge;
import nl.melonstudios.create.block.BlockKineticRotatedPillarBase;
import nl.melonstudios.create.block.actor.BlockBearing;
import nl.melonstudios.create.entity.EntityContraptionBase;
import nl.melonstudios.create.entity.EntityContraptionBearing;
import nl.melonstudios.create.kinetics.contraption.Contraption;
import nl.melonstudios.create.kinetics.contraption.IContraptionHolder;
import nl.melonstudios.create.kinetics.contraption.ContraptionAssembly;
import nl.melonstudios.create.kinetics.contraption.ContraptionResult;
import nl.melonstudios.create.kinetics.contraption.EnumMovementType;
import nl.melonstudios.create.tileentity.TileEntityKinetic;
import nl.melonstudios.create.tileentity.actor.TileEntityBearing;
import org.joml.Vector3d;
import org.valkyrienskies.mod.common.ships.ship_world.PhysicsObject;

import javax.annotation.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Bearings + actuators: Servo Bearing (angle-driven rotor, thrusters on it vector their push), Aileron Bearing (a
 * control surface: its rotor blocks are lifting plates), Vector Bearing (two-axis gimbal carrying one block, e.g. a
 * thruster), Scissor Piston, Physics Gantry (shaft + carriage) and the Claw.
 */
public final class Actuators {
    private Actuators() { }

    static final String[] DRIVE = {"redstone", "pitch", "yaw", "roll", "lift", "command", "stabilize"};

    /**
     * VS copies blocks and tile NBT, never entities: across a ship move a moving load (scissor platform, gantry
     * carriage, vector-bearing structure) rides in its holder's NBT ("packed": the contraption + where it was) and is
     * spawned again once the holder stands where the move was going (on the ship / back in the world), or after a
     * timeout if the move never happened.
     */
    static final class Pack {
        NBTTagCompound tag;
        boolean toShip;
        int age;

        Pack(NBTTagCompound tag, boolean toShip) { this.tag = tag; this.toShip = toShip; }

        boolean ready(World w, BlockPos pos) { return (GizmoBridge.ship(w, pos) != null) == this.toShip || ++this.age > (this.toShip ? 100 : 600); }

        NBTTagCompound write() { NBTTagCompound t = this.tag.copy(); t.setBoolean("ToShip", this.toShip); t.setInteger("Age", this.age); return t; }

        static Pack read(NBTTagCompound t) { Pack p = new Pack(t, t.getBoolean("ToShip")); p.age = t.getInteger("Age"); return p; }

        static Contraption contraption(IContraptionHolder holder, NBTTagCompound t) {
            Contraption c = new Contraption(holder);
            c.loadNBT(t.getCompoundTag("C"));
            return c;
        }
    }

    /** -1..1 from the drive mode: redstone (signal on the + side minus the - side, or 0..15 as 0..1), pilot keys, command */
    static double drive(GTE.Ctx c, int mode) {
        switch (mode) {
            case 0: return c.redstone;
            case 1: return c.axis(GizmoBridge.FORWARD, GizmoBridge.BACK);
            case 2: case 3: return c.axis(GizmoBridge.LEFT, GizmoBridge.RIGHT);
            case 4: return c.axis(GizmoBridge.UP, GizmoBridge.DOWN);
            case 5: return c.command;
            default: return 0;
        }
    }

    // ================================================================== Servo / Aileron bearing
    public static class ServoBlock extends BlockBearing {
        final boolean aileron;

        public ServoBlock(boolean aileron) { this.aileron = aileron; this.setHardness(2.5F); }

        @Nullable
        @Override
        public TileEntity createNewTileEntity(World w, int meta) { return new ServoTE(); }

        @Override
        public boolean onBlockActivated(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            if (hand == EnumHand.MAIN_HAND && p.isSneaking() && p.getHeldItem(hand).isEmpty()) {
                if (w.isRemote) Gizmos.proxy.openCfg(pos);
                return true;
            }
            ItemStack held = p.getHeldItem(hand);
            TileEntity te = w.getTileEntity(pos);
            if (!this.aileron && hand == EnumHand.MAIN_HAND && TileEntityFurnace.getItemBurnTime(held) > 0 && te instanceof ServoTE) {
                if (!w.isRemote) p.setHeldItem(hand, ((ServoTE) te).fuelInv.insertItem(0, held.copy(), false));
                return true;
            }
            return super.onBlockActivated(w, pos, s, p, hand, side, hx, hy, hz);
        }
    }

    /**
     * A bearing that turns its rotor to an ANGLE (not a speed): from redstone (the side facing + of the bearing's
     * axis minus the opposite side, or the plain level), the pilot's keys, a node graph command, or "stabilize" (holds
     * the rotor level against the ship's tilt). No shaft needed. Thrusters on a servo rotor push along their turned
     * nozzle (thrust vectoring); an aileron's rotor blocks are flat lifting plates.
     */
    public static class ServoTE extends TileEntityBearing implements AeroForces.Source, Cfg.Holder, Base.Readable, Control.Command, Supply.Host {
        final Cfg cfg = new Cfg(Cfg.e("drive", 0, DRIVE), Cfg.i("max", 5, 180, 45), Cfg.i("rate", 1, 30, 6), Cfg.b("invert", false),
                Cfg.e("rotor", 0, "auto", "redstone", "always"), Cfg.i("lift", 0, 400, 100),
                Cfg.i("priority", 0, 3, 2), Cfg.i("breaker", 0, 400, 0), Cfg.b("tripped", false));
        /** the servo motor runs on the ship's bus: without power it holds where it is */
        public final Supply.Elec elec = new Supply.Elec(4000, 48);
        private float lastTarget;
        private boolean moving;

        @Override
        public Supply.Burner burner() { return null; }

        @Override
        public Supply.Elec elec() { return this.elec; }

        @Override
        public double output() { return this.moving ? 1 : 0; }

        @Override
        public String rating() { return Supply.fmt(Gizmos.Conf.servoWatts, "W"); }
        public float target;
        double command;
        long commandTick = -100;
        /** rotor content (server scan) for the physics thread: thrusters {x,y,z,facing,kindThrust} and plates {x,y,z} */
        volatile double[][] thrusters = new double[0][], plates = new double[0][];
        volatile int plateAxis = 1;
        volatile double rotorLevel;
        volatile double[] bins = new double[6];
        /** rotor thrusters burn this (furnace fuel, burn-ticks) */
        double fuel;
        final net.minecraftforge.items.ItemStackHandler fuelInv = new net.minecraftforge.items.ItemStackHandler(1) {
            @Override
            public boolean isItemValid(int slot, ItemStack stack) { return TileEntityFurnace.getItemBurnTime(stack) > 0; }

            @Override
            protected void onContentsChanged(int slot) { ServoTE.this.markDirty(); }
        };

        public ServoTE() { this.movementType = EnumMovementType.NEVER_PLACE; }

        @Override
        public boolean hasCapability(net.minecraftforge.common.capabilities.Capability<?> cap, @Nullable EnumFacing f) {
            return cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY && !this.aileron() || super.hasCapability(cap, f);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(net.minecraftforge.common.capabilities.Capability<T> cap, @Nullable EnumFacing f) {
            return cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY && !this.aileron() ? (T) this.fuelInv : super.getCapability(cap, f);
        }

        /** rotor thrusters burn fuel like any thruster (beam ones run on nothing here); none left = they go quiet */
        private void burn() {
            if (!Gizmos.Conf.thrustersNeedFuel || this.rotorLevel <= 0) return;
            double rate = 0;
            for (double[] th : this.thrusters) if (th[4] != Propulsion.Kind.BEAM.thrust) rate += Gizmos.Conf.fuelPerTick * (th[4] < 1 ? 0.4 : 1) * this.rotorLevel;
            if (rate <= 0) return;
            if (this.fuel < rate) {
                ItemStack one = this.fuelInv.extractItem(0, 1, false);
                if (!one.isEmpty()) {
                    this.fuel += TileEntityFurnace.getItemBurnTime(one);
                    ItemStack back = one.getItem().getContainerItem(one);
                    if (!back.isEmpty()) this.fuelInv.insertItem(0, back, false);
                }
            }
            if (this.fuel < rate) this.rotorLevel = 0; else this.fuel -= rate;
        }

        boolean aileron() { return this.getBlockType() instanceof ServoBlock && ((ServoBlock) this.getBlockType()).aileron; }

        @Override
        protected float angularStep() {
            float diff = MathHelper.wrapDegrees(this.target - this.angle);
            float r = this.cfg.get("rate");
            return MathHelper.clamp(diff, -r, r);
        }

        @Override
        public void tick() {
            super.tick();
            if (this.world.isRemote) return;
            long t = this.world.getTotalWorldTime();
            PhysicsObject ship = GizmoBridge.ship(this.world, this.pos);
            int keys = ship == null ? -1 : GizmoBridge.shipKeys(ship, t);
            EnumFacing f = this.getFacing();
            EnumFacing plus = EnumFacing.getFacingFromAxis(EnumFacing.AxisDirection.POSITIVE, f.getAxis() == EnumFacing.Axis.Y ? EnumFacing.Axis.X : f.getAxis() == EnumFacing.Axis.X ? EnumFacing.Axis.Z : EnumFacing.Axis.X);
            int rp = this.world.getRedstonePower(this.pos.offset(plus), plus), rn = this.world.getRedstonePower(this.pos.offset(plus.getOpposite()), plus.getOpposite());
            GTE.Ctx c = new GTE.Ctx(keys, rp > 0 || rn > 0 ? (rp - rn) / 15.0 : this.world.isBlockIndirectlyGettingPowered(this.pos) / 15.0,
                    t - this.commandTick < 10 ? this.command : 0);
            int mode = this.cfg.get("drive");
            double v = drive(c, mode);
            Flight fc = Flight.get(ship);
            if (mode == 6 && fc != null) v = -(f.getAxis() == EnumFacing.Axis.X ? fc.pitch : fc.roll) / Math.max(1, this.cfg.get("max"));
            if (mode == 3 && this.cfg.on("invert")) v = -v;
            else if (this.cfg.on("invert")) v = -v;
            float want = (float) (MathHelper.clamp(v, -1, 1) * this.cfg.get("max"));
            this.moving = Math.abs(want - this.lastTarget) > 0.01F;
            double watts = this.moving ? Gizmos.Conf.servoWatts : Gizmos.Conf.servoWatts * 0.05;     // holding torque costs a little
            boolean powered = !this.elec.needed() || this.elec.draw(watts) > 0.5;
            this.elec.tick(this.world, this.pos, ship, this.cfg, watts);
            if (powered) this.target = want;
            this.lastTarget = this.target;
            if (t % 10 == 0) this.scan();
            int rot = this.cfg.get("rotor");
            this.rotorLevel = rot == 2 ? 1 : rot == 1 ? this.world.isBlockIndirectlyGettingPowered(this.pos) / 15.0 : fc != null && fc.active(t) ? 1 : 0;
            this.burn();
            if (fc != null) this.bins = fc.bins.clone();
            if (t % 5 == 0) this.sync();
        }

        @Override
        public void command(double value, long tick) { this.command = value; this.commandTick = tick; }

        private void scan() {
            EntityContraptionBearing c = this.attachedContraptionEntity;
            List<double[]> th = new ArrayList<>(), pl = new ArrayList<>();
            int minX = 99, maxX = -99, minY = 99, maxY = -99, minZ = 99, maxZ = -99;
            if (c != null && c.contraption != null) {
                for (Map.Entry<BlockPos, IBlockState> e : c.contraption.blocks.entrySet()) {
                    BlockPos p = e.getKey();
                    IBlockState s = e.getValue();
                    Block b = s.getBlock();
                    if (b == GBlocks.THRUSTER || b == GBlocks.MINI_THRUSTER || b == GBlocks.BEAM_THRUSTER) {
                        double k = b == GBlocks.THRUSTER ? 1 : b == GBlocks.MINI_THRUSTER ? Propulsion.Kind.MINI.thrust : Propulsion.Kind.BEAM.thrust;
                        th.add(new double[]{p.getX(), p.getY(), p.getZ(), s.getValue(Base.FACING).getOpposite().getIndex(), k});
                    } else if (this.aileron()) {
                        pl.add(new double[]{p.getX(), p.getY(), p.getZ()});
                        minX = Math.min(minX, p.getX()); maxX = Math.max(maxX, p.getX());
                        minY = Math.min(minY, p.getY()); maxY = Math.max(maxY, p.getY());
                        minZ = Math.min(minZ, p.getZ()); maxZ = Math.max(maxZ, p.getZ());
                    }
                }
            }
            this.thrusters = th.toArray(new double[0][]);
            this.plates = pl.toArray(new double[0][]);
            // a plate's normal: the axis (not the bearing's) along which the surface is thinnest
            EnumFacing.Axis ax = this.getFacing().getAxis();
            int[] span = {maxX - minX, maxY - minY, maxZ - minZ};
            int best = -1;
            for (int i = 0; i < 3; i++) if (i != ax.ordinal() && (best < 0 || span[i] < span[best])) best = i;
            this.plateAxis = best < 0 ? 1 : best;
        }

        @Override
        public void physics(AeroForces.Phys p) {
            if (!this.isAssembled()) return;
            EnumFacing f = this.getFacing();
            Vector3d axis = new Vector3d(f.getAxis() == EnumFacing.Axis.X ? 1 : 0, f.getAxis() == EnumFacing.Axis.Y ? 1 : 0, f.getAxis() == EnumFacing.Axis.Z ? 1 : 0);
            double rad = Math.toRadians(this.angle);
            BlockPos anchor = this.pos.offset(f);
            Vector3d base = new Vector3d(anchor.getX() + 0.5, anchor.getY() + 0.5, anchor.getZ() + 0.5);
            for (double[] t : this.thrusters) {
                EnumFacing push = EnumFacing.getFront((int) t[3]);
                Vector3d d = new Vector3d(push.getFrontOffsetX(), push.getFrontOffsetY(), push.getFrontOffsetZ()).rotateAxis(rad, axis.x, axis.y, axis.z);
                double lv = this.rotorLevel;
                if (this.cfg.get("rotor") == 0) {          // auto: how much of the flight computer's wish this direction serves
                    double s = 0;
                    for (EnumFacing e : EnumFacing.VALUES) s += Math.max(0, d.x * e.getFrontOffsetX() + d.y * e.getFrontOffsetY() + d.z * e.getFrontOffsetZ()) * this.bins[e.getIndex()];
                    lv *= Math.min(1, s);
                }
                if (lv <= 0) continue;
                Vector3d at = new Vector3d(t[0], t[1], t[2]).rotateAxis(rad, axis.x, axis.y, axis.z).add(base);
                p.pushLocal(at, d.mul(Gizmos.Conf.thrusterNewtons * t[4] * lv));
            }
            if (this.plates.length == 0) return;
            int pa = this.plateAxis;
            Vector3d n = new Vector3d(pa == 0 ? 1 : 0, pa == 1 ? 1 : 0, pa == 2 ? 1 : 0).rotateAxis(rad, axis.x, axis.y, axis.z);
            Vector3d nw = p.worldDir(n);
            Vector3d sum = new Vector3d(), centre = new Vector3d();
            for (double[] b : this.plates) {
                Vector3d at = new Vector3d(b[0], b[1], b[2]).rotateAxis(rad, axis.x, axis.y, axis.z).add(base);
                Vector3d v = p.velocityAt(at);
                double vn = v.dot(nw);
                // flat plate: pressure ~ 1/2 rho v_n |v| (rho 1.2) x lift %, pushing against the flow through it
                sum.add(new Vector3d(nw).mul(-0.6 * vn * v.length() * Gizmos.Conf.plateArea * this.cfg.get("lift") / 100.0));
                centre.add(at);
            }
            centre.div(this.plates.length);
            if (sum.lengthSquared() > 0) p.push(centre, sum);
        }

        @Override
        public Cfg cfg() { return this.cfg; }

        @Override
        public BlockPos cfgPos() { return this.pos; }

        @Override
        public void cfgChanged() { this.sync(); }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.angle", String.format("%.0f / %.0f deg", this.angle, this.target), Math.abs(this.angle) / Math.max(1F, this.cfg.get("max"))));
            if (this.thrusters.length > 0) {
                out.add(new Line("gizmos.read.rotor_thrusters", Integer.toString(this.thrusters.length), (float) this.rotorLevel));
                ItemStack f = this.fuelInv.getStackInSlot(0);
                out.add(new Line("gizmos.read.fuel", (int) (this.fuel / 20) + " s + " + f.getCount(), (float) Math.min(1, (this.fuel + f.getCount() * 1600) / (64 * 1600.0))));
            }
            if (this.plates.length > 0) out.add(new Line("gizmos.read.plates", Integer.toString(this.plates.length), -1));
        }

        @Override
        public NBTTagCompound writeToNBT(NBTTagCompound t) {
            super.writeToNBT(t);
            t.setTag("Cfg", this.cfg.write());
            t.setFloat("Target", this.target);
            t.setDouble("Fuel", this.fuel);
            t.setTag("FuelInv", this.fuelInv.serializeNBT());
            this.elec.save(t);
            this.elec.saveHistory(t);
            return t;
        }

        @Override
        public void readFromNBT(NBTTagCompound t) {
            super.readFromNBT(t);
            this.cfg.read(t.getCompoundTag("Cfg"));
            this.target = t.getFloat("Target");
            this.movementType = EnumMovementType.NEVER_PLACE;
            this.fuel = t.getDouble("Fuel");
            if (t.hasKey("FuelInv")) this.fuelInv.deserializeNBT(t.getCompoundTag("FuelInv"));
            this.elec.load(t);
        }

        @Override
        public void writePacket(com.melonstudios.melonlib.network.TrackedByteBuf buf) throws IOException { super.writePacket(buf); Kinetics.writeTag(buf, this.cfg.write()); buf.writeFloat(this.target); }

        @Override
        public void readPacket(ByteBuf buf) throws IOException { super.readPacket(buf); this.cfg.read(Kinetics.readTag(buf)); this.target = buf.readFloat(); }
    }

    // ================================================================== Vector Bearing
    /**
     * A two-axis gimbal head: click it (empty hand) with a block in front - usually a thruster - and the head takes it;
     * click again to put it back. The head tilts on both axes across the bearing (pilot keys, two redstone side pairs,
     * a command, or "stabilize": keeps the carried nozzle pointing straight down / back whatever the ship does).
     * A carried thruster burns the fuel put into the bearing and pushes along its tilted nozzle.
     */
    public static class VectorTE extends GTE implements AeroForces.Source, IItemHandler, Control.Command {
        public IBlockState carried = Blocks.AIR.getDefaultState();
        NBTTagCompound carriedTag;
        public float a, b, prevA, prevB;
        float ta, tb;
        double fuel;
        ItemStack slot = ItemStack.EMPTY;
        public float out;
        volatile double newtons;
        double cmdA, cmdB;
        long cmdTick = -100;
        /** a whole structure on the head (glued / attached blocks), or null = one carried block (or nothing) */
        @Nullable
        GimbalLoad gimbal;
        /** thrusters inside the structure, head-relative {x,y,z,facing,kind} (server scan, physics thread reads) */
        volatile double[][] gimbalThrusters = new double[0][];
        @Nullable
        Pack pack;

        public VectorTE() {
            super(Cfg.e("drive", 0, "keys", "redstone", "command", "stabilize"), Cfg.i("max", 5, 60, 30), Cfg.i("rate", 1, 20, 4),
                    Cfg.e("thrust", 0, "auto", "redstone", "always"));
        }

        public boolean thruster() {
            Block b = this.carried.getBlock();
            return b == GBlocks.THRUSTER || b == GBlocks.MINI_THRUSTER || b == GBlocks.BEAM_THRUSTER || this.gimbalThrusters.length > 0;
        }

        boolean holding() { return this.carried.getBlock() != Blocks.AIR || this.gimbal != null; }

        /** pick up what is in front: a single block stays a carried block, a glued structure becomes a gimbal load */
        boolean pickUp(@Nullable EntityPlayer p) {
            BlockPos front = this.pos.offset(this.facing());
            IBlockState s = this.world.getBlockState(front);
            if (s.getBlock().isAir(s, this.world, front) || s.getBlockHardness(this.world, front) < 0) return false;
            GimbalLoad g = new GimbalLoad(this.world);
            ContraptionResult r = Contraption.assemble(g, front, this.pos::equals, ContraptionAssembly.NO_CHECKER);
            if (r.hasFailed()) { if (p != null) Base.say(p, r.getError().error); return false; }
            Contraption c = r.getContraption();
            if (c.blocks.size() > 1) {
                g.init(c, this.pos, this.facing());
                this.world.spawnEntity(g);
                this.gimbal = g;
                this.scanGimbal();
                return true;
            }
            // one block: carry it on the head (works on ships without an entity)
            IBlockState one = c.blocks.isEmpty() ? s : c.blocks.values().iterator().next();
            TileEntity te = c.tileEntities.isEmpty() ? null : c.tileEntities.values().iterator().next();
            if (te instanceof Propulsion.ThrusterTE) this.fuel += ((Propulsion.ThrusterTE) te).fuel;
            this.carriedTag = te == null ? null : te.writeToNBT(new NBTTagCompound());
            this.carried = one;
            return true;
        }

        void scanGimbal() {
            List<double[]> th = new ArrayList<>();
            if (this.gimbal != null && this.gimbal.contraption != null)
                for (Map.Entry<BlockPos, IBlockState> e : this.gimbal.contraption.blocks.entrySet()) {
                    Block b = e.getValue().getBlock();
                    if (b != GBlocks.THRUSTER && b != GBlocks.MINI_THRUSTER && b != GBlocks.BEAM_THRUSTER) continue;
                    double k = b == GBlocks.THRUSTER ? 1 : b == GBlocks.MINI_THRUSTER ? Propulsion.Kind.MINI.thrust : Propulsion.Kind.BEAM.thrust;
                    BlockPos q = e.getKey();
                    th.add(new double[]{q.getX(), q.getY(), q.getZ(), e.getValue().getValue(Base.FACING).getIndex(), k});
                }
            this.gimbalThrusters = th.toArray(new double[0][]);
        }

        /** ship move: the structure rides in this tile's NBT (glue and all) until the move is done */
        boolean pack(boolean toShip) {
            if (this.gimbal == null || this.gimbal.isDead || this.gimbal.contraption == null) return false;
            NBTTagCompound t = new NBTTagCompound();
            t.setTag("C", this.gimbal.contraption.saveNBT(new NBTTagCompound()));
            this.pack = new Pack(t, toShip);
            this.gimbal.contraption = null;
            this.gimbal.setDead();
            this.gimbal = null;
            this.markDirty();
            return true;
        }

        private void unpack() {
            GimbalLoad g = new GimbalLoad(this.world);
            g.init(Pack.contraption(g, this.pack.tag), this.pos, this.facing());
            this.pack = null;
            this.world.spawnEntity(g);
            this.gimbal = g;
            this.scanGimbal();
            this.markDirty();
        }

        double kindThrust() {
            Block b = this.carried.getBlock();
            return b == GBlocks.MINI_THRUSTER ? Propulsion.Kind.MINI.thrust : b == GBlocks.BEAM_THRUSTER ? Propulsion.Kind.BEAM.thrust : 1;
        }

        @Override
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) {
            if (!held.isEmpty() && TileEntityFurnace.getItemBurnTime(held) > 0 && this.thruster()) {
                if (!this.world.isRemote) p.setHeldItem(EnumHand.MAIN_HAND, this.insertItem(0, held.copy(), false));
                return 1;
            }
            if (!held.isEmpty() || p.isSneaking()) return 0;
            if (this.world.isRemote) return 1;
            BlockPos front = this.pos.offset(this.facing());
            if (this.gimbal != null) {
                this.gimbal.placeBlocks();
                this.gimbal = null;
                this.gimbalThrusters = new double[0][];
                this.a = this.b = 0;
            } else if (this.carried.getBlock() == Blocks.AIR) {
                this.pickUp(p);
            } else {
                if (!this.world.isAirBlock(front)) { Base.say(p, "gizmos.msg.vector_blocked"); return 1; }
                this.world.setBlockState(front, this.carried, 3);
                if (this.carriedTag != null) {
                    TileEntity te = this.world.getTileEntity(front);
                    if (te != null) {
                        NBTTagCompound tag = this.carriedTag.copy();
                        tag.setInteger("x", front.getX()); tag.setInteger("y", front.getY()); tag.setInteger("z", front.getZ());
                        te.readFromNBT(tag);
                        te.markDirty();
                    }
                }
                this.carried = Blocks.AIR.getDefaultState();
                this.carriedTag = null;
                this.a = this.b = 0;
            }
            this.sync();
            return 1;
        }

        @Override
        public void command(double value, long tick) { this.cmdA = value; this.cmdTick = tick; }

        @Override
        protected void serverTick() {
            this.prevA = this.a;
            this.prevB = this.b;
            long t = this.world.getTotalWorldTime();
            if (this.pack != null) { if (this.pack.ready(this.world, this.pos)) this.unpack(); else return; }
            if (this.gimbal != null && this.gimbal.isDead) { this.gimbal = null; this.gimbalThrusters = new double[0][]; }
            if (this.gimbal != null && t % 20 == 0) this.scanGimbal();
            PhysicsObject ship = this.ship();
            Flight fc = ship == null ? null : Flight.of(ship, t);
            int keys = ship == null ? -1 : GizmoBridge.shipKeys(ship, t);
            int max = this.cfg.get("max");
            EnumFacing f = this.facing();
            EnumFacing s1 = perp(f, 0), s2 = perp(f, 1);
            switch (this.cfg.get("drive")) {
                case 0: {
                    GTE.Ctx c = new GTE.Ctx(keys, 0, 0);
                    this.ta = (float) (c.axis(GizmoBridge.FORWARD, GizmoBridge.BACK) * max);
                    this.tb = (float) (c.axis(GizmoBridge.LEFT, GizmoBridge.RIGHT) * max);
                    break;
                }
                case 1:
                    this.ta = (this.world.getRedstonePower(this.pos.offset(s1), s1) - this.world.getRedstonePower(this.pos.offset(s1.getOpposite()), s1.getOpposite())) / 15F * max;
                    this.tb = (this.world.getRedstonePower(this.pos.offset(s2), s2) - this.world.getRedstonePower(this.pos.offset(s2.getOpposite()), s2.getOpposite())) / 15F * max;
                    break;
                case 2:
                    this.ta = t - this.cmdTick < 10 ? (float) (this.cmdA * max) : 0;
                    this.tb = 0;
                    break;
                default:
                    if (fc != null) { this.ta = (float) MathHelper.clamp(-fc.pitch, -max, max); this.tb = (float) MathHelper.clamp(fc.roll, -max, max); }
            }
            float r = this.cfg.get("rate");
            this.a += MathHelper.clamp(this.ta - this.a, -r, r);
            this.b += MathHelper.clamp(this.tb - this.b, -r, r);

            double want = 0;
            if (this.thruster()) {
                int m = this.cfg.get("thrust");
                if (m == 2) want = 1;
                else if (m == 1) want = this.redstone() / 15.0;
                else if (fc != null && fc.active(t)) want = Math.max(fc.binLevel(f.getOpposite()), 0);
                if (fc != null) fc.capacity(t, f.getOpposite().getIndex(), Gizmos.Conf.thrusterNewtons * this.kindThrust() * Math.max(1, this.gimbalThrusters.length));
                if (Gizmos.Conf.thrustersNeedFuel && want > 0 && this.carried.getBlock() != GBlocks.BEAM_THRUSTER) {
                    double rate = Gizmos.Conf.fuelPerTick * want * Math.max(1, this.gimbalThrusters.length);
                    if (this.fuel < rate && !this.slot.isEmpty()) { this.fuel += TileEntityFurnace.getItemBurnTime(this.slot); this.slot.shrink(1); }
                    if (this.fuel < rate) want = 0; else this.fuel -= rate;
                }
            }
            this.out = (float) want;
            this.newtons = Gizmos.Conf.thrusterNewtons * this.kindThrust() * want * Math.max(1, this.gimbalThrusters.length);
            this.sync();
        }

        @Override
        protected void clientTick() {
            this.prevA = this.a;
            this.prevB = this.b;
            if (this.out > 0.02 && this.carried.getBlock() != Blocks.AIR) Gizmos.proxy.vectorFx(this);
        }

        /** the two tilt axes across a facing */
        public static EnumFacing perp(EnumFacing f, int i) {
            if (f.getAxis() == EnumFacing.Axis.Y) return i == 0 ? EnumFacing.EAST : EnumFacing.SOUTH;
            return i == 0 ? EnumFacing.UP : f.rotateY();
        }

        /** nozzle direction (ship space): the carried block's own facing tilted by a about perp0 and b about perp1 */
        public Vector3d nozzle(float pa, float pb) {
            EnumFacing f = this.facing();
            EnumFacing own = this.carried.getPropertyKeys().contains(Base.FACING) ? this.carried.getValue(Base.FACING) : f;
            Vector3d d = new Vector3d(own.getFrontOffsetX(), own.getFrontOffsetY(), own.getFrontOffsetZ());
            EnumFacing p0 = perp(f, 0), p1 = perp(f, 1);
            d.rotateAxis(Math.toRadians(pa), p1.getFrontOffsetX(), p1.getFrontOffsetY(), p1.getFrontOffsetZ());
            d.rotateAxis(Math.toRadians(pb), p0.getFrontOffsetX(), p0.getFrontOffsetY(), p0.getFrontOffsetZ());
            return d;
        }

        /** a head-relative vector turned by the gimbal (same turn as the nozzle) */
        public Vector3d turn(Vector3d d, float pa, float pb) {
            EnumFacing f = this.facing();
            EnumFacing p0 = perp(f, 0), p1 = perp(f, 1);
            d.rotateAxis(Math.toRadians(pa), p1.getFrontOffsetX(), p1.getFrontOffsetY(), p1.getFrontOffsetZ());
            d.rotateAxis(Math.toRadians(pb), p0.getFrontOffsetX(), p0.getFrontOffsetY(), p0.getFrontOffsetZ());
            return d;
        }

        @Override
        public void physics(AeroForces.Phys p) {
            double n = this.newtons;
            if (n <= 0 || this.isInvalid()) return;
            BlockPos front = this.pos.offset(this.facing());
            double[][] gt = this.gimbalThrusters;
            if (gt.length == 0) {
                Vector3d at = new Vector3d(front.getX() + 0.5, front.getY() + 0.5, front.getZ() + 0.5);
                p.pushLocal(at, this.nozzle(this.a, this.b).mul(-n));
                return;
            }
            // every thruster of the structure: its place and nozzle turned about the head (pivot = the bearing's face)
            EnumFacing f = this.facing();
            Vector3d pivot = new Vector3d(front.getX() + 0.5 - f.getFrontOffsetX() * 0.5, front.getY() + 0.5 - f.getFrontOffsetY() * 0.5, front.getZ() + 0.5 - f.getFrontOffsetZ() * 0.5);
            double each = n / gt.length;
            for (double[] t : gt) {
                Vector3d rel = new Vector3d(t[0] + f.getFrontOffsetX() * 0.5, t[1] + f.getFrontOffsetY() * 0.5, t[2] + f.getFrontOffsetZ() * 0.5);
                Vector3d at = this.turn(rel, this.a, this.b).add(pivot);
                EnumFacing own = EnumFacing.getFront((int) t[3]);
                Vector3d d = this.turn(new Vector3d(own.getFrontOffsetX(), own.getFrontOffsetY(), own.getFrontOffsetZ()), this.a, this.b);
                p.pushLocal(at, d.mul(-each * t[4]));
            }
        }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.gimbal", String.format("%.0f / %.0f deg", this.a, this.b), -1));
            if (this.thruster()) {
                out.add(new Line("gizmos.read.thrust", String.format("%.1f kN", this.newtons / 1000), this.out));
                out.add(new Line("gizmos.read.fuel", (int) (this.fuel / 20) + " s + " + this.slot.getCount(), (float) Math.min(1, (this.fuel + this.slot.getCount() * 1600) / (64 * 1600.0))));
            } else out.add(new Line("gizmos.read.carried", this.carried.getBlock().getLocalizedName(), -1));
            if (this.gimbal != null && this.gimbal.contraption != null) out.add(new Line("gizmos.read.structure", this.gimbal.contraption.blocks.size() + " blocks", -1));
        }

        @Override
        protected void broken() {
            if (this.carried.getBlock() != Blocks.AIR) Block.spawnAsEntity(this.world, this.pos, new ItemStack(this.carried.getBlock(), 1, this.carried.getBlock().damageDropped(this.carried)));
            if (!this.slot.isEmpty()) Block.spawnAsEntity(this.world, this.pos, this.slot);
        }

        @Override
        public AxisAlignedBB getRenderBoundingBox() { return new AxisAlignedBB(this.pos).grow(2); }

        @Override
        protected void saveMore(NBTTagCompound t) {
            t.setTag("Carried", NBTUtil.writeBlockState(new NBTTagCompound(), this.carried));
            if (this.carriedTag != null) t.setTag("CarriedTag", this.carriedTag);
            t.setFloat("A", this.a);
            t.setFloat("B", this.b);
            t.setDouble("Fuel", this.fuel);
            Base.writeStack(t, "Slot", this.slot);
            t.setFloat("Out", this.out);
            if (this.pack != null) t.setTag("Pack", this.pack.write());
        }

        @Override
        protected void loadMore(NBTTagCompound t) {
            this.carried = NBTUtil.readBlockState(t.getCompoundTag("Carried"));
            this.carriedTag = t.hasKey("CarriedTag") ? t.getCompoundTag("CarriedTag") : null;
            this.a = t.getFloat("A");
            this.b = t.getFloat("B");
            this.fuel = t.getDouble("Fuel");
            this.slot = Base.readStack(t, "Slot");
            this.out = t.getFloat("Out");
            this.pack = t.hasKey("Pack") ? Pack.read(t.getCompoundTag("Pack")) : null;
        }

        @Override
        public int getSlots() { return 1; }

        @Override
        public ItemStack getStackInSlot(int s) { return this.slot; }

        @Override
        public ItemStack insertItem(int s, ItemStack stack, boolean sim) {
            if (TileEntityFurnace.getItemBurnTime(stack) <= 0 || (!this.slot.isEmpty() && !ItemStack.areItemsEqual(this.slot, stack))) return stack;
            int n = Math.min(64 - this.slot.getCount(), stack.getCount());
            if (n <= 0) return stack;
            if (!sim) { if (this.slot.isEmpty()) { this.slot = stack.copy(); this.slot.setCount(n); } else this.slot.grow(n); this.markDirty(); }
            ItemStack r = stack.copy();
            r.shrink(n);
            return r;
        }

        @Override
        public ItemStack extractItem(int s, int a, boolean sim) { return ItemStack.EMPTY; }

        @Override
        public int getSlotLimit(int s) { return 64; }

        @Override
        public boolean hasCapability(Capability<?> cap, @Nullable EnumFacing f) { return cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY || super.hasCapability(cap, f); }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> cap, @Nullable EnumFacing f) { return cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY ? (T) this : super.getCapability(cap, f); }
    }

    // ================================================================== Scissor Piston
    /**
     * A scissor lift: redstone 0-15 sets how far (0..max blocks) it pushes the platform in front of it (the block
     * touching its head, plus anything glued to that); rotation on its shaft drives it (speed ~ RPM). The lattice is
     * drawn joint to joint between the piston head and the platform.
     */
    public static class ScissorBlock extends Base.GDir {
        public ScissorBlock() { super(Material.IRON, MapColor.IRON, SoundType.METAL); }
    }

    public static class ScissorTE extends GTE implements Control.Command {
        public float ext, prevExt;
        float target;
        @Nullable
        SlideLoad load;
        double cmd = -1;
        long cmdTick = -100;

        public ScissorTE() { super(Cfg.i("length", 1, 16, 6), Cfg.i("speed", 1, 20, 6), Cfg.e("drive", 0, "redstone", "command", "lift keys", "shaft")); }

        /** shaft mode: the shaft / cog touching the back drives it, + RPM extends, - RPM retracts, speed ~ RPM */
        float shaftRpm() {
            TileEntity te = this.world.getTileEntity(this.pos.offset(this.facing().getOpposite()));
            return te instanceof TileEntityKinetic ? ((TileEntityKinetic) te).getSpeed() : 0;
        }

        @Nullable
        Pack pack;

        /** ship move: the raised platform rides in this tile's NBT and comes back out at the same height */
        boolean pack(boolean toShip) {
            if (this.load == null || this.load.isDead || this.load.contraption == null) return false;
            NBTTagCompound t = new NBTTagCompound();
            t.setTag("C", this.load.contraption.saveNBT(new NBTTagCompound()));
            t.setTag("Grab", this.load.grabbedTag());
            this.pack = new Pack(t, toShip);
            this.load.contraption = null;
            this.load.setDead();
            this.load = null;
            this.markDirty();
            return true;
        }

        @Override
        public void command(double value, long tick) { this.cmd = value; this.cmdTick = tick; }

        @Override
        protected void serverTick() {
            this.prevExt = this.ext;
            if (this.pack != null) {
                if (!this.pack.ready(this.world, this.pos)) return;
                SlideLoad e = new SlideLoad(this.world);
                e.init(Pack.contraption(e, this.pack.tag), this.pos, this.pos.offset(this.facing()), this.facing(), SlideLoad.SCISSOR);
                e.readGrabbed(this.pack.tag.getCompoundTag("Grab"));
                e.offset = this.ext;
                e.follow();
                e.prevPosX = e.posX; e.prevPosY = e.posY; e.prevPosZ = e.posZ;
                this.pack = null;
                this.world.spawnEntity(e);
                this.load = e;
                this.target = this.ext;
                this.sync();
            }
            int max = this.cfg.get("length");
            int mode = this.cfg.get("drive");
            if (mode == 1 && this.world.getTotalWorldTime() - this.cmdTick < 10) this.target = (float) (MathHelper.clamp(this.cmd, 0, 1) * max);
            else if (mode == 2) {
                PhysicsObject ship = this.ship();
                int k = ship == null ? -1 : GizmoBridge.shipKeys(ship, this.world.getTotalWorldTime());
                if (k >= 0 && (k & GizmoBridge.UP) != 0) this.target = Math.min(max, this.target + 0.1f);
                if (k >= 0 && (k & GizmoBridge.DOWN) != 0) this.target = Math.max(0, this.target - 0.1f);
            } else if (mode == 3) {
                float rpm = this.shaftRpm();
                this.target = rpm > 0 ? max : rpm < 0 ? 0 : this.ext;
            } else this.target = this.redstone() / 15F * max;
            float step = mode == 3 ? Math.abs(this.shaftRpm()) / 256F * 0.4F : this.cfg.get("speed") / 80F;
            float before = this.ext;
            if (this.target > this.ext && this.load == null) {
                if (!this.assemble(0)) this.target = this.ext;
            }
            if (this.load != null && this.target > this.ext && !this.load.fits(this.ext + step)) this.target = this.ext;
            this.ext += MathHelper.clamp(this.target - this.ext, -step, step);
            if (this.load != null && this.ext <= 0.001 && this.target <= 0.001) {
                this.ext = 0;
                this.load.placeAt(0);
                this.load = null;
            }
            if (before != this.ext || this.world.getTotalWorldTime() % 20 == 0) this.sync();
        }

        boolean assemble(int k) {
            BlockPos start = this.pos.offset(this.facing());
            if (this.world.isAirBlock(start)) return false;
            SlideLoad e = new SlideLoad(this.world);
            ContraptionResult r = Contraption.assemble(e, start, this.pos::equals, ContraptionAssembly.NO_CHECKER);
            if (r.hasFailed()) return false;
            e.init(r.getContraption(), this.pos, start, this.facing(), SlideLoad.SCISSOR);
            this.world.spawnEntity(e);
            this.load = e;
            return true;
        }

        @Override
        protected void clientTick() { this.prevExt = this.ext; }

        @Override
        public AxisAlignedBB getRenderBoundingBox() { return new AxisAlignedBB(this.pos).grow(17); }

        @Override
        public void readout(List<Line> out) { out.add(new Line("gizmos.read.extension", String.format("%.1f / %d", this.ext, this.cfg.get("length")), this.ext / this.cfg.get("length"))); }

        @Override
        protected void saveMore(NBTTagCompound t) { t.setFloat("Ext", this.ext); t.setFloat("Target", this.target); if (this.pack != null) t.setTag("Pack", this.pack.write()); }

        @Override
        protected void loadMore(NBTTagCompound t) { this.ext = t.getFloat("Ext"); this.target = t.getFloat("Target"); this.pack = t.hasKey("Pack") ? Pack.read(t.getCompoundTag("Pack")) : null; }
    }

    // ================================================================== Physics Gantry
    /** gantry rail: a shaft-like kinetic block (axis); carriages ride it at |RPM| / 256 x 8 blocks per second */
    public static class GantryShaft extends BlockKineticRotatedPillarBase implements ITileEntityProvider {
        public GantryShaft() {
            super(Material.IRON, MapColor.IRON);
            this.setSoundType(SoundType.METAL);
        }

        @Nullable
        @Override
        public TileEntity createNewTileEntity(World w, int meta) { return new ShaftTE(); }

        @Override
        public boolean hasShaftTowards(World world, BlockPos pos, IBlockState state, EnumFacing side) { return side.getAxis() == state.getValue(AXIS); }

        @Override
        public EnumFacing.Axis getRotationAxis(IBlockState state) { return state.getValue(AXIS); }

        @Override
        public IBlockState getStateForPlacement(World w, BlockPos pos, EnumFacing facing, float hx, float hy, float hz, int meta, net.minecraft.entity.EntityLivingBase placer, EnumHand hand) {
            return this.getDefaultState().withProperty(AXIS, facing.getAxis());
        }

        /** sneak + empty hand: every carriage load on this rail is set down */
        @Override
        public boolean onBlockActivated(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            if (hand != EnumHand.MAIN_HAND || !p.isSneaking() || !p.getHeldItem(hand).isEmpty()) return false;
            if (!w.isRemote) {
                for (SlideLoad l : w.getEntitiesWithinAABB(SlideLoad.class, new AxisAlignedBB(pos).grow(64)))
                    if (l.kind == SlideLoad.GANTRY && l.onRail(pos)) l.placeAt(Math.round(l.offset));
            }
            return true;
        }
    }

    public static class ShaftTE extends TileEntityKinetic {
        /** gantry loads packed across a ship move: contraption + start (relative) + direction + offset + claws */
        final List<Pack> packs = new ArrayList<>();

        boolean pack(SlideLoad l, boolean toShip) {
            if (l.contraption == null) return false;
            NBTTagCompound t = new NBTTagCompound();
            t.setTag("C", l.contraption.saveNBT(new NBTTagCompound()));
            t.setLong("Start", l.start.subtract(this.pos).toLong());
            t.setInteger("Dir", l.dir.getIndex());
            t.setFloat("Offset", l.offset);
            t.setTag("Grab", l.grabbedTag());
            this.packs.add(new Pack(t, toShip));
            l.contraption = null;
            l.setDead();
            this.markDirty();
            return true;
        }

        @Override
        public void tick() {
            super.tick();
            if (this.world.isRemote || this.packs.isEmpty()) return;
            for (java.util.Iterator<Pack> it = this.packs.iterator(); it.hasNext(); ) {
                Pack p = it.next();
                if (!p.ready(this.world, this.pos)) continue;
                SlideLoad e = new SlideLoad(this.world);
                e.init(Pack.contraption(e, p.tag), this.pos, this.pos.add(BlockPos.fromLong(p.tag.getLong("Start"))), EnumFacing.getFront(p.tag.getInteger("Dir")), SlideLoad.GANTRY);
                e.readGrabbed(p.tag.getCompoundTag("Grab"));
                e.offset = p.tag.getFloat("Offset");
                e.follow();
                e.prevPosX = e.posX; e.prevPosY = e.posY; e.prevPosZ = e.posZ;
                this.world.spawnEntity(e);
                it.remove();
                this.markDirty();
            }
        }

        @Override
        public NBTTagCompound writeToNBT(NBTTagCompound t) {
            super.writeToNBT(t);
            if (!this.packs.isEmpty()) {
                net.minecraft.nbt.NBTTagList l = new net.minecraft.nbt.NBTTagList();
                for (Pack p : this.packs) l.appendTag(p.write());
                t.setTag("Packs", l);
            }
            return t;
        }

        @Override
        public void readFromNBT(NBTTagCompound t) {
            super.readFromNBT(t);
            this.packs.clear();
            net.minecraft.nbt.NBTTagList l = t.getTagList("Packs", 10);
            for (int i = 0; i < l.tagCount(); i++) this.packs.add(Pack.read(l.getCompoundTagAt(i)));
        }
    }

    /** carriage: sits against a gantry rail (facing = away from it); click to assemble it + what is stuck / glued to it */
    public static class CarriageBlock extends Base.GDir {
        public CarriageBlock() { super(Material.IRON, MapColor.IRON, SoundType.METAL); }

        /** the block on its far side (e.g. a Claw) moves with it */
        public void create$addStickyLocations(World world, BlockPos pos, IBlockState state, List<BlockPos> positions) {
            positions.add(pos.offset(state.getValue(Base.FACING)));
        }
    }

    public static class CarriageTE extends GTE {
        @Override
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) {
            if (!held.isEmpty()) return 0;
            if (this.world.isRemote) return 1;
            String err = this.ride();
            if (err != null) Base.say(p, err);
            return 1;
        }

        @Nullable
        String ride() {
            EnumFacing f = this.facing();
            BlockPos rail = this.pos.offset(f.getOpposite());
            IBlockState rs = this.world.getBlockState(rail);
            if (!(rs.getBlock() instanceof GantryShaft)) return "gizmos.msg.no_rail";
            EnumFacing.Axis axis = rs.getValue(BlockKineticRotatedPillarBase.AXIS);
            BlockPos here = this.pos;
            SlideLoad e = new SlideLoad(this.world);
            ContraptionResult r = Contraption.assemble(e, here, q -> this.world.getBlockState(q).getBlock() instanceof GantryShaft, ContraptionAssembly.NO_CHECKER);
            if (r.hasFailed()) return r.getError().error;
            e.init(r.getContraption(), rail, here, EnumFacing.getFacingFromAxis(EnumFacing.AxisDirection.POSITIVE, axis), SlideLoad.GANTRY);
            this.world.spawnEntity(e);
            return null;
        }
    }

    // ================================================================== the moving load (scissor platform / gantry carriage)
    /**
     * A Create Legacy+ contraption that slides along one axis: offset blocks from where it was picked up. Scissor: the
     * piston tile sets the offset. Gantry: it reads the rail's RPM under it and moves itself, stopping at the rail's
     * end. Claws in it grab the block under them (redstone / link signal on the claw's frequency).
     */
    public static class SlideLoad extends EntityContraptionBase implements IEntityAdditionalSpawnData {
        static final int SCISSOR = 0, GANTRY = 1;
        public Contraption contraption;
        BlockPos holder = BlockPos.ORIGIN, start = BlockPos.ORIGIN;
        EnumFacing dir = EnumFacing.UP;
        int kind;
        public float offset;
        /** claws: contraption position -> carried block (air = open) */
        public final Map<BlockPos, IBlockState> grabbed = new java.util.HashMap<>();
        public SlideLoad(World w) { super(w); this.setSize(1, 1); }

        void init(Contraption c, BlockPos holder, BlockPos start, EnumFacing dir, int kind) {
            this.contraption = c;
            this.holder = holder;
            this.start = start;
            this.dir = dir;
            this.kind = kind;
            this.offset = 0;
            this.follow();
            this.prevPosX = this.posX; this.prevPosY = this.posY; this.prevPosZ = this.posZ;
        }

        void follow() {
            this.setPositionInternal(this.start.getX() + 0.5 + this.dir.getFrontOffsetX() * this.offset, this.start.getY() + 0.5 + this.dir.getFrontOffsetY() * this.offset,
                    this.start.getZ() + 0.5 + this.dir.getFrontOffsetZ() * this.offset);
        }

        boolean onRail(BlockPos rail) {
            for (int i = -64; i <= 64; i++) if (this.holder.offset(this.dir, i).equals(rail)) return true;
            return false;
        }

        @Override
        public void onUpdate() {
            super.onUpdate();
            this.setFire(0);
            if (this.contraption == null) { if (!this.world.isRemote) this.setDead(); return; }
            if (this.kind == SCISSOR) {
                TileEntity te = this.world.getTileEntity(this.holder);
                if (te instanceof ScissorTE) {
                    ScissorTE s = (ScissorTE) te;
                    if (!this.world.isRemote) s.load = this;
                    this.offset = s.ext;
                } else if (!this.world.isRemote && this.world.isBlockLoaded(this.holder)) { this.placeAt(Math.round(this.offset)); return; }
            } else {
                BlockPos railHere = this.holder.offset(this.dir, Math.round(this.offset));
                TileEntity te = this.world.getTileEntity(railHere);
                if (te instanceof ShaftTE) {
                    float sp = ((ShaftTE) te).getSpeed() / 256F * 0.4F;
                    float next = this.offset + sp;
                    BlockPos ahead = this.holder.offset(this.dir, (int) Math.round(next + Math.signum(sp) * 0.5));
                    if (sp != 0 && this.world.getBlockState(ahead).getBlock() instanceof GantryShaft && this.fits(next)) this.offset = next;
                    else if (sp != 0) this.offset = Math.round(this.offset);
                }
            }
            this.follow();
            if (!this.world.isRemote && this.ticksExisted % 2 == 0) this.claws();
        }

        /** a claw's signal: its Redstone Link frequency (set on the claw before assembling) or redstone at the carriage */
        private void claws() {
            boolean changed = false;
            for (Map.Entry<BlockPos, IBlockState> e : this.contraption.blocks.entrySet()) {
                if (e.getValue().getBlock() != GBlocks.CLAW) continue;
                TileEntity cte = this.contraption.tileEntities.get(e.getKey());
                int sig = 0;
                BlockPos clawWorld = new BlockPos(this.posX - 0.5 + e.getKey().getX() + 0.5, this.posY - 0.5 + e.getKey().getY() + 0.5, this.posZ - 0.5 + e.getKey().getZ() + 0.5);
                if (cte instanceof ClawTE) sig = ((ClawTE) cte).signalAt(this.world, clawWorld);
                IBlockState held = this.grabbed.get(e.getKey());
                BlockPos below = clawWorld.down();
                if (sig > 0 && held == null) {
                    IBlockState s = this.world.getBlockState(below);
                    if (!s.getBlock().isAir(s, this.world, below) && s.getBlockHardness(this.world, below) >= 0 && !s.getMaterial().isLiquid() && this.world.getTileEntity(below) == null) {
                        this.grabbed.put(e.getKey(), s);
                        this.world.setBlockToAir(below);
                        changed = true;
                    }
                } else if (sig == 0 && held != null) {
                    if (this.world.getBlockState(below).getBlock().isReplaceable(this.world, below)) this.world.setBlockState(below, held);
                    else Block.spawnAsEntity(this.world, below, new ItemStack(held.getBlock(), 1, held.getBlock().damageDropped(held)));
                    this.grabbed.remove(e.getKey());
                    changed = true;
                }
            }
            if (changed) Gizmos.NET.sendToAllTracking(new Net.LoadClaws(this), this);
        }

        public boolean fits(double off) {
            for (BlockPos b : this.contraption.blocks.keySet()) {
                for (double c : new double[]{off, off + 0.999}) {
                    BlockPos q = new BlockPos(this.start.getX() + b.getX() + this.dir.getFrontOffsetX() * c, this.start.getY() + b.getY() + this.dir.getFrontOffsetY() * c,
                            this.start.getZ() + b.getZ() + this.dir.getFrontOffsetZ() * c);
                    if (q.equals(this.holder)) return false;
                    IBlockState s = this.world.getBlockState(q);
                    if (!s.getBlock().isAir(s, this.world, q) && !s.getBlock().isReplaceable(this.world, q)) return false;
                }
            }
            return true;
        }

        @Override
        public void placeBlocks() { this.placeAt(Math.round(this.offset)); }

        /** set the load down `blocks` whole blocks along dir from where it was picked up (claws keep holding their block: dropped) */
        void placeAt(int blocks) {
            if (this.contraption == null) return;
            BlockPos self = this.start.offset(this.dir, blocks);
            for (Map.Entry<BlockPos, IBlockState> e : this.contraption.blocks.entrySet()) {
                BlockPos at = self.add(e.getKey());
                this.world.setBlockState(at, e.getValue());
                this.world.removeTileEntity(at);
                TileEntity te = this.contraption.tileEntities.get(e.getKey());
                if (te != null) {
                    te.setPos(at);
                    TileEntity copy = TileEntity.create(this.world, te.writeToNBT(new NBTTagCompound()));
                    if (copy != null) { copy.validate(); this.world.setTileEntity(at, copy); copy.markDirty(); }
                }
            }
            for (Map.Entry<BlockPos, IBlockState> g : this.grabbed.entrySet()) {
                BlockPos at = self.add(g.getKey()).down();
                if (this.world.getBlockState(at).getBlock().isReplaceable(this.world, at)) this.world.setBlockState(at, g.getValue());
                else Block.spawnAsEntity(this.world, at, new ItemStack(g.getValue().getBlock()));
            }
            this.grabbed.clear();
            this.contraption = null;
            this.setDead();
        }

        @Nullable
        @Override
        public Contraption attachedContraption() { return this.contraption; }

        @Override
        public AxisAlignedBB getEntityBoundingBox() {
            if (this.contraption == null) return super.getEntityBoundingBox();
            int x0 = 99, y0 = 99, z0 = 99, x1 = -99, y1 = -99, z1 = -99;
            for (BlockPos p : this.contraption.blocks.keySet()) {
                x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
                x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
            }
            double x = this.posX - 0.5, y = this.posY - 0.5, z = this.posZ - 0.5;
            return new AxisAlignedBB(x + x0, y + y0 - 1, z + z0, x + x1 + 1, y + y1 + 1, z + z1 + 1);
        }

        @Override
        @net.minecraftforge.fml.relauncher.SideOnly(net.minecraftforge.fml.relauncher.Side.CLIENT)
        public void applyRenderTransforms(float pt) {
            net.minecraft.client.renderer.GlStateManager.translate(this.prevPosX + (this.posX - this.prevPosX) * pt, this.prevPosY + (this.posY - this.prevPosY) * pt, this.prevPosZ + (this.posZ - this.prevPosZ) * pt);
            net.minecraft.client.renderer.GlStateManager.translate(-0.5F, -0.5F, -0.5F);
        }

        NBTTagCompound state() {
            NBTTagCompound t = new NBTTagCompound();
            t.setLong("Holder", this.holder.toLong());
            t.setLong("Start", this.start.toLong());
            t.setInteger("Dir", this.dir.getIndex());
            t.setInteger("Kind", this.kind);
            t.setFloat("Offset", this.offset);
            t.setTag("Grabbed", this.grabbedTag());
            return t;
        }

        NBTTagCompound grabbedTag() {
            NBTTagCompound g = new NBTTagCompound();
            for (Map.Entry<BlockPos, IBlockState> e : this.grabbed.entrySet()) g.setTag(Long.toString(e.getKey().toLong()), NBTUtil.writeBlockState(new NBTTagCompound(), e.getValue()));
            return g;
        }

        void readGrabbed(NBTTagCompound g) {
            this.grabbed.clear();
            for (String k : g.getKeySet()) this.grabbed.put(BlockPos.fromLong(Long.parseLong(k)), NBTUtil.readBlockState(g.getCompoundTag(k)));
        }

        void loadState(NBTTagCompound t) {
            this.holder = BlockPos.fromLong(t.getLong("Holder"));
            this.start = BlockPos.fromLong(t.getLong("Start"));
            this.dir = EnumFacing.getFront(t.getInteger("Dir"));
            this.kind = t.getInteger("Kind");
            this.offset = t.getFloat("Offset");
            this.readGrabbed(t.getCompoundTag("Grabbed"));
        }

        @Override
        protected void readEntityFromNBT(NBTTagCompound c) {
            if (!c.hasKey("Contraption")) { this.contraption = null; return; }
            this.contraption = new Contraption(this);
            this.contraption.loadNBT(c.getCompoundTag("Contraption"));
            this.loadState(c.getCompoundTag("Slide"));
            super.readEntityFromNBT(c);
        }

        @Override
        protected void writeEntityToNBT(NBTTagCompound c) {
            if (this.contraption != null) c.setTag("Contraption", this.contraption.saveNBT(new NBTTagCompound()));
            c.setTag("Slide", this.state());
        }

        @Override
        public void writeSpawnData(ByteBuf buf) {
            PacketBuffer pb = new PacketBuffer(buf);
            pb.writeCompoundTag(this.contraption == null ? new NBTTagCompound() : this.contraption.saveNBT(new NBTTagCompound()));
            pb.writeCompoundTag(this.state());
        }

        @Override
        public void readSpawnData(ByteBuf buf) {
            try {
                PacketBuffer pb = new PacketBuffer(buf);
                NBTTagCompound ct = pb.readCompoundTag();
                NBTTagCompound st = pb.readCompoundTag();
                if (st != null) this.loadState(st);
                if (ct == null || ct.hasNoTags()) { this.contraption = null; return; }
                this.contraption = new Contraption(this);
                this.contraption.loadNBT(ct);
            } catch (IOException e) {
                throw new RuntimeException("Gizmos: bad slide load spawn data", e);
            }
            this.follow();
            this.prevPosX = this.posX; this.prevPosY = this.posY; this.prevPosZ = this.posZ;
        }

        @Override
        public World getWorld() { return this.world; }

        @Override
        public int getCombinedLight(BlockPos contraptionPos, int min) { return this.world.getCombinedLight(this.getPosition(), min); }

        @Override
        public boolean canBeCollidedWith() { return false; }

        @Override
        public boolean isInRangeToRenderDist(double d) { return d < 128 * 128; }
    }

    // ================================================================== the structure on a vector bearing
    /** a glued structure on a vector bearing's head: turned on both gimbal axes about the bearing's face */
    public static class GimbalLoad extends EntityContraptionBase implements IEntityAdditionalSpawnData {
        public Contraption contraption;
        BlockPos holder = BlockPos.ORIGIN;
        EnumFacing face = EnumFacing.UP;
        public float a, b, prevA, prevB;

        public GimbalLoad(World w) { super(w); this.setSize(1, 1); }

        void init(Contraption c, BlockPos holder, EnumFacing face) {
            this.contraption = c;
            this.holder = holder;
            this.face = face;
            this.follow();
            this.prevPosX = this.posX; this.prevPosY = this.posY; this.prevPosZ = this.posZ;
        }

        void follow() {
            BlockPos f = this.holder.offset(this.face);
            this.setPositionInternal(f.getX() + 0.5, f.getY() + 0.5, f.getZ() + 0.5);
        }

        @Override
        public void onUpdate() {
            super.onUpdate();
            this.setFire(0);
            if (this.contraption == null) { if (!this.world.isRemote) this.setDead(); return; }
            this.prevA = this.a;
            this.prevB = this.b;
            TileEntity te = this.world.getTileEntity(this.holder);
            if (te instanceof VectorTE) {
                VectorTE v = (VectorTE) te;
                if (!this.world.isRemote && v.gimbal == null) { v.gimbal = this; v.scanGimbal(); }
                this.a = v.a;
                this.b = v.b;
                if (this.world.isRemote && v.out > 0.02F) this.flames(v);
            } else if (!this.world.isRemote && this.world.isBlockLoaded(this.holder)) { this.placeBlocks(); return; }
            this.follow();
        }

        /** client: exhaust flames out of every thruster of the turned structure */
        private void flames(VectorTE v) {
            BlockPos front = this.holder.offset(this.face);
            Vector3d pivot = new Vector3d(front.getX() + 0.5 - this.face.getFrontOffsetX() * 0.5, front.getY() + 0.5 - this.face.getFrontOffsetY() * 0.5, front.getZ() + 0.5 - this.face.getFrontOffsetZ() * 0.5);
            for (Map.Entry<BlockPos, IBlockState> e : this.contraption.blocks.entrySet()) {
                Block b = e.getValue().getBlock();
                if (b != GBlocks.THRUSTER && b != GBlocks.MINI_THRUSTER && b != GBlocks.BEAM_THRUSTER) continue;
                BlockPos q = e.getKey();
                EnumFacing own = e.getValue().getValue(Base.FACING);
                Vector3d d = v.turn(new Vector3d(own.getFrontOffsetX(), own.getFrontOffsetY(), own.getFrontOffsetZ()), this.a, this.b);
                Vector3d at = v.turn(new Vector3d(q.getX() + this.face.getFrontOffsetX() * 0.5, q.getY() + this.face.getFrontOffsetY() * 0.5, q.getZ() + this.face.getFrontOffsetZ() * 0.5), this.a, this.b).add(pivot);
                net.minecraft.util.math.Vec3d m = toWorld(at.x + d.x * 0.6, at.y + d.y * 0.6, at.z + d.z * 0.6), far = toWorld(at.x + d.x * 1.6, at.y + d.y * 1.6, at.z + d.z * 1.6);
                net.minecraft.util.math.Vec3d dir = far.subtract(m);
                for (int i = 0; i < 2; i++)
                    this.world.spawnParticle(net.minecraft.util.EnumParticleTypes.FLAME, m.x, m.y, m.z, dir.x * 0.35 + this.rand.nextGaussian() * 0.04, dir.y * 0.35 + this.rand.nextGaussian() * 0.04, dir.z * 0.35 + this.rand.nextGaussian() * 0.04);
            }
        }

        private net.minecraft.util.math.Vec3d toWorld(double x, double y, double z) {
            nl.melonstudios.create.util.ShipSpace.Hooks h = nl.melonstudios.create.util.ShipSpace.hooks;
            net.minecraft.util.math.Vec3d w = h == null ? null : h.toWorld(this.world, x, y, z);
            return w != null ? w : new net.minecraft.util.math.Vec3d(x, y, z);
        }

        /** back to blocks, straight (as picked up) */
        @Override
        public void placeBlocks() {
            if (this.contraption == null) return;
            BlockPos self = this.holder.offset(this.face);
            for (Map.Entry<BlockPos, IBlockState> e : this.contraption.blocks.entrySet()) {
                BlockPos at = self.add(e.getKey());
                if (!this.world.getBlockState(at).getBlock().isReplaceable(this.world, at)) {
                    Block.spawnAsEntity(this.world, at, new ItemStack(e.getValue().getBlock(), 1, e.getValue().getBlock().damageDropped(e.getValue())));
                    continue;
                }
                this.world.setBlockState(at, e.getValue());
                this.world.removeTileEntity(at);
                TileEntity te = this.contraption.tileEntities.get(e.getKey());
                if (te != null) {
                    te.setPos(at);
                    TileEntity copy = TileEntity.create(this.world, te.writeToNBT(new NBTTagCompound()));
                    if (copy != null) { copy.validate(); this.world.setTileEntity(at, copy); copy.markDirty(); }
                }
            }
            this.contraption = null;
            this.setDead();
        }

        @Override
        public Contraption attachedContraption() { return this.contraption; }

        @Override
        public AxisAlignedBB getEntityBoundingBox() { return new AxisAlignedBB(this.posX - 3, this.posY - 3, this.posZ - 3, this.posX + 3, this.posY + 3, this.posZ + 3); }

        @Override
        @net.minecraftforge.fml.relauncher.SideOnly(net.minecraftforge.fml.relauncher.Side.CLIENT)
        public void applyRenderTransforms(float pt) {
            float pa = this.prevA + (this.a - this.prevA) * pt, pb = this.prevB + (this.b - this.prevB) * pt;
            EnumFacing p0 = VectorTE.perp(this.face, 0), p1 = VectorTE.perp(this.face, 1);
            double hx = this.face.getFrontOffsetX() * 0.5, hy = this.face.getFrontOffsetY() * 0.5, hz = this.face.getFrontOffsetZ() * 0.5;
            net.minecraft.client.renderer.GlStateManager.translate(this.posX - hx, this.posY - hy, this.posZ - hz);
            net.minecraft.client.renderer.GlStateManager.rotate(pb, p0.getFrontOffsetX(), p0.getFrontOffsetY(), p0.getFrontOffsetZ());
            net.minecraft.client.renderer.GlStateManager.rotate(pa, p1.getFrontOffsetX(), p1.getFrontOffsetY(), p1.getFrontOffsetZ());
            net.minecraft.client.renderer.GlStateManager.translate(hx - 0.5, hy - 0.5, hz - 0.5);
        }

        NBTTagCompound state() {
            NBTTagCompound t = new NBTTagCompound();
            t.setLong("Holder", this.holder.toLong());
            t.setInteger("Face", this.face.getIndex());
            return t;
        }

        void loadState(NBTTagCompound t) {
            this.holder = BlockPos.fromLong(t.getLong("Holder"));
            this.face = EnumFacing.getFront(t.getInteger("Face"));
        }

        @Override
        protected void readEntityFromNBT(NBTTagCompound c) {
            if (!c.hasKey("Contraption")) { this.contraption = null; return; }
            this.contraption = new Contraption(this);
            this.contraption.loadNBT(c.getCompoundTag("Contraption"));
            this.loadState(c.getCompoundTag("Gimbal"));
            super.readEntityFromNBT(c);
        }

        @Override
        protected void writeEntityToNBT(NBTTagCompound c) {
            if (this.contraption != null) c.setTag("Contraption", this.contraption.saveNBT(new NBTTagCompound()));
            c.setTag("Gimbal", this.state());
        }

        @Override
        public void writeSpawnData(ByteBuf buf) {
            PacketBuffer pb = new PacketBuffer(buf);
            pb.writeCompoundTag(this.contraption == null ? new NBTTagCompound() : this.contraption.saveNBT(new NBTTagCompound()));
            pb.writeCompoundTag(this.state());
        }

        @Override
        public void readSpawnData(ByteBuf buf) {
            try {
                PacketBuffer pb = new PacketBuffer(buf);
                NBTTagCompound ct = pb.readCompoundTag();
                NBTTagCompound st = pb.readCompoundTag();
                if (st != null) this.loadState(st);
                if (ct == null || ct.hasNoTags()) { this.contraption = null; return; }
                this.contraption = new Contraption(this);
                this.contraption.loadNBT(ct);
            } catch (IOException e) {
                throw new RuntimeException("Gizmos: bad gimbal spawn data", e);
            }
            this.follow();
            this.prevPosX = this.posX; this.prevPosY = this.posY; this.prevPosZ = this.posZ;
        }

        @Override
        public World getWorld() { return this.world; }

        @Override
        public int getCombinedLight(BlockPos contraptionPos, int min) { return this.world.getCombinedLight(this.holder.offset(this.face), min); }

        @Override
        public boolean canBeCollidedWith() { return false; }

        @Override
        public boolean isInRangeToRenderDist(double d) { return d < 128 * 128; }
    }

    // ================================================================== Claw
    /**
     * Hangs under a ship, a gantry carriage or a block. Signal (redstone, or its Redstone Link frequency set by
     * sneak-clicking it with an item): 0 = open, 1-14 = grip, 15 = lock. Gripping takes the block under it (carried,
     * drawn in the jaws) or, if that block belongs to another ship, ties that ship to the claw with a stiff spring
     * (lock = twice as stiff). Open: the block is put back down / the ship is let go.
     */
    public static class ClawTE extends GTE {
        ItemStack f1 = ItemStack.EMPTY, f2 = ItemStack.EMPTY;
        public IBlockState carried = Blocks.AIR.getDefaultState();
        public int signal;
        public float jaw, prevJaw;
        @Nullable
        Grip grip;

        public ClawTE() { super(); }

        int signalAt(World w, BlockPos at) {
            int s = Base.signal(w, at, Base.freq(this.f1, this.f2));
            return Math.max(s, w.isBlockIndirectlyGettingPowered(at));
        }

        @Override
        protected void serverTick() {
            int s = this.signalAt(this.world, this.pos);
            if (s != this.signal) { this.signal = s; this.sync(); }
            BlockPos below = this.pos.down();
            PhysicsObject mine = this.ship();
            if (s > 0 && this.carried.getBlock() == Blocks.AIR && this.grip == null) {
                // another ship under the jaws? (look from the claw's real place)
                net.minecraft.util.math.Vec3d c = nl.melonstudios.create.util.ShipSpace.center(this.world, this.pos);
                PhysicsObject other = null;
                BlockPos hit = null;
                Iterable<PhysicsObject> ships = org.valkyrienskies.mod.common.util.ValkyrienUtils.getPhysosLoadedInWorld(this.world);
                if (ships != null) for (PhysicsObject sh : ships) {
                    if (sh == mine) continue;
                    Vector3d q = new Vector3d(c.x, c.y - 1.0, c.z);
                    sh.getShipTransformationManager().getCurrentTickTransform().transformPosition(q, valkyrienwarfare.api.TransformType.GLOBAL_TO_SUBSPACE);
                    BlockPos b = new BlockPos(q.x, q.y, q.z);
                    if (!this.world.isAirBlock(b) && GizmoBridge.ship(this.world, b) == sh) { other = sh; hit = b; break; }
                }
                if (other != null) this.grip = new Grip(this, other, new Vector3d(hit.getX() + 0.5, hit.getY() + 0.9, hit.getZ() + 0.5));
                else {
                    IBlockState st = this.world.getBlockState(below);
                    if (!st.getBlock().isAir(st, this.world, below) && st.getBlockHardness(this.world, below) >= 0 && !st.getMaterial().isLiquid() && this.world.getTileEntity(below) == null) {
                        this.carried = st;
                        this.world.setBlockToAir(below);
                        this.sync();
                    }
                }
            } else if (s == 0) {
                if (this.carried.getBlock() != Blocks.AIR) {
                    if (this.world.getBlockState(below).getBlock().isReplaceable(this.world, below)) this.world.setBlockState(below, this.carried);
                    else Block.spawnAsEntity(this.world, below, new ItemStack(this.carried.getBlock()));
                    this.carried = Blocks.AIR.getDefaultState();
                    this.sync();
                }
                if (this.grip != null) { this.grip.release(); this.grip = null; }
            }
            if (this.grip != null) this.grip.update(this.world, this.pos, s >= 15);
        }

        @Override
        protected void clientTick() {
            this.prevJaw = this.jaw;
            float want = this.signal > 0 ? 1 : 0;
            this.jaw += MathHelper.clamp(want - this.jaw, -0.15f, 0.15f);
        }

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
        protected void broken() {
            if (this.carried.getBlock() != Blocks.AIR) Block.spawnAsEntity(this.world, this.pos.down(), new ItemStack(this.carried.getBlock()));
            if (this.grip != null) this.grip.release();
        }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.claw", this.signal == 0 ? "open" : this.signal >= 15 ? "locked" : "gripping", this.signal / 15f));
            if (this.carried.getBlock() != Blocks.AIR) out.add(new Line("gizmos.read.carried", this.carried.getBlock().getLocalizedName(), -1));
            if (this.grip != null) out.add(new Line("gizmos.read.carried", "a ship", -1));
        }

        @Override
        protected void saveMore(NBTTagCompound t) {
            Base.writeStack(t, "F1", this.f1);
            Base.writeStack(t, "F2", this.f2);
            t.setTag("Carried", NBTUtil.writeBlockState(new NBTTagCompound(), this.carried));
            t.setInteger("Signal", this.signal);
        }

        @Override
        protected void loadMore(NBTTagCompound t) {
            this.f1 = Base.readStack(t, "F1");
            this.f2 = Base.readStack(t, "F2");
            this.carried = NBTUtil.readBlockState(t.getCompoundTag("Carried"));
            this.signal = t.getInteger("Signal");
        }
    }

    /** a claw holding another ship: spring-damper between the claw's jaws and the gripped point, both ships feel it */
    static final class Grip implements AeroForces.Source {
        final GTE claw;
        final PhysicsObject other;
        final Vector3d local;
        volatile Vector3d anchor;
        volatile double stiff = 1;
        final AeroForces.Source reaction;
        volatile Vector3d lastForce = new Vector3d();
        @Nullable
        PhysicsObject mine;

        /** gravity: carry the other ship's weight (claw) or not (coupler) */
        final boolean lift;

        Grip(GTE claw, PhysicsObject other, Vector3d local) {
            this(claw, other, local, new Vector3d(claw.getPos().getX() + 0.5, claw.getPos().getY(), claw.getPos().getZ() + 0.5), true);
        }

        Grip(GTE claw, PhysicsObject other, Vector3d local, Vector3d reactAt, boolean lift) {
            this.claw = claw;
            this.lift = lift;
            this.other = other;
            this.local = local;
            this.mine = claw.ship();
            AeroForces.EXTRA.computeIfAbsent(other.getUuid(), k -> new java.util.concurrent.CopyOnWriteArrayList<>()).add(this);
            this.reaction = p -> {
                Vector3d f = this.lastForce;
                if (f.lengthSquared() > 0) p.push(new Vector3d(reactAt), new Vector3d(f).negate());
            };
            if (this.mine != null) AeroForces.EXTRA.computeIfAbsent(this.mine.getUuid(), k -> new java.util.concurrent.CopyOnWriteArrayList<>()).add(this.reaction);
        }

        void update(World w, BlockPos pos, boolean lock) {
            net.minecraft.util.math.Vec3d c = nl.melonstudios.create.util.ShipSpace.center(w, pos);
            this.anchor = new Vector3d(c.x, c.y - 0.6, c.z);
            this.stiff = lock ? 2 : 1;
        }

        void release() {
            List<AeroForces.Source> l = AeroForces.EXTRA.get(this.other.getUuid());
            if (l != null) l.remove(this);
            if (this.mine != null) {
                List<AeroForces.Source> m = AeroForces.EXTRA.get(this.mine.getUuid());
                if (m != null) m.remove(this.reaction);
            }
        }

        @Override
        public void physics(AeroForces.Phys p) {
            Vector3d a = this.anchor;
            if (a == null) return;
            Vector3d off = new Vector3d(a).sub(p.worldPos(this.local));
            double m = p.mass();
            Vector3d acc = off.mul(12 * this.stiff).sub(p.velocityAt(this.local).mul(6));
            if (acc.length() > 60) acc.normalize(60);
            if (this.lift) acc.y += 9.81 * 0.95;
            Vector3d f = acc.mul(m);
            this.lastForce = new Vector3d(f);
            p.push(this.local, f);
        }
    }

    /** the stick-on hint for the scissor/gantry: entities that are part of contraptions should not be pushed by us */
    static boolean isLoad(Entity e) { return e instanceof SlideLoad || e instanceof GimbalLoad; }
}
