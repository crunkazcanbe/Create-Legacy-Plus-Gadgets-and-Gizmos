package com.pride.gizmos;

import net.minecraft.block.Block;
import net.minecraft.block.BlockHorizontal;
import net.minecraft.block.ITileEntityProvider;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyDirection;
import net.minecraft.block.state.BlockFaceShape;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ITickable;
import net.minecraft.util.Mirror;
import net.minecraft.util.Rotation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.energy.CapabilityEnergy;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidTankProperties;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import nl.melonstudios.create.aeronautics.GizmoBridge;
import nl.melonstudios.create.legacyplus.LPTileBase;
import nl.melonstudios.create.savedata.WorldRedstoneSignals;
import nl.melonstudios.create.savedata.WorldRedstoneSignals.LinkFrequency;
import nl.melonstudios.create.tileentity.TileEntityKinetic;
import nl.melonstudios.create.util.ShipSpace;
import org.valkyrienskies.mod.common.ships.ship_world.PhysicsObject;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** shared block / tile bases, Redstone Link helpers and the component read-out used by goggles, displays and holograms */
public final class Base {
    private Base() { }

    public static final PropertyDirection FACING = PropertyDirection.create("facing");
    public static final PropertyDirection HFACING = BlockHorizontal.FACING;

    public enum Place { CLICKED_SIDE, AWAY_FROM_PLAYER, TOWARD_PLAYER }

    // ================================================================== blocks
    public static class GBlock extends Block implements ITileEntityProvider {
        @Nullable
        Supplier<TileEntity> tile;
        AxisAlignedBB box = FULL_BLOCK_AABB;
        boolean opaque = true, cutout;

        public GBlock(Material m, MapColor c, SoundType s) {
            super(m, c);
            this.setSoundType(s);
            this.setHardness(2.5F);
            this.setResistance(6F);
        }

        public GBlock tile(Supplier<TileEntity> t) { this.tile = t; this.hasTileEntity = true; return this; }

        public GBlock box(double x0, double y0, double z0, double x1, double y1, double z1) {
            this.box = new AxisAlignedBB(x0 / 16, y0 / 16, z0 / 16, x1 / 16, y1 / 16, z1 / 16);
            this.opaque = false;
            this.cutout = true;
            return this;
        }

        public GBlock see() { this.opaque = false; this.cutout = true; return this; }

        /** extra creative-tab stacks (e.g. the ION Thruster = a Thruster with its lens fitted) */
        public final List<ItemStack> extraSubs = new ArrayList<>();

        @Override
        public void getSubBlocks(net.minecraft.creativetab.CreativeTabs tab, net.minecraft.util.NonNullList<ItemStack> items) {
            super.getSubBlocks(tab, items);
            for (ItemStack s : this.extraSubs) items.add(s.copy());
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void addInformation(ItemStack stack, @Nullable World w, List<String> tip, net.minecraft.client.util.ITooltipFlag adv) {
            FlightControl.tipLines(this.getUnlocalizedName(), tip);
        }

        @Nullable
        @Override
        public TileEntity createNewTileEntity(World w, int meta) { return this.tile == null ? null : this.tile.get(); }

        @Override
        public boolean hasTileEntity(IBlockState state) { return this.tile != null; }

        @Override
        public boolean isOpaqueCube(IBlockState s) { return this.opaque; }

        @Override
        public boolean isFullCube(IBlockState s) { return this.opaque; }

        @Override
        @SideOnly(Side.CLIENT)
        public BlockRenderLayer getBlockLayer() { return this.cutout ? BlockRenderLayer.CUTOUT : BlockRenderLayer.SOLID; }

        @Override
        public BlockFaceShape getBlockFaceShape(IBlockAccess w, IBlockState s, BlockPos p, EnumFacing f) { return this.opaque ? BlockFaceShape.SOLID : BlockFaceShape.UNDEFINED; }

        @Override
        @SuppressWarnings("deprecation")
        public AxisAlignedBB getBoundingBox(IBlockState s, IBlockAccess w, BlockPos p) { return rotate(this.box, this.facing(s)); }

        EnumFacing facing(IBlockState s) { return EnumFacing.UP; }

        /** right-click: tiles get first say, then an empty hand opens the settings screen */
        @Override
        public boolean onBlockActivated(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            if (hand != EnumHand.MAIN_HAND) return false;
            TileEntity te = w.getTileEntity(pos);
            ItemStack held = p.getHeldItem(hand);
            if (te instanceof GTE) {
                int r = ((GTE) te).use(p, held, side, hx, hy, hz);
                if (r != 0) return r > 0;
            }
            if (held.isEmpty() && te instanceof Cfg.Holder && ((Cfg.Holder) te).cfg().schema.length > 0) {
                if (w.isRemote) Gizmos.proxy.openCfg(pos);
                return true;
            }
            return false;
        }

        @Override
        public void breakBlock(World w, BlockPos pos, IBlockState s) {
            TileEntity te = w.getTileEntity(pos);
            if (te instanceof GTE) ((GTE) te).broken();
            super.breakBlock(w, pos, s);
        }

        @Override
        @SuppressWarnings("deprecation")
        public void neighborChanged(IBlockState s, World w, BlockPos pos, Block b, BlockPos from) {
            TileEntity te = w.getTileEntity(pos);
            if (te instanceof GTE) ((GTE) te).neighbor();
        }

        @Override
        @SuppressWarnings("deprecation")
        public boolean canProvidePower(IBlockState s) { return this.tile != null; }

        @Override
        @SuppressWarnings("deprecation")
        public int getWeakPower(IBlockState s, IBlockAccess w, BlockPos pos, EnumFacing side) {
            TileEntity te = w.getTileEntity(pos);
            return te instanceof GTE ? ((GTE) te).power(side.getOpposite()) : 0;
        }

        @Override
        @SuppressWarnings("deprecation")
        public boolean hasComparatorInputOverride(IBlockState s) { return this.tile != null; }

        @Override
        @SuppressWarnings("deprecation")
        public int getComparatorInputOverride(IBlockState s, World w, BlockPos pos) {
            TileEntity te = w.getTileEntity(pos);
            return te instanceof GTE ? ((GTE) te).comparator() : 0;
        }
    }

    /** six-way facing */
    public static class GDir extends GBlock {
        Place place = Place.CLICKED_SIDE;

        public GDir(Material m, MapColor c, SoundType s) {
            super(m, c, s);
            this.setDefaultState(this.blockState.getBaseState().withProperty(FACING, EnumFacing.UP));
        }

        public GDir place(Place p) { this.place = p; return this; }

        @Override
        protected BlockStateContainer createBlockState() { return new BlockStateContainer(this, FACING); }

        @Override
        public int getMetaFromState(IBlockState s) { return s.getValue(FACING).getIndex(); }

        @Override
        @SuppressWarnings("deprecation")
        public IBlockState getStateFromMeta(int m) { return this.getDefaultState().withProperty(FACING, EnumFacing.getFront(m & 7)); }

        @Override
        EnumFacing facing(IBlockState s) { return s.getValue(FACING); }

        @Override
        public IBlockState getStateForPlacement(World w, BlockPos pos, EnumFacing side, float hx, float hy, float hz, int meta, EntityLivingBase placer, EnumHand hand) {
            EnumFacing f;
            switch (this.place) {
                case AWAY_FROM_PLAYER: f = EnumFacing.getDirectionFromEntityLiving(pos, placer).getOpposite(); break;
                case TOWARD_PLAYER: f = EnumFacing.getDirectionFromEntityLiving(pos, placer); break;
                default: f = side;
            }
            if (placer.isSneaking()) f = f.getOpposite();
            return this.getDefaultState().withProperty(FACING, f);
        }

        @Override
        @SuppressWarnings("deprecation")
        public IBlockState withRotation(IBlockState s, Rotation r) { return s.withProperty(FACING, r.rotate(s.getValue(FACING))); }

        @Override
        @SuppressWarnings("deprecation")
        public IBlockState withMirror(IBlockState s, Mirror m) { return s.withRotation(m.toRotation(s.getValue(FACING))); }

        @Override
        public boolean rotateBlock(World w, BlockPos pos, EnumFacing axis) {
            IBlockState s = w.getBlockState(pos);
            EnumFacing f = s.getValue(FACING);
            EnumFacing n = f.getAxis() == axis.getAxis() ? f.getOpposite() : f.rotateAround(axis.getAxis());
            w.setBlockState(pos, s.withProperty(FACING, n));
            return true;
        }
    }

    /** four-way facing (toward the player's look) */
    public static class GHor extends GBlock {
        public GHor(Material m, MapColor c, SoundType s) {
            super(m, c, s);
            this.setDefaultState(this.blockState.getBaseState().withProperty(HFACING, EnumFacing.NORTH));
        }

        @Override
        protected BlockStateContainer createBlockState() { return new BlockStateContainer(this, HFACING); }

        @Override
        public int getMetaFromState(IBlockState s) { return s.getValue(HFACING).getHorizontalIndex(); }

        @Override
        @SuppressWarnings("deprecation")
        public IBlockState getStateFromMeta(int m) { return this.getDefaultState().withProperty(HFACING, EnumFacing.getHorizontal(m & 3)); }

        @Override
        EnumFacing facing(IBlockState s) { return s.getValue(HFACING); }

        @Override
        @SuppressWarnings("deprecation")
        public AxisAlignedBB getBoundingBox(IBlockState s, IBlockAccess w, BlockPos p) { return rotateH(this.box, s.getValue(HFACING)); }

        @Override
        public IBlockState getStateForPlacement(World w, BlockPos pos, EnumFacing side, float hx, float hy, float hz, int meta, EntityLivingBase placer, EnumHand hand) {
            return this.getDefaultState().withProperty(HFACING, placer.getHorizontalFacing().getOpposite());
        }

        @Override
        @SuppressWarnings("deprecation")
        public IBlockState withRotation(IBlockState s, Rotation r) { return s.withProperty(HFACING, r.rotate(s.getValue(HFACING))); }

        @Override
        @SuppressWarnings("deprecation")
        public IBlockState withMirror(IBlockState s, Mirror m) { return s.withRotation(m.toRotation(s.getValue(HFACING))); }
    }

    /** a box drawn for facing UP, turned to face f */
    static AxisAlignedBB rotate(AxisAlignedBB b, EnumFacing f) {
        switch (f) {
            case DOWN: return new AxisAlignedBB(b.minX, 1 - b.maxY, b.minZ, b.maxX, 1 - b.minY, b.maxZ);
            case NORTH: return new AxisAlignedBB(b.minX, b.minZ, 1 - b.maxY, b.maxX, b.maxZ, 1 - b.minY);
            case SOUTH: return new AxisAlignedBB(b.minX, b.minZ, b.minY, b.maxX, b.maxZ, b.maxY);
            case WEST: return new AxisAlignedBB(1 - b.maxY, b.minX, b.minZ, 1 - b.minY, b.maxX, b.maxZ);
            case EAST: return new AxisAlignedBB(b.minY, b.minX, b.minZ, b.maxY, b.maxX, b.maxZ);
            default: return b;
        }
    }

    /** a box drawn facing NORTH, turned to face f */
    static AxisAlignedBB rotateH(AxisAlignedBB b, EnumFacing f) {
        switch (f) {
            case SOUTH: return new AxisAlignedBB(1 - b.maxX, b.minY, 1 - b.maxZ, 1 - b.minX, b.maxY, 1 - b.minZ);
            case WEST: return new AxisAlignedBB(b.minZ, b.minY, 1 - b.maxX, b.maxZ, b.maxY, 1 - b.minX);
            case EAST: return new AxisAlignedBB(1 - b.maxZ, b.minY, b.minX, 1 - b.minZ, b.maxY, b.maxX);
            default: return b;
        }
    }

    // ================================================================== tiles
    /** every gizmo tile: settings (Cfg), tick split, read-out for goggles / displays / holograms */
    public abstract static class GTE extends LPTileBase implements ITickable, Cfg.Holder, Readable {
        protected final Cfg cfg;
        private boolean first = true;

        protected GTE(Cfg.Opt... schema) { this.cfg = new Cfg(schema); }

        @Override
        public Cfg cfg() { return this.cfg; }

        @Override
        public BlockPos cfgPos() { return this.pos; }

        @Override
        public void cfgChanged() { this.sync(); }

        @Override
        public final void update() {
            if (this.first) { this.first = false; this.firstTick(); }
            if (this.world.isRemote) this.clientTick(); else this.serverTick();
        }

        protected void firstTick() { }

        protected void serverTick() { }

        protected void clientTick() { }

        /** right-click: 1 = handled, -1 = refuse, 0 = default (settings screen on an empty hand) */
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) { return 0; }

        protected void neighbor() { }

        protected void broken() { }

        /** weak redstone out of face `face` */
        protected int power(EnumFacing face) { return 0; }

        protected int comparator() { return 0; }

        @Override
        public void readout(List<Line> out) { }

        public IBlockState state() { return this.world.getBlockState(this.pos); }

        public EnumFacing facing() {
            IBlockState s = this.state();
            if (s.getPropertyKeys().contains(FACING)) return s.getValue(FACING);
            if (s.getPropertyKeys().contains(HFACING)) return s.getValue(HFACING);
            return EnumFacing.UP;
        }

        @Nullable
        public PhysicsObject ship() { return GizmoBridge.ship(this.world, this.pos); }

        /** analog redstone reaching this block */
        public int redstone() { return this.world.isBlockIndirectlyGettingPowered(this.pos); }

        @Override
        protected void save(NBTTagCompound tag) { tag.setTag("Cfg", this.cfg.write()); this.saveMore(tag); }

        @Override
        protected void load(NBTTagCompound tag) { this.cfg.read(tag.getCompoundTag("Cfg")); this.loadMore(tag); }

        protected void saveMore(NBTTagCompound tag) { }

        protected void loadMore(NBTTagCompound tag) { }

        @Override
        public boolean hasFastRenderer() { return false; }

        /** inputs an actuator can be driven by: pilot keys (-1 = none), redstone -1..1, a node graph command */
        public static final class Ctx {
            final int keys;
            final double redstone, command;

            public Ctx(int keys, double redstone, double command) { this.keys = keys; this.redstone = redstone; this.command = command; }

            double axis(int plus, int minus) {
                if (this.keys < 0) return 0;
                return ((this.keys & plus) != 0 ? 1 : 0) - ((this.keys & minus) != 0 ? 1 : 0);
            }
        }
    }

    // ================================================================== read-outs
    /** one status line: label key (translated on the client), value text, optional bar 0..1 (-1 = none) */
    public static final class Line {
        public final String label, value;
        public final float bar;

        public Line(String label, String value, float bar) { this.label = label; this.value = value; this.bar = bar; }

        public NBTTagCompound write() {
            NBTTagCompound t = new NBTTagCompound();
            t.setString("L", this.label);
            t.setString("V", this.value);
            t.setFloat("B", this.bar);
            return t;
        }

        public static Line read(NBTTagCompound t) { return new Line(t.getString("L"), t.getString("V"), t.getFloat("B")); }
    }

    public interface Readable {
        void readout(List<Line> out);
    }

    /** what any machine tells the goggles / holograms / ACC: ours first, then Aerodyne, burners, kinetics, tanks, FE, items */
    public static List<Line> readout(@Nullable TileEntity te) {
        List<Line> out = new ArrayList<>();
        if (te == null) return out;
        if (te instanceof Readable) ((Readable) te).readout(out);
        String other = Bridges.status(te);
        if (other != null) out.add(new Line("gizmos.read.status", other, -1));
        if (te instanceof TileEntityKinetic) {
            TileEntityKinetic k = (TileEntityKinetic) te;
            out.add(new Line("gizmos.read.rpm", String.format("%.0f", k.getSpeed()), Math.min(1, Math.abs(k.getSpeed()) / 256F)));
            if (k.overstressed) out.add(new Line("gizmos.read.stress", "OVERSTRESSED", 1));
        }
        for (EnumFacing f : new EnumFacing[]{null, EnumFacing.UP}) {
            if (te.hasCapability(CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY, f)) {
                IFluidHandler h = te.getCapability(CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY, f);
                if (h != null) for (IFluidTankProperties p : h.getTankProperties()) {
                    FluidStack fs = p.getContents();
                    int cap = Math.max(1, p.getCapacity());
                    out.add(new Line("gizmos.read.fluid", (fs == null ? "-" : fs.getLocalizedName() + " ") + (fs == null ? 0 : fs.amount) + "/" + cap + " mB",
                            fs == null ? 0 : fs.amount / (float) cap));
                }
                break;
            }
        }
        if (!(te instanceof Readable) && te.hasCapability(CapabilityEnergy.ENERGY, null)) {
            IEnergyStorage e = te.getCapability(CapabilityEnergy.ENERGY, null);
            if (e != null) out.add(new Line("gizmos.read.energy", e.getEnergyStored() + "/" + e.getMaxEnergyStored() + " FE", e.getEnergyStored() / (float) Math.max(1, e.getMaxEnergyStored())));
        }
        if (!(te instanceof Readable) && te.hasCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, null) && out.size() < 3) {
            IItemHandler h = te.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, null);
            if (h != null) {
                int n = 0, cap = 0;
                for (int i = 0; i < h.getSlots(); i++) { n += h.getStackInSlot(i).getCount(); cap += h.getSlotLimit(i); }
                out.add(new Line("gizmos.read.items", n + "/" + cap, n / (float) Math.max(1, cap)));
            }
        }
        return out;
    }

    /** the first bar of a read-out as a number (for the node graph's "component" node), or -1 */
    public static float firstBar(List<Line> lines) {
        for (Line l : lines) if (l.bar >= 0) return l.bar;
        return -1;
    }

    // ================================================================== Redstone Links (Create Legacy+ frequencies)
    public static LinkFrequency freq(ItemStack a, ItemStack b) { return LinkFrequency.get(a, b); }

    /** world-space block for a (maybe ship-space) position: signals from ship blocks reach links on the ground and back */
    public static BlockPos worldPos(World w, BlockPos p) {
        Vec3d c = ShipSpace.center(w, p);
        return new BlockPos(c);
    }

    public static int signal(World w, BlockPos pos, LinkFrequency f) {
        if (f == LinkFrequency.EMPTY || w.isRemote) return 0;
        WorldRedstoneSignals s = WorldRedstoneSignals.get(w);
        BlockPos wp = worldPos(w, pos);
        return Math.max(s.getSignal(f, pos), wp.equals(pos) ? 0 : s.getSignal(f, wp));
    }

    /** a set of held Redstone Link signals sent from one block; flush() sends only what changed */
    public static final class LinkOut {
        private final Map<LinkFrequency, Integer> want = new HashMap<>(), sent = new HashMap<>();
        private BlockPos at1, at2;

        public void set(LinkFrequency f, int level) {
            if (f == LinkFrequency.EMPTY) return;
            this.want.merge(f, Math.max(0, Math.min(15, level)), Math::max);
        }

        public void flush(World w, BlockPos pos) {
            if (w.isRemote) return;
            BlockPos wp = worldPos(w, pos);
            WorldRedstoneSignals s = WorldRedstoneSignals.get(w);
            boolean moved = this.at1 != null && (!pos.equals(this.at1) || !wp.equals(this.at2));
            if (moved) {
                for (LinkFrequency f : this.sent.keySet()) { s.setHeldSignal(f, this.at1, 0); s.setHeldSignal(f, this.at2, 0); }
            }
            for (Map.Entry<LinkFrequency, Integer> e : new ArrayList<>(this.sent.entrySet())) {
                if (!this.want.containsKey(e.getKey())) {
                    s.setHeldSignal(e.getKey(), pos, 0);
                    s.setHeldSignal(e.getKey(), wp, 0);
                    WorldRedstoneSignals.updateAllLinksOfFreq(w, s, e.getKey());
                    this.sent.remove(e.getKey());
                }
            }
            for (Map.Entry<LinkFrequency, Integer> e : this.want.entrySet()) {
                Integer old = this.sent.get(e.getKey());
                if (!moved && old != null && old.equals(e.getValue())) continue;
                s.setHeldSignal(e.getKey(), pos, e.getValue());
                if (!wp.equals(pos)) s.setHeldSignal(e.getKey(), wp, e.getValue());
                WorldRedstoneSignals.updateAllLinksOfFreq(w, s, e.getKey());
                if (e.getValue() > 0) this.sent.put(e.getKey(), e.getValue()); else this.sent.remove(e.getKey());
            }
            this.want.clear();
            this.at1 = pos;
            this.at2 = wp;
        }

        public void clear(World w, BlockPos pos) {
            this.want.clear();
            this.flush(w, pos);
        }
    }

    public static void say(EntityPlayer p, String key, Object... args) { p.sendStatusMessage(new TextComponentTranslation(key, args), true); }

    public static ItemStack readStack(NBTTagCompound t, String k) { return t.hasKey(k) ? new ItemStack(t.getCompoundTag(k)) : ItemStack.EMPTY; }

    public static void writeStack(NBTTagCompound t, String k, ItemStack s) { if (!s.isEmpty()) t.setTag(k, s.writeToNBT(new NBTTagCompound())); }
}
