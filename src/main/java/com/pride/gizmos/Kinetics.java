package com.pride.gizmos;

import com.melonstudios.melonlib.network.TrackedByteBuf;
import com.pride.gizmos.Base.Line;
import io.netty.buffer.ByteBuf;
import net.minecraft.block.Block;
import net.minecraft.block.ITileEntityProvider;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.energy.CapabilityEnergy;
import net.minecraftforge.energy.IEnergyStorage;
import nl.melonstudios.create.block.BlockEncasedShaftBase;
import nl.melonstudios.create.block.BlockKineticDirectionalBase;
import nl.melonstudios.create.block.BlockKineticRotatedPillarBase;
import nl.melonstudios.create.kinetics.KineticPropagator;
import nl.melonstudios.create.tileentity.TileEntityKinetic;
import nl.melonstudios.create.tileentity.TileEntityKineticGeneratorBase;
import nl.melonstudios.create.tileentity.TileEntitySplitShaftBase;

import javax.annotation.Nullable;
import java.io.IOException;
import java.util.List;
import java.util.Random;

/**
 * Kinetics + power: Smart Gearbox, Bi-Directional Gearshift, Variable Transmission, Ratchet Cogwheel, Industrial
 * Alternator (rotation -> FE), Industrial Motor (FE -> rotation), Andesite Cable (FE). All on Create Legacy+'s kinetic
 * network (one speed per block, so a gearbox's "lanes" are ratios of the same network, not separate networks).
 */
public final class Kinetics {
    private Kinetics() { }

    static void writeTag(TrackedByteBuf buf, NBTTagCompound t) {
        ByteBuf tmp = io.netty.buffer.Unpooled.buffer();
        new PacketBuffer(tmp).writeCompoundTag(t);
        buf.writeBytes(tmp);
    }

    static NBTTagCompound readTag(ByteBuf buf) throws IOException {
        NBTTagCompound t = new PacketBuffer(buf).readCompoundTag();
        return t == null ? new NBTTagCompound() : t;
    }

    /** re-link a block's network at its new ratios (Create's gearshift trick: remove now, add next tick) */
    static void relink(World w, BlockPos pos, TileEntityKinetic te, Block b) {
        KineticPropagator.handleRemoved(w, pos, te);
        w.scheduleUpdate(pos, b, 1);
    }

    // ================================================================== Smart Gearbox / Bi-Directional Gearshift
    public static class SmartBox extends BlockKineticRotatedPillarBase implements ITileEntityProvider {
        final boolean bidi;

        public SmartBox(boolean bidi) {
            super(Material.ROCK, bidi ? MapColor.YELLOW : MapColor.STONE);
            this.bidi = bidi;
            this.setSoundType(SoundType.WOOD);
        }

        @Nullable
        @Override
        public TileEntity createNewTileEntity(World w, int meta) { return new SmartBoxTE(); }

        @Override
        public boolean hasShaftTowards(World world, BlockPos pos, IBlockState state, EnumFacing side) { return side.getAxis() != state.getValue(AXIS); }

        @Override
        public EnumFacing.Axis getRotationAxis(IBlockState state) { return state.getValue(AXIS); }

        @Override
        public boolean onBlockActivated(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            if (hand != EnumHand.MAIN_HAND || !p.getHeldItem(hand).isEmpty()) return false;
            TileEntity te = w.getTileEntity(pos);
            if (!(te instanceof SmartBoxTE)) return false;
            if (p.isSneaking()) { if (w.isRemote) Gizmos.proxy.openCfg(pos); return true; }
            if (side.getAxis() == s.getValue(AXIS)) return false;
            if (!w.isRemote) {
                SmartBoxTE b = (SmartBoxTE) te;
                b.invert ^= 1 << side.getIndex();
                b.sync();
                relink(w, pos, b, this);
                Base.say(p, (b.invert & 1 << side.getIndex()) != 0 ? "gizmos.msg.face_inverted" : "gizmos.msg.face_normal", side.getName());
            }
            return true;
        }

        @Override
        public void neighborChanged(IBlockState s, World w, BlockPos pos, Block blockIn, BlockPos from) {
            if (w.isRemote || !this.bidi) return;
            TileEntity te = w.getTileEntity(pos);
            if (!(te instanceof SmartBoxTE)) return;
            SmartBoxTE b = (SmartBoxTE) te;
            boolean p = w.isBlockPowered(pos);
            if (p == b.powered) return;
            b.powered = p;
            b.markDirty();
            relink(w, pos, b, this);
        }

        @Override
        public void updateTick(World w, BlockPos pos, IBlockState s, Random r) {
            TileEntity te = w.getTileEntity(pos);
            if (te instanceof TileEntityKinetic) KineticPropagator.handleAdded(w, pos, (TileEntityKinetic) te);
        }
    }

    /**
     * Gearbox maths (the source face turns 1:1, faces on the other horizontal axis turn the gearbox way) times per-face
     * inversion; Smart: the lane across the source axis runs at its own 0-100 %; Bi-directional: redstone inverts all.
     */
    public static class SmartBoxTE extends TileEntitySplitShaftBase implements Cfg.Holder, Base.Readable {
        final Cfg cfg = new Cfg(Cfg.i("lane_x", 0, 100, 100), Cfg.i("lane_z", 0, 100, 100), Cfg.i("lane_y", 0, 100, 100));
        int invert;
        boolean powered;

        boolean bidi() { return this.getBlockType() instanceof SmartBox && ((SmartBox) this.getBlockType()).bidi; }

        @Override
        public float getRotationSpeedModifier(EnumFacing side) {
            if (!this.hasSource() && !this.isSource()) return 1;
            EnumFacing source = this.getSourceFacing();
            if (source == null) return 1;
            float m = side.getAxis() == source.getAxis() ? (side == source ? 1 : -1) : (side.getAxisDirection() == source.getAxisDirection() ? -1 : 1);
            if (side == source) return m;
            if ((this.invert & 1 << side.getIndex()) != 0) m = -m;
            if ((this.invert & 1 << source.getIndex()) != 0) m = -m;
            if (this.bidi() && this.powered) m = -m;
            if (!this.bidi() && side.getAxis() != source.getAxis()) {
                String k = side.getAxis() == EnumFacing.Axis.X ? "lane_x" : side.getAxis() == EnumFacing.Axis.Z ? "lane_z" : "lane_y";
                m *= this.cfg.get(k) / 100F;
            }
            return m;
        }

        @Override
        public Cfg cfg() { return this.cfg; }

        @Override
        public BlockPos cfgPos() { return this.pos; }

        @Override
        public void cfgChanged() {
            this.sync();
            relink(this.world, this.pos, this, this.getBlockType());
        }

        @Override
        public void readout(List<Line> out) {
            StringBuilder s = new StringBuilder();
            for (EnumFacing f : EnumFacing.VALUES) if ((this.invert & 1 << f.getIndex()) != 0) s.append(f.getName()).append(' ');
            out.add(new Line("gizmos.read.inverted", s.length() == 0 ? "-" : s.toString(), -1));
            if (this.bidi()) out.add(new Line("gizmos.read.redstone", this.powered ? "reversed" : "normal", -1));
        }

        @Override
        public NBTTagCompound writeToNBT(NBTTagCompound t) {
            super.writeToNBT(t);
            t.setTag("Cfg", this.cfg.write());
            t.setInteger("Invert", this.invert);
            t.setBoolean("Powered", this.powered);
            return t;
        }

        @Override
        public void readFromNBT(NBTTagCompound t) {
            super.readFromNBT(t);
            this.cfg.read(t.getCompoundTag("Cfg"));
            this.invert = t.getInteger("Invert");
            this.powered = t.getBoolean("Powered");
        }

        @Override
        public void writePacket(TrackedByteBuf buf) throws IOException {
            super.writePacket(buf);
            buf.writeInt(this.invert);
            buf.writeBoolean(this.powered);
            writeTag(buf, this.cfg.write());
        }

        @Override
        public void readPacket(ByteBuf buf) throws IOException {
            super.readPacket(buf);
            this.invert = buf.readInt();
            this.powered = buf.readBoolean();
            this.cfg.read(readTag(buf));
        }
    }

    // ================================================================== Variable Transmission / Ratchet
    /** shaft-through: Variable Transmission (redstone 0 = stopped .. 15 = full speed) or Ratchet (one direction only) */
    public static class Inline extends BlockEncasedShaftBase implements ITileEntityProvider, nl.melonstudios.create.util.interfaces.ICogwheel {
        final boolean ratchet;
        /** Large Ratchet Cogwheel: meshes like a large cogwheel */
        public final boolean large;

        /** the ratchet is an open small cogwheel (meshes with cogs around it); the transmission is an encased shaft */
        @Override
        public boolean isSmallCog() { return this.ratchet && !this.large; }

        @Override
        public boolean isLargeCog() { return this.large; }

        @Override
        @SuppressWarnings("deprecation")
        public boolean isOpaqueCube(IBlockState s) { return !this.ratchet; }

        @Override
        @SuppressWarnings("deprecation")
        public boolean isFullCube(IBlockState s) { return !this.ratchet; }

        @Override
        public net.minecraft.util.BlockRenderLayer getBlockLayer() { return this.ratchet ? net.minecraft.util.BlockRenderLayer.CUTOUT : net.minecraft.util.BlockRenderLayer.SOLID; }

        @Override
        @SuppressWarnings("deprecation")
        public net.minecraft.block.state.BlockFaceShape getBlockFaceShape(net.minecraft.world.IBlockAccess w, IBlockState s, BlockPos p, EnumFacing f) {
            return this.ratchet ? net.minecraft.block.state.BlockFaceShape.UNDEFINED : net.minecraft.block.state.BlockFaceShape.SOLID;
        }

        public Inline(boolean ratchet) { this(ratchet, false); }

        public Inline(boolean ratchet, boolean large) {
            super(ratchet ? MapColor.WOOD : MapColor.STONE, ratchet ? SoundType.WOOD : SoundType.STONE);
            this.ratchet = ratchet;
            this.large = large;
            this.setHardness(2F);
        }

        @Nullable
        @Override
        public TileEntity createNewTileEntity(World w, int meta) { return new InlineTE(); }

        @Override
        public void neighborChanged(IBlockState s, World w, BlockPos pos, Block blockIn, BlockPos from) {
            if (w.isRemote || this.ratchet) return;
            TileEntity te = w.getTileEntity(pos);
            if (!(te instanceof InlineTE)) return;
            InlineTE t = (InlineTE) te;
            int now = w.isBlockIndirectlyGettingPowered(pos);
            if (now == t.signal) return;
            t.signal = now;
            t.sync();
            relink(w, pos, t, this);
        }

        @Override
        public boolean onBlockActivated(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            if (!this.ratchet || hand != EnumHand.MAIN_HAND || !p.getHeldItem(hand).isEmpty()) return false;
            TileEntity te = w.getTileEntity(pos);
            if (!(te instanceof InlineTE)) return false;
            if (!w.isRemote) {
                InlineTE t = (InlineTE) te;
                t.signal = t.signal == 0 ? 1 : 0;
                t.sync();
                relink(w, pos, t, this);
                Base.say(p, t.signal == 0 ? "gizmos.msg.ratchet_cw" : "gizmos.msg.ratchet_ccw");
            }
            return true;
        }

        @Override
        public void updateTick(World w, BlockPos pos, IBlockState s, Random r) {
            TileEntity te = w.getTileEntity(pos);
            if (te instanceof TileEntityKinetic) KineticPropagator.handleAdded(w, pos, (TileEntityKinetic) te);
        }
    }

    public static class InlineTE extends TileEntitySplitShaftBase implements Base.Readable {
        /** transmission: redstone level; ratchet: 0 = passes positive (clockwise) rotation, 1 = negative */
        int signal;
        private int lastSign;

        boolean ratchet() { return this.getBlockType() instanceof Inline && ((Inline) this.getBlockType()).ratchet; }

        @Override
        public float getRotationSpeedModifier(EnumFacing side) {
            if (!this.hasSource() || side == this.getSourceFacing()) return 1;
            if (this.ratchet()) {
                float s = this.getTheoreticalSpeed() * this.getSourceFacing().getAxisDirection().getOffset();
                return (this.signal == 0 ? s > 0 : s < 0) ? 1 : 0;
            }
            return this.signal / 15F;
        }

        @Override
        public void tick() {
            super.tick();
            if (this.world.isRemote || !this.ratchet() || !this.hasSource()) return;
            int sign = (int) Math.signum(this.getTheoreticalSpeed());
            if (sign != this.lastSign) { this.lastSign = sign; relink(this.world, this.pos, this, this.getBlockType()); }
        }

        @Override
        public void readout(List<Line> out) {
            out.add(this.ratchet() ? new Line("gizmos.read.ratchet", this.signal == 0 ? "clockwise only" : "counter-clockwise only", -1)
                    : new Line("gizmos.read.ratio", Math.round(this.signal / 15F * 100) + " %", this.signal / 15F));
        }

        @Override
        public NBTTagCompound writeToNBT(NBTTagCompound t) { super.writeToNBT(t); t.setInteger("Signal", this.signal); return t; }

        @Override
        public void readFromNBT(NBTTagCompound t) { super.readFromNBT(t); this.signal = t.getInteger("Signal"); }

        @Override
        public void writePacket(TrackedByteBuf buf) throws IOException { super.writePacket(buf); buf.writeByte(this.signal); }

        @Override
        public void readPacket(ByteBuf buf) throws IOException { super.readPacket(buf); this.signal = buf.readByte(); }
    }

    // ================================================================== Industrial Alternator / Motor
    /** shaft on the back (facing = front, where the terminals are) */
    public static class Machine extends BlockKineticDirectionalBase implements ITileEntityProvider {
        final boolean motor;

        public Machine(boolean motor) {
            super(Material.IRON, MapColor.IRON);
            this.motor = motor;
            this.setSoundType(SoundType.METAL);
        }

        @Nullable
        @Override
        public TileEntity createNewTileEntity(World w, int meta) { return this.motor ? new MotorTE() : new AlternatorTE(); }

        @Override
        public boolean hasShaftTowards(World world, BlockPos pos, IBlockState state, EnumFacing side) { return side == state.getValue(FACING).getOpposite(); }

        @Override
        public EnumFacing.Axis getRotationAxis(IBlockState state) { return state.getValue(FACING).getAxis(); }

        @Override
        public boolean onBlockActivated(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            if (hand != EnumHand.MAIN_HAND || !p.getHeldItem(hand).isEmpty() || !this.motor) return false;
            if (w.isRemote) Gizmos.proxy.openCfg(pos);
            return true;
        }
    }

    public static class AlternatorTE extends TileEntityKinetic implements Base.Readable {
        final Propulsion.Battery energy = new Propulsion.Battery(100000, 0, 8192);
        public int made;

        @Override
        public void tick() {
            super.tick();
            if (this.world.isRemote) return;
            this.made = this.overstressed ? 0 : (int) (Math.abs(this.getSpeed()) * Gizmos.Conf.alternatorFePerRpm);
            this.energy.give(this.made);
            for (EnumFacing f : EnumFacing.VALUES) {
                if (this.energy.getEnergyStored() <= 0) break;
                TileEntity te = this.world.getTileEntity(this.pos.offset(f));
                if (te == null || te instanceof AlternatorTE || !te.hasCapability(CapabilityEnergy.ENERGY, f.getOpposite())) continue;
                IEnergyStorage e = te.getCapability(CapabilityEnergy.ENERGY, f.getOpposite());
                if (e != null && e.canReceive()) this.energy.take(e.receiveEnergy(Math.min(8192, this.energy.getEnergyStored()), false));
            }
        }

        @Override
        public float calculateImpact() { return Math.abs(this.getSpeed()) == 0 ? 0 : super.calculateImpact(); }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.fe_out", this.made + " FE/t", Math.min(1, this.made / (256F * (float) Gizmos.Conf.alternatorFePerRpm))));
            out.add(new Line("gizmos.read.energy", this.energy.getEnergyStored() + " FE", this.energy.getEnergyStored() / 100000F));
        }

        @Override
        public boolean hasCapability(Capability<?> cap, @Nullable EnumFacing f) { return cap == CapabilityEnergy.ENERGY || super.hasCapability(cap, f); }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> cap, @Nullable EnumFacing f) { return cap == CapabilityEnergy.ENERGY ? (T) this.energy : super.getCapability(cap, f); }

        @Override
        public NBTTagCompound writeToNBT(NBTTagCompound t) { super.writeToNBT(t); t.setInteger("FE", this.energy.getEnergyStored()); return t; }

        @Override
        public void readFromNBT(NBTTagCompound t) { super.readFromNBT(t); this.energy.set(t.getInteger("FE")); }
    }

    /** FE in, rotation out at the set RPM (settings / node graph), costs |RPM| x motorFePerRpm FE per tick */
    public static class MotorTE extends TileEntityKineticGeneratorBase implements Cfg.Holder, Base.Readable, Control.Command {
        final Propulsion.Battery energy = new Propulsion.Battery(100000, 8192, 0);
        final Cfg cfg = new Cfg(Cfg.i("rpm", -256, 256, 64));
        boolean running;
        int commanded = Integer.MIN_VALUE;
        long commandTick;

        int target() {
            if (this.commanded != Integer.MIN_VALUE && this.world.getTotalWorldTime() - this.commandTick < 10) return this.commanded;
            return this.cfg.get("rpm");
        }

        @Override
        public float getGeneratedSpeed() { return this.running ? this.target() : 0; }

        @Override
        public void tick() {
            super.tick();
            if (this.world.isRemote) return;
            int need = (int) Math.ceil(Math.abs(this.target()) * Gizmos.Conf.motorFePerRpm);
            boolean run = need > 0 && this.energy.getEnergyStored() >= need;
            if (run) this.energy.take(need);
            if (run != this.running || (run && this.getSpeed() != this.target() && !this.hasSource())) {
                this.running = run;
                this.updateGeneratedRotation();
            }
        }

        @Override
        public void command(double value, long tick) {
            int r = (int) Math.round(Math.max(-1, Math.min(1, value)) * 256);
            this.commandTick = tick;
            if (r != this.commanded) { this.commanded = r; this.updateGeneratedRotation(); }
        }

        @Override
        // must record lastCapacityProvided like the core's calculateCapacity: it is saved as the network's addedCapacity
        // for this member; left at 0 every reload added the motor's capacity to its network again (12288 -> 24576 -> ...)
        public float calculateCapacity() { return this.lastCapacityProvided = (float) Gizmos.Conf.motorCapacity; }

        @Override
        public Cfg cfg() { return this.cfg; }

        @Override
        public BlockPos cfgPos() { return this.pos; }

        @Override
        public void cfgChanged() { this.sync(); this.updateGeneratedRotation(); }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.target", this.target() + " rpm" + (this.running ? "" : " (no power)"), Math.abs(this.target()) / 256F));
            out.add(new Line("gizmos.read.energy", this.energy.getEnergyStored() + " FE", this.energy.getEnergyStored() / 100000F));
        }

        @Override
        public boolean hasCapability(Capability<?> cap, @Nullable EnumFacing f) { return cap == CapabilityEnergy.ENERGY || super.hasCapability(cap, f); }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> cap, @Nullable EnumFacing f) { return cap == CapabilityEnergy.ENERGY ? (T) this.energy : super.getCapability(cap, f); }

        @Override
        public NBTTagCompound writeToNBT(NBTTagCompound t) {
            super.writeToNBT(t);
            t.setInteger("FE", this.energy.getEnergyStored());
            t.setTag("Cfg", this.cfg.write());
            t.setBoolean("Running", this.running);
            return t;
        }

        @Override
        public void readFromNBT(NBTTagCompound t) {
            super.readFromNBT(t);
            this.energy.set(t.getInteger("FE"));
            this.cfg.read(t.getCompoundTag("Cfg"));
            this.running = t.getBoolean("Running");
        }

        @Override
        public void writePacket(TrackedByteBuf buf) throws IOException { super.writePacket(buf); writeTag(buf, this.cfg.write()); buf.writeBoolean(this.running); }

        @Override
        public void readPacket(ByteBuf buf) throws IOException { super.readPacket(buf); this.cfg.read(readTag(buf)); this.running = buf.readBoolean(); }
    }

    // ================================================================== Andesite Cable
    /**
     * FE cable. Once a tick the first cable of a connected cable run to tick acts for the whole run: it pools the run's FE,
     * shares it out evenly to every machine touching the run that takes FE (a far motor is no longer starved by a battery
     * next to the alternator - the old cable-to-cable halving delivered almost nothing 6 cables down), then spreads what
     * is left evenly over the cables again.
     */
    public static class CableTE extends TileEntity implements net.minecraft.util.ITickable {
        final Propulsion.Battery energy = new Propulsion.Battery(4000, 4000, 4000);
        long doneTick = -1;

        @Override
        public void update() {
            if (this.world.isRemote) return;
            long now = this.world.getTotalWorldTime();
            if (this.doneTick == now) return;
            java.util.List<CableTE> run = new java.util.ArrayList<>();
            java.util.Set<BlockPos> seen = new java.util.HashSet<>();
            java.util.ArrayDeque<CableTE> todo = new java.util.ArrayDeque<>();
            java.util.Map<BlockPos, IEnergyStorage> sinks = new java.util.LinkedHashMap<>();
            todo.add(this); seen.add(this.pos);
            int pool = 0;
            while (!todo.isEmpty() && run.size() < 512) {
                CableTE c = todo.poll();
                c.doneTick = now;
                run.add(c);
                pool += c.energy.getEnergyStored();
                for (EnumFacing f : EnumFacing.VALUES) {
                    BlockPos q = c.pos.offset(f);
                    if (!this.world.isBlockLoaded(q)) continue;
                    TileEntity te = this.world.getTileEntity(q);
                    if (te instanceof CableTE) { if (seen.add(q)) todo.add((CableTE) te); continue; }
                    if (te == null || sinks.containsKey(q) || !te.hasCapability(CapabilityEnergy.ENERGY, f.getOpposite())) continue;
                    IEnergyStorage e = te.getCapability(CapabilityEnergy.ENERGY, f.getOpposite());
                    if (e != null && e.canReceive()) sinks.put(q, e);
                }
            }
            if (pool <= 0) return;
            // even shares; what one sink refuses goes round again to the others (3 rounds)
            java.util.List<IEnergyStorage> open = new java.util.ArrayList<>(sinks.values());
            for (int round = 0; round < 3 && pool > 0 && !open.isEmpty(); round++) {
                int share = Math.max(1, pool / open.size());
                java.util.Iterator<IEnergyStorage> it = open.iterator();
                while (it.hasNext() && pool > 0) {
                    IEnergyStorage e = it.next();
                    int got = e.receiveEnergy(Math.min(share, pool), false);
                    pool -= got;
                    if (got < share) it.remove();
                }
            }
            for (int i = 0; i < run.size(); i++) run.get(i).energy.set(pool / run.size() + (i < pool % run.size() ? 1 : 0));
            for (CableTE c : run) c.markDirty();
        }

        @Override
        public boolean hasCapability(Capability<?> cap, @Nullable EnumFacing f) { return cap == CapabilityEnergy.ENERGY || super.hasCapability(cap, f); }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> cap, @Nullable EnumFacing f) { return cap == CapabilityEnergy.ENERGY ? (T) this.energy : super.getCapability(cap, f); }

        @Override
        public NBTTagCompound writeToNBT(NBTTagCompound t) { super.writeToNBT(t); t.setInteger("FE", this.energy.getEnergyStored()); return t; }

        @Override
        public void readFromNBT(NBTTagCompound t) { super.readFromNBT(t); this.energy.set(t.getInteger("FE")); }
    }

    /** cable arms toward anything that stores / takes FE */
    static boolean connects(net.minecraft.world.IBlockAccess w, BlockPos pos, EnumFacing f) {
        TileEntity te = w.getTileEntity(pos.offset(f));
        return te != null && te.hasCapability(CapabilityEnergy.ENERGY, f.getOpposite());
    }

    static ItemStack none() { return ItemStack.EMPTY; }
}
