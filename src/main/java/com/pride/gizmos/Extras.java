package com.pride.gizmos;

import com.pride.gizmos.Base.GTE;
import com.pride.gizmos.Base.Line;
import net.minecraft.block.Block;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Items;
import net.minecraft.init.SoundEvents;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.util.ActionResult;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.energy.CapabilityEnergy;
import net.minecraftforge.energy.EnergyStorage;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.items.SlotItemHandler;
import nl.melonstudios.create.aeronautics.GizmoBridge;
import nl.melonstudios.create.block.BlockKineticRotatedPillarBase;
import nl.melonstudios.create.item.ItemPackage;
import nl.melonstudios.create.tileentity.TileEntityKinetic;
import nl.melonstudios.create.util.interfaces.IRotate;
import org.joml.Vector3d;
import org.valkyrienskies.mod.common.ships.ship_world.PhysicsObject;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

/**
 * Completion pass: the G&G "smart" storage (vault / tank / battery), hull doors, ship couplers, belt wheels, the
 * player mannequin, shipping manifests (+ Create Legacy+ packages at docks), the smart tablet, and the hook that sets
 * gizmo loads (scissor platforms, gantry carriages, gimbal structures) down before a ship is built or taken apart.
 * All code here is ours (G&G is All Rights Reserved: behaviour matched from its wiki text, nothing copied).
 */
public final class Extras {
    private Extras() { }

    static final int GUI_VAULT = 1;

    // ================================================================== Smart Vault (36 slots, ship cargo)
    public static class VaultTE extends GTE {
        public final ItemStackHandler inv = new ItemStackHandler(36) {
            @Override
            protected void onContentsChanged(int slot) { VaultTE.this.markDirty(); }
        };

        @Override
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) {
            if (!this.world.isRemote) p.openGui(Gizmos.INSTANCE, GUI_VAULT, this.world, this.pos.getX(), this.pos.getY(), this.pos.getZ());
            return 1;
        }

        int count() { int n = 0; for (int i = 0; i < 36; i++) n += this.inv.getStackInSlot(i).getCount(); return n; }

        @Override
        protected int comparator() { return ItemHandlerHelper.calcRedstoneFromInventory(this.inv); }

        @Override
        public void readout(List<Line> out) {
            int n = this.count(), used = 0;
            ItemStack top = ItemStack.EMPTY;
            for (int i = 0; i < 36; i++) {
                ItemStack s = this.inv.getStackInSlot(i);
                if (s.isEmpty()) continue;
                used++;
                if (top.isEmpty() || s.getCount() > top.getCount()) top = s;
            }
            out.add(new Line("gizmos.read.items", n + " (" + used + "/36 slots)", used / 36F));
            if (!top.isEmpty()) out.add(new Line("gizmos.read.most", top.getDisplayName(), -1));
        }

        @Override
        protected void broken() { for (int i = 0; i < 36; i++) Block.spawnAsEntity(this.world, this.pos, this.inv.getStackInSlot(i)); }

        @Override
        protected void saveMore(NBTTagCompound t) { t.setTag("Inv", this.inv.serializeNBT()); }

        @Override
        protected void loadMore(NBTTagCompound t) { if (t.hasKey("Inv")) this.inv.deserializeNBT(t.getCompoundTag("Inv")); }

        @Override
        public boolean hasCapability(Capability<?> cap, @Nullable EnumFacing f) { return cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY || super.hasCapability(cap, f); }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> cap, @Nullable EnumFacing f) { return cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY ? (T) this.inv : super.getCapability(cap, f); }
    }

    public static class VaultMenu extends Container {
        final VaultTE te;

        public VaultMenu(InventoryPlayer pi, VaultTE te) {
            this.te = te;
            for (int r = 0; r < 4; r++) for (int c = 0; c < 9; c++) this.addSlotToContainer(new SlotItemHandler(te.inv, c + r * 9, 8 + c * 18, 18 + r * 18));
            for (int r = 0; r < 3; r++) for (int c = 0; c < 9; c++) this.addSlotToContainer(new Slot(pi, c + r * 9 + 9, 8 + c * 18, 103 + r * 18));
            for (int c = 0; c < 9; c++) this.addSlotToContainer(new Slot(pi, c, 8 + c * 18, 161));
        }

        @Override
        public boolean canInteractWith(EntityPlayer p) { return !this.te.isInvalid(); }

        @Override
        public ItemStack transferStackInSlot(EntityPlayer p, int index) {
            Slot s = this.inventorySlots.get(index);
            if (s == null || !s.getHasStack()) return ItemStack.EMPTY;
            ItemStack st = s.getStack(), copy = st.copy();
            if (index < 36 ? !this.mergeItemStack(st, 36, 72, true) : !this.mergeItemStack(st, 0, 36, false)) return ItemStack.EMPTY;
            if (st.isEmpty()) s.putStack(ItemStack.EMPTY); else s.onSlotChanged();
            return copy;
        }
    }

    // ================================================================== Smart Tank (16 buckets)
    public static class TankTE extends GTE {
        public final FluidTank tank = new FluidTank(16000) {
            @Override
            protected void onContentsChanged() { TankTE.this.markDirty(); TankTE.this.dirty = true; }
        };
        boolean dirty;

        public TankTE() { this.tank.setTileEntity(this); }

        @Override
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) {
            if (held.isEmpty()) return 0;
            if (!this.world.isRemote) FluidUtil.interactWithFluidHandler(p, EnumHand.MAIN_HAND, this.tank);
            return FluidUtil.getFluidHandler(held) != null ? 1 : 0;
        }

        @Override
        protected void serverTick() { if (this.dirty && this.world.getTotalWorldTime() % 4 == 0) { this.dirty = false; this.sync(); this.world.updateComparatorOutputLevel(this.pos, this.getBlockType()); } }

        @Override
        protected int comparator() { return this.tank.getFluidAmount() == 0 ? 0 : 1 + this.tank.getFluidAmount() * 14 / this.tank.getCapacity(); }

        @Override
        protected void saveMore(NBTTagCompound t) { t.setTag("Tank", this.tank.writeToNBT(new NBTTagCompound())); }

        @Override
        protected void loadMore(NBTTagCompound t) { this.tank.readFromNBT(t.getCompoundTag("Tank")); }

        @Override
        public boolean hasCapability(Capability<?> cap, @Nullable EnumFacing f) { return cap == CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY || super.hasCapability(cap, f); }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> cap, @Nullable EnumFacing f) { return cap == CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY ? (T) this.tank : super.getCapability(cap, f); }
    }

    // ================================================================== Smart Battery (1 M FE, pushes out of its front)
    public static class BatteryTE extends GTE {
        public final EnergyStorage fe = new EnergyStorage(1_000_000, 8192, 8192) {
            @Override
            public int receiveEnergy(int max, boolean sim) { int r = super.receiveEnergy(max, sim); if (r > 0 && !sim) BatteryTE.this.markDirty(); return r; }

            @Override
            public int extractEnergy(int max, boolean sim) { int r = super.extractEnergy(max, sim); if (r > 0 && !sim) BatteryTE.this.markDirty(); return r; }
        };
        int lastLevel = -1, lastSent = -1;
        public float level;
        /** the output face only gives (a cable there would otherwise push it all straight back in) */
        final IEnergyStorage outFace = new IEnergyStorage() {
            public int receiveEnergy(int max, boolean sim) { return 0; }
            public int extractEnergy(int max, boolean sim) { return BatteryTE.this.fe.extractEnergy(max, sim); }
            public int getEnergyStored() { return BatteryTE.this.fe.getEnergyStored(); }
            public int getMaxEnergyStored() { return BatteryTE.this.fe.getMaxEnergyStored(); }
            public boolean canExtract() { return true; }
            public boolean canReceive() { return false; }
        };

        public BatteryTE() { super(Cfg.b("output", true)); }

        @Override
        protected void serverTick() {
            EnumFacing f = this.facing();
            if (this.cfg.on("output") && this.fe.getEnergyStored() > 0) {
                TileEntity o = this.world.getTileEntity(this.pos.offset(f));
                if (o != null && !(o instanceof BatteryTE) && o.hasCapability(CapabilityEnergy.ENERGY, f.getOpposite())) {
                    IEnergyStorage e = o.getCapability(CapabilityEnergy.ENERGY, f.getOpposite());
                    if (e != null && e.canReceive()) this.fe.extractEnergy(e.receiveEnergy(this.fe.extractEnergy(8192, true), false), false);
                }
            }
            int lv = this.fe.getEnergyStored() * 10 / this.fe.getMaxEnergyStored();
            this.level = this.fe.getEnergyStored() / (float) this.fe.getMaxEnergyStored();
            if (lv != this.lastLevel) { this.lastLevel = lv; this.world.updateComparatorOutputLevel(this.pos, this.getBlockType()); }
            if (this.world.getTotalWorldTime() % 10 == 0 && this.fe.getEnergyStored() != this.lastSent) { this.lastSent = this.fe.getEnergyStored(); this.sync(); }
        }

        @Override
        protected int comparator() { return this.fe.getEnergyStored() == 0 ? 0 : 1 + (int) (this.fe.getEnergyStored() * 14L / this.fe.getMaxEnergyStored()); }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.energy", this.fe.getEnergyStored() / 1000 + "k / 1000k FE", this.fe.getEnergyStored() / (float) this.fe.getMaxEnergyStored()));
        }

        @Override
        protected void saveMore(NBTTagCompound t) { t.setInteger("FE", this.fe.getEnergyStored()); }

        @Override
        protected void loadMore(NBTTagCompound t) {
            int want = t.getInteger("FE");
            this.fe.extractEnergy(Integer.MAX_VALUE, false);
            while (this.fe.getEnergyStored() < want) if (this.fe.receiveEnergy(want - this.fe.getEnergyStored(), false) == 0) break;
            this.level = this.fe.getEnergyStored() / (float) this.fe.getMaxEnergyStored();
        }

        @Override
        public boolean hasCapability(Capability<?> cap, @Nullable EnumFacing f) { return cap == CapabilityEnergy.ENERGY || super.hasCapability(cap, f); }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> cap, @Nullable EnumFacing f) {
            if (cap != CapabilityEnergy.ENERGY) return super.getCapability(cap, f);
            return (T) (f != null && this.world != null && f == this.facing() ? this.outFace : this.fe);
        }
    }

    // ================================================================== Hull Door (a group of hull plates that open together)
    public static class HullDoor extends Block {
        public static final PropertyBool OPEN = PropertyBool.create("open");

        public HullDoor() {
            super(Material.IRON, MapColor.BLACK);
            this.setSoundType(SoundType.METAL);
            this.setHardness(3F);
            this.setDefaultState(this.blockState.getBaseState().withProperty(OPEN, false));
        }

        @Override
        protected BlockStateContainer createBlockState() { return new BlockStateContainer(this, OPEN); }

        @Override
        public int getMetaFromState(IBlockState s) { return s.getValue(OPEN) ? 1 : 0; }

        @Override
        @SuppressWarnings("deprecation")
        public IBlockState getStateFromMeta(int m) { return this.getDefaultState().withProperty(OPEN, (m & 1) != 0); }

        @Override
        @SuppressWarnings("deprecation")
        public boolean isOpaqueCube(IBlockState s) { return !s.getValue(OPEN); }

        @Override
        @SuppressWarnings("deprecation")
        public boolean isFullCube(IBlockState s) { return !s.getValue(OPEN); }

        @Override
        public net.minecraft.util.BlockRenderLayer getBlockLayer() { return net.minecraft.util.BlockRenderLayer.CUTOUT; }

        @Nullable
        @Override
        @SuppressWarnings("deprecation")
        public AxisAlignedBB getCollisionBoundingBox(IBlockState s, IBlockAccess w, BlockPos p) { return s.getValue(OPEN) ? NULL_AABB : FULL_BLOCK_AABB; }

        @Override
        public boolean onBlockActivated(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            if (hand != EnumHand.MAIN_HAND || !p.getHeldItem(hand).isEmpty()) return false;
            if (!w.isRemote) setGroup(w, pos, !s.getValue(OPEN));
            return true;
        }

        @Override
        @SuppressWarnings("deprecation")
        public void neighborChanged(IBlockState s, World w, BlockPos pos, Block b, BlockPos from) {
            if (w.isRemote || b == this) return;
            boolean powered = w.isBlockPowered(pos);
            // like a trapdoor: power opens the group; losing power (from a redstone block / wire) closes it again
            if (powered && !s.getValue(OPEN)) setGroup(w, pos, true);
            else if (!powered && s.getValue(OPEN) && b.getDefaultState().canProvidePower()) setGroup(w, pos, false);
        }

        /** flood over touching hull doors (max 256) and open / close them all */
        static void setGroup(World w, BlockPos start, boolean open) {
            Set<BlockPos> seen = new HashSet<>();
            ArrayDeque<BlockPos> todo = new ArrayDeque<>();
            todo.add(start);
            seen.add(start);
            while (!todo.isEmpty() && seen.size() < 256) {
                BlockPos p = todo.poll();
                IBlockState st = w.getBlockState(p);
                if (!(st.getBlock() instanceof HullDoor)) continue;
                if (st.getValue(OPEN) != open) w.setBlockState(p, st.withProperty(OPEN, open), 2 | 16);
                for (EnumFacing f : EnumFacing.VALUES) {
                    BlockPos o = p.offset(f);
                    if (seen.add(o) && w.getBlockState(o).getBlock() instanceof HullDoor) todo.add(o);
                }
            }
            w.playSound(null, start, open ? SoundEvents.BLOCK_IRON_DOOR_OPEN : SoundEvents.BLOCK_IRON_DOOR_CLOSE, SoundCategory.BLOCKS, 1, 0.8F);
        }
    }

    // ================================================================== Ship Coupler
    /**
     * Two couplers face to face on two ships: give one a signal (redstone or its Redstone Link frequency, set by
     * sneak-clicking it with an item: top half = first item, bottom half = second) and it latches onto the other one
     * (1-14 = towing spring, 15 = rigid lock). No signal = let go. Reaches 2.5 blocks to find the other coupler.
     */
    public static class CouplerTE extends GTE {
        ItemStack f1 = ItemStack.EMPTY, f2 = ItemStack.EMPTY;
        public int signal;
        @Nullable
        Actuators.Grip grip;
        public boolean coupled;

        @Override
        protected void serverTick() {
            int s = Math.max(Base.signal(this.world, this.pos, Base.freq(this.f1, this.f2)), this.redstone());
            if (s != this.signal) { this.signal = s; this.sync(); }
            EnumFacing f = this.facing();
            if (s > 0 && this.grip == null && this.world.getTotalWorldTime() % 5 == 0) {
                PhysicsObject mine = this.ship();
                Vec3d c = nl.melonstudios.create.util.ShipSpace.center(this.world, this.pos);
                Vec3d c1 = nl.melonstudios.create.util.ShipSpace.center(this.world, this.pos.offset(f));
                Vec3d dir = c1.subtract(c).normalize();
                Iterable<PhysicsObject> ships = org.valkyrienskies.mod.common.util.ValkyrienUtils.getPhysosLoadedInWorld(this.world);
                if (ships != null) search:
                    for (PhysicsObject sh : ships) {
                        if (sh == mine) continue;
                        for (double d = 1; d <= 2.5; d += 0.5) {
                            Vector3d q = new Vector3d(c.x + dir.x * d, c.y + dir.y * d, c.z + dir.z * d);
                            sh.getShipTransformationManager().getCurrentTickTransform().transformPosition(q, valkyrienwarfare.api.TransformType.GLOBAL_TO_SUBSPACE);
                            BlockPos b = new BlockPos(q.x, q.y, q.z);
                            if (this.world.getTileEntity(b) instanceof CouplerTE && GizmoBridge.ship(this.world, b) == sh) {
                                EnumFacing of = this.world.getBlockState(b).getValue(Base.FACING);
                                Vector3d at = new Vector3d(b.getX() + 0.5 + of.getFrontOffsetX() * 0.5, b.getY() + 0.5 + of.getFrontOffsetY() * 0.5, b.getZ() + 0.5 + of.getFrontOffsetZ() * 0.5);
                                Vector3d react = new Vector3d(this.pos.getX() + 0.5 + f.getFrontOffsetX() * 0.5, this.pos.getY() + 0.5 + f.getFrontOffsetY() * 0.5, this.pos.getZ() + 0.5 + f.getFrontOffsetZ() * 0.5);
                                this.grip = new Actuators.Grip(this, sh, at, react, false);
                                this.world.playSound(null, this.pos, SoundEvents.BLOCK_PISTON_EXTEND, SoundCategory.BLOCKS, 0.7F, 1.4F);
                                break search;
                            }
                        }
                    }
            } else if (s == 0 && this.grip != null) {
                this.grip.release();
                this.grip = null;
                this.world.playSound(null, this.pos, SoundEvents.BLOCK_PISTON_CONTRACT, SoundCategory.BLOCKS, 0.7F, 1.4F);
            }
            if (this.grip != null) {
                Vec3d c = nl.melonstudios.create.util.ShipSpace.center(this.world, this.pos);
                Vec3d c1 = nl.melonstudios.create.util.ShipSpace.center(this.world, this.pos.offset(f));
                this.grip.anchor = new Vector3d((c.x + c1.x) / 2, (c.y + c1.y) / 2, (c.z + c1.z) / 2);
                this.grip.stiff = s >= 15 ? 3 : 1;
            }
            boolean now = this.grip != null;
            if (now != this.coupled) { this.coupled = now; this.sync(); }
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
        protected int power(EnumFacing face) { return this.coupled ? 15 : 0; }

        @Override
        protected void broken() { if (this.grip != null) this.grip.release(); }

        @Override
        public void invalidate() { super.invalidate(); if (this.grip != null && !this.world.isRemote) { this.grip.release(); this.grip = null; } }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.coupler", this.coupled ? (this.signal >= 15 ? "locked" : "towing") : this.signal > 0 ? "searching" : "free", this.coupled ? 1 : 0));
        }

        @Override
        protected void saveMore(NBTTagCompound t) { Base.writeStack(t, "F1", this.f1); Base.writeStack(t, "F2", this.f2); t.setBoolean("Coupled", this.coupled); }

        @Override
        protected void loadMore(NBTTagCompound t) { this.f1 = Base.readStack(t, "F1"); this.f2 = Base.readStack(t, "F2"); this.coupled = t.getBoolean("Coupled"); }
    }

    // ================================================================== Belt Wheel (pulley + belt to another one)
    public static class BeltWheel extends BlockKineticRotatedPillarBase implements net.minecraft.block.ITileEntityProvider {
        public BeltWheel() {
            super(Material.WOOD, MapColor.WOOD);
            this.setSoundType(SoundType.WOOD);
            this.setHardness(1.5F);
        }

        @Nullable
        @Override
        public TileEntity createNewTileEntity(World w, int meta) { return new BeltWheelTE(); }

        @Override
        public boolean hasShaftTowards(World world, BlockPos pos, IBlockState state, EnumFacing side) { return side.getAxis() == state.getValue(AXIS); }

        @Override
        public EnumFacing.Axis getRotationAxis(IBlockState state) { return state.getValue(AXIS); }

        @Override
        @SuppressWarnings("deprecation")
        public boolean isOpaqueCube(IBlockState s) { return false; }

        @Override
        @SuppressWarnings("deprecation")
        public boolean isFullCube(IBlockState s) { return false; }

        @Override
        public net.minecraft.util.BlockRenderLayer getBlockLayer() { return net.minecraft.util.BlockRenderLayer.CUTOUT; }

        /** string in hand: click wheel one, then wheel two (same axis, in line, up to 24 blocks) = belt; empty sneak-click: belt off */
        @Override
        public boolean onBlockActivated(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            if (hand != EnumHand.MAIN_HAND) return false;
            ItemStack held = p.getHeldItem(hand);
            TileEntity te = w.getTileEntity(pos);
            if (!(te instanceof BeltWheelTE)) return false;
            BeltWheelTE me = (BeltWheelTE) te;
            if (held.isEmpty() && p.isSneaking()) {
                if (!w.isRemote && me.partner != null) { unlink(w, me); Base.say(p, "gizmos.msg.belt_off"); }
                return true;
            }
            if (held.getItem() != Items.STRING) return false;
            if (w.isRemote) return true;
            NBTTagCompound t = held.getTagCompound();
            if (t == null || !t.hasKey("BeltFrom")) {
                NBTTagCompound n = new NBTTagCompound();
                n.setLong("BeltFrom", pos.toLong());
                held.setTagCompound(n);
                Base.say(p, "gizmos.msg.belt_first");
                return true;
            }
            BlockPos from = BlockPos.fromLong(t.getLong("BeltFrom"));
            held.setTagCompound(null);
            TileEntity o = w.getTileEntity(from);
            EnumFacing.Axis ax = s.getValue(AXIS);
            BlockPos d = pos.subtract(from);
            int along = ax == EnumFacing.Axis.X ? d.getX() : ax == EnumFacing.Axis.Y ? d.getY() : d.getZ();
            if (!(o instanceof BeltWheelTE) || from.equals(pos) || w.getBlockState(from).getValue(AXIS) != ax || along != 0 || d.distanceSq(0, 0, 0) > 24 * 24) {
                Base.say(p, "gizmos.msg.belt_bad");
                return true;
            }
            BeltWheelTE other = (BeltWheelTE) o;
            if (me.partner != null) unlink(w, me);
            if (other.partner != null) unlink(w, other);
            if (!p.capabilities.isCreativeMode) held.shrink(1);
            nl.melonstudios.create.kinetics.KineticPropagator.handleRemoved(w, pos, me);
            nl.melonstudios.create.kinetics.KineticPropagator.handleRemoved(w, from, other);
            me.partner = from;
            other.partner = pos;
            me.sync();
            other.sync();
            w.scheduleUpdate(pos, this, 1);
            w.scheduleUpdate(from, this, 1);
            Base.say(p, "gizmos.msg.belt_on", (int) Math.sqrt(d.distanceSq(0, 0, 0)));
            return true;
        }

        static void unlink(World w, BeltWheelTE me) {
            BlockPos o = me.partner;
            nl.melonstudios.create.kinetics.KineticPropagator.handleRemoved(w, me.getPos(), me);
            me.partner = null;
            me.sync();
            if (o != null && w.getTileEntity(o) instanceof BeltWheelTE) {
                BeltWheelTE other = (BeltWheelTE) w.getTileEntity(o);
                nl.melonstudios.create.kinetics.KineticPropagator.handleRemoved(w, o, other);
                other.partner = null;
                other.sync();
                w.scheduleUpdate(o, w.getBlockState(o).getBlock(), 1);
            }
            w.scheduleUpdate(me.getPos(), w.getBlockState(me.getPos()).getBlock(), 1);
            Block.spawnAsEntity(w, me.getPos(), new ItemStack(Items.STRING));
        }

        @Override
        public void updateTick(World w, BlockPos pos, IBlockState s, java.util.Random r) {
            TileEntity te = w.getTileEntity(pos);
            if (te instanceof TileEntityKinetic) nl.melonstudios.create.kinetics.KineticPropagator.handleAdded(w, pos, (TileEntityKinetic) te);
        }

        @Override
        public void breakBlock(World w, BlockPos pos, IBlockState s) {
            TileEntity te = w.getTileEntity(pos);
            if (!w.isRemote && te instanceof BeltWheelTE && ((BeltWheelTE) te).partner != null) unlink(w, (BeltWheelTE) te);
            super.breakBlock(w, pos, s);
        }
    }

    public static class BeltWheelTE extends TileEntityKinetic {
        @Nullable
        public BlockPos partner;

        @Override
        public float propagateRotationTo(TileEntityKinetic target, IBlockState stateFrom, IBlockState stateTo, BlockPos diff, boolean axes, boolean cogs) {
            return this.partner != null && target.getPos().equals(this.partner) && target instanceof BeltWheelTE ? 1 : 0;
        }

        @Override
        public LinkedList<BlockPos> addPropagationLocations(IRotate block, IBlockState state, LinkedList<BlockPos> neighbours) {
            if (this.partner != null && this.world.isBlockLoaded(this.partner)) neighbours.add(this.partner);
            return super.addPropagationLocations(block, state, neighbours);
        }

        @Override
        public boolean isCustomConnection(TileEntityKinetic other, IBlockState state, IBlockState otherState) {
            return this.partner != null && other.getPos().equals(this.partner);
        }

        @Override
        public NBTTagCompound writeToNBT(NBTTagCompound t) {
            super.writeToNBT(t);
            if (this.partner != null) t.setLong("Partner", this.partner.subtract(this.pos).toLong());
            return t;
        }

        @Override
        public void readFromNBT(NBTTagCompound t) {
            super.readFromNBT(t);
            this.partner = t.hasKey("Partner") ? this.pos.add(BlockPos.fromLong(t.getLong("Partner"))) : null;
        }

        @Override
        public void writePacket(com.melonstudios.melonlib.network.TrackedByteBuf buf) throws java.io.IOException {
            super.writePacket(buf);
            buf.writeLong(this.partner == null ? Long.MIN_VALUE : this.partner.subtract(this.pos).toLong());
        }

        @Override
        public void readPacket(io.netty.buffer.ByteBuf buf) throws java.io.IOException {
            super.readPacket(buf);
            long l = buf.readLong();
            this.partner = l == Long.MIN_VALUE ? null : this.pos.add(BlockPos.fromLong(l));
        }

        @Override
        public AxisAlignedBB getRenderBoundingBox() { return this.partner == null ? new AxisAlignedBB(this.pos).grow(1) : new AxisAlignedBB(this.pos, this.partner).grow(1.5); }
    }

    // ================================================================== Player Mannequin
    /** a wooden stand in player shape: armour + both hands (right-click with an item), for shops, crews and display */
    public static class Mannequin extends EntityArmorStand {
        /** Custom Mannequin: the player name whose skin it wears ("" = the mannequin look) */
        public static final net.minecraft.network.datasync.DataParameter<String> SKIN =
                net.minecraft.network.datasync.EntityDataManager.createKey(Mannequin.class, net.minecraft.network.datasync.DataSerializers.STRING);
        /** set by the Custom Mannequin item / Worker Pod just before spawning one */
        public static String nextSkin;

        public Mannequin(World w) {
            super(w);
            this.dataManager.set(STATUS, (byte) 4);                     // arms shown
            if (nextSkin != null) this.dataManager.set(SKIN, nextSkin);
        }

        @Override
        protected void entityInit() {
            super.entityInit();
            this.dataManager.register(SKIN, "");
        }

        public String skin() { return this.dataManager.get(SKIN); }

        @Override
        public void writeEntityToNBT(net.minecraft.nbt.NBTTagCompound t) { super.writeEntityToNBT(t); t.setString("Skin", this.skin()); }

        @Override
        public void readEntityFromNBT(net.minecraft.nbt.NBTTagCompound t) { super.readEntityFromNBT(t); this.dataManager.set(SKIN, t.getString("Skin")); }

        @Override
        public boolean attackEntityFrom(DamageSource src, float amount) {
            if (this.world.isRemote || this.isDead) return false;
            if (!(src.getTrueSource() instanceof EntityPlayer)) return src == DamageSource.OUT_OF_WORLD && super.attackEntityFrom(src, amount);
            EntityPlayer p = (EntityPlayer) src.getTrueSource();
            if (!p.capabilities.isCreativeMode) {
                ItemStack drop = new ItemStack(this.skin().isEmpty() ? MANNEQUIN_ITEM : Parity.CUSTOM_MANNEQUIN);
                if (!this.skin().isEmpty()) drop.setStackDisplayName(this.skin());
                Block.spawnAsEntity(this.world, this.getPosition(), drop);
                for (EntityEquipmentSlot s : EntityEquipmentSlot.values()) Block.spawnAsEntity(this.world, this.getPosition(), this.getItemStackFromSlot(s));
            }
            this.world.playSound(null, this.posX, this.posY, this.posZ, SoundEvents.ENTITY_ARMORSTAND_BREAK, SoundCategory.NEUTRAL, 1, 0.8F);
            this.setDead();
            return true;
        }

        @Override
        public ItemStack getPickedResult(net.minecraft.util.math.RayTraceResult target) { return new ItemStack(this.skin().isEmpty() ? MANNEQUIN_ITEM : Parity.CUSTOM_MANNEQUIN); }
    }

    public static Item MANNEQUIN_ITEM, MANIFEST, TABLET;

    public static class MannequinItem extends GItems.Tip {
        public MannequinItem() { super("gizmos.tip.mannequin"); }

        @Override
        public EnumActionResult onItemUse(EntityPlayer p, World w, BlockPos pos, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            if (side == EnumFacing.DOWN) return EnumActionResult.FAIL;
            BlockPos at = w.getBlockState(pos).getBlock().isReplaceable(w, pos) ? pos : pos.offset(side);
            if (!w.isAirBlock(at) || !w.isAirBlock(at.up())) return EnumActionResult.FAIL;
            if (!w.isRemote) {
                Mannequin m = new Mannequin(w);
                float yaw = MathHelper.floor((MathHelper.wrapDegrees(p.rotationYaw - 180) + 22.5F) / 45F) * 45F;
                m.setLocationAndAngles(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0);
                m.rotationYawHead = yaw;
                m.renderYawOffset = yaw;
                w.spawnEntity(m);
                w.playSound(null, m.posX, m.posY, m.posZ, SoundEvents.ENTITY_ARMORSTAND_PLACE, SoundCategory.BLOCKS, 0.75F, 0.8F);
            }
            p.getHeldItem(hand).shrink(1);
            return EnumActionResult.SUCCESS;
        }
    }

    // ================================================================== Shipping Manifest + dock cargo
    /**
     * Sneak-click an inventory: the manifest lists the kinds of items in it (up to 18). Right-click the air: switch
     * Deliver (ship -> dock) / Collect (dock -> ship). Click a Ship Dock with it: the dock keeps it and, whenever an
     * autopilot ship docks there, moves those items between the ship's cargo (Smart Vaults, chests) and the
     * inventories touching the dock. Create Legacy+ packages always travel: ones addressed to this dock are delivered,
     * ones in the dock's inventories addressed to another stop of the ship's schedule are taken aboard.
     */
    public static class Manifest extends GItems.Tip {
        public Manifest() { super("gizmos.tip.manifest"); this.setMaxStackSize(1); }

        static boolean collect(ItemStack s) { return s.hasTagCompound() && s.getTagCompound().getBoolean("Collect"); }

        static List<ItemStack> list(ItemStack s) {
            List<ItemStack> out = new ArrayList<>();
            if (!s.hasTagCompound()) return out;
            NBTTagList l = s.getTagCompound().getTagList("Items", 10);
            for (int i = 0; i < l.tagCount(); i++) out.add(new ItemStack(l.getCompoundTagAt(i)));
            return out;
        }

        @Override
        public EnumActionResult onItemUse(EntityPlayer p, World w, BlockPos pos, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            TileEntity te = w.getTileEntity(pos);
            if (te instanceof Control.DockTE || !p.isSneaking()) return EnumActionResult.PASS;
            IItemHandler h = te == null ? null : te.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, side);
            if (h == null) return EnumActionResult.PASS;
            if (!w.isRemote) {
                ItemStack me = p.getHeldItem(hand);
                NBTTagCompound t = me.hasTagCompound() ? me.getTagCompound() : new NBTTagCompound();
                NBTTagList l = new NBTTagList();
                List<ItemStack> seen = new ArrayList<>();
                for (int i = 0; i < h.getSlots() && seen.size() < 18; i++) {
                    ItemStack s = h.getStackInSlot(i);
                    if (s.isEmpty() || seen.stream().anyMatch(x -> ItemStack.areItemsEqual(x, s))) continue;
                    ItemStack one = s.copy();
                    one.setCount(1);
                    one.setTagCompound(null);
                    seen.add(one);
                    l.appendTag(one.writeToNBT(new NBTTagCompound()));
                }
                t.setTag("Items", l);
                me.setTagCompound(t);
                Base.say(p, "gizmos.msg.manifest_set", seen.size());
            }
            return EnumActionResult.SUCCESS;
        }

        @Override
        public ActionResult<ItemStack> onItemRightClick(World w, EntityPlayer p, EnumHand hand) {
            ItemStack s = p.getHeldItem(hand);
            if (!w.isRemote) {
                NBTTagCompound t = s.hasTagCompound() ? s.getTagCompound() : new NBTTagCompound();
                t.setBoolean("Collect", !t.getBoolean("Collect"));
                s.setTagCompound(t);
                Base.say(p, t.getBoolean("Collect") ? "gizmos.msg.manifest_collect" : "gizmos.msg.manifest_deliver");
            }
            return new ActionResult<>(EnumActionResult.SUCCESS, s);
        }

        @Override
        public void addInformation(ItemStack s, @Nullable World w, List<String> tip, net.minecraft.client.util.ITooltipFlag f) {
            super.addInformation(s, w, tip, f);
            tip.add(net.minecraft.client.resources.I18n.format(collect(s) ? "gizmos.tip.manifest_collect" : "gizmos.tip.manifest_deliver"));
            for (ItemStack i : list(s)) tip.add(" - " + i.getDisplayName());
        }
    }

    /** cargo on board: Smart Vaults + chest-like blocks (not thrusters, burners, machines) */
    static List<IItemHandler> shipCargo(PhysicsObject ship) {
        List<IItemHandler> out = new ArrayList<>();
        for (TileEntity te : nl.melonstudios.create.aeronautics.AeroShips.shipTiles(ship)) {
            String n = te.getClass().getSimpleName().toLowerCase(java.util.Locale.ROOT);
            boolean box = te instanceof VaultTE || te instanceof TileEntityChest || n.contains("vault") || n.contains("barrel") || n.contains("crate") || n.contains("shulker");
            if (!box || te instanceof GTE && !(te instanceof VaultTE)) continue;
            IItemHandler h = te.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, null);
            if (h != null) out.add(h);
        }
        return out;
    }

    static int move(List<IItemHandler> from, List<IItemHandler> to, java.util.function.Predicate<ItemStack> what) {
        int moved = 0;
        for (IItemHandler src : from) for (int s = 0; s < src.getSlots(); s++) {
            ItemStack can = src.extractItem(s, 64, true);
            if (can.isEmpty() || !what.test(can)) continue;
            for (IItemHandler dst : to) {
                if (dst == src) continue;
                ItemStack left = ItemHandlerHelper.insertItemStacked(dst, can.copy(), true);
                int n = can.getCount() - left.getCount();
                if (n <= 0) continue;
                ItemStack got = src.extractItem(s, n, false);
                ItemHandlerHelper.insertItemStacked(dst, got, false);
                moved += got.getCount();
                can = src.extractItem(s, 64, true);
                if (can.isEmpty()) break;
            }
        }
        return moved;
    }

    /** an autopilot ship just docked: manifest cargo + packages */
    static String cargo(Control.DockTE dock, PhysicsObject ship, List<String> stops) {
        List<IItemHandler> shore = new ArrayList<>();
        for (EnumFacing f : EnumFacing.VALUES) {
            TileEntity te = dock.getWorld().getTileEntity(dock.getPos().offset(f));
            if (te != null && te.hasCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, f.getOpposite()))
                shore.add(te.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, f.getOpposite()));
        }
        List<IItemHandler> hold = shipCargo(ship);
        if (shore.isEmpty() || hold.isEmpty()) return "";
        String here = dock.cfg.text("name");
        int delivered = move(hold, shore, s -> s.getItem() instanceof ItemPackage && ItemPackage.matches(ItemPackage.address(s), here));
        int boarded = move(shore, hold, s -> {
            if (!(s.getItem() instanceof ItemPackage)) return false;
            String a = ItemPackage.address(s);
            for (String st : stops) if (!st.equalsIgnoreCase(here) && ItemPackage.matches(a, st)) return true;
            return false;
        });
        int load = 0, unload = 0;
        if (!dock.manifest.isEmpty()) {
            List<ItemStack> l = Manifest.list(dock.manifest);
            java.util.function.Predicate<ItemStack> listed = s -> l.stream().anyMatch(x -> ItemStack.areItemsEqual(x, s)) && !(s.getItem() instanceof ItemPackage);
            if (Manifest.collect(dock.manifest)) load = move(shore, hold, listed); else unload = move(hold, shore, listed);
        }
        return String.format("packages %d off / %d on, cargo %d off / %d on", delivered, boarded, unload, load);
    }

    // ================================================================== Smart Tablet
    /** sneak-click machines to add them (up to 8), sneak-click the air to clear; right-click opens their live read-outs */
    public static class Tablet extends GItems.Tip {
        public Tablet() { super("gizmos.tip.tablet"); this.setMaxStackSize(1); }

        @Override
        public EnumActionResult onItemUse(EntityPlayer p, World w, BlockPos pos, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            if (!p.isSneaking() || w.getTileEntity(pos) == null) return EnumActionResult.PASS;
            if (!w.isRemote) {
                ItemStack s = p.getHeldItem(hand);
                NBTTagCompound t = s.hasTagCompound() ? s.getTagCompound() : new NBTTagCompound();
                NBTTagList l = t.getTagList("Bound", 4);
                for (int i = 0; i < l.tagCount(); i++) if (((net.minecraft.nbt.NBTTagLong) l.get(i)).getLong() == pos.toLong()) { l.removeTag(i); t.setTag("Bound", l); s.setTagCompound(t); Base.say(p, "gizmos.msg.tablet_removed"); return EnumActionResult.SUCCESS; }
                if (l.tagCount() >= 8) l.removeTag(0);
                l.appendTag(new net.minecraft.nbt.NBTTagLong(pos.toLong()));
                t.setTag("Bound", l);
                s.setTagCompound(t);
                Base.say(p, "gizmos.msg.tablet_added", w.getBlockState(pos).getBlock().getLocalizedName(), l.tagCount());
            }
            return EnumActionResult.SUCCESS;
        }

        @Override
        public ActionResult<ItemStack> onItemRightClick(World w, EntityPlayer p, EnumHand hand) {
            ItemStack s = p.getHeldItem(hand);
            if (p.isSneaking()) { if (!w.isRemote) { s.setTagCompound(null); Base.say(p, "gizmos.msg.tablet_cleared"); } return new ActionResult<>(EnumActionResult.SUCCESS, s); }
            if (w.isRemote) Gizmos.proxy.openPad(boundOf(s), 0);
            return new ActionResult<>(EnumActionResult.SUCCESS, s);
        }

        public static List<BlockPos> boundOf(ItemStack s) {
            List<BlockPos> out = new ArrayList<>();
            if (!s.hasTagCompound()) return out;
            NBTTagList l = s.getTagCompound().getTagList("Bound", 4);
            for (int i = 0; i < l.tagCount(); i++) out.add(BlockPos.fromLong(((net.minecraft.nbt.NBTTagLong) l.get(i)).getLong()));
            return out;
        }

        @Override
        public boolean hasEffect(ItemStack s) { return s.hasTagCompound(); }
    }

    // ================================================================== loads down before VS copies a ship
    /**
     * VS copies blocks, not entities: a raised scissor platform, a gantry carriage out on its rail or a structure on a
     * vector bearing would be left behind (or lost in the shipyard) when the Physics Assembler builds / takes apart a
     * ship. Right before the assembler acts we put them down as blocks where they are; the scissor / gantry / bearing
     * picks them straight back up once the ship exists.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void assemblerClick(PlayerInteractEvent.RightClickBlock e) {
        World w = e.getWorld();
        if (w.isRemote || e.getHand() != EnumHand.MAIN_HAND) return;
        if (!(w.getBlockState(e.getPos()).getBlock() instanceof nl.melonstudios.create.aeronautics.AeroBlocks.PhysicsAssembler)) return;
        boolean toShip = GizmoBridge.ship(w, e.getPos()) == null;
        int n = 0;
        java.util.Map<BlockPos, Actuators.ShaftTE> rails = new java.util.HashMap<>();
        for (TileEntity te : GizmoBridge.tilesForAssembly(w, e.getPos())) {
            if (te instanceof Actuators.ScissorTE && ((Actuators.ScissorTE) te).pack(toShip)) n++;
            if (te instanceof Actuators.VectorTE && ((Actuators.VectorTE) te).pack(toShip)) n++;
            if (te instanceof Actuators.ShaftTE) rails.put(te.getPos(), (Actuators.ShaftTE) te);
        }
        // gantry loads: the ones whose rail goes along
        for (Actuators.SlideLoad l : new ArrayList<>(w.getEntities(Actuators.SlideLoad.class, x -> x != null && !x.isDead && x.kind == Actuators.SlideLoad.GANTRY && rails.containsKey(x.holder))))
            if (rails.get(l.holder).pack(l, toShip)) n++;
        if (n > 0) Gizmos.LOG.info("packed {} gizmo load(s) for the ship move at {}", n, e.getPos());
    }
}
