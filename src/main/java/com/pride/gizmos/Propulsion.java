package com.pride.gizmos;

import com.pride.gizmos.Base.GTE;
import com.pride.gizmos.Base.Line;
import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.item.Item;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.FurnaceRecipes;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityFurnace;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.energy.CapabilityEnergy;
import net.minecraftforge.energy.EnergyStorage;
import net.minecraftforge.items.CapabilityItemHandler;
import net.minecraftforge.items.IItemHandler;
import nl.melonstudios.create.aeronautics.AeroForces;
import nl.melonstudios.create.savedata.WorldRedstoneSignals.LinkFrequency;
import nl.melonstudios.create.tileentity.TileEntityKinetic;
import nl.melonstudios.create.util.ShipSpace;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.mod.common.ships.ship_world.PhysicsObject;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Propulsion: Thruster, Mini Thruster, Beam Thruster, RCS Thruster, Fuel Oxidizer (+ Thruster Lens, upgrades, dyes).
 * Behaviour modelled on Gadgets & Gizmos' descriptions, code our own: a thruster pushes the ship away from where its
 * nozzle points (facing = nozzle), burns furnace fuel (beam: FE), and its exhaust processes items / burns mobs.
 */
public final class Propulsion {
    private Propulsion() { }

    public enum Kind {
        THRUSTER(1.0, 1.0, 6), MINI(0.35, 0.4, 3), BEAM(2.5, 0, 24, true, false, 1.0, 40000), SMALL(1.0, 1.15, 5), CELEBRATION(1.0, 1.0, 8),
        // Smart Vector Thrusters (FlightControl): thrust comes from their Max Thrust setting; fuel = mB/t factor (small: 500 mB/min at full)
        SVT(1.0, 1.0, 6), SVT_SMALL(1.0, 0.83, 4), SVT_ION(1.0, 0, 18, true, false, 1.25, 40000), SVT_ION_SMALL(1.0, 0, 10, true, false, 0.625, 100000),
        SVT_CREATIVE(1.0, 0, 6, false, true, 0, 2000), SVT_CREATIVE_SMALL(1.0, 0, 4, false, true, 0, 2000);
        final double thrust, fuel;
        final int plume;
        /** runs on electricity (bus / FE), needs nothing at all, watts = x beamWatts at full, buffer (J) */
        public final boolean electric, creative;
        final double watts, battery;

        Kind(double thrust, double fuel, int plume) { this(thrust, fuel, plume, false, false, 1.0, 40000); }

        Kind(double thrust, double fuel, int plume, boolean electric, boolean creative, double watts, double battery) {
            this.thrust = thrust; this.fuel = fuel; this.plume = plume; this.electric = electric; this.creative = creative; this.watts = watts; this.battery = battery;
        }

        public boolean svt() { return this.ordinal() >= SVT.ordinal(); }
    }

    public static final String[] UPGRADES = {"propulsion", "smelting", "smoking", "haunting"};
    /** upgrade code = kind (0..3) + 4 * (tier - 1); legacy one-tier items are codes 0..3 = tier 1 */
    static int codeKind(int code) { return code < 0 ? -1 : code & 3; }

    static int codeTier(int code) { return code < 0 ? 0 : (code >> 2) + 1; }

    static final double[] PROP_MUL = {1, 1.3, 1.45, 1.6, 1.8};
    static final int[] PROC_TICKS = {40, 40, 30, 20, 10};

    static Cfg.Opt[] join(Cfg.Opt[] a, Cfg.Opt[] b) {
        Cfg.Opt[] r = java.util.Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    // ================================================================== thruster tile
    public static class ThrusterTE extends GTE implements AeroForces.Source, IItemHandler, Supply.Host {
        public final Kind kind;
        /** furnace burn-ticks left */
        double fuel;
        ItemStack fuelSlot = ItemStack.EMPTY;
        /** upgrade indexes (-1 = empty), lens fitted, plume colour (-1 = flame) */
        public int up1 = -1, up2 = -1;
        public boolean lens;
        public int dye = -1;
        final Battery energy = new Battery(200000, 4000, 0);
        /** synced: current output 0..1 */
        public float out, prevOut;
        /** physics thread copy: newtons along the push (ship space) */
        volatile double newtons;
        volatile EnumFacing push = EnumFacing.UP;
        private BlockPos oxidizer;
        private int oxScan;
        public boolean oxidized;
        private int syncOut = -1;

        public ThrusterTE(Kind kind) { this(kind, new Cfg.Opt[0]); }

        /** extra settings after the common ones (Smart Vector Thrusters) */
        protected ThrusterTE(Kind kind, Cfg.Opt... extra) {
            super(join(new Cfg.Opt[]{Cfg.e("control", 0, "auto", "redstone", "always", "link"), Cfg.i("limit", 0, 100, 100),
                    Cfg.t("group", ""), Cfg.b("plume", true), Cfg.b("damage", true), Cfg.i("length", 1, 100, 100),
                    Cfg.i("mixture", 70, 130, 100), Cfg.i("flow", 1, 400, 200), Cfg.e("source", 2, "engine", "ship", "both"), Cfg.b("igniter", false),
                    Cfg.i("priority", 0, 3, 2), Cfg.i("breaker", 0, 400, 0), Cfg.b("tripped", false)}, extra));
            this.kind = kind;
            this.elec = new Supply.Elec(kind.electric ? kind.battery : 2000, kind.electric ? 400 : 24);
        }

        /** liquid fuel side (pipes fill its tank) and electric side (beam: the whole drive; others: the igniter) */
        public final Supply.Burner burner = new Supply.Burner();
        public final Supply.Elec elec;
        private int histSync;

        /** runs on FE: the Beam Thruster (old worlds), ion Smart Vector Thrusters, and any Thruster with a Thruster Lens
         * fitted (G&G's "Focused Mode" = the ION Thruster: no fuel, no exhaust, an energy beam on FE cables) */
        public boolean electric() { return this.kind.electric || this.lens && !this.kind.svt(); }

        @Override
        @Nullable
        public Supply.Burner burner() { return this.electric() || this.kind.creative ? null : this.burner; }

        @Override
        public Supply.Elec elec() { return this.elec; }

        @Override
        public double output() { return this.out; }

        @Override
        public String rating() { return Supply.fmt(this.maxNewtons(), "N"); }

        public ThrusterTE() { this(Kind.THRUSTER); }

        double newtonsNow() { return this.newtons; }

        double maxNewtons() {
            double n = Gizmos.Conf.thrusterNewtons * this.kind.thrust;
            n *= PROP_MUL[this.upTier(0)];
            if (this.oxidized) n *= 1.25;
            return n;
        }

        public boolean hasHaunting() { return this.hasUp(3); }

        boolean hasUp(int u) { return codeKind(this.up1) == u || codeKind(this.up2) == u; }

        /** best tier fitted of upgrade kind u (0 = none) */
        int upTier(int u) { return Math.max(codeKind(this.up1) == u ? codeTier(this.up1) : 0, codeKind(this.up2) == u ? codeTier(this.up2) : 0); }

        /** oxidized solid fuel burn-ticks left (counts as oxidized without a Fuel Oxidizer); creative fuel never runs out */
        double oxFuel;
        boolean creativeFuel;

        @Override
        protected void serverTick() {
            long t = this.world.getTotalWorldTime();
            EnumFacing nozzle = this.facing();
            this.push = nozzle.getOpposite();
            PhysicsObject ship = this.ship();
            Flight fc = ship == null ? null : Flight.of(ship, t);
            Double g = fc == null ? null : fc.group(this.cfg.text("group"), t);
            if (fc != null) {
                if (g == null && this.autoEngine(t)) {         // a node-graph group / manual thruster is not the computer's to use
                    double n = this.maxNewtons() * this.cfg.get("limit") / 100.0;
                    fc.capacity(t, this.push.getIndex(), n);
                    fc.engine(t, this.pos, this.push, n);
                }
                fc.keys = nl.melonstudios.create.aeronautics.GizmoBridge.shipKeys(ship, t);       // a plain core helm flies our thrusters too
            }
            if (++this.oxScan >= 20) { this.oxScan = 0; this.oxidizer = findOxidizer(this.world, this.pos); }

            // ---------------- wanted level
            double want = MathHelper.clamp(this.wantLevel(fc, g, t), 0, 1) * this.cfg.get("limit") / 100.0;

            // ---------------- fuel / energy
            final double asked = want;                                   // what we ask the bus for (not what a brown-out leaves us)
            this.elec.capacity = this.electric() ? this.kind.battery : 2000;
            this.elec.ratedV = this.electric() ? 230 : 24;               // bus nominal (an inlet's 230 V is full power, not a brown-out)
            double watts = Gizmos.Conf.beamWatts * this.kind.watts;
            boolean igniterPower = !this.elec.needed() || this.elec.draw(this.cfg.on("igniter") ? 50 : 0) > 0.5 || !this.cfg.on("igniter");
            if (want > 0.001 && Gizmos.Conf.thrustersNeedFuel && !this.kind.creative) {
                if (this.electric()) {
                    int legacy = this.energy.take((int) Math.ceil(watts / 20 * want));      // FE left in from before
                    if (legacy > 0) this.elec.receiveEnergy(legacy, false);
                    if (this.elec.needed()) {
                        double frac = this.elec.draw(watts * want);
                        double v = this.elec.volts <= 0 ? 0 : this.elec.volts / this.elec.ratedV;      // brown-out: less volts, less push
                        want *= frac * MathHelper.clamp(v, 0, 1);
                    }
                } else {
                    if (this.creativeFuel && this.fuelSlot.getItem() != Parity.CREATIVE_OX) this.creativeFuel = false;
                    this.oxidized = this.creativeFuel || this.oxFuel > 0 || this.oxidizer != null && drawOxidizer(this.world, this.oxidizer, want);
                    boolean solid = this.creativeFuel || this.fuel > 0 || !this.fuelSlot.isEmpty();
                    double full = Gizmos.Conf.fuelMbPerTick * this.kind.fuel * PROP_MUL[this.upTier(0)] / (this.oxidized ? 2 : 1);
                    double liquid = this.burner.burn(this.world, this.pos, ship, this.cfg, want, full, igniterPower, solid);
                    if (!Double.isNaN(liquid)) want *= liquid;
                    else {                                                   // no liquid fuel: the furnace-fuel slot (old builds keep working)
                        double rate = Gizmos.Conf.fuelPerTick * this.kind.fuel * want * PROP_MUL[this.upTier(0)] / (this.oxidized ? 2 : 1);
                        if (this.creativeFuel) this.fuel = Math.max(this.fuel, rate * 2);
                        if (this.fuel < rate) this.refuel();
                        if (this.oxFuel > 0) this.oxFuel = Math.max(0, this.oxFuel - rate);
                        if (this.fuel < rate) want = this.fuel > 0 ? want * this.fuel / rate : 0;
                        this.fuel = Math.max(0, this.fuel - rate);
                    }
                }
            } else {
                this.oxidized = false;
                if (!this.electric() && !this.kind.creative) this.burner.burn(this.world, this.pos, ship, this.cfg, 0, 1, igniterPower, false);
            }
            this.elec.tick(this.world, this.pos, ship, this.cfg, this.kind.creative ? 0 : this.electric() ? watts * Math.max(0.05, asked) : this.cfg.on("igniter") ? 50 : 0);
            if (++this.histSync >= 20) { this.histSync = 0; this.sync(); }
            this.out = (float) want;
            this.newtons = this.maxNewtons() * want;
            int q = Math.round(this.out * 20) + (this.oxidized ? 100 : 0);
            if (q != this.syncOut) { this.syncOut = q; this.sync(); }

            // ---------------- exhaust
            if (this.out > 0.05 && t % 5 == 0) this.exhaust(nozzle);
        }

        /** flown by the flight computer (registers its push with it) */
        protected boolean autoEngine(long t) { return this.cfg.get("control") == 0; }

        /** wanted level 0..1 before the limit */
        protected double wantLevel(@Nullable Flight fc, @Nullable Double g, long t) {
            int mode = this.cfg.get("control");
            int rs = this.redstone();
            if (g != null) return g;
            if (mode == 2) return 1;
            if (mode == 1) return rs / 15.0;
            if (mode == 3) return Base.signal(this.world, this.pos, Base.freq(this.link1, this.link2)) / 15.0;
            return fc != null && fc.active(t) ? fc.level(this.pos, this.push) : rs / 15.0;
        }

        private void refuel() {
            if (this.fuelSlot.isEmpty()) return;
            if (this.fuelSlot.getItem() == Parity.CREATIVE_OX) { this.creativeFuel = true; this.fuel += 1600; return; }
            int burn = TileEntityFurnace.getItemBurnTime(this.fuelSlot);
            if (burn <= 0) return;
            this.fuel += burn;
            if (this.fuelSlot.getItem() == Parity.OX_FUEL) this.oxFuel += burn;
            Item container = this.fuelSlot.getItem().getContainerItem(this.fuelSlot).getItem();
            this.fuelSlot.shrink(1);
            if (this.fuelSlot.isEmpty() && container == Items.BUCKET) this.fuelSlot = new ItemStack(Items.BUCKET);
            this.markDirty();
        }

        public double plumeLength() {
            double base = this.kind == Kind.BEAM ? this.kind.plume : this.lens ? this.kind.plume * 0.75 : this.kind.plume;   // ION (lens) beam ~4.5 blocks
            return base * this.out * this.cfg.get("length") / 100.0;
        }

        /** what is in the plume: items get processed (upgrades), living things burn / get pushed */
        private void exhaust(EnumFacing nozzle) {
            double len = this.plumeLength();
            if (len < 0.5) return;
            Vec3d c = ShipSpace.center(this.world, this.pos);
            Vec3d d = this.worldNozzle(nozzle);
            double w = this.lens ? 0.35 : 0.6;
            Vec3d a = c.add(d.scale(0.5)), b = c.add(d.scale(0.5 + len));
            AxisAlignedBB box = new AxisAlignedBB(a.x, a.y, a.z, b.x, b.y, b.z).grow(w);
            for (Entity e : this.world.getEntitiesWithinAABB(Entity.class, box)) {
                if (e instanceof EntityItem) this.process((EntityItem) e);
                else if (e instanceof EntityLivingBase && this.cfg.on("damage")) {
                    if (this.electric()) e.attackEntityFrom(DamageSource.IN_FIRE, 4);
                    else e.setFire(3);
                    e.addVelocity(d.x * 0.15 * this.out, d.y * 0.15 * this.out, d.z * 0.15 * this.out);
                    e.velocityChanged = true;
                }
            }
        }

        /** world-space nozzle direction (a ship turns it) */
        Vec3d worldNozzle(EnumFacing nozzle) {
            Vec3d c = ShipSpace.center(this.world, this.pos);
            Vec3d o = ShipSpace.center(this.world, this.pos.offset(nozzle));
            return o.subtract(c).normalize();
        }

        private void process(EntityItem item) {
            int kind = this.hasUp(1) ? 1 : this.hasUp(2) ? 2 : this.hasUp(3) ? 3 : -1;
            if (kind < 0) return;
            NBTTagCompound d = item.getEntityData();
            int n = d.getInteger("GizmoExhaust") + 5;
            if (n < PROC_TICKS[this.upTier(kind)]) { d.setInteger("GizmoExhaust", n); return; }
            d.removeTag("GizmoExhaust");
            ItemStack in = item.getItem();
            ItemStack res = result(in, kind);
            if (res.isEmpty()) return;
            ItemStack outStack = res.copy();
            outStack.setCount(Math.min(64, res.getCount() * in.getCount()));
            item.setItem(outStack);
            this.world.spawnParticle(EnumParticleTypes.SMOKE_LARGE, item.posX, item.posY + 0.2, item.posZ, 0, 0.05, 0);
        }

        static ItemStack result(ItemStack in, int kind) {
            if (kind == 3) {
                Block b = Block.getBlockFromItem(in.getItem());
                if (b == Blocks.COBBLESTONE || b == Blocks.STONE) return new ItemStack(Blocks.NETHERRACK);
                if (b == Blocks.SAND) return new ItemStack(Blocks.SOUL_SAND);
                if (b == Blocks.STONEBRICK) return new ItemStack(Blocks.NETHER_BRICK);
                if (in.getItem() == Items.POTATO) return new ItemStack(Items.POISONOUS_POTATO);
                if (in.getItem() == Items.BONE) return new ItemStack(Items.COAL, 1, 1);
                if (in.getItem() == Items.GOLD_NUGGET) return new ItemStack(Items.GLOWSTONE_DUST);
                return ItemStack.EMPTY;
            }
            ItemStack r = FurnaceRecipes.instance().getSmeltingResult(in);
            if (r.isEmpty()) return ItemStack.EMPTY;
            if (kind == 2 && !(r.getItem() instanceof ItemFood)) return ItemStack.EMPTY;
            return r;
        }

        // ---------------- physics thread
        @Override
        public void physics(AeroForces.Phys p) {
            double n = this.newtons;
            if (n <= 0 || this.isInvalid()) return;
            EnumFacing f = this.push;
            Vector3d at = new Vector3d(this.pos.getX() + 0.5, this.pos.getY() + 0.5, this.pos.getZ() + 0.5);
            p.pushLocal(at, new Vector3d(f.getFrontOffsetX() * n, f.getFrontOffsetY() * n, f.getFrontOffsetZ() * n));
        }

        // ---------------- client
        @Override
        protected void clientTick() {
            this.elec.capacity = this.electric() ? this.kind.battery : 2000;
            this.elec.ratedV = this.electric() ? 230 : 24;
            this.prevOut = this.out;
            if (this.out < 0.02 || !this.cfg.on("plume")) return;
            Gizmos.proxy.thrusterFx(this);
        }

        // ---------------- interaction
        ItemStack link1 = ItemStack.EMPTY, link2 = ItemStack.EMPTY;

        @Override
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) {
            Item i = held.getItem();
            if (i instanceof GItems.Upgrade) {
                int code = ((GItems.Upgrade) i).index, u = codeKind(code);
                if (this.electric() && u != 0) return -1;
                if (this.world.isRemote) return 1;
                if (this.hasUp(u)) {                                       // a higher tier swaps out the fitted one
                    boolean first = codeKind(this.up1) == u;
                    int old = first ? this.up1 : this.up2;
                    if (codeTier(code) <= codeTier(old)) { Base.say(p, "gizmos.msg.upgrade_has"); return 1; }
                    if (first) this.up1 = code; else this.up2 = code;
                    p.inventory.placeItemBackInInventory(this.world, new ItemStack(GItems.UPGRADES[old]));
                } else if (this.up1 < 0) this.up1 = code; else if (this.up2 < 0) this.up2 = code; else { Base.say(p, "gizmos.msg.upgrade_full"); return 1; }
                if (!p.capabilities.isCreativeMode) held.shrink(1);
                this.sync();
                return 1;
            }
            if (i == GItems.THRUSTER_LENS && !this.lens) {
                if (!this.world.isRemote) { this.lens = true; if (!p.capabilities.isCreativeMode) held.shrink(1); this.sync(); }
                return 1;
            }
            if (i == Parity.DYE_APPLICATOR) {                      // applicator: picks its colour, never used up
                if (!this.world.isRemote) { this.dye = Parity.applicatorColor(held); this.sync(); }
                return 1;
            }
            if (i == Items.DYE) {
                if (!this.world.isRemote) { this.dye = EnumDyeColor.byDyeDamage(held.getMetadata()).getColorValue(); this.sync(); }
                return 1;
            }
            if (i == Items.GLOWSTONE_DUST) {          // glow ink in 1.12: glowstone resets to the flame look
                if (!this.world.isRemote) { this.dye = -1; this.sync(); }
                return 1;
            }
            if (p.isSneaking() && held.isEmpty()) {
                if (this.world.isRemote) return 1;
                for (int u : new int[]{this.up1, this.up2}) if (u >= 0) p.inventory.placeItemBackInInventory(this.world, new ItemStack(GItems.UPGRADES[u]));
                if (this.lens) p.inventory.placeItemBackInInventory(this.world, new ItemStack(GItems.THRUSTER_LENS));
                if (!this.fuelSlot.isEmpty()) p.inventory.placeItemBackInInventory(this.world, this.fuelSlot);
                this.fuelSlot = ItemStack.EMPTY;
                this.up1 = this.up2 = -1;
                this.lens = false;
                this.sync();
                Base.say(p, "gizmos.msg.thruster_emptied");
                return 1;
            }
            if (!this.electric() && (TileEntityFurnace.getItemBurnTime(held) > 0 || held.getItem() == Parity.CREATIVE_OX)) {
                if (this.world.isRemote) return 1;
                ItemStack rest = this.insertItem(0, held.copy(), false);
                if (!p.capabilities.isCreativeMode) p.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, rest);
                return 1;
            }
            if (this.cfg.get("control") == 3 && !held.isEmpty() && p.isSneaking()) {      // link mode: set the frequency
                if (this.world.isRemote) return 1;
                if (hy > 0.5) this.link1 = held.copy().splitStack(1); else this.link2 = held.copy().splitStack(1);
                this.sync();
                Base.say(p, "gizmos.msg.freq_set", held.getDisplayName());
                return 1;
            }
            return 0;
        }

        @Override
        protected void broken() {
            if (!this.fuelSlot.isEmpty()) Block.spawnAsEntity(this.world, this.pos, this.fuelSlot);
            for (int u : new int[]{this.up1, this.up2}) if (u >= 0) Block.spawnAsEntity(this.world, this.pos, new ItemStack(GItems.UPGRADES[u]));
            if (this.lens) Block.spawnAsEntity(this.world, this.pos, new ItemStack(GItems.THRUSTER_LENS));
        }

        @Override
        protected int comparator() { return Math.round(this.out * 15); }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.thrust", String.format("%.1f kN", this.maxNewtons() * this.out / 1000), this.out));
            if (this.electric()) out.add(new Line("gizmos.read.energy", this.energy.getEnergyStored() + " FE", this.energy.getEnergyStored() / (float) this.energy.getMaxEnergyStored()));
            if (!this.electric() && this.burner.tank.getFluidAmount() > 0)
                out.add(new Line("gizmos.read.tank", this.burner.tank.getFluid().getLocalizedName() + " " + this.burner.tank.getFluidAmount() + "/" + this.burner.tank.getCapacity() + " mB",
                        this.burner.tank.getFluidAmount() / (float) this.burner.tank.getCapacity()));
            if (!this.electric()) out.add(new Line("gizmos.read.burner", this.burner.state.name().toLowerCase(java.util.Locale.ROOT)
                    + String.format(" %.1f mB/s", this.burner.flow * 20), -1));
            if (this.electric()) out.add(new Line("gizmos.read.power", Supply.fmt(this.elec.gotW, "W") + " @ " + Supply.fmt(this.elec.volts, "V")
                    + (this.cfg.on("tripped") ? " TRIPPED" : this.elec.grandfathered ? " (no bus)" : ""), (float) this.elec.met));
            if (this.electric()) { }
            else out.add(new Line("gizmos.read.fuel", (int) (this.fuel / 20) + " s + " + this.fuelSlot.getCount() + "x " + (this.fuelSlot.isEmpty() ? "-" : this.fuelSlot.getDisplayName()),
                    (float) Math.min(1, (this.fuel + this.fuelSlot.getCount() * 1600.0) / (64 * 1600.0))));
            StringBuilder s = new StringBuilder();
            for (int u : new int[]{this.up1, this.up2}) if (u >= 0) s.append(UPGRADES[codeKind(u)]).append(" T").append(codeTier(u)).append(' ');
            if (this.lens) s.append("lens ");
            if (this.oxidized) s.append(this.creativeFuel ? "creative oxidized" : this.oxFuel > 0 ? "oxidized fuel" : "oxidized");
            if (s.length() > 0) out.add(new Line("gizmos.read.upgrades", s.toString().trim(), -1));
        }

        // ---------------- fuel slot (hoppers, funnels)
        @Override
        public int getSlots() { return this.electric() ? 0 : 1; }

        @Override
        public ItemStack getStackInSlot(int slot) { return this.fuelSlot; }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (stack.isEmpty() || TileEntityFurnace.getItemBurnTime(stack) <= 0 && stack.getItem() != Parity.CREATIVE_OX) return stack;
            if (!this.fuelSlot.isEmpty() && !ItemStack.areItemsEqual(this.fuelSlot, stack)) return stack;
            int room = Math.min(64, stack.getMaxStackSize()) - this.fuelSlot.getCount();
            int n = Math.min(room, stack.getCount());
            if (n <= 0) return stack;
            if (!simulate) {
                if (this.fuelSlot.isEmpty()) { this.fuelSlot = stack.copy(); this.fuelSlot.setCount(n); }
                else this.fuelSlot.grow(n);
                this.markDirty();
            }
            ItemStack rest = stack.copy();
            rest.shrink(n);
            return rest;
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (this.fuelSlot.getItem() != Items.BUCKET) return ItemStack.EMPTY;
            ItemStack r = this.fuelSlot.copy();
            if (!simulate) this.fuelSlot = ItemStack.EMPTY;
            return r;
        }

        @Override
        public int getSlotLimit(int slot) { return 64; }

        @Override
        public boolean hasCapability(Capability<?> cap, @Nullable EnumFacing f) {
            if (cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY) return !this.electric();
            if (cap == CapabilityEnergy.ENERGY) return true;
            if (cap == net.minecraftforge.fluids.capability.CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY) return !this.electric() && (f == null || f != this.facing());
            return super.hasCapability(cap, f);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> cap, @Nullable EnumFacing f) {
            if (cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY && !this.electric()) return (T) this;
            if (cap == CapabilityEnergy.ENERGY) return (T) this.elec;
            if (cap == net.minecraftforge.fluids.capability.CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY && !this.electric() && (f == null || f != this.facing())) return (T) this.burner.tank;
            return super.getCapability(cap, f);
        }

        @Override
        protected void saveMore(NBTTagCompound t) {
            t.setDouble("Fuel", this.fuel);
            Base.writeStack(t, "Slot", this.fuelSlot);
            t.setInteger("Up1", this.up1);
            t.setInteger("Up2", this.up2);
            t.setBoolean("Lens", this.lens);
            t.setInteger("Dye", this.dye);
            t.setFloat("Out", this.out);
            t.setBoolean("Ox", this.oxidized);
            t.setDouble("OxFuel", this.oxFuel);
            t.setInteger("FE", this.energy.getEnergyStored());
            Base.writeStack(t, "L1", this.link1);
            Base.writeStack(t, "L2", this.link2);
            this.burner.save(t);
            this.burner.saveHistory(t);
            this.elec.save(t);
            this.elec.saveHistory(t);
        }

        @Override
        protected void loadMore(NBTTagCompound t) {
            this.fuel = t.getDouble("Fuel");
            this.fuelSlot = Base.readStack(t, "Slot");
            this.up1 = t.hasKey("Up1") ? t.getInteger("Up1") : -1;
            this.up2 = t.hasKey("Up2") ? t.getInteger("Up2") : -1;
            this.lens = t.getBoolean("Lens");
            this.dye = t.hasKey("Dye") ? t.getInteger("Dye") : -1;
            this.out = t.getFloat("Out");
            this.oxidized = t.getBoolean("Ox");
            this.oxFuel = t.getDouble("OxFuel");
            this.energy.set(t.getInteger("FE"));
            this.link1 = Base.readStack(t, "L1");
            this.link2 = Base.readStack(t, "L2");
            this.burner.load(t);
            this.elec.load(t);
        }
    }

    public static class MiniThrusterTE extends ThrusterTE {
        public MiniThrusterTE() { super(Kind.MINI); }
    }

    public static class BeamThrusterTE extends ThrusterTE {
        public BeamThrusterTE() { super(Kind.BEAM); }
    }

    /** a full Thruster's push in the Mini Thruster's body (burns 15 % more fuel for it) */
    public static class SmallThrusterTE extends ThrusterTE {
        public SmallThrusterTE() { super(Kind.SMALL); }
    }

    /** a Thruster whose plume cycles the rainbow and throws firework sparks */
    public static class CelebrationThrusterTE extends ThrusterTE {
        public CelebrationThrusterTE() { super(Kind.CELEBRATION); }
    }

    // ================================================================== fuel oxidizer
    /** finds the nearest Fuel Oxidizer within 4 blocks (same ship / ground) */
    @Nullable
    static BlockPos findOxidizer(net.minecraft.world.World w, BlockPos at) {
        for (BlockPos p : BlockPos.getAllInBoxMutable(at.add(-4, -4, -4), at.add(4, 4, 4)))
            if (w.getTileEntity(p) instanceof OxidizerTE) return p.toImmutable();
        return null;
    }

    static boolean drawOxidizer(net.minecraft.world.World w, BlockPos p, double amount) {
        TileEntity te = w.getTileEntity(p);
        if (!(te instanceof OxidizerTE)) return false;
        OxidizerTE o = (OxidizerTE) te;
        if (o.units < amount) return false;
        o.units -= amount;
        o.markDirty();
        return true;
    }

    static final Map<Item, Integer> OXIDIZERS = new HashMap<>();

    static {
        OXIDIZERS.put(Items.GUNPOWDER, 400);
        OXIDIZERS.put(Items.BLAZE_POWDER, 800);
        OXIDIZERS.put(Items.SUGAR, 150);
        OXIDIZERS.put(Items.REDSTONE, 250);
    }

    /** stores oxidizer (gunpowder / blaze powder / redstone / sugar): nearby thrusters burn twice as long and push 25% harder */
    public static class OxidizerTE extends GTE implements IItemHandler {
        double units;
        static final double MAX = 64 * 800;
        private int shown = -1;

        public OxidizerTE() { super(); }

        @Override
        protected void serverTick() {
            int s = (int) (this.units * 15 / MAX);
            if (s != this.shown) { this.shown = s; this.sync(); this.world.updateComparatorOutputLevel(this.pos, this.getBlockType()); }
        }

        /** coal / charcoal soaked in 400 u of oxidizer comes out as Scorching Oxidized Solid Fuel */
        static final int SOAK = 400;
        ItemStack made = ItemStack.EMPTY;

        static boolean soakable(ItemStack st) { return st.getItem() == Items.COAL; }

        @Override
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) {
            if (soakable(held)) {
                if (this.world.isRemote) return 1;
                if (this.units < SOAK) { Base.say(p, "gizmos.msg.oxidizer_low", SOAK); return 1; }
                this.units -= SOAK;
                if (!p.capabilities.isCreativeMode) held.shrink(1);
                p.inventory.placeItemBackInInventory(this.world, Parity.scorching(this.world));
                this.world.playSound(null, this.pos, net.minecraft.init.SoundEvents.BLOCK_FIRE_EXTINGUISH, net.minecraft.util.SoundCategory.BLOCKS, 0.6F, 1.4F);
                this.markDirty();
                return 1;
            }
            if (held.isEmpty() && !this.made.isEmpty()) {
                if (!this.world.isRemote) { p.inventory.placeItemBackInInventory(this.world, this.made); this.made = ItemStack.EMPTY; this.markDirty(); }
                return 1;
            }
            if (!OXIDIZERS.containsKey(held.getItem())) return 0;
            if (!this.world.isRemote) {
                ItemStack r = this.insertItem(0, held.copy(), false);
                if (!p.capabilities.isCreativeMode) p.setHeldItem(net.minecraft.util.EnumHand.MAIN_HAND, r);
            }
            return 1;
        }

        @Override
        protected int comparator() { return (int) Math.ceil(this.units * 15 / MAX); }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.oxidizer", (int) this.units + " u", (float) (this.units / MAX)));
            if (!this.made.isEmpty()) out.add(new Line("gizmos.read.made", this.made.getCount() + "x " + this.made.getDisplayName(), -1));
        }

        @Override
        public int getSlots() { return 1; }

        @Override
        public ItemStack getStackInSlot(int slot) { return this.made; }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (soakable(stack)) {                                      // funnels / hoppers: one coal at a time into the output slot
                if (this.units < SOAK || this.made.getCount() >= 16) return stack;
                if (!simulate) {
                    this.units -= SOAK;
                    if (this.made.isEmpty()) this.made = Parity.scorching(this.world); else this.made.grow(1);
                    this.markDirty();
                }
                ItemStack r = stack.copy();
                r.shrink(1);
                return r;
            }
            Integer per = OXIDIZERS.get(stack.getItem());
            if (per == null) return stack;
            int n = (int) Math.min(stack.getCount(), (MAX - this.units) / per);
            if (n <= 0) return stack;
            if (!simulate) { this.units += n * per; this.markDirty(); }
            ItemStack r = stack.copy();
            r.shrink(n);
            return r;
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (this.made.isEmpty() || amount <= 0) return ItemStack.EMPTY;
            ItemStack r = this.made.copy();
            r.setCount(Math.min(amount, r.getCount()));
            if (!simulate) { this.made.shrink(r.getCount()); this.markDirty(); }
            return r;
        }

        @Override
        public int getSlotLimit(int slot) { return 64; }

        @Override
        public boolean hasCapability(Capability<?> cap, @Nullable EnumFacing f) { return cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY || super.hasCapability(cap, f); }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> cap, @Nullable EnumFacing f) { return cap == CapabilityItemHandler.ITEM_HANDLER_CAPABILITY ? (T) this : super.getCapability(cap, f); }

        @Override
        protected void saveMore(NBTTagCompound t) { t.setDouble("Units", this.units); Base.writeStack(t, "Made", this.made); }

        @Override
        protected void loadMore(NBTTagCompound t) { this.units = t.getDouble("Units"); this.made = Base.readStack(t, "Made"); }

        @Override
        protected void broken() { if (!this.made.isEmpty()) Block.spawnAsEntity(this.world, this.pos, this.made); }
    }

    // ================================================================== RCS thruster
    /**
     * Four horizontal reaction-control nozzles, driven by a shaft from below (no fuel: |RPM| / 256 of full force).
     * A nozzle with a Redstone Link frequency (sneak-click its side holding the item; two clicks = two items) fires on
     * that signal; the others are AUTO: the flight computer's strafe / brake demand and yaw demand.
     */
    public static class RcsTE extends TileEntityKinetic implements AeroForces.Source, Cfg.Holder, Base.Readable {
        final Cfg cfg = new Cfg(Cfg.i("limit", 0, 100, 100), Cfg.b("yaw", true), Cfg.b("translate", true));

        /** 0..1 of full nozzle force: shaft RPM / 256 (the creative one runs on nothing) */
        double drive() { return Math.min(1, Math.abs(this.getSpeed()) / 256.0); }
        /** per horizontal nozzle (EnumFacing horizontal index): two frequency items */
        final ItemStack[] freq = new ItemStack[8];
        /** nozzle levels 0..1 (server), and as last sent to clients for the puffs */
        final double[] level = new double[4];
        public final float[] shown = new float[4];
        volatile double[] newtons = new double[4];
        private final int[] sent = new int[4];

        public RcsTE() { java.util.Arrays.fill(this.freq, ItemStack.EMPTY); }

        @Override
        public Cfg cfg() { return this.cfg; }

        @Override
        public BlockPos cfgPos() { return this.pos; }

        @Override
        public void cfgChanged() { this.sync(); }

        @Override
        public void writePacket(com.melonstudios.melonlib.network.TrackedByteBuf buf) throws java.io.IOException {
            super.writePacket(buf);
            Kinetics.writeTag(buf, this.cfg.write());
        }

        @Override
        public void readPacket(io.netty.buffer.ByteBuf buf) throws java.io.IOException {
            super.readPacket(buf);
            this.cfg.read(Kinetics.readTag(buf));
        }

        @Override
        public void tick() {
            super.tick();
            if (this.world.isRemote) {
                for (int i = 0; i < 4; i++) if (this.shown[i] > 0.05f) Gizmos.proxy.rcsFx(this, EnumFacing.getHorizontal(i), this.shown[i]);
                return;
            }
            long t = this.world.getTotalWorldTime();
            PhysicsObject ship = nl.melonstudios.create.aeronautics.GizmoBridge.ship(this.world, this.pos);
            Flight fc = ship == null ? null : Flight.of(ship, t);
            double full = Gizmos.Conf.rcsNewtons * this.drive() * this.cfg.get("limit") / 100.0;
            Vector3dc com = ship == null || ship.getInertiaData() == null ? null : ship.getInertiaData().getGameTickCenterOfMass();
            double[] n = new double[4];
            for (int i = 0; i < 4; i++) {
                EnumFacing nozzle = EnumFacing.getHorizontal(i), push = nozzle.getOpposite();
                LinkFrequency f = Base.freq(this.freq[i * 2], this.freq[i * 2 + 1]);
                double lv = 0;
                if (f != LinkFrequency.EMPTY) lv = Base.signal(this.world, this.pos, f) / 15.0;
                else if (fc != null && fc.active(t)) {
                    if (this.cfg.on("translate")) lv = fc.binLevel(push);
                    if (this.cfg.on("yaw") && com != null) {
                        // torque about +Y of a push at the nozzle: (r x d).y = rz*dx - rx*dz
                        double rx = this.pos.getX() + 0.5 + nozzle.getFrontOffsetX() * 0.5 - com.x(), rz = this.pos.getZ() + 0.5 + nozzle.getFrontOffsetZ() * 0.5 - com.z();
                        double ty = rz * push.getFrontOffsetX() - rx * push.getFrontOffsetZ();
                        if (Math.abs(ty) > 0.25 && Math.signum(ty) == Math.signum(fc.rcsYaw)) lv += Math.abs(fc.rcsYaw);
                    }
                    if (fc != null) fc.capacity(t, push.getIndex(), full);
                }
                lv = MathHelper.clamp(lv, 0, 1);
                this.level[i] = lv;
                n[i] = lv * full;
                int q = full <= 0 ? 0 : (int) Math.round(lv * 10);
                // block events are one-shot: send again now and then, a client that came later must see the puffs too
                if (q != this.sent[i] || (q > 0 && t % 40 == 0)) { this.sent[i] = q; this.world.addBlockEvent(this.pos, this.getBlockType(), i, q); }
            }
            this.newtons = n;
        }

        @Override
        public boolean receiveClientEvent(int id, int type) {
            if (id >= 0 && id < 4) { this.shown[id] = type / 10f; return true; }
            return super.receiveClientEvent(id, type);
        }

        @Override
        public void physics(AeroForces.Phys p) {
            double[] n = this.newtons;
            for (int i = 0; i < 4; i++) {
                if (n[i] <= 0) continue;
                EnumFacing nozzle = EnumFacing.getHorizontal(i), push = nozzle.getOpposite();
                Vector3d at = new Vector3d(this.pos.getX() + 0.5 + nozzle.getFrontOffsetX() * 0.5, this.pos.getY() + 0.5, this.pos.getZ() + 0.5 + nozzle.getFrontOffsetZ() * 0.5);
                p.pushLocal(at, new Vector3d(push.getFrontOffsetX() * n[i], 0, push.getFrontOffsetZ() * n[i]));
            }
        }

        /** sneak-click a side holding an item: that nozzle's frequency (upper half = 1st item, lower = 2nd); empty hand clears */
        public boolean configure(EntityPlayer p, ItemStack held, EnumFacing side, float hy) {
            if (side.getAxis() == EnumFacing.Axis.Y) return false;
            int i = side.getHorizontalIndex();
            if (held.isEmpty()) { this.freq[i * 2] = ItemStack.EMPTY; this.freq[i * 2 + 1] = ItemStack.EMPTY; }
            else this.freq[i * 2 + (hy > 0.5 ? 0 : 1)] = held.copy().splitStack(1);
            this.markDirty();
            Base.say(p, held.isEmpty() ? "gizmos.msg.rcs_auto" : "gizmos.msg.freq_set", side.getName(), held.getDisplayName());
            return true;
        }

        @Override
        public void readout(List<Line> out) {
            double full = Gizmos.Conf.rcsNewtons * this.drive();
            for (int i = 0; i < 4; i++) {
                EnumFacing f = EnumFacing.getHorizontal(i);
                boolean link = !this.freq[i * 2].isEmpty() || !this.freq[i * 2 + 1].isEmpty();
                float lv = this.world.isRemote ? this.shown[i] : (float) this.level[i];
                out.add(new Line("gizmos.read.nozzle", f.getName() + (link ? " link " : " auto ") + String.format("%.1f kN", full * lv / 1000), lv));
            }
        }

        @Override
        public NBTTagCompound writeToNBT(NBTTagCompound t) {
            super.writeToNBT(t);
            t.setTag("Cfg", this.cfg.write());
            for (int i = 0; i < 8; i++) Base.writeStack(t, "F" + i, this.freq[i]);
            return t;
        }

        @Override
        public void readFromNBT(NBTTagCompound t) {
            super.readFromNBT(t);
            this.cfg.read(t.getCompoundTag("Cfg"));
            for (int i = 0; i < 8; i++) this.freq[i] = Base.readStack(t, "F" + i);
        }
    }

    /** an FE buffer the tile itself can drain / set */
    /** Creative RCS Thruster: self-powered, full nozzle force without a shaft */
    public static class CreativeRcsTE extends RcsTE {
        @Override
        double drive() { return 1; }
    }

    public static class Battery extends EnergyStorage {
        public Battery(int cap, int in, int out) { super(cap, in, out); }

        public int take(int n) {
            int u = Math.min(this.energy, Math.max(0, n));
            this.energy -= u;
            return u;
        }

        public int give(int n) {
            int u = Math.min(this.capacity - this.energy, Math.max(0, n));
            this.energy += u;
            return u;
        }

        public void set(int e) { this.energy = Math.max(0, Math.min(this.capacity, e)); }
    }
}
