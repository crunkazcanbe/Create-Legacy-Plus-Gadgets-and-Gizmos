package com.pride.gizmos;

import io.netty.buffer.ByteBuf;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityThrowable;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.EnumAction;
import net.minecraft.item.Item;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.common.util.EnumHelper;
import net.minecraftforge.fml.common.registry.IEntityAdditionalSpawnData;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import nl.melonstudios.create.aeronautics.AeroForces;
import nl.melonstudios.create.aeronautics.GizmoBridge;
import nl.melonstudios.create.equipment.AirUtil;
import org.joml.Vector3d;
import org.valkyrienskies.mod.common.ships.ship_transform.ShipTransform;
import org.valkyrienskies.mod.common.ships.ship_world.PhysicsObject;
import valkyrienwarfare.api.TransformType;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** items + their entities: upgrades, lens, staff, goggles, linker, clipboard, schedule, remotes, zipline, launcher, seat */
public final class GItems {
    private GItems() { }

    public static Item THRUSTER_LENS, BLACKSTONE_ALLOY, BLACKSTONE_SHEET, COMPUTATION_MECHANISM, LINKER, CLIPBOARD, SCHEDULE, STAFF, GOGGLES,
            PORTABLE_CONTROLLER, PORTABLE_ACC, ZIPLINE, LAUNCHER;
    /** upgrade code = kind + 4 * (tier - 1): 4 kinds x 4 tiers */
    public static final Item[] UPGRADES = new Item[16];

    public static class Tip extends Item {
        final String tip;

        public Tip(String tip) { this.tip = tip; }

        @Override
        @SideOnly(Side.CLIENT)
        public void addInformation(ItemStack s, @Nullable World w, List<String> t, ITooltipFlag f) {
            if (this.tip != null) for (String l : net.minecraft.client.resources.I18n.format(this.tip).split("\\\\n")) t.add("§7" + l);
        }
    }

    public static class Upgrade extends Tip {
        public final int index;

        public Upgrade(int index) { super("gizmos.tip.upgrade_" + Propulsion.UPGRADES[index & 3]); this.index = index; }

        @Override
        @SideOnly(Side.CLIENT)
        public void addInformation(ItemStack s, @Nullable World w, List<String> t, ITooltipFlag f) {
            super.addInformation(s, w, t, f);
            int tier = Propulsion.codeTier(this.index);
            t.add("\u00a7b" + net.minecraft.client.resources.I18n.format("gizmos.tip.upgrade_tier." + (this.index & 3), tier,
                    (this.index & 3) == 0 ? Math.round((Propulsion.PROP_MUL[tier] - 1) * 100) : Propulsion.PROC_TICKS[tier] / 20.0));
        }
    }

    // ================================================================== Contraption Network Linker
    /**
     * Sneak-click an Advanced Contraption Controller or Holographic Display to select it; then click machines (fuel
     * tanks, thrusters, engines, motors, burners...) to add / remove them as its numbered components.
     */
    public static class Linker extends Tip {
        public Linker() { super("gizmos.tip.linker"); this.setMaxStackSize(1); }

        @Override
        public EnumActionResult onItemUse(EntityPlayer p, World w, BlockPos pos, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            ItemStack st = p.getHeldItem(hand);
            TileEntity te = w.getTileEntity(pos);
            if (w.isRemote) return EnumActionResult.SUCCESS;
            NBTTagCompound tag = st.getTagCompound() == null ? new NBTTagCompound() : st.getTagCompound();
            if (p.isSneaking() && te instanceof Control.Linked) {
                tag.setLong("Target", pos.toLong());
                tag.setInteger("Dim", w.provider.getDimension());
                st.setTagCompound(tag);
                Base.say(p, "gizmos.msg.linker_selected", te.getBlockType().getLocalizedName(), ((Control.Linked) te).components().size());
                return EnumActionResult.SUCCESS;
            }
            if (!tag.hasKey("Target")) { Base.say(p, "gizmos.msg.linker_none"); return EnumActionResult.SUCCESS; }
            BlockPos tp = BlockPos.fromLong(tag.getLong("Target"));
            TileEntity target = w.getTileEntity(tp);
            if (!(target instanceof Control.Linked) || tag.getInteger("Dim") != w.provider.getDimension()) { Base.say(p, "gizmos.msg.linker_lost"); return EnumActionResult.SUCCESS; }
            if (te == null || pos.equals(tp)) { Base.say(p, "gizmos.msg.linker_not_machine"); return EnumActionResult.SUCCESS; }
            List<BlockPos> l = ((Control.Linked) target).components();
            if (l.remove(pos.subtract(tp))) Base.say(p, "gizmos.msg.linker_removed", te.getBlockType().getLocalizedName());
            else if (l.size() >= 32) Base.say(p, "gizmos.msg.linker_full");
            else { l.add(pos.subtract(tp)); Base.say(p, "gizmos.msg.linker_added", te.getBlockType().getLocalizedName(), l.size()); }
            ((Control.Linked) target).componentsChanged();
            return EnumActionResult.SUCCESS;
        }

        @Override
        public boolean hasEffect(ItemStack s) { return s.hasTagCompound() && s.getTagCompound().hasKey("Target"); }
    }

    // ================================================================== Configuration Clipboard
    public static class Clipboard extends Tip {
        public Clipboard() { super("gizmos.tip.clipboard"); this.setMaxStackSize(1); }

        @Override
        public EnumActionResult onItemUse(EntityPlayer p, World w, BlockPos pos, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            TileEntity te = w.getTileEntity(pos);
            if (!(te instanceof Cfg.Holder)) return EnumActionResult.PASS;
            if (w.isRemote) return EnumActionResult.SUCCESS;
            ItemStack st = p.getHeldItem(hand);
            String type = String.valueOf(te.getBlockType().getRegistryName());
            Cfg cfg = ((Cfg.Holder) te).cfg();
            if (p.isSneaking()) {
                NBTTagCompound t = new NBTTagCompound();
                t.setString("Type", type);
                t.setTag("Cfg", cfg.write());
                st.setTagCompound(t);
                Base.say(p, "gizmos.msg.clipboard_copied", te.getBlockType().getLocalizedName());
            } else {
                NBTTagCompound t = st.getTagCompound();
                if (t == null || !type.equals(t.getString("Type"))) { Base.say(p, "gizmos.msg.clipboard_wrong"); return EnumActionResult.SUCCESS; }
                NBTTagCompound c = t.getCompoundTag("Cfg");
                for (String k : c.getKeySet()) cfg.set(k, c.getTag(k) instanceof net.minecraft.nbt.NBTTagString ? c.getString(k) : Integer.toString(c.getInteger(k)));
                ((Cfg.Holder) te).cfgChanged();
                Base.say(p, "gizmos.msg.clipboard_pasted");
            }
            return EnumActionResult.SUCCESS;
        }

        @Override
        public ActionResult<ItemStack> onItemRightClick(World w, EntityPlayer p, EnumHand hand) {
            ItemStack st = p.getHeldItem(hand);
            if (p.isSneaking() && !w.isRemote) { st.setTagCompound(null); Base.say(p, "gizmos.msg.clipboard_cleared"); }
            return new ActionResult<>(EnumActionResult.SUCCESS, st);
        }

        @Override
        public boolean hasEffect(ItemStack s) { return s.hasTagCompound(); }
    }

    // ================================================================== Shipping Schedule
    public static class Schedule extends Tip {
        public Schedule() { super("gizmos.tip.schedule"); this.setMaxStackSize(1); }

        @Override
        public ActionResult<ItemStack> onItemRightClick(World w, EntityPlayer p, EnumHand hand) {
            if (w.isRemote) Gizmos.proxy.openSchedule(hand);
            return new ActionResult<>(EnumActionResult.SUCCESS, p.getHeldItem(hand));
        }
    }

    // ================================================================== remotes
    /** Portable (Advanced) Contraption Controller: sneak-click its controller to pair; then use it anywhere */
    public static class Remote extends Tip {
        public final boolean acc;

        public Remote(boolean acc) { super(acc ? "gizmos.tip.portable_acc" : "gizmos.tip.portable_controller"); this.acc = acc; this.setMaxStackSize(1); }

        @Override
        public EnumActionResult onItemUse(EntityPlayer p, World w, BlockPos pos, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            TileEntity te = w.getTileEntity(pos);
            boolean ok = this.acc ? te instanceof Control.AccTE : te instanceof Control.ControllerTE;
            if (!p.isSneaking() || !ok) return EnumActionResult.PASS;
            if (!w.isRemote) {
                NBTTagCompound t = new NBTTagCompound();
                t.setLong("Bound", pos.toLong());
                t.setInteger("Dim", w.provider.getDimension());
                p.getHeldItem(hand).setTagCompound(t);
                Base.say(p, "gizmos.msg.remote_bound");
            }
            return EnumActionResult.SUCCESS;
        }

        @Override
        public ActionResult<ItemStack> onItemRightClick(World w, EntityPlayer p, EnumHand hand) {
            ItemStack st = p.getHeldItem(hand);
            if (!st.hasTagCompound() || !st.getTagCompound().hasKey("Bound")) {
                if (!w.isRemote) Base.say(p, "gizmos.msg.remote_unbound");
                return new ActionResult<>(EnumActionResult.FAIL, st);
            }
            if (w.isRemote) {
                BlockPos b = BlockPos.fromLong(st.getTagCompound().getLong("Bound"));
                if (p.isSneaking()) Gizmos.proxy.openPad(java.util.Collections.singletonList(b), 0);
                else if (this.acc) Gizmos.proxy.openGraph(b);
                else Gizmos.proxy.toggleRemote(b);
            }
            return new ActionResult<>(EnumActionResult.SUCCESS, st);
        }

        @Override
        public boolean hasEffect(ItemStack s) { return s.hasTagCompound(); }
    }

    // ================================================================== Smart Goggles
    public static final ItemArmor.ArmorMaterial GOGGLE_MAT = EnumHelper.addArmorMaterial("GIZMO_GOGGLES", Gizmos.MODID + ":smart_goggles", 7, new int[]{1, 1, 1, 1}, 12,
            net.minecraft.init.SoundEvents.ITEM_ARMOR_EQUIP_IRON, 0);

    /** head slot: live thrust / fuel / angle read-outs of what you look at, the ship's flight data, force arrows */
    public static class Goggles extends ItemArmor {
        public Goggles() { super(GOGGLE_MAT, 0, EntityEquipmentSlot.HEAD); }

        @Override
        @SideOnly(Side.CLIENT)
        public void addInformation(ItemStack s, @Nullable World w, List<String> t, ITooltipFlag f) { t.add("§7" + net.minecraft.client.resources.I18n.format("gizmos.tip.goggles")); }

        public static boolean worn(EntityPlayer p) {
            Item h = p.getItemStackFromSlot(EntityEquipmentSlot.HEAD).getItem();
            return h == GOGGLES || h == Parity.PILOT_CAP;              // the Pilot Cap has the glasses built in
        }
    }

    // ================================================================== Physics Staff
    /**
     * Grab the ship under the crosshair (use), drag it where you look, scroll to change the reach, attack (left click)
     * to PIN it where it is (pins stay until you grab that ship again; sneak + use lets every pin of yours go). Runs on
     * a worn Copper Backtank's air (1 per second while holding / per pin every 5 s), free in creative.
     */
    public static class Staff extends Tip {
        static final Map<UUID, Hold> HOLDS = new ConcurrentHashMap<>();
        static final Map<UUID, List<Hold>> PINS = new ConcurrentHashMap<>();

        public Staff() { super("gizmos.tip.staff"); this.setMaxStackSize(1); }

        @Override
        public EnumActionResult onItemUse(EntityPlayer p, World w, BlockPos pos, EnumHand hand, EnumFacing side, float hx, float hy, float hz) { return EnumActionResult.PASS; }

        @Override
        public ActionResult<ItemStack> onItemRightClick(World w, EntityPlayer p, EnumHand hand) {
            if (!w.isRemote) {
                if (p.isSneaking()) { this.unpinAll(p); release(p); }
                else if (!release(p)) this.grab(p, w);
            }
            return new ActionResult<>(EnumActionResult.SUCCESS, p.getHeldItem(hand));
        }

        void grab(EntityPlayer p, World w) {
            if (!p.capabilities.isCreativeMode && Gizmos.Conf.staffNeedsAir && AirUtil.getAllWithAir(p).isEmpty()) { Base.say(p, "gizmos.msg.staff_no_air"); return; }
            Vec3d eye = p.getPositionEyes(1), look = p.getLookVec();
            PhysicsObject best = null;
            Vector3d bestLocal = null;
            double bestT = 48;
            Iterable<PhysicsObject> ships = org.valkyrienskies.mod.common.util.ValkyrienUtils.getPhysosLoadedInWorld(w);
            if (ships != null) for (PhysicsObject ship : ships) {
                ShipTransform tr = ship.getShipTransformationManager().getCurrentTickTransform();
                Vector3d o = new Vector3d(eye.x, eye.y, eye.z), d = new Vector3d(look.x, look.y, look.z);
                tr.transformPosition(o, TransformType.GLOBAL_TO_SUBSPACE);
                tr.transformDirection(d, TransformType.GLOBAL_TO_SUBSPACE);
                for (double t = 0; t < bestT; t += 0.1) {      // ponytail: 0.1-block march, fine for a hand tool
                    BlockPos b = new BlockPos(o.x + d.x * t, o.y + d.y * t, o.z + d.z * t);
                    if (!w.isAirBlock(b) && GizmoBridge.ship(w, b) == ship) {
                        bestT = t; best = ship; bestLocal = new Vector3d(o.x + d.x * t, o.y + d.y * t, o.z + d.z * t);
                        break;
                    }
                }
            }
            if (best == null) { Base.say(p, "gizmos.msg.staff_no_ship"); return; }
            List<Hold> pins = PINS.get(p.getUniqueID());
            if (pins != null) for (Hold h : pins) if (h.ship == best) { h.release(); pins.remove(h); break; }
            Hold h = new Hold(best, bestLocal, Math.max(2, bestT));
            h.aim(p);
            HOLDS.put(p.getUniqueID(), h);
            Base.say(p, "gizmos.msg.staff_grab", Math.round(best.getInertiaData().getGameTickMass() / 100) / 10.0);
        }

        static boolean release(EntityPlayer p) {
            Hold h = HOLDS.remove(p.getUniqueID());
            if (h == null) return false;
            h.release();
            Base.say(p, "gizmos.msg.staff_release");
            return true;
        }

        /** left click while holding: pin the ship where it is */
        static void pin(EntityPlayer p) {
            Hold h = HOLDS.remove(p.getUniqueID());
            if (h == null) return;
            h.pinned = true;
            h.target = h.lastWorld;
            PINS.computeIfAbsent(p.getUniqueID(), k -> new java.util.concurrent.CopyOnWriteArrayList<>()).add(h);
            Base.say(p, "gizmos.msg.staff_pin");
        }

        void unpinAll(EntityPlayer p) {
            List<Hold> l = PINS.remove(p.getUniqueID());
            if (l != null) { for (Hold h : l) h.release(); Base.say(p, "gizmos.msg.staff_unpin", l.size()); }
        }

        static void scroll(EntityPlayer p, int dir) {
            Hold h = HOLDS.get(p.getUniqueID());
            if (h != null) h.dist = MathHelper.clamp(h.dist + dir, 2, 48);
        }

        @Override
        public void onUpdate(ItemStack stack, World w, Entity e, int slot, boolean selected) {
            if (w.isRemote || !(e instanceof EntityPlayer)) return;
            EntityPlayer p = (EntityPlayer) e;
            Hold h = HOLDS.get(p.getUniqueID());
            if (h != null) {
                if (!selected) { release(p); return; }
                h.aim(p);
                if (w.getTotalWorldTime() % 20 == 0 && !this.air(p, 1)) release(p);
            }
            List<Hold> pins = PINS.get(p.getUniqueID());
            if (pins != null && w.getTotalWorldTime() % 100 == 0 && !pins.isEmpty() && !this.air(p, pins.size())) this.unpinAll(p);
        }

        boolean air(EntityPlayer p, int amount) {
            if (p.capabilities.isCreativeMode || !Gizmos.Conf.staffNeedsAir) return true;
            List<ItemStack> tanks = AirUtil.getAllWithAir(p);
            if (tanks.isEmpty()) return false;
            AirUtil.consumeAir(p, tanks.get(0), amount);
            return true;
        }
    }

    /** the staff's spring: pulls the grabbed point toward where you look (or holds it where it was pinned) */
    static final class Hold implements AeroForces.Source {
        final PhysicsObject ship;
        final Vector3d local;
        volatile double dist;
        volatile Vector3d target;
        volatile Vector3d lastWorld = new Vector3d();
        volatile boolean pinned;

        Hold(PhysicsObject ship, Vector3d local, double dist) {
            this.ship = ship;
            this.local = local;
            this.dist = dist;
            AeroForces.EXTRA.computeIfAbsent(ship.getUuid(), k -> new java.util.concurrent.CopyOnWriteArrayList<>()).add(this);
        }

        void aim(EntityPlayer p) {
            Vec3d e = p.getPositionEyes(1), l = p.getLookVec();
            this.target = new Vector3d(e.x + l.x * this.dist, e.y + l.y * this.dist, e.z + l.z * this.dist);
        }

        void release() {
            List<AeroForces.Source> l = AeroForces.EXTRA.get(this.ship.getUuid());
            if (l != null) l.remove(this);
        }

        @Override
        public void physics(AeroForces.Phys p) {
            Vector3d t = this.target;
            Vector3d now = p.worldPos(this.local);
            this.lastWorld = now;
            if (t == null) return;
            Vector3d off = new Vector3d(t).sub(now);
            Vector3d acc = off.mul(this.pinned ? 14 : 8).sub(p.velocityAt(this.local).mul(this.pinned ? 7 : 5));
            if (acc.length() > 50) acc.normalize(50);
            acc.y += 9.81;
            p.push(this.local, acc.mul(p.mass()));
            p.level(this.pinned ? 1.0 : 0.4);
        }
    }

    // ================================================================== Seat (sitting at a controller / joystick on the ground)
    public static class Seat extends Entity {
        BlockPos block = BlockPos.ORIGIN;

        public Seat(World w) { super(w); this.setSize(0.1f, 0.1f); this.noClip = true; }

        static void sit(EntityPlayer p, BlockPos pos, EnumFacing facing) {
            Seat s = new Seat(p.world);
            s.block = pos;
            s.setPosition(pos.getX() + 0.5 - facing.getFrontOffsetX() * 0.9, pos.getY(), pos.getZ() + 0.5 - facing.getFrontOffsetZ() * 0.9);
            p.world.spawnEntity(s);
            p.startRiding(s);
        }

        @Override
        public void onUpdate() {
            super.onUpdate();
            if (this.world.isRemote) return;
            if (this.getPassengers().isEmpty() || !(this.world.getTileEntity(this.block) instanceof Control.ControllerTE)) this.setDead();
        }

        @Override
        public double getMountedYOffset() { return 0.1; }

        @Override
        protected void entityInit() { }

        @Override
        protected void readEntityFromNBT(NBTTagCompound c) { this.block = BlockPos.fromLong(c.getLong("Block")); }

        @Override
        protected void writeEntityToNBT(NBTTagCompound c) { c.setLong("Block", this.block.toLong()); }

        public BlockPos block() { return this.block; }
    }

    // ================================================================== Powered Zipline
    /** use it on a rope (a Create Legacy+ winch rope): you ride it; W / S drive, no key = slides down with the slope; sneak = off */
    public static class ZiplineItem extends Tip {
        public ZiplineItem() { super("gizmos.tip.zipline"); }

        @Override
        public ActionResult<ItemStack> onItemRightClick(World w, EntityPlayer p, EnumHand hand) {
            ItemStack st = p.getHeldItem(hand);
            if (w.isRemote) return new ActionResult<>(EnumActionResult.SUCCESS, st);
            Vec3d eye = p.getPositionEyes(1), look = p.getLookVec();
            double[] best = null;
            double bestD = 2.5, bestT = 0;
            for (double[] r : Parity.allRopes(w)) {
                Vec3d a = new Vec3d(r[0], r[1], r[2]), b = new Vec3d(r[3], r[4], r[5]);
                for (double s = 0; s <= 6; s += 0.25) {
                    Vec3d q = eye.add(look.scale(s));
                    double t = Zipline.project(a, b, q);
                    Vec3d on = a.add(b.subtract(a).scale(t));
                    double d = on.distanceTo(q);
                    if (d < bestD) { bestD = d; best = r; bestT = t; }
                }
            }
            if (best == null) { Base.say(p, "gizmos.msg.zipline_no_rope"); return new ActionResult<>(EnumActionResult.FAIL, st); }
            Zipline z = new Zipline(w);
            z.set(best, bestT);
            w.spawnEntity(z);
            p.startRiding(z);
            if (!p.capabilities.isCreativeMode) st.shrink(1);
            return new ActionResult<>(EnumActionResult.SUCCESS, st);
        }
    }

    public static class Zipline extends Entity implements IEntityAdditionalSpawnData {
        public Vec3d a = Vec3d.ZERO, b = new Vec3d(0, 0, 1);
        public double t, speed;

        public Zipline(World w) { super(w); this.setSize(0.6f, 0.6f); }

        void set(double[] r, double t) {
            this.a = new Vec3d(r[0], r[1], r[2]);
            this.b = new Vec3d(r[3], r[4], r[5]);
            this.t = t;
            this.place();
        }

        static double project(Vec3d a, Vec3d b, Vec3d q) {
            Vec3d ab = b.subtract(a);
            double l2 = ab.lengthSquared();
            return l2 < 1e-9 ? 0 : MathHelper.clamp(q.subtract(a).dotProduct(ab) / l2, 0, 1);
        }

        void place() {
            Vec3d p = this.a.add(this.b.subtract(this.a).scale(this.t));
            this.setPosition(p.x, p.y - 0.3, p.z);
        }

        @Override
        public void onUpdate() {
            this.prevPosX = this.posX; this.prevPosY = this.posY; this.prevPosZ = this.posZ;
            super.onUpdate();
            Entity rider = this.getPassengers().isEmpty() ? null : this.getPassengers().get(0);
            if (!this.world.isRemote && rider == null && this.ticksExisted > 5) {
                this.entityDropItem(new ItemStack(ZIPLINE), 0);
                this.setDead();
                return;
            }
            double len = Math.max(0.1, this.a.distanceTo(this.b));
            Vec3d dir = this.b.subtract(this.a).normalize();
            double drive = 0;
            if (rider instanceof EntityLivingBase) {
                EntityLivingBase l = (EntityLivingBase) rider;
                Vec3d look = l.getLookVec();
                double sign = look.x * dir.x + look.z * dir.z >= 0 ? 1 : -1;
                drive = l.moveForward * sign;
            }
            // gravity along the rope + motor + friction (m/s, per tick 0.05 s)
            this.speed += (-9.81 * dir.y * 0.4 + drive * Gizmos.Conf.ziplineAccel) * 0.05;
            this.speed *= 0.97;
            this.speed = MathHelper.clamp(this.speed, -Gizmos.Conf.ziplineMaxSpeed, Gizmos.Conf.ziplineMaxSpeed);
            this.t += this.speed * 0.05 / len;
            if (this.t <= 0 || this.t >= 1) { this.t = MathHelper.clamp(this.t, 0, 1); this.speed = 0; }
            this.place();
            if (this.world.isRemote) return;
            if (this.ticksExisted % 40 == 0) {          // the rope still there? (a broken winch / connector drops you)
                boolean found = false;
                for (double[] r : GizmoBridge.ropes(this.world))
                    if (new Vec3d(r[0], r[1], r[2]).distanceTo(this.a) < 1.5 && new Vec3d(r[3], r[4], r[5]).distanceTo(this.b) < 1.5) {
                        this.a = new Vec3d(r[0], r[1], r[2]); this.b = new Vec3d(r[3], r[4], r[5]); found = true; break;
                    }
                if (!found) { this.removePassengers(); this.entityDropItem(new ItemStack(ZIPLINE), 0); this.setDead(); }
            }
        }

        @Override
        public double getMountedYOffset() { return -2.3; }

        @Override
        public boolean shouldRiderSit() { return false; }

        @Override
        public boolean canBeCollidedWith() { return !this.isDead; }

        @Override
        protected void entityInit() { }

        @Override
        protected void readEntityFromNBT(NBTTagCompound c) {
            this.a = new Vec3d(c.getDouble("Ax"), c.getDouble("Ay"), c.getDouble("Az"));
            this.b = new Vec3d(c.getDouble("Bx"), c.getDouble("By"), c.getDouble("Bz"));
            this.t = c.getDouble("T");
        }

        @Override
        protected void writeEntityToNBT(NBTTagCompound c) {
            c.setDouble("Ax", this.a.x); c.setDouble("Ay", this.a.y); c.setDouble("Az", this.a.z);
            c.setDouble("Bx", this.b.x); c.setDouble("By", this.b.y); c.setDouble("Bz", this.b.z);
            c.setDouble("T", this.t);
        }

        @Override
        public void writeSpawnData(ByteBuf buf) {
            for (double d : new double[]{this.a.x, this.a.y, this.a.z, this.b.x, this.b.y, this.b.z, this.t}) buf.writeDouble(d);
        }

        @Override
        public void readSpawnData(ByteBuf buf) {
            this.a = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            this.b = new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble());
            this.t = buf.readDouble();
        }
    }

    // ================================================================== Entity Launcher (grappling hook)
    /**
     * Hold use to charge, let go to fire a hook (sneak + use in the air switches to instant shots). A hooked creature is
     * reeled to you; hooked to a block, hold use to pull yourself to it. Use again (not holding) to cut the line.
     */
    public static class Launcher extends Tip {
        static final Map<UUID, Hook> HOOKS = new ConcurrentHashMap<>();

        public Launcher() { super("gizmos.tip.launcher"); this.setMaxStackSize(1); this.setMaxDamage(512); }

        static boolean instant(ItemStack s) { return s.hasTagCompound() && s.getTagCompound().getBoolean("Instant"); }

        @Override
        public ActionResult<ItemStack> onItemRightClick(World w, EntityPlayer p, EnumHand hand) {
            ItemStack st = p.getHeldItem(hand);
            Hook h = HOOKS.get(p.getUniqueID());
            if (h != null && !h.isDead && h.anchored) { p.setActiveHand(hand); return new ActionResult<>(EnumActionResult.SUCCESS, st); }
            if (h != null && !h.isDead) { if (!w.isRemote) { h.setDead(); HOOKS.remove(p.getUniqueID()); } return new ActionResult<>(EnumActionResult.SUCCESS, st); }
            if (p.isSneaking()) {
                if (!w.isRemote) {
                    if (!st.hasTagCompound()) st.setTagCompound(new NBTTagCompound());
                    st.getTagCompound().setBoolean("Instant", !instant(st));
                    Base.say(p, instant(st) ? "gizmos.msg.launcher_instant" : "gizmos.msg.launcher_charge");
                }
                return new ActionResult<>(EnumActionResult.SUCCESS, st);
            }
            if (instant(st)) { this.fire(w, p, st, 1); return new ActionResult<>(EnumActionResult.SUCCESS, st); }
            p.setActiveHand(hand);
            return new ActionResult<>(EnumActionResult.SUCCESS, st);
        }

        @Override
        public void onPlayerStoppedUsing(ItemStack st, World w, EntityLivingBase e, int left) {
            if (!(e instanceof EntityPlayer)) return;
            Hook h = HOOKS.get(e.getUniqueID());
            if (h != null && !h.isDead) return;           // was reeling in
            float power = Math.min(1, (this.getMaxItemUseDuration(st) - left) / 20F);
            if (power > 0.1f) this.fire(w, (EntityPlayer) e, st, power);
        }

        @Override
        public void onUsingTick(ItemStack st, EntityLivingBase e, int count) {
            Hook h = HOOKS.get(e.getUniqueID());
            if (h == null || h.isDead || !h.anchored) return;
            Vec3d to = new Vec3d(h.posX - e.posX, h.posY - e.posY - 1, h.posZ - e.posZ);
            double d = to.lengthVector();
            if (d < 1.5) { e.motionX *= 0.5; e.motionY = Math.max(e.motionY, 0); e.motionZ *= 0.5; return; }
            Vec3d v = to.normalize().scale(Math.min(1.2, 0.25 + d * 0.06));
            e.motionX = e.motionX * 0.6 + v.x * 0.6;
            e.motionY = e.motionY * 0.6 + v.y * 0.6 + 0.04;
            e.motionZ = e.motionZ * 0.6 + v.z * 0.6;
            e.fallDistance = 0;
            e.velocityChanged = true;
        }

        void fire(World w, EntityPlayer p, ItemStack st, float power) {
            w.playSound(null, p.posX, p.posY, p.posZ, net.minecraft.init.SoundEvents.ENTITY_BOBBER_THROW, SoundCategory.PLAYERS, 0.8F, 0.6F + power * 0.4F);
            if (w.isRemote) return;
            Hook h = new Hook(w, p);
            h.shoot(p, p.rotationPitch, p.rotationYaw, 0, 1.2F + power * 2.3F, 0.5F);
            w.spawnEntity(h);
            HOOKS.put(p.getUniqueID(), h);
            st.damageItem(1, p);
        }

        @Override
        public int getMaxItemUseDuration(ItemStack s) { return 72000; }

        @Override
        public EnumAction getItemUseAction(ItemStack s) { return EnumAction.BOW; }
    }

    public static class Hook extends EntityThrowable {
        public boolean anchored;
        @Nullable
        Entity caught;
        public int caughtId = -1;

        public Hook(World w) { super(w); }

        Hook(World w, EntityLivingBase thrower) { super(w, thrower); }

        @Override
        protected float getGravityVelocity() { return this.anchored || this.caught != null ? 0 : 0.02F; }

        @Override
        protected void onImpact(RayTraceResult r) {
            if (this.world.isRemote || this.anchored || this.caught != null) return;
            if (r.typeOfHit == RayTraceResult.Type.ENTITY && r.entityHit != this.getThrower() && r.entityHit != null) {
                this.caught = r.entityHit;
                this.caughtId = r.entityHit.getEntityId();
                this.world.setEntityState(this, (byte) 5);
            } else if (r.typeOfHit == RayTraceResult.Type.BLOCK) {
                this.anchored = true;
                this.motionX = this.motionY = this.motionZ = 0;
                this.setPosition(r.hitVec.x, r.hitVec.y, r.hitVec.z);
                this.world.setEntityState(this, (byte) 6);
                this.world.playSound(null, this.posX, this.posY, this.posZ, net.minecraft.init.SoundEvents.ENTITY_LEASHKNOT_PLACE, SoundCategory.PLAYERS, 1F, 0.8F);
            }
        }

        @Override
        public void handleStatusUpdate(byte id) {
            if (id == 6) this.anchored = true;
            else super.handleStatusUpdate(id);
        }

        @Override
        public void onUpdate() {
            if (this.anchored) {
                this.motionX = this.motionY = this.motionZ = 0;
                this.prevPosX = this.posX; this.prevPosY = this.posY; this.prevPosZ = this.posZ;
                this.ticksExisted++;
            } else super.onUpdate();
            EntityLivingBase owner = this.getThrower();
            if (this.world.isRemote) return;
            if (owner == null || owner.isDead || this.getDistance(owner) > 64 || this.ticksExisted > 600) { this.setDead(); return; }
            if (this.caught != null) {
                if (this.caught.isDead) { this.setDead(); return; }
                Vec3d to = new Vec3d(owner.posX - this.caught.posX, owner.posY + 0.5 - this.caught.posY, owner.posZ - this.caught.posZ);
                double d = to.lengthVector();
                if (d < 2) { this.setDead(); return; }
                Vec3d v = to.normalize().scale(Math.min(1.0, 0.3 + d * 0.05));
                this.caught.motionX = v.x; this.caught.motionY = v.y + 0.08; this.caught.motionZ = v.z;
                this.caught.velocityChanged = true;
                this.setPosition(this.caught.posX, this.caught.posY + this.caught.height * 0.6, this.caught.posZ);
            }
        }

        @Override
        public void setDead() {
            super.setDead();
            EntityLivingBase o = this.getThrower();
            if (o != null && Launcher.HOOKS.get(o.getUniqueID()) == this) Launcher.HOOKS.remove(o.getUniqueID());
        }

        @Override
        public boolean isInRangeToRenderDist(double d) { return d < 96 * 96; }

        @Nullable
        @Override
        public EntityLivingBase getThrower() { return super.getThrower(); }

        public AxisAlignedBB box() { return this.getEntityBoundingBox(); }
    }
}
