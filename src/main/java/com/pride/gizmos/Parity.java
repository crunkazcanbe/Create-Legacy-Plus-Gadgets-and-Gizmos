package com.pride.gizmos;

import com.pride.gizmos.Base.GBlock;
import com.pride.gizmos.Base.GTE;
import com.pride.gizmos.Base.Line;
import net.minecraft.block.Block;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.IProperty;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.init.SoundEvents;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.item.Item;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemMap;
import net.minecraft.item.ItemRecord;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.MapData;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;
import net.minecraftforge.items.ItemHandlerHelper;
import nl.melonstudios.create.util.ShipSpace;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * 12-09 parity pass: the rest of G&G 2.1.3's creative tab, as our own code + art (G&G is ARR - behaviour only):
 * tiered upgrades (in Propulsion), oxidized fuels, Pilot Cap, Thruster Dye Applicator, Small / Celebration / Creative RCS
 * thrusters, ACC Display shapes, Compute Module + CPU / RAM / SSD + minidisks, Camera, World Hologram Projector,
 * Advanced Navigation Table, Copycat Double Button, Large Ratchet Cogwheel, vertical gearbox / transmission, Rope Knot,
 * Worker Pod + Custom Mannequin, Scissor Arms, Incomplete Computation Mechanism, 6 music discs (own chiptunes).
 */
public final class Parity {
    private Parity() { }

    public static Item OX_FUEL, SCORCHING, CREATIVE_OX, PILOT_CAP, DYE_APPLICATOR, SCISSOR_ARMS, INCOMPLETE_MECH,
            VERTICAL_GEARBOX, VERTICAL_TRANSMISSION, CUSTOM_MANNEQUIN;
    public static final Item[] CPU = new Item[3], RAM = new Item[3], SSD = new Item[3], DISKS = new Item[16];
    public static final String[] DISCS = {"2232", "alveoli_alveolar", "dregs_daggers", "kinetic_currency", "twisted_alive", "unplug_the_earth"};
    public static final List<SoundEvent> SOUNDS = new ArrayList<>();

    static void items() {
        OX_FUEL = Gizmos.item(new OxFuel(), "oxidized_solid_fuel");
        SCORCHING = Gizmos.item(new Scorching(), "scorching_oxidized_solid_fuel");
        CREATIVE_OX = Gizmos.item(new GItems.Tip("gizmos.tip.creative_ox").setMaxStackSize(1), "oxidized_creative_blaze_cake");
        PILOT_CAP = Gizmos.item(new PilotCap(), "pilot_cap");
        DYE_APPLICATOR = Gizmos.item(new DyeApplicator(), "thruster_dye");
        SCISSOR_ARMS = Gizmos.item(new GItems.Tip(null), "scissor_arms");
        INCOMPLETE_MECH = Gizmos.item(new GItems.Tip(null).setMaxStackSize(1), "incomplete_computation_mechanism");
        VERTICAL_GEARBOX = Gizmos.item(new Vertical(() -> GBlocks.SMART_GEARBOX, false), "vertical_bidirectional_gearbox");
        VERTICAL_TRANSMISSION = Gizmos.item(new Vertical(() -> GBlocks.VARIABLE_TRANSMISSION, true), "vertical_variable_transmission");
        CUSTOM_MANNEQUIN = Gizmos.item(new CustomMannequinItem(), "custom_mannequin");
        for (int t = 0; t < 3; t++) {
            CPU[t] = Gizmos.item(new Hardware(0, t), "cpu_tier_" + (t + 1));
            RAM[t] = Gizmos.item(new Hardware(1, t), "ram_tier_" + (t + 1));
            SSD[t] = Gizmos.item(new Hardware(2, t), "ssd_tier_" + (t + 1));
        }
        for (EnumDyeColor c : EnumDyeColor.values()) DISKS[c.getMetadata()] = Gizmos.item(new Minidisk(c), "minidisk_" + (c == EnumDyeColor.SILVER ? "light_gray" : c.getName()));
        for (String d : DISCS) {
            SoundEvent e = new SoundEvent(new ResourceLocation(Gizmos.MODID, "music_disc." + d)).setRegistryName(Gizmos.MODID, "music_disc." + d);
            SOUNDS.add(e);
            Gizmos.item(new Disc(d, e), "music_disc_" + d);
        }
    }

    // ================================================================== fuels
    /** two coal's burn; while it burns the thruster counts as oxidized (+25 % thrust, half fuel) without a Fuel Oxidizer */
    public static class OxFuel extends GItems.Tip {
        OxFuel() { super("gizmos.tip.ox_fuel"); }

        @Override
        public int getItemBurnTime(ItemStack s) { return 3200; }
    }

    public static ItemStack scorching(World w) {
        ItemStack s = new ItemStack(SCORCHING);
        s.setTagInfo("Made", new net.minecraft.nbt.NBTTagLong(w.getTotalWorldTime()));
        return s;
    }

    /** straight out of the Fuel Oxidizer: burns whoever carries it; cools in 30 s, or at once in water */
    public static class Scorching extends GItems.Tip {
        static final int COOL = 600;

        Scorching() { super("gizmos.tip.scorching"); }

        static boolean cooled(ItemStack s, World w) {
            NBTTagCompound t = s.getTagCompound();
            return t == null || w.getTotalWorldTime() - t.getLong("Made") >= COOL || w.getTotalWorldTime() < t.getLong("Made");
        }

        static ItemStack cool(ItemStack s) { return new ItemStack(OX_FUEL, s.getCount()); }

        @Override
        public void onUpdate(ItemStack s, World w, Entity e, int slot, boolean sel) {
            if (w.isRemote || !(e instanceof EntityPlayer)) return;
            EntityPlayer p = (EntityPlayer) e;
            if (cooled(s, w)) { p.inventory.setInventorySlotContents(slot, cool(s)); return; }
            if (w.getTotalWorldTime() % 20 == 0 && !p.capabilities.isCreativeMode && !p.isImmuneToFire()) p.attackEntityFrom(DamageSource.ON_FIRE, 1);
        }

        @Override
        public boolean onEntityItemUpdate(EntityItem item) {
            World w = item.world;
            if (w.isRemote) {
                if (w.rand.nextInt(4) == 0) w.spawnParticle(EnumParticleTypes.SMOKE_NORMAL, item.posX, item.posY + 0.2, item.posZ, 0, 0.03, 0);
                return false;
            }
            if (item.isInWater() || cooled(item.getItem(), w)) {
                if (item.isInWater()) w.playSound(null, item.posX, item.posY, item.posZ, SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, 0.5F, 1.6F);
                item.setItem(cool(item.getItem()));
            }
            return false;
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void addInformation(ItemStack s, @Nullable World w, List<String> t, ITooltipFlag f) {
            super.addInformation(s, w, t, f);
            if (w != null && s.hasTagCompound()) t.add("§c" + net.minecraft.client.resources.I18n.format("gizmos.tip.scorching_left",
                    Math.max(0, (Scorching.COOL - (w.getTotalWorldTime() - s.getTagCompound().getLong("Made"))) / 20)));
        }
    }

    // ================================================================== Pilot Cap (leather-grade helmet with the glasses built in)
    public static class PilotCap extends ItemArmor {
        PilotCap() { super(ArmorMaterial.LEATHER, 0, EntityEquipmentSlot.HEAD); }

        @Override
        public String getArmorTexture(ItemStack s, Entity e, EntityEquipmentSlot slot, String type) { return Gizmos.MODID + ":textures/models/armor/pilot_cap_layer_1.png"; }

        @Override
        public boolean hasColor(ItemStack s) { return false; }

        @Override
        public boolean hasOverlay(ItemStack s) { return false; }

        @Override
        public int getColor(ItemStack s) { return 0xFFFFFF; }

        @Override
        @SideOnly(Side.CLIENT)
        public void addInformation(ItemStack s, @Nullable World w, List<String> t, ITooltipFlag f) {
            for (String l : net.minecraft.client.resources.I18n.format("gizmos.tip.pilot_cap").split("\\\\n")) t.add("§7" + l);
        }
    }

    // ================================================================== Thruster Dye Applicator
    public static int applicatorColor(ItemStack s) { return EnumDyeColor.byMetadata(colorIndex(s)).getColorValue(); }

    static int colorIndex(ItemStack s) { return s.hasTagCompound() ? s.getTagCompound().getInteger("Color") & 15 : EnumDyeColor.RED.getMetadata(); }

    public static class DyeApplicator extends GItems.Tip {
        DyeApplicator() { super("gizmos.tip.dye_applicator"); this.setMaxStackSize(1); }

        @Override
        public ActionResult<ItemStack> onItemRightClick(World w, EntityPlayer p, EnumHand hand) {
            ItemStack s = p.getHeldItem(hand);
            if (!p.isSneaking()) return new ActionResult<>(EnumActionResult.PASS, s);
            if (!w.isRemote) {
                int c = (colorIndex(s) + 1) & 15;
                s.setTagInfo("Color", new net.minecraft.nbt.NBTTagInt(c));
                Base.say(p, "gizmos.msg.dye_color", new net.minecraft.util.text.TextComponentTranslation("color." + EnumDyeColor.byMetadata(c).getUnlocalizedName()));
            }
            return new ActionResult<>(EnumActionResult.SUCCESS, s);
        }

        @Override
        public String getItemStackDisplayName(ItemStack s) {
            return super.getItemStackDisplayName(s) + " (" + net.minecraft.util.text.translation.I18n.translateToLocal("color." + EnumDyeColor.byMetadata(colorIndex(s)).getUnlocalizedName()) + ")";
        }
    }

    // ================================================================== Vertical Smart Gearbox / Vertical Variable Transmission
    /** places the block turned so its shafts run up-down (the gearbox: plus the axis you look along) */
    public static class Vertical extends GItems.Tip {
        final java.util.function.Supplier<Block> block;
        final boolean shaftY;

        Vertical(java.util.function.Supplier<Block> b, boolean shaftY) { super(shaftY ? "gizmos.tip.vertical_transmission" : "gizmos.tip.vertical_gearbox"); this.block = b; this.shaftY = shaftY; }

        @Override
        @SuppressWarnings({"unchecked", "rawtypes"})
        public EnumActionResult onItemUse(EntityPlayer p, World w, BlockPos pos, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            Block b = this.block.get();
            BlockPos at = w.getBlockState(pos).getBlock().isReplaceable(w, pos) ? pos : pos.offset(side);
            ItemStack st = p.getHeldItem(hand);
            if (!p.canPlayerEdit(at, side, st) || !w.mayPlace(b, at, false, side, p)) return EnumActionResult.FAIL;
            IBlockState s = b.getDefaultState();
            for (IProperty prop : s.getPropertyKeys())
                if (prop.getName().equals("axis")) {
                    EnumFacing.Axis a = this.shaftY ? EnumFacing.Axis.Y : p.getHorizontalFacing().rotateY().getAxis();
                    if (prop.getAllowedValues().contains(a)) s = s.withProperty(prop, (Comparable) a);
                }
            if (!w.isRemote) {
                w.setBlockState(at, s, 3);
                b.onBlockPlacedBy(w, at, s, p, st);
                SoundType snd = b.getSoundType(s, w, at, p);
                w.playSound(null, at, snd.getPlaceSound(), SoundCategory.BLOCKS, (snd.getVolume() + 1) / 2F, snd.getPitch() * 0.8F);
                if (!p.capabilities.isCreativeMode) st.shrink(1);
            }
            return EnumActionResult.SUCCESS;
        }
    }

    // ================================================================== music discs (own chiptunes, see tools/gen_music.py)
    public static class Disc extends ItemRecord {
        Disc(String name, SoundEvent e) { super("gizmos." + name, e); }
    }

    // ================================================================== compute hardware
    /** kind 0 CPU, 1 RAM, 2 SSD; tier 0..2 */
    public static class Hardware extends GItems.Tip {
        public final int kind, tier;
        static final int[] CPU_NODES = {32, 64, 256}, RAM_MEM = {8, 16, 32}, SSD_SLOTS = {2, 4, 8};

        Hardware(int kind, int tier) { super("gizmos.tip.hw" + kind); this.kind = kind; this.tier = tier; }

        public int value() { return this.kind == 0 ? CPU_NODES[this.tier] : this.kind == 1 ? RAM_MEM[this.tier] : SSD_SLOTS[this.tier]; }

        @Override
        @SideOnly(Side.CLIENT)
        public void addInformation(ItemStack s, @Nullable World w, List<String> t, ITooltipFlag f) {
            super.addInformation(s, w, t, f);
            t.add("§b" + net.minecraft.client.resources.I18n.format("gizmos.tip.hw" + this.kind + "_value", this.value()));
        }
    }

    /** a program (ACC node graph) on a disk: use on an ACC = load it (sneak = save the ACC's program onto the disk) */
    public static class Minidisk extends GItems.Tip {
        final EnumDyeColor color;

        Minidisk(EnumDyeColor c) { super("gizmos.tip.minidisk"); this.color = c; this.setMaxStackSize(1); }

        public int colorValue() { return this.color.getColorValue(); }

        @Nullable
        static NBTTagCompound program(ItemStack s) { return s.hasTagCompound() && s.getTagCompound().hasKey("Program") ? s.getTagCompound().getCompoundTag("Program") : null; }

        @Override
        public EnumActionResult onItemUse(EntityPlayer p, World w, BlockPos pos, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            TileEntity te = w.getTileEntity(pos);
            if (!(te instanceof Control.AccTE)) return EnumActionResult.PASS;
            if (w.isRemote) return EnumActionResult.SUCCESS;
            Control.AccTE acc = (Control.AccTE) te;
            ItemStack s = p.getHeldItem(hand);
            if (p.isSneaking()) {
                s.setTagInfo("Program", acc.graph.write());
                s.setTagInfo("Nodes", new net.minecraft.nbt.NBTTagInt(acc.graph.nodes.size()));
                Base.say(p, "gizmos.msg.disk_saved", acc.graph.nodes.size());
            } else {
                NBTTagCompound prog = program(s);
                if (prog == null) { Base.say(p, "gizmos.msg.disk_empty"); return EnumActionResult.SUCCESS; }
                backup(acc);
                acc.graph = Graph.read(prog);
                acc.sync();
                Base.say(p, "gizmos.msg.disk_loaded", acc.graph.nodes.size());
            }
            return EnumActionResult.SUCCESS;
        }

        @Override
        public ActionResult<ItemStack> onItemRightClick(World w, EntityPlayer p, EnumHand hand) {
            ItemStack s = p.getHeldItem(hand);
            if (!p.isSneaking() || program(s) == null) return new ActionResult<>(EnumActionResult.PASS, s);
            if (!w.isRemote) { s.setTagCompound(null); Base.say(p, "gizmos.msg.disk_wiped"); }
            return new ActionResult<>(EnumActionResult.SUCCESS, s);
        }

        @Override
        public boolean hasEffect(ItemStack s) { return program(s) != null; }

        @Override
        @SideOnly(Side.CLIENT)
        public void addInformation(ItemStack s, @Nullable World w, List<String> t, ITooltipFlag f) {
            super.addInformation(s, w, t, f);
            t.add(program(s) == null ? "§8" + net.minecraft.client.resources.I18n.format("gizmos.tip.disk_blank")
                    : "§b" + net.minecraft.client.resources.I18n.format("gizmos.tip.disk_nodes", s.getTagCompound().getInteger("Nodes")));
        }
    }

    // ================================================================== compute cluster (modules under an ACC)
    static final Set<String> STATEFUL = new HashSet<>(java.util.Arrays.asList("PID", "SMOOTH", "RISING", "FALLING", "ON_CHANGE", "TIMER", "DELAY", "LATCH", "COUNTER"));
    public static final int BASE_NODES = 64, BASE_MEM = 16;

    /** the modules joined to the ACC at acc (stack below it, or below its Ship Control Module), max 16 */
    static List<ComputeTE> cluster(World w, BlockPos acc) {
        BlockPos start = acc.down();
        if (w.getBlockState(start).getBlock() == GBlocks.SHIP_CONTROL_MODULE) start = start.down();
        List<ComputeTE> out = new ArrayList<>();
        if (!(w.getTileEntity(start) instanceof ComputeTE)) return out;
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        todo.add(start);
        seen.add(start);
        while (!todo.isEmpty() && out.size() < 16) {
            BlockPos p = todo.poll();
            TileEntity te = w.getTileEntity(p);
            if (!(te instanceof ComputeTE)) continue;
            out.add((ComputeTE) te);
            for (EnumFacing f : EnumFacing.VALUES) if (f != EnumFacing.UP || !p.equals(start)) { BlockPos q = p.offset(f); if (seen.add(q)) todo.add(q); }
        }
        return out;
    }

    /** the ACC a module serves (null = none) */
    @Nullable
    static Control.AccTE accOf(World w, BlockPos module) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        todo.add(module);
        seen.add(module);
        while (!todo.isEmpty() && seen.size() < 64) {
            BlockPos p = todo.poll();
            if (!(w.getTileEntity(p) instanceof ComputeTE)) continue;
            BlockPos up = p.up();
            if (w.getBlockState(up).getBlock() == GBlocks.SHIP_CONTROL_MODULE) up = up.up();
            if (w.getTileEntity(up) instanceof Control.AccTE) return (Control.AccTE) w.getTileEntity(up);
            for (EnumFacing f : EnumFacing.VALUES) { BlockPos q = p.offset(f); if (seen.add(q)) todo.add(q); }
        }
        return null;
    }

    /** CPU budget (nodes per tick), memory budget (stateful nodes), backup slots */
    public static int[] budget(World w, BlockPos acc) {
        int cpu = BASE_NODES, mem = BASE_MEM, ssd = 0;
        for (ComputeTE m : cluster(w, acc)) {
            if (m.cpu.getItem() instanceof Hardware) cpu += ((Hardware) m.cpu.getItem()).value();
            if (m.ram.getItem() instanceof Hardware) mem += ((Hardware) m.ram.getItem()).value();
            for (ItemStack s : m.ssd) if (s.getItem() instanceof Hardware) ssd += ((Hardware) s.getItem()).value();
        }
        return new int[]{cpu, mem, ssd};
    }

    static int stateful(Graph g) {
        int n = 0;
        for (Graph.Node x : g.nodes) if (STATEFUL.contains(x.type.name())) n++;
        return n;
    }

    /**
     * Called by the ACC each tick before it runs its program: a program bigger than the CPU budget runs every k-th tick
     * (k = nodes / budget, rounded up) with k x the time step; more stateful nodes than memory = the program halts.
     * Returns the time step to run with, or 0 to skip this tick.
     */
    public static double schedule(Control.AccTE acc, long t) {
        int[] b = budget(acc.getWorld(), acc.getPos());
        int nodes = acc.graph.nodes.size(), mem = stateful(acc.graph);
        acc.load = nodes / (float) b[0];
        if (mem > b[1]) { acc.status = "out of memory: " + mem + " memory nodes > " + b[1] + " (add RAM)"; return 0; }
        int k = Math.max(1, (int) Math.ceil(nodes / (double) b[0]));
        if (k > 1 && t % 20 == 0) acc.status = "CPU " + Math.round(acc.load * 100) + "%: runs every " + k + " ticks (add a CPU)";
        return t % k == 0 ? 0.05 * k : 0;
    }

    /** keeps the ACC's current program on the cluster's SSDs before it is replaced (newest last) */
    public static void backup(Control.AccTE acc) {
        if (acc.graph.nodes.isEmpty()) return;
        int slots = budget(acc.getWorld(), acc.getPos())[2];
        if (slots <= 0) return;
        List<ComputeTE> c = cluster(acc.getWorld(), acc.getPos());
        ComputeTE store = c.get(0);
        store.backups.appendTag(acc.graph.write());
        while (store.backups.tagCount() > slots) store.backups.removeTag(0);
        store.sync();
    }

    public static class ComputeTE extends GTE {
        ItemStack cpu = ItemStack.EMPTY, ram = ItemStack.EMPTY, disk = ItemStack.EMPTY;
        final ItemStack[] ssd = {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY};
        NBTTagList backups = new NBTTagList();
        /** the ACC's own program while a boot disk is in */
        NBTTagCompound bootBackup;
        /** synced for the screen / goggles */
        public float temp = 30;

        @Override
        protected void serverTick() {
            if (this.world.getTotalWorldTime() % 20 != 0) return;
            Control.AccTE acc = accOf(this.world, this.pos);
            float target = acc == null ? 22 : 30 + 55 * Math.min(1.6f, acc.load);
            float now = this.temp + (target - this.temp) * 0.25f;
            if (Math.abs(now - this.temp) > 0.5f) { this.temp = now; this.sync(); }
        }

        @Override
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) {
            if (this.world.isRemote) return 1;
            Item i = held.getItem();
            if (i instanceof Hardware) {
                Hardware h = (Hardware) i;
                ItemStack one = held.copy();
                one.setCount(1);
                if (h.kind == 0 && this.cpu.isEmpty()) this.cpu = one;
                else if (h.kind == 1 && this.ram.isEmpty()) this.ram = one;
                else if (h.kind == 2 && slotFree(this.ssd) >= 0) this.ssd[slotFree(this.ssd)] = one;
                else { Base.say(p, "gizmos.msg.compute_full"); return 1; }
                if (!p.capabilities.isCreativeMode) held.shrink(1);
                Base.say(p, "gizmos.msg.compute_installed", one.getDisplayName());
                this.sync();
                return 1;
            }
            if (i instanceof Minidisk) {
                if (!this.disk.isEmpty()) { Base.say(p, "gizmos.msg.compute_full"); return 1; }
                Control.AccTE acc = accOf(this.world, this.pos);
                NBTTagCompound prog = Minidisk.program(held);
                this.disk = held.copy();
                held.shrink(1);
                if (acc != null && prog != null) {                     // boot disk: the ACC runs the disk until it comes out
                    this.bootBackup = acc.graph.write();
                    acc.graph = Graph.read(prog);
                    acc.sync();
                    Base.say(p, "gizmos.msg.compute_boot", acc.graph.nodes.size());
                }
                this.sync();
                return 1;
            }
            if (!held.isEmpty()) return 0;
            if (p.isSneaking()) {                                       // take out: disk, then SSDs, RAM, CPU
                ItemStack out = ItemStack.EMPTY;
                if (!this.disk.isEmpty()) {
                    out = this.disk;
                    this.disk = ItemStack.EMPTY;
                    Control.AccTE acc = accOf(this.world, this.pos);
                    if (acc != null && this.bootBackup != null) { acc.graph = Graph.read(this.bootBackup); acc.sync(); }
                    this.bootBackup = null;
                } else {
                    for (int k = 3; k >= 0 && out.isEmpty(); k--) if (!this.ssd[k].isEmpty()) { out = this.ssd[k]; this.ssd[k] = ItemStack.EMPTY; }
                    if (out.isEmpty() && !this.ram.isEmpty()) { out = this.ram; this.ram = ItemStack.EMPTY; }
                    if (out.isEmpty() && !this.cpu.isEmpty()) { out = this.cpu; this.cpu = ItemStack.EMPTY; }
                }
                if (out.isEmpty()) return 1;
                p.inventory.placeItemBackInInventory(this.world, out);
                this.sync();
                return 1;
            }
            // empty hand: restore the newest SSD backup into the ACC (the current program becomes the newest backup)
            Control.AccTE acc = accOf(this.world, this.pos);
            if (acc == null) { Base.say(p, "gizmos.msg.compute_no_acc"); return 1; }
            ComputeTE store = cluster(this.world, acc.getPos()).get(0);
            if (store.backups.tagCount() == 0) {
                int[] b = budget(this.world, acc.getPos());
                Base.say(p, "gizmos.msg.compute_status", cluster(this.world, acc.getPos()).size(), b[0], b[1], b[2]);
                return 1;
            }
            NBTTagCompound prog = store.backups.getCompoundTagAt(store.backups.tagCount() - 1);
            store.backups.removeTag(store.backups.tagCount() - 1);
            NBTTagCompound cur = acc.graph.write();
            acc.graph = Graph.read(prog);
            acc.sync();
            store.backups.appendTag(cur);
            store.sync();
            Base.say(p, "gizmos.msg.compute_restored", acc.graph.nodes.size());
            return 1;
        }

        static int slotFree(ItemStack[] a) {
            for (int k = 0; k < a.length; k++) if (a[k].isEmpty()) return k;
            return -1;
        }

        @Override
        protected void broken() {
            for (ItemStack s : new ItemStack[]{this.cpu, this.ram, this.disk, this.ssd[0], this.ssd[1], this.ssd[2], this.ssd[3]})
                if (!s.isEmpty()) Block.spawnAsEntity(this.world, this.pos, s);
            if (this.bootBackup != null) {
                Control.AccTE acc = accOf(this.world, this.pos);
                if (acc != null) { acc.graph = Graph.read(this.bootBackup); acc.sync(); }
            }
        }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.cpu", this.cpu.isEmpty() ? "-" : this.cpu.getDisplayName(), -1));
            out.add(new Line("gizmos.read.ram", this.ram.isEmpty() ? "-" : this.ram.getDisplayName(), -1));
            int n = 0;
            for (ItemStack s : this.ssd) if (!s.isEmpty()) n++;
            out.add(new Line("gizmos.read.ssd", n + " / 4  (" + this.backups.tagCount() + " backups)", -1));
            out.add(new Line("gizmos.read.disk", this.disk.isEmpty() ? "-" : this.disk.getDisplayName(), -1));
            out.add(new Line("gizmos.read.temp", Math.round(this.temp) + " C" + (this.temp > 85 ? "  throttling" : ""), Math.min(1, (this.temp - 20) / 80)));
        }

        @Override
        protected int comparator() { return MathHelper.clamp(Math.round((this.temp - 20) / 6), 0, 15); }

        @Override
        protected void saveMore(NBTTagCompound t) {
            Base.writeStack(t, "Cpu", this.cpu);
            Base.writeStack(t, "Ram", this.ram);
            Base.writeStack(t, "Disk", this.disk);
            for (int k = 0; k < 4; k++) Base.writeStack(t, "Ssd" + k, this.ssd[k]);
            t.setTag("Backups", this.backups);
            if (this.bootBackup != null) t.setTag("Boot", this.bootBackup);
            t.setFloat("Temp", this.temp);
        }

        @Override
        protected void loadMore(NBTTagCompound t) {
            this.cpu = Base.readStack(t, "Cpu");
            this.ram = Base.readStack(t, "Ram");
            this.disk = Base.readStack(t, "Disk");
            for (int k = 0; k < 4; k++) this.ssd[k] = Base.readStack(t, "Ssd" + k);
            this.backups = t.getTagList("Backups", 10);
            this.bootBackup = t.hasKey("Boot") ? t.getCompoundTag("Boot") : null;
            this.temp = t.hasKey("Temp") ? t.getFloat("Temp") : 30;
        }

        /** what the model shows: 0..7 bits = cpu, ram, ssd count>0, disk */
        public int parts() { return (this.cpu.isEmpty() ? 0 : 1) | (this.ram.isEmpty() ? 0 : 2) | (slotFree(this.ssd) == 0 ? 0 : 4) | (this.disk.isEmpty() ? 0 : 8); }
    }

    // ================================================================== Camera
    /**
     * Look through it (use with an empty hand; mouse aims, scroll zooms, sneak leaves). It ray-casts where it points:
     * the comparator reads how close the hit is, redstone turns on while a mob or player is in view, and an ACC Display
     * on its Camera page shows its picture (a low-resolution ray-cast image, own technique - no second world render).
     */
    public static class CameraTE extends GTE {
        public static final int W = 48, H = 27;
        public byte[] frame = new byte[W * H * 3];
        long frameAt = -100;
        public String seen = "-";
        double dist = -1;
        boolean mob;

        public CameraTE() { super(Cfg.i("yaw", -180, 180, 0), Cfg.i("pitch", -89, 89, 0), Cfg.i("zoom", 10, 100, 70), Cfg.i("range", 8, 96, 48)); }

        /** lens position + view direction (world space) */
        public Vec3d eye() {
            EnumFacing f = this.facing();
            return ShipSpace.center(this.world, this.pos).addVector(f.getFrontOffsetX() * 0.55, f.getFrontOffsetY() * 0.55, f.getFrontOffsetZ() * 0.55);
        }

        public float baseYaw() {
            EnumFacing f = this.facing();
            return f.getAxis().isHorizontal() ? f.getHorizontalAngle() : 0;
        }

        public float yaw() { return this.baseYaw() + this.cfg.get("yaw"); }

        public float pitch() {
            EnumFacing f = this.facing();
            float base = f == EnumFacing.UP ? -89 : f == EnumFacing.DOWN ? 89 : 0;
            return MathHelper.clamp(base + this.cfg.get("pitch"), -89, 89);
        }

        static Vec3d dir(float yaw, float pitch) { return Vec3d.fromPitchYaw(pitch, yaw); }

        @Override
        protected void serverTick() {
            if (this.world.getTotalWorldTime() % 10 != 0) return;
            Vec3d e = this.eye(), d = dir(this.yaw(), this.pitch());
            int range = this.cfg.get("range");
            RayTraceResult r = this.world.rayTraceBlocks(e, e.add(d.scale(range)), false, true, false);
            this.dist = r == null ? -1 : r.hitVec.distanceTo(e);
            this.seen = r == null ? "-" : this.world.getBlockState(r.getBlockPos()).getBlock().getLocalizedName();
            boolean m = false;
            double reach = this.dist < 0 ? range : this.dist;
            for (EntityLivingBase l : this.world.getEntitiesWithinAABB(EntityLivingBase.class, new AxisAlignedBB(e, e.add(d.scale(reach))).grow(2))) {
                Vec3d to = l.getPositionVector().addVector(0, l.height / 2, 0).subtract(e);
                double along = to.dotProduct(d);
                if (along > 0 && along < reach && to.subtract(d.scale(along)).lengthVector() < 1.5 + along * 0.12) { m = true; this.seen = l.getName(); break; }
            }
            if (m != this.mob) { this.mob = m; this.world.notifyNeighborsOfStateChange(this.pos, this.getBlockType(), false); }
        }

        /** the ray-cast picture, rebuilt at most once a second (only while a display asks for it) */
        public byte[] frame() {
            long t = this.world.getTotalWorldTime();
            if (t - this.frameAt < 20) return this.frame;
            this.frameAt = t;
            Vec3d e = this.eye();
            float yaw = this.yaw(), pitch = this.pitch();
            double fov = Math.toRadians(this.cfg.get("zoom")), tanX = Math.tan(fov / 2), tanY = tanX * H / W;
            Vec3d fwd = dir(yaw, pitch), right = dir(yaw + 90, 0), up = fwd.crossProduct(right).normalize().scale(-1);
            if (up.y < 0) up = up.scale(-1);
            int range = this.cfg.get("range");
            List<EntityLivingBase> mobs = this.world.getEntitiesWithinAABB(EntityLivingBase.class, new AxisAlignedBB(e, e).grow(range));
            for (int y = 0; y < H; y++)
                for (int x = 0; x < W; x++) {
                    double sx = (2 * (x + 0.5) / W - 1) * tanX, sy = (1 - 2 * (y + 0.5) / H) * tanY;
                    Vec3d d = fwd.add(right.scale(sx)).add(up.scale(sy)).normalize();
                    RayTraceResult r = this.world.rayTraceBlocks(e, e.add(d.scale(range)), false, true, false);
                    double dist = r == null ? range : r.hitVec.distanceTo(e);
                    int rgb;
                    if (r == null) rgb = d.y > 0 ? lerp(0x8DB8FF, 0x3E6FD8, d.y) : 0x9FB8D8;
                    else {
                        IBlockState s = this.world.getBlockState(r.getBlockPos());
                        rgb = s.getMapColor(this.world, r.getBlockPos()).colorValue;
                        float sh = r.sideHit == EnumFacing.UP ? 1f : r.sideHit == EnumFacing.DOWN ? 0.55f : r.sideHit.getAxis() == EnumFacing.Axis.X ? 0.8f : 0.7f;
                        rgb = scale(rgb, sh * (float) (1 - 0.55 * dist / range));
                    }
                    for (EntityLivingBase l : mobs) {
                        AxisAlignedBB bb = l.getEntityBoundingBox();
                        RayTraceResult hit = bb.calculateIntercept(e, e.add(d.scale(dist)));
                        if (hit != null) { rgb = l instanceof EntityPlayer ? 0xF2C14E : 0xE04848; break; }
                    }
                    int i = (y * W + x) * 3;
                    this.frame[i] = (byte) (rgb >> 16);
                    this.frame[i + 1] = (byte) (rgb >> 8);
                    this.frame[i + 2] = (byte) rgb;
                }
            return this.frame;
        }

        static int lerp(int a, int b, double t) {
            t = MathHelper.clamp(t, 0, 1);
            int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t), g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t), bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
            return r << 16 | g << 8 | bl;
        }

        static int scale(int c, float k) {
            k = MathHelper.clamp(k, 0, 1);
            return (int) (((c >> 16) & 255) * k) << 16 | (int) (((c >> 8) & 255) * k) << 8 | (int) ((c & 255) * k);
        }

        @Override
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) {
            if (!held.isEmpty() || p.isSneaking()) return 0;            // sneak = settings screen
            if (this.world.isRemote) Gizmos.proxy.viewCamera(this.pos);
            return 1;
        }

        @Override
        protected int power(EnumFacing face) { return this.mob ? 15 : 0; }

        @Override
        protected int comparator() { return this.dist < 0 ? 0 : MathHelper.clamp(15 - (int) (this.dist * 15 / this.cfg.get("range")), 1, 15); }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.camera", this.seen, -1));
            out.add(new Line("gizmos.read.distance", this.dist < 0 ? "-" : String.format("%.1f m", this.dist), this.dist < 0 ? -1 : (float) (1 - this.dist / this.cfg.get("range"))));
        }
    }

    /** the nearest camera an ACC Display can show (16 blocks, same ship / ground) */
    @Nullable
    static CameraTE nearestCamera(World w, BlockPos at) {
        CameraTE best = null;
        double bd = 16 * 16;
        for (TileEntity te : w.loadedTileEntityList) {
            if (!(te instanceof CameraTE)) continue;
            double d = te.getPos().distanceSq(at);
            if (d < bd) { bd = d; best = (CameraTE) te; }
        }
        return best;
    }

    // ================================================================== World Hologram Projector
    /** projects the surrounding terrain (and mobs / players) as a small hologram above itself - drawn by the client */
    public static class WorldHoloTE extends GTE {
        public WorldHoloTE() { super(Cfg.i("radius", 8, 64, 24), Cfg.i("size", 1, 6, 3), Cfg.i("height", 1, 8, 2), Cfg.b("mobs", true), Cfg.e("tint", 0, "true", "cyan", "green", "amber")); }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.hologram", (this.cfg.get("radius") * 2 + 1) + " x " + (this.cfg.get("radius") * 2 + 1) + " m", -1));
        }
    }

    // ================================================================== Advanced Navigation Table
    /**
     * Holds up to 9 filled maps (by hand or any item automation); the selected one's centre is the target. Each side
     * gives 15 when the target lies straight out from that side (turning with the ship), the top gives 15 - one per 16 m.
     */
    public static class NavTE extends GTE implements IItemHandlerModifiable {
        final ItemStack[] maps = new ItemStack[9];
        int active;
        final int[] out = new int[6];
        double distance = -1;

        public NavTE() { super(); java.util.Arrays.fill(this.maps, ItemStack.EMPTY); }

        @Nullable
        Vec3d target() {
            ItemStack m = this.maps[this.active];
            if (!(m.getItem() instanceof ItemMap)) return null;
            MapData d = ((ItemMap) m.getItem()).getMapData(m, this.world);
            return d == null ? null : new Vec3d(d.xCenter + 0.5, 0, d.zCenter + 0.5);
        }

        @Override
        protected void serverTick() {
            if (this.world.getTotalWorldTime() % 5 != 0) return;
            int[] before = this.out.clone();
            java.util.Arrays.fill(this.out, 0);
            Vec3d t = this.target();
            Vec3d c = ShipSpace.center(this.world, this.pos);
            if (t != null) {
                Vec3d to = new Vec3d(t.x - c.x, 0, t.z - c.z);
                this.distance = to.lengthVector();
                if (this.distance > 0.5) {
                    to = to.normalize();
                    for (EnumFacing f : EnumFacing.HORIZONTALS) {
                        Vec3d d = ShipSpace.center(this.world, this.pos.offset(f)).subtract(c);
                        d = new Vec3d(d.x, 0, d.z);
                        if (d.lengthSquared() < 1e-6) continue;
                        this.out[f.getIndex()] = MathHelper.clamp((int) Math.round(d.normalize().dotProduct(to) * 15), 0, 15);
                    }
                }
                this.out[EnumFacing.UP.getIndex()] = MathHelper.clamp(15 - (int) (this.distance / 16), 0, 15);
            } else this.distance = -1;
            if (!java.util.Arrays.equals(before, this.out)) { this.world.notifyNeighborsOfStateChange(this.pos, this.getBlockType(), false); this.sync(); }
        }

        @Override
        protected int power(EnumFacing face) { return this.out[face.getIndex()]; }

        @Override
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) {
            if (this.world.isRemote) return 1;
            if (held.getItem() instanceof ItemMap) {
                ItemStack rest = this.insertItem(this.firstFree(), held.copy(), false);
                if (rest.getCount() == held.getCount()) Base.say(p, "gizmos.msg.nav_full");
                else if (!p.capabilities.isCreativeMode) p.setHeldItem(EnumHand.MAIN_HAND, rest);
                return 1;
            }
            if (!held.isEmpty()) return 0;
            if (p.isSneaking()) {
                ItemStack m = this.maps[this.active];
                if (m.isEmpty()) return 0;                              // nothing to take: settings
                this.maps[this.active] = ItemStack.EMPTY;
                p.inventory.placeItemBackInInventory(this.world, m);
                this.sync();
                return 1;
            }
            for (int k = 1; k <= 9; k++) if (!this.maps[(this.active + k) % 9].isEmpty()) { this.active = (this.active + k) % 9; break; }
            Vec3d t = this.target();
            Base.say(p, "gizmos.msg.nav_active", this.active + 1, t == null ? "-" : Math.round(t.x) + " " + Math.round(t.z));
            this.sync();
            return 1;
        }

        int firstFree() {
            for (int k = 0; k < 9; k++) if (this.maps[k].isEmpty()) return k;
            return 0;
        }

        @Override
        protected void broken() { for (ItemStack m : this.maps) if (!m.isEmpty()) Block.spawnAsEntity(this.world, this.pos, m); }

        @Override
        public void readout(List<Line> out) {
            int n = 0;
            for (ItemStack m : this.maps) if (!m.isEmpty()) n++;
            out.add(new Line("gizmos.read.maps", n + " / 9, map " + (this.active + 1), -1));
            Vec3d t = this.target();
            out.add(new Line("gizmos.read.target", t == null ? "none" : Math.round(t.x) + ", " + Math.round(t.z) + (this.distance < 0 ? "" : String.format("  %.0f m", this.distance)), -1));
        }

        // item handler: maps only, one per slot
        @Override
        public int getSlots() { return 9; }

        @Override
        public ItemStack getStackInSlot(int slot) { return this.maps[slot]; }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (!(stack.getItem() instanceof ItemMap) || !this.maps[slot].isEmpty()) return stack;
            if (!simulate) { this.maps[slot] = ItemHandlerHelper.copyStackWithSize(stack, 1); this.sync(); }
            return ItemHandlerHelper.copyStackWithSize(stack, stack.getCount() - 1);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (amount <= 0 || this.maps[slot].isEmpty()) return ItemStack.EMPTY;
            ItemStack r = this.maps[slot];
            if (!simulate) { this.maps[slot] = ItemStack.EMPTY; this.sync(); }
            return r;
        }

        @Override
        public int getSlotLimit(int slot) { return 1; }

        @Override
        public void setStackInSlot(int slot, ItemStack stack) { this.maps[slot] = stack; this.markDirty(); }

        @Override
        public boolean hasCapability(Capability<?> cap, @Nullable EnumFacing f) { return cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY || super.hasCapability(cap, f); }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> cap, @Nullable EnumFacing f) { return cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY ? (T) this : super.getCapability(cap, f); }

        @Override
        protected void saveMore(NBTTagCompound t) {
            for (int k = 0; k < 9; k++) Base.writeStack(t, "Map" + k, this.maps[k]);
            t.setInteger("Active", this.active);
        }

        @Override
        protected void loadMore(NBTTagCompound t) {
            for (int k = 0; k < 9; k++) this.maps[k] = Base.readStack(t, "Map" + k);
            this.active = t.getInteger("Active") % 9;
        }
    }

    // ================================================================== Copycat Double Button
    public static class CopycatButtonTE extends Control.DoubleButtonTE {
        public IBlockState material = Blocks.AIR.getDefaultState();

        @Override
        @SuppressWarnings("deprecation")
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) {
            if (held.getItem() instanceof ItemBlock) {
                Block b = ((ItemBlock) held.getItem()).getBlock();
                IBlockState s = b.getStateFromMeta(held.getItem().getMetadata(held.getMetadata()));
                if (s.isFullCube() && !b.hasTileEntity(s)) {
                    if (!this.world.isRemote) { this.material = s; this.sync(); }
                    return 1;
                }
            }
            return super.use(p, held, side, hx, hy, hz);
        }

        @Override
        protected void saveMore(NBTTagCompound t) {
            super.saveMore(t);
            t.setString("Mat", String.valueOf(this.material.getBlock().getRegistryName()));
            t.setInteger("MatMeta", this.material.getBlock().getMetaFromState(this.material));
        }

        @Override
        @SuppressWarnings("deprecation")
        protected void loadMore(NBTTagCompound t) {
            super.loadMore(t);
            Block b = Block.getBlockFromName(t.getString("Mat"));
            this.material = b == null ? Blocks.AIR.getDefaultState() : b.getStateFromMeta(t.getInteger("MatMeta"));
        }
    }

    // ================================================================== Rope Knot (zipline anchor)
    static final Set<KnotTE> KNOTS = Collections.newSetFromMap(new WeakHashMap<>());

    /** every rope a zipline can ride: Create Legacy+ winch ropes + knot-to-knot ropes */
    public static List<double[]> allRopes(World w) {
        List<double[]> l = new ArrayList<>(nl.melonstudios.create.aeronautics.GizmoBridge.ropes(w));
        for (KnotTE k : KNOTS) {
            if (k.getWorld() != w || k.isInvalid() || k.partner == null || k.getPos().compareTo(k.partner) > 0) continue;
            Vec3d a = k.anchor(), b = KnotTE.anchorOf(w, k.partner);
            if (b != null) l.add(new double[]{a.x, a.y - 0.55, a.z, b.x, b.y - 0.55, b.z});
        }
        return l;
    }

    /** a knot tied to a block face; use String on one knot, then on another (48 m max): a rope joins them */
    public static class KnotTE extends GTE {
        @Nullable
        public BlockPos partner;

        @Override
        protected void firstTick() { KNOTS.add(this); }

        @Override
        public void invalidate() { super.invalidate(); KNOTS.remove(this); }

        @Override
        public void onChunkUnload() { KNOTS.remove(this); }

        public Vec3d anchor() { return anchorOf(this.world, this.pos); }

        @Nullable
        static Vec3d anchorOf(World w, BlockPos p) {
            return w.getTileEntity(p) instanceof KnotTE ? ShipSpace.center(w, p) : null;
        }

        @Override
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) {
            if (held.getItem() != Items.STRING) return 0;
            if (this.world.isRemote) return 1;
            NBTTagCompound tag = held.getTagCompound();
            if (tag == null || !tag.hasKey("Knot") || BlockPos.fromLong(tag.getLong("Knot")).equals(this.pos)) {
                held.setTagInfo("Knot", new net.minecraft.nbt.NBTTagLong(this.pos.toLong()));
                Base.say(p, "gizmos.msg.knot_first");
                return 1;
            }
            BlockPos other = BlockPos.fromLong(tag.getLong("Knot"));
            held.setTagCompound(null);
            TileEntity te = this.world.getTileEntity(other);
            if (!(te instanceof KnotTE)) { Base.say(p, "gizmos.msg.knot_lost"); return 1; }
            double d = Math.sqrt(other.distanceSq(this.pos));
            if (d > 48) { Base.say(p, "gizmos.msg.knot_far"); return 1; }
            int cost = Math.max(1, (int) Math.ceil(d / 4));
            if (!p.capabilities.isCreativeMode) {
                if (held.getCount() < cost) { Base.say(p, "gizmos.msg.knot_string", cost); return 1; }
                held.shrink(cost);
            }
            this.unlink();
            ((KnotTE) te).unlink();
            this.partner = other;
            ((KnotTE) te).partner = this.pos;
            this.sync();
            ((KnotTE) te).sync();
            this.world.playSound(null, this.pos, SoundEvents.ENTITY_LEASHKNOT_PLACE, SoundCategory.BLOCKS, 1, 1);
            Base.say(p, "gizmos.msg.knot_tied", Math.round(d));
            return 1;
        }

        void unlink() {
            if (this.partner == null) return;
            TileEntity te = this.world.getTileEntity(this.partner);
            if (te instanceof KnotTE && this.pos.equals(((KnotTE) te).partner)) { ((KnotTE) te).partner = null; ((KnotTE) te).sync(); }
            int n = Math.max(1, (int) Math.ceil(Math.sqrt(this.partner.distanceSq(this.pos)) / 4));
            this.partner = null;
            if (!this.world.isRemote) Block.spawnAsEntity(this.world, this.pos, new ItemStack(Items.STRING, n));
        }

        @Override
        protected void broken() { this.unlink(); }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.rope", this.partner == null ? "-" : String.format("%.0f m", Math.sqrt(this.partner.distanceSq(this.pos))), -1));
        }

        @Override
        protected void saveMore(NBTTagCompound t) { if (this.partner != null) t.setLong("Partner", this.partner.toLong()); }

        @Override
        protected void loadMore(NBTTagCompound t) { this.partner = t.hasKey("Partner") ? BlockPos.fromLong(t.getLong("Partner")) : null; }

        @Override
        @SideOnly(Side.CLIENT)
        public AxisAlignedBB getRenderBoundingBox() { return this.partner == null ? super.getRenderBoundingBox() : new AxisAlignedBB(this.pos, this.partner).grow(1); }

        @Override
        @SideOnly(Side.CLIENT)
        public double getMaxRenderDistanceSquared() { return 160 * 160; }
    }

    // ================================================================== Custom Mannequin + Worker Pod
    /** a Player Mannequin wearing a real player's skin: rename it in an anvil to the player name (else: your own skin) */
    public static class CustomMannequinItem extends Extras.MannequinItem {
        @Override
        public EnumActionResult onItemUse(EntityPlayer p, World w, BlockPos pos, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            ItemStack st = p.getHeldItem(hand);
            String skin = st.hasDisplayName() ? st.getDisplayName().trim() : p.getName();
            if (!skin.matches("[A-Za-z0-9_]{3,16}")) { if (!w.isRemote) Base.say(p, "gizmos.msg.mannequin_bad_name"); return EnumActionResult.FAIL; }
            Extras.Mannequin.nextSkin = skin;
            try { return super.onItemUse(p, w, pos, hand, side, hx, hy, hz); } finally { Extras.Mannequin.nextSkin = null; }
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void addInformation(ItemStack s, @Nullable World w, List<String> t, ITooltipFlag f) {
            for (String l : net.minecraft.client.resources.I18n.format("gizmos.tip.custom_mannequin").split("\\\\n")) t.add("§7" + l);
        }
    }

    /**
     * A base for a mannequin worker. Sneak-use with a (Custom) Player Mannequin: the worker stands on the pod. Use with any
     * other item = request it (that many; up to 9 kinds), sneak + empty hand = clear the requests. The worker walks to the
     * inventories within the radius, brings what is missing back into the pod (18 slots, hoppers can take it out). A
     * redstone signal pauses it. Link the pod to an ACC with the Contraption Network Linker to see it on the hologram.
     */
    public static class PodTE extends GTE implements IItemHandler {
        final ItemStack[] stock = new ItemStack[18];
        final ItemStack[] wants = new ItemStack[9];
        @Nullable
        UUID worker;
        // task (not saved: restarts from the pod)
        @Nullable
        BlockPos goal;
        ItemStack carry = ItemStack.EMPTY;
        int state, stuck, wait;
        public String status = "idle";

        public PodTE() {
            super(Cfg.i("radius", 4, 16, 8));
            java.util.Arrays.fill(this.stock, ItemStack.EMPTY);
            java.util.Arrays.fill(this.wants, ItemStack.EMPTY);
        }

        @Nullable
        Extras.Mannequin worker() {
            if (this.worker == null || !(this.world instanceof WorldServer)) return null;
            Entity e = ((WorldServer) this.world).getEntityFromUuid(this.worker);
            return e instanceof Extras.Mannequin && !e.isDead ? (Extras.Mannequin) e : null;
        }

        int have(ItemStack like) {
            int n = 0;
            for (ItemStack s : this.stock) if (ItemHandlerHelper.canItemStacksStack(s, like)) n += s.getCount();
            return n;
        }

        @Override
        protected void serverTick() {
            Extras.Mannequin m = this.worker();
            if (m == null) { this.status = this.worker == null ? "no worker" : "worker missing"; return; }
            m.setNoGravity(true);
            Vec3d home = new Vec3d(this.pos.getX() + 0.5, this.pos.getY() + 1, this.pos.getZ() + 0.5);
            if (this.redstone() > 0) { this.status = "paused (redstone)"; this.walk(m, home); return; }
            if (this.wait > 0) { this.wait--; return; }
            switch (this.state) {
                case 0: {                                               // at home: find a missing item somewhere
                    if (!this.walk(m, home)) return;
                    if (!this.carry.isEmpty()) { this.carry = this.deposit(this.carry); m.setItemStackToSlot(EntityEquipmentSlot.MAINHAND, this.carry); }
                    ItemStack need = ItemStack.EMPTY;
                    int missing = 0;
                    for (ItemStack w : this.wants) if (!w.isEmpty() && this.have(w) < w.getCount()) { need = w; missing = w.getCount() - this.have(w); break; }
                    if (need.isEmpty()) { if (!"all requests met".equals(this.status)) { this.status = "all requests met"; this.sync(); } this.wait = 20; return; }
                    BlockPos src = this.findSource(need);
                    if (src == null) { this.status = "no " + need.getDisplayName() + " nearby"; this.wait = 40; return; }
                    this.goal = src;
                    this.carry = ItemHandlerHelper.copyStackWithSize(need, missing);   // what to fetch (count = how many)
                    this.state = 1;
                    this.status = "fetching " + need.getDisplayName();
                    this.sync();
                    return;
                }
                case 1: {                                               // walk to the inventory, take, come back
                    if (this.goal == null) { this.state = 0; return; }
                    if (!this.walk(m, new Vec3d(this.goal.getX() + 0.5, this.goal.getY() + 1, this.goal.getZ() + 0.5))) return;
                    IItemHandler h = handler(this.world, this.goal);
                    ItemStack got = ItemStack.EMPTY;
                    if (h != null) {
                        int left = this.carry.getCount();
                        for (int k = 0; k < h.getSlots() && left > 0; k++) {
                            if (!ItemHandlerHelper.canItemStacksStack(h.getStackInSlot(k), this.carry)) continue;
                            ItemStack x = h.extractItem(k, left, false);
                            if (x.isEmpty()) continue;
                            if (got.isEmpty()) got = x; else got.grow(x.getCount());
                            left -= x.getCount();
                        }
                    }
                    this.carry = got;
                    m.setItemStackToSlot(EntityEquipmentSlot.MAINHAND, got.copy());
                    this.world.playSound(null, m.posX, m.posY, m.posZ, SoundEvents.ENTITY_ITEM_PICKUP, SoundCategory.NEUTRAL, 0.4F, 1.2F);
                    this.state = 0;
                    this.wait = 6;
                    return;
                }
                default: this.state = 0;
            }
        }

        /** glide the worker toward p (0.25 m / tick, through blocks after 2 s stuck); true once there */
        boolean walk(Extras.Mannequin m, Vec3d p) {
            Vec3d at = m.getPositionVector(), to = p.subtract(at);
            double d = to.lengthVector();
            if (d < 0.3) { m.setPosition(p.x, p.y, p.z); this.stuck = 0; return true; }
            Vec3d step = to.scale(Math.min(1, 0.25 / d));
            float yaw = (float) (MathHelper.atan2(to.z, to.x) * 180 / Math.PI) - 90;
            m.rotationYaw = m.rotationYawHead = m.renderYawOffset = yaw;
            m.setPosition(at.x + step.x, at.y + step.y, at.z + step.z);
            if (this.world.getTotalWorldTime() % 8 == 0) this.world.playSound(null, m.posX, m.posY, m.posZ, SoundEvents.ENTITY_ARMORSTAND_HIT, SoundCategory.NEUTRAL, 0.15F, 1.6F);
            return false;
        }

        @Nullable
        BlockPos findSource(ItemStack like) {
            int r = this.cfg.get("radius");
            BlockPos best = null;
            double bd = Double.MAX_VALUE;
            for (BlockPos q : BlockPos.getAllInBoxMutable(this.pos.add(-r, -3, -r), this.pos.add(r, 3, r))) {
                if (q.equals(this.pos)) continue;
                TileEntity te = this.world.getTileEntity(q);
                if (te == null || te instanceof PodTE) continue;
                IItemHandler h = handler(this.world, q);
                if (h == null) continue;
                for (int k = 0; k < h.getSlots(); k++)
                    if (ItemHandlerHelper.canItemStacksStack(h.getStackInSlot(k), like)) {
                        double d = q.distanceSq(this.pos);
                        if (d < bd) { bd = d; best = q.toImmutable(); }
                        break;
                    }
            }
            return best;
        }

        @Nullable
        static IItemHandler handler(World w, BlockPos p) {
            TileEntity te = w.getTileEntity(p);
            if (te == null) return null;
            if (te.hasCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, EnumFacing.UP)) return te.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, EnumFacing.UP);
            return te.hasCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, null) ? te.getCapability(CapabilityItemHandler.ITEM_HANDLER_CAPABILITY, null) : null;
        }

        ItemStack deposit(ItemStack s) {
            for (int k = 0; k < 18 && !s.isEmpty(); k++) s = this.insertItem(k, s, false);
            this.sync();                                            // clients read the stock for the read-out
            return s;
        }

        @Override
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) {
            if (this.world.isRemote) return 1;
            if (held.getItem() instanceof Extras.MannequinItem) {
                if (this.worker() != null) { Base.say(p, "gizmos.msg.pod_has_worker"); return 1; }
                Extras.Mannequin.nextSkin = held.getItem() == CUSTOM_MANNEQUIN ? (held.hasDisplayName() ? held.getDisplayName().trim() : p.getName()) : null;
                Extras.Mannequin m = new Extras.Mannequin(this.world);
                Extras.Mannequin.nextSkin = null;
                m.setLocationAndAngles(this.pos.getX() + 0.5, this.pos.getY() + 1, this.pos.getZ() + 0.5, p.rotationYaw + 180, 0);
                m.setNoGravity(true);
                this.world.spawnEntity(m);
                this.worker = m.getUniqueID();
                if (!p.capabilities.isCreativeMode) held.shrink(1);
                Base.say(p, "gizmos.msg.pod_worker");
                this.sync();
                return 1;
            }
            if (held.isEmpty()) {
                if (!p.isSneaking()) return 0;                          // settings
                java.util.Arrays.fill(this.wants, ItemStack.EMPTY);
                Base.say(p, "gizmos.msg.pod_cleared");
                this.sync();
                return 1;
            }
            if (held.getItem() == GItems.LINKER) return 0;
            for (int k = 0; k < 9; k++)
                if (this.wants[k].isEmpty() || ItemHandlerHelper.canItemStacksStack(this.wants[k], held)) {
                    this.wants[k] = held.copy();
                    Base.say(p, "gizmos.msg.pod_request", held.getCount(), held.getDisplayName());
                    this.sync();
                    return 1;
                }
            Base.say(p, "gizmos.msg.pod_full");
            return 1;
        }

        @Override
        protected void broken() {
            for (ItemStack s : this.stock) if (!s.isEmpty()) Block.spawnAsEntity(this.world, this.pos, s);
            if (!this.carry.isEmpty() && this.state == 0) Block.spawnAsEntity(this.world, this.pos, this.carry);
            Extras.Mannequin m = this.worker();
            if (m != null) { m.setNoGravity(false); m.setItemStackToSlot(EntityEquipmentSlot.MAINHAND, ItemStack.EMPTY); }
        }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.status", this.status, -1));
            for (ItemStack w : this.wants) if (!w.isEmpty()) out.add(new Line(w.getDisplayName(), this.have(w) + " / " + w.getCount(), Math.min(1, this.have(w) / (float) w.getCount())));
        }

        @Override
        public int getSlots() { return 18; }

        @Override
        public ItemStack getStackInSlot(int slot) { return this.stock[slot]; }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (stack.isEmpty()) return stack;
            ItemStack cur = this.stock[slot];
            if (!cur.isEmpty() && !ItemHandlerHelper.canItemStacksStack(cur, stack)) return stack;
            int room = stack.getMaxStackSize() - cur.getCount(), n = Math.min(room, stack.getCount());
            if (n <= 0) return stack;
            if (!simulate) {
                this.stock[slot] = cur.isEmpty() ? ItemHandlerHelper.copyStackWithSize(stack, n) : ItemHandlerHelper.copyStackWithSize(cur, cur.getCount() + n);
                this.markDirty();
            }
            return ItemHandlerHelper.copyStackWithSize(stack, stack.getCount() - n);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            ItemStack cur = this.stock[slot];
            if (cur.isEmpty() || amount <= 0) return ItemStack.EMPTY;
            int n = Math.min(amount, cur.getCount());
            if (!simulate) { this.stock[slot] = ItemHandlerHelper.copyStackWithSize(cur, cur.getCount() - n); this.markDirty(); }
            return ItemHandlerHelper.copyStackWithSize(cur, n);
        }

        @Override
        public int getSlotLimit(int slot) { return 64; }

        @Override
        public boolean hasCapability(Capability<?> cap, @Nullable EnumFacing f) { return cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY || super.hasCapability(cap, f); }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> cap, @Nullable EnumFacing f) { return cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY ? (T) this : super.getCapability(cap, f); }

        @Override
        protected void saveMore(NBTTagCompound t) {
            for (int k = 0; k < 18; k++) Base.writeStack(t, "S" + k, this.stock[k]);
            for (int k = 0; k < 9; k++) Base.writeStack(t, "W" + k, this.wants[k]);
            if (this.worker != null) t.setUniqueId("Worker", this.worker);
            if (!this.carry.isEmpty() && this.state == 0) Base.writeStack(t, "Carry", this.carry);
            t.setString("Status", this.status);
        }

        @Override
        protected void loadMore(NBTTagCompound t) {
            for (int k = 0; k < 18; k++) this.stock[k] = Base.readStack(t, "S" + k);
            for (int k = 0; k < 9; k++) this.wants[k] = Base.readStack(t, "W" + k);
            this.worker = t.hasUniqueId("Worker") ? t.getUniqueId("Worker") : null;
            this.carry = Base.readStack(t, "Carry");
            this.status = t.getString("Status");
        }
    }

    /** the six discs turn up in dungeon / mineshaft / stronghold chests like vanilla records */
    static void loot(net.minecraftforge.event.LootTableLoadEvent e) {
        String n = e.getName().toString();
        if (!n.equals("minecraft:chests/simple_dungeon") && !n.equals("minecraft:chests/abandoned_mineshaft") && !n.equals("minecraft:chests/stronghold_corridor")) return;
        List<net.minecraft.world.storage.loot.LootEntry> l = new ArrayList<>();
        for (String d : DISCS)
            l.add(new net.minecraft.world.storage.loot.LootEntryItem(Item.getByNameOrId(Gizmos.MODID + ":music_disc_" + d), 3, 0,
                    new net.minecraft.world.storage.loot.functions.LootFunction[0], new net.minecraft.world.storage.loot.conditions.LootCondition[0], Gizmos.MODID + ":disc_" + d));
        l.add(new net.minecraft.world.storage.loot.LootEntryEmpty(82, 0, new net.minecraft.world.storage.loot.conditions.LootCondition[0], Gizmos.MODID + ":no_disc"));
        e.getTable().addPool(new net.minecraft.world.storage.loot.LootPool(l.toArray(new net.minecraft.world.storage.loot.LootEntry[0]),
                new net.minecraft.world.storage.loot.conditions.LootCondition[0], new net.minecraft.world.storage.loot.RandomValueRange(1), new net.minecraft.world.storage.loot.RandomValueRange(0), Gizmos.MODID + "_discs"));
    }

    // ================================================================== recipes that need Create Legacy+'s API
    static void sequenced() {
        nl.melonstudios.create.recipe.sequence.SequencedRecipes.instance.addRecipe("createlegacygizmos:computation_mechanism",
                com.melonstudios.melonlib.recipe.Ingredient.of(new ItemStack(Item.getByNameOrId("create:ingredient"), 1, 14), false),
                new ItemStack(INCOMPLETE_MECH),
                com.google.common.collect.ImmutableList.of(
                        nl.melonstudios.create.recipe.sequence.SequenceStep.deploying(new ItemStack(Item.getByNameOrId("create:ingredient"), 1, 10)),
                        nl.melonstudios.create.recipe.sequence.SequenceStep.deploying(new ItemStack(Items.REDSTONE)),
                        nl.melonstudios.create.recipe.sequence.SequenceStep.pressing()), 1,
                new ItemStack(GItems.COMPUTATION_MECHANISM));
    }
}
