package com.pride.gizmos;

import net.minecraft.init.SoundEvents;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import net.minecraftforge.energy.CapabilityEnergy;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.valkyrienskies.mod.common.ships.ship_world.PhysicsObject;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Real supply lines for our flight hardware (requested feature): liquid fuel that comes down pipes, electricity that comes
 * down cables. Own design, nothing taken from Flight Control / Gadgets & Gizmos.
 * <ul>
 * <li>{@link Burner}: a fuel tank on the engine (Create pipes / any fluid pipe fill it) or the ship's own tanks, a fuel
 * table (kerosene, diesel, ethanol, oil ... by fluid name), mixture (lean = less thrust, more efficient; rich = a bit more
 * thrust, much thirstier, smoky), flow limit, and real failure: low fuel warning, sputtering when the line can't keep up,
 * flame-out when it runs dry, relight (needs the igniter powered when the ship has a bus) once fuel is back.</li>
 * <li>{@link Elec}: an energy buffer per machine with a demand in watts, rated voltage, priority, breaker. The ship's
 * {@link Bus} shares the power of its inlets (Power Grid inlet = real volts / amps through a Device Connector or power
 * cord; FE inlet = New Age connectors, andesite cable, any FE cable) by priority and parks surplus in Smart Batteries.
 * Machines also take FE straight in. Old worlds: a machine saved before this existed runs as before until a power
 * source is fitted on its ship (grandfathered).</li>
 * </ul>
 */
public final class Supply {
    private Supply() { }

    // ================================================================== fuel table
    public static final class Fuel {
        public final String name;
        /** thrust-seconds per mB relative to kerosene (1.0 = 1 mB/t at full thrust, Conf.fuelMbPerTick) */
        public final double impulse;
        /** MJ per bucket shown in the screen (energy density, for the stats line) */
        public final double mj;
        public final int flame;
        public final boolean smoky;

        Fuel(String name, double impulse, double mj, int flame, boolean smoky) {
            this.name = name; this.impulse = impulse; this.mj = mj; this.flame = flame; this.smoky = smoky;
        }
    }

    /** fluid name fragment -> fuel (first match wins); config can add / change entries */
    static final List<String[]> TABLE_DEFAULT = java.util.Arrays.asList(
            new String[]{"rocket", "Rocket fuel", "1.6", "48", "FFE0A0", "0"},
            new String[]{"hydrogen", "Hydrogen", "1.8", "34", "A0C8FF", "0"},
            new String[]{"kerosene", "Kerosene", "1.25", "35", "FFB050", "0"},
            new String[]{"jet", "Jet fuel", "1.25", "35", "FFB050", "0"},
            new String[]{"gasoline", "Gasoline", "1.1", "34", "FF9A40", "0"},
            new String[]{"petrol", "Petrol", "1.1", "34", "FF9A40", "0"},
            new String[]{"biodiesel", "Biodiesel", "0.95", "33", "FF8A30", "1"},
            new String[]{"diesel", "Diesel", "1.0", "36", "FF8A30", "1"},
            new String[]{"refined_fuel", "Refined fuel", "1.15", "36", "FFA040", "0"},
            new String[]{"fuel", "Fuel", "1.0", "34", "FF9A40", "0"},
            new String[]{"ethanol", "Ethanol", "0.8", "21", "80B0FF", "0"},
            new String[]{"biofuel", "Biofuel", "0.8", "21", "80B0FF", "0"},
            new String[]{"plantoil", "Plant oil", "0.55", "30", "FFC060", "1"},
            new String[]{"creosote", "Creosote", "0.4", "18", "FF7020", "1"},
            new String[]{"oil", "Crude oil", "0.35", "38", "FF6A20", "1"},
            new String[]{"lava", "Lava", "0.3", "10", "FF5010", "1"});

    @Nullable
    public static Fuel fuel(@Nullable Fluid f) {
        if (f == null) return null;
        String n = f.getName().toLowerCase(Locale.ROOT);
        for (String line : Gizmos.Conf.extraFuels) {           // "fragment=impulse" (config)
            int eq = line.indexOf('=');
            if (eq > 0 && n.contains(line.substring(0, eq).trim().toLowerCase(Locale.ROOT))) {
                double imp = 1;
                try { imp = Double.parseDouble(line.substring(eq + 1).trim()); } catch (NumberFormatException ignored) { }
                return new Fuel(f.getLocalizedName(new FluidStack(f, 1)), imp, 34 * imp, 0xFFB050, false);
            }
        }
        for (String[] r : TABLE_DEFAULT)
            if (n.contains(r[0])) return new Fuel(r[1], Double.parseDouble(r[2]), Double.parseDouble(r[3]), Integer.parseInt(r[4], 16), "1".equals(r[5]));
        return null;
    }

    /** a tank that only takes fuels */
    public static class FuelTank extends FluidTank {
        public FuelTank(int cap) { super(cap); }

        @Override
        public boolean canFillFluidType(FluidStack fs) { return fs != null && fuel(fs.getFluid()) != null; }
    }

    // ================================================================== burner (engines)
    public enum BurnState { OFF, RUNNING, LOW, STARVED, FLAMEOUT, IGNITING }

    /**
     * One engine's fuel side. Settings live in the engine's Cfg: "mixture" 70..130 %, "flow" max mB/s, "source" 0 engine
     * tank / 1 ship tanks / 2 both, "igniter" (needs bus power to relight).
     */
    public static final class Burner {
        public final FuelTank tank = new FuelTank(4000);
        public BurnState state = BurnState.OFF;
        /** mB per tick right now, fraction of the wanted fuel we got, ticks of relight left */
        public double flow, supplied = 1;
        int ignite, starvedTicks, warnTick;
        /** history (1 sample / s): thrust %, flow mB/s, fuel % */
        public final float[] hThrust = new float[60], hFlow = new float[60], hFuel = new float[60];
        public int hHead;
        private double accThrust, accFlow;
        private int accN;
        @Nullable
        public String lastFuel;
        private List<BlockPos> shipTanks = new ArrayList<>();
        private int scan;

        /** thrust multiplier for a mixture (fraction, 0.7..1.3) */
        public static double mixThrust(double m) { return m <= 1 ? 0.5 + 0.5 * m : 1 + 0.27 * (m - 1); }

        /**
         * Burn for one tick. @param want 0..1 throttle, @param fullFlow mB/t at full throttle with kerosene at 100 %,
         * @param solid furnace-fuel fallback available this tick (burn-ticks), @return the fraction of `want` delivered
         * (also multiplied by the mixture's thrust factor), and the solid fallback is used by the caller when this returns NaN.
         */
        public double burn(World w, BlockPos pos, @Nullable PhysicsObject ship, Cfg cfg, double want, double fullFlow, boolean powerForIgniter, boolean solidAvailable) {
            double mix = cfg.get("mixture") / 100.0;
            int source = cfg.get("source");
            double limit = cfg.get("flow") / 20.0;                       // mB/s -> mB/t
            if (ship != null && source > 0 && (this.scan-- <= 0)) { this.scan = 40; this.shipTanks = scanTanks(w, ship); }
            FluidStack in = this.tank.getFluid();
            Fuel f = in != null ? fuel(in.getFluid()) : null;
            if (f == null && source > 0) f = this.peekShip(w);
            if (want <= 0.001) {
                this.flow = 0;
                if (f == null && !solidAvailable && this.state != BurnState.FLAMEOUT) this.state = BurnState.OFF;   // a lit engine idles (pilot flame)
                this.sample(0, 0);
                return 0;
            }
            if (f == null) {
                if (solidAvailable) { this.state = BurnState.RUNNING; this.flow = 0; this.sample(want, 0); return Double.NaN; }
                this.flameOut(w, pos);
                this.sample(0, 0);
                return 0;
            }
            this.lastFuel = f.name;
            if (this.state == BurnState.FLAMEOUT || this.state == BurnState.OFF && this.ignite == 0) {
                if (cfg.on("igniter") && !powerForIgniter) { this.state = BurnState.FLAMEOUT; this.sample(0, 0); return 0; }
                this.state = BurnState.IGNITING;
                this.ignite = 20;
                w.playSound(null, pos, SoundEvents.ENTITY_BLAZE_SHOOT, SoundCategory.BLOCKS, 0.6F, 1.4F);
            }
            if (this.state == BurnState.IGNITING) {
                if (--this.ignite > 0) { this.flow = 0; this.sample(0, 0); return 0; }
                this.state = BurnState.RUNNING;
            }
            double need = fullFlow * want * mix / f.impulse;           // mB this tick
            double capped = Math.min(need, limit);
            double got = this.drain(w, capped, source);
            this.flow = got;
            this.supplied = need <= 0 ? 1 : got / need;
            double level = (this.tank.getFluidAmount() + this.shipAmount(w)) / (double) Math.max(1, this.tank.getCapacity());
            if (got <= 1e-6) { this.flameOut(w, pos); this.sample(0, 0); return 0; }
            if (this.supplied < 0.9) {
                this.starvedTicks++;
                this.state = BurnState.STARVED;
                if (w.rand.nextFloat() < 0.25F) {                        // sputter: the flame chokes now and then
                    this.supplied *= 0.3;
                    if (w instanceof net.minecraft.world.WorldServer)
                        ((net.minecraft.world.WorldServer) w).spawnParticle(EnumParticleTypes.SMOKE_LARGE, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 3, 0.2, 0.2, 0.2, 0.01);
                }
                if (this.starvedTicks > 100 && this.supplied < 0.2) { this.flameOut(w, pos); this.sample(0, 0); return 0; }
            } else {
                this.starvedTicks = 0;
                this.state = level < 0.1 ? BurnState.LOW : BurnState.RUNNING;
            }
            if (this.state == BurnState.LOW && w.getTotalWorldTime() - this.warnTick > 40) {
                this.warnTick = (int) w.getTotalWorldTime();
                w.playSound(null, pos, SoundEvents.BLOCK_NOTE_PLING, SoundCategory.BLOCKS, 0.5F, 2.0F);
            }
            if ((f.smoky || mix > 1.15) && w.rand.nextInt(4) == 0 && w instanceof net.minecraft.world.WorldServer)
                ((net.minecraft.world.WorldServer) w).spawnParticle(EnumParticleTypes.SMOKE_NORMAL, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 1, 0.2, 0.2, 0.2, 0.01);
            double delivered = Math.min(1, this.supplied) * mixThrust(mix);
            this.sample(want * delivered, got);
            return delivered;
        }

        void flameOut(World w, BlockPos pos) {
            if (this.state != BurnState.FLAMEOUT) {
                this.state = BurnState.FLAMEOUT;
                w.playSound(null, pos, SoundEvents.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, 1.0F, 0.7F);
                if (w instanceof net.minecraft.world.WorldServer)
                    ((net.minecraft.world.WorldServer) w).spawnParticle(EnumParticleTypes.SMOKE_LARGE, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 12, 0.3, 0.3, 0.3, 0.02);
            }
            this.flow = 0;
            this.supplied = 0;
        }

        void sample(double thrust, double flow) {
            this.accThrust += thrust;
            this.accFlow += flow;
            if (++this.accN >= 20) {
                this.hThrust[this.hHead] = (float) (this.accThrust / this.accN);
                this.hFlow[this.hHead] = (float) (this.accFlow);                     // mB in that second
                this.hFuel[this.hHead] = this.tank.getFluidAmount() / (float) this.tank.getCapacity();
                this.hHead = (this.hHead + 1) % 60;
                this.accThrust = this.accFlow = 0;
                this.accN = 0;
            }
        }

        @Nullable
        Fuel peekShip(World w) {
            for (BlockPos p : this.shipTanks) {
                IFluidHandler h = handler(w, p);
                if (h == null) continue;
                for (net.minecraftforge.fluids.capability.IFluidTankProperties t : h.getTankProperties()) {
                    FluidStack c = t.getContents();
                    Fuel f = c == null ? null : fuel(c.getFluid());
                    if (f != null && c.amount > 0) return f;
                }
            }
            return null;
        }

        int shipAmount(World w) {
            int n = 0;
            for (BlockPos p : this.shipTanks) {
                IFluidHandler h = handler(w, p);
                if (h != null) for (net.minecraftforge.fluids.capability.IFluidTankProperties t : h.getTankProperties()) {
                    FluidStack c = t.getContents();
                    if (c != null && fuel(c.getFluid()) != null) n += c.amount;
                }
            }
            return n;
        }

        /** take `mb` (fractional: whole mB drained, the rest carried) from the engine tank and/or the ship's tanks */
        private double carry;

        double drain(World w, double mb, int source) {
            this.carry += mb;
            int whole = (int) Math.floor(this.carry);
            if (whole <= 0) return (source != 1 && this.tank.getFluidAmount() > 0) || this.shipAmount(w) > 0 ? mb : 0;
            int got = 0;
            if (source != 1) {
                FluidStack d = this.tank.drain(whole, true);
                if (d != null) got += d.amount;
            }
            if (got < whole && source > 0) {
                for (BlockPos p : this.shipTanks) {
                    IFluidHandler h = handler(w, p);
                    if (h == null) continue;
                    FluidStack c = null;
                    for (net.minecraftforge.fluids.capability.IFluidTankProperties t : h.getTankProperties())
                        if (t.getContents() != null && fuel(t.getContents().getFluid()) != null) { c = t.getContents(); break; }
                    if (c == null) continue;
                    FluidStack d = h.drain(new FluidStack(c.getFluid(), whole - got), true);
                    if (d != null) got += d.amount;
                    if (got >= whole) break;
                }
            }
            this.carry -= got;
            if (got < whole) { double shortBy = whole - got; this.carry = 0; return Math.max(0, mb - shortBy); }
            return mb;
        }

        public void save(NBTTagCompound t) {
            t.setTag("Tank", this.tank.writeToNBT(new NBTTagCompound()));
            t.setInteger("Burn", this.state.ordinal());
            t.setDouble("Flow", this.flow);
            t.setDouble("Supplied", this.supplied);
            if (this.lastFuel != null) t.setString("FuelName", this.lastFuel);
        }

        public void saveHistory(NBTTagCompound t) {
            t.setTag("HT", floats(this.hThrust, this.hHead));
            t.setTag("HF", floats(this.hFlow, this.hHead));
            t.setTag("HU", floats(this.hFuel, this.hHead));
        }

        public void load(NBTTagCompound t) {
            this.tank.readFromNBT(t.getCompoundTag("Tank"));
            this.state = BurnState.values()[MathHelper.clamp(t.getInteger("Burn"), 0, BurnState.values().length - 1)];
            this.flow = t.getDouble("Flow");
            this.supplied = t.hasKey("Supplied") ? t.getDouble("Supplied") : 1;
            this.lastFuel = t.hasKey("FuelName") ? t.getString("FuelName") : null;
            if (t.hasKey("HT")) { unfloats(t.getTag("HT"), this.hThrust); unfloats(t.getTag("HF"), this.hFlow); unfloats(t.getTag("HU"), this.hFuel); this.hHead = 0; }
        }
    }

    static List<BlockPos> scanTanks(World w, PhysicsObject ship) {
        List<BlockPos> out = new ArrayList<>();
        for (TileEntity te : nl.melonstudios.create.aeronautics.AeroShips.shipTiles(ship)) {
            if (te instanceof Propulsion.ThrusterTE) continue;
            if (te.hasCapability(CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY, null)) out.add(te.getPos());
            if (out.size() >= 32) break;
        }
        return out;
    }

    @Nullable
    static IFluidHandler handler(World w, BlockPos p) {
        TileEntity te = w.getTileEntity(p);
        return te != null && te.hasCapability(CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY, null) ? te.getCapability(CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY, null) : null;
    }

    static net.minecraft.nbt.NBTTagList floats(float[] a, int head) {
        net.minecraft.nbt.NBTTagList l = new net.minecraft.nbt.NBTTagList();
        for (int i = 0; i < a.length; i++) l.appendTag(new net.minecraft.nbt.NBTTagFloat(a[(head + i) % a.length]));
        return l;
    }

    static void unfloats(net.minecraft.nbt.NBTBase b, float[] a) {
        if (!(b instanceof net.minecraft.nbt.NBTTagList)) return;
        net.minecraft.nbt.NBTTagList l = (net.minecraft.nbt.NBTTagList) b;
        for (int i = 0; i < a.length && i < l.tagCount(); i++) a[i] = l.getFloatAt(i);
    }

    // ================================================================== electricity
    /**
     * One machine's electric side: a small buffer (J), what it wants (W), priority 0..3 (3 first), rated volts, breaker
     * amps. Settings in the machine's Cfg: "priority", "breaker" (A, 0 = none), "tripped". FE: 1 FE = 1 J.
     */
    public static final class Elec implements IEnergyStorage {
        public double buffer, capacity, demandW, ratedV;
        /** watts that arrived last tick, the bus voltage we saw, amps drawn, fraction of demand met (smoothed) */
        public double gotW, volts, amps, met = 1;
        public boolean grandfathered;
        public final float[] hPower = new float[60], hVolts = new float[60];
        public int hHead;
        private double accP, accV;
        private int accN;
        private double gotThisTick;

        public Elec(double capacityJ, double ratedV) { this.capacity = capacityJ; this.ratedV = ratedV; }

        /** take `watts` for one tick out of the buffer; returns the fraction available (0..1) */
        public double draw(double watts) {
            double need = watts / 20.0;
            if (need <= 0) return 1;
            double take = Math.min(need, this.buffer);
            this.buffer -= take;
            return take / need;
        }

        /** the bus hands energy (J) over */
        void give(double joules, double volts) {
            this.buffer = Math.min(this.capacity, this.buffer + joules);
            this.gotThisTick += joules;
            if (volts > 0) this.volts = volts;
        }

        /** once per tick from the machine, after it drew */
        public void tick(World w, BlockPos pos, @Nullable PhysicsObject ship, Cfg cfg, double wantW) {
            this.demandW = wantW;
            this.gotW = this.gotThisTick * 20;
            this.gotThisTick = 0;
            this.met += ((wantW <= 0 ? 1 : Math.min(1, this.gotW / wantW)) - this.met) * 0.1;
            this.amps = this.volts > 1 ? this.gotW / this.volts : 0;
            int brk = cfg.get("breaker");
            if (brk > 0 && this.amps > brk && !cfg.on("tripped")) {
                cfg.setInt("tripped", 1);
                w.playSound(null, pos, SoundEvents.BLOCK_LEVER_CLICK, SoundCategory.BLOCKS, 1.0F, 0.5F);
            }
            if (!cfg.on("tripped")) Bus.of(w, ship, pos).want(this, pos, cfg.get("priority"), Math.max(0, Math.min(this.capacity - this.buffer, wantW / 20.0 * 2)));
            this.accP += this.gotW;
            this.accV += this.volts;
            if (++this.accN >= 20) {
                this.hPower[this.hHead] = (float) (this.accP / this.accN);
                this.hVolts[this.hHead] = (float) (this.accV / this.accN);
                this.hHead = (this.hHead + 1) % 60;
                this.accP = this.accV = 0;
                this.accN = 0;
            }
            if (this.grandfathered && Bus.of(w, ship, pos).hasSources()) this.grandfathered = false;
        }

        /** a machine needs power from a bus unless it is an old one nobody fitted a supply for yet (or power is off in config) */
        public boolean needed() { return Gizmos.Conf.machinesNeedPower && !this.grandfathered; }

        // ---- direct FE in (New Age connector on the block, andesite cable, any FE cable)
        @Override
        public int receiveEnergy(int max, boolean simulate) {
            int n = (int) Math.max(0, Math.min(max, this.capacity - this.buffer));
            if (!simulate) { this.buffer += n; this.gotThisTick += n; if (this.volts <= 0) this.volts = this.ratedV; }
            return n;
        }

        @Override
        public int extractEnergy(int max, boolean simulate) { return 0; }

        @Override
        public int getEnergyStored() { return (int) this.buffer; }

        @Override
        public int getMaxEnergyStored() { return (int) this.capacity; }

        @Override
        public boolean canExtract() { return false; }

        @Override
        public boolean canReceive() { return true; }

        public void save(NBTTagCompound t) {
            t.setDouble("EBuf", this.buffer);
            t.setDouble("EGot", this.gotW);
            t.setDouble("EV", this.volts);
            t.setDouble("EMet", this.met);
            t.setBoolean("EGrand", this.grandfathered);
            t.setBoolean("SupplyV", true);
        }

        public void saveHistory(NBTTagCompound t) {
            t.setTag("HP", floats(this.hPower, this.hHead));
            t.setTag("HV", floats(this.hVolts, this.hHead));
        }

        public void load(NBTTagCompound t) {
            this.buffer = t.getDouble("EBuf");
            this.gotW = t.getDouble("EGot");
            this.volts = t.getDouble("EV");
            this.met = t.hasKey("EMet") ? t.getDouble("EMet") : 1;
            this.grandfathered = t.hasKey("SupplyV") ? t.getBoolean("EGrand") : !t.hasKey("Cfg") ? false : true;   // saved before supply lines existed
            if (t.hasKey("HP")) { unfloats(t.getTag("HP"), this.hPower); unfloats(t.getTag("HV"), this.hVolts); this.hHead = 0; }
        }
    }

    /** a power source on a bus: Power Grid inlet / FE inlet */
    public interface Source {
        /** joules it can hand out this tick and the voltage it sees */
        double available();

        double volts();

        /** what was actually taken (J) */
        void taken(double joules);

        /** what the bus would like next tick (J), so a grid inlet can set its load */
        void demand(double joules);
    }

    /**
     * Everything electric on one ship (or one 32-block cell on the ground) for one tick: consumers ask, sources give by
     * priority, surplus goes into Smart Batteries, a shortfall comes out of them. Settled at the end of the server tick.
     */
    public static final class Bus {
        static final Map<Object, Bus> BUSES = new HashMap<>();
        final List<Object[]> wants = new ArrayList<>();
        final List<Source> sources = new ArrayList<>();
        final List<BlockPos> batteries = new ArrayList<>();
        World world;
        long tick;
        public double lastSupplyW, lastDemandW, lastVolts;
        private int batteryScan;
        @Nullable
        PhysicsObject ship;
        Object key;

        static Object key(World w, @Nullable PhysicsObject ship, BlockPos pos) {
            if (ship != null) return ship.getUuid();
            return w.provider.getDimension() + ":" + (pos.getX() >> 5) + ":" + (pos.getY() >> 5) + ":" + (pos.getZ() >> 5);
        }

        public static Bus of(World w, @Nullable PhysicsObject ship, BlockPos pos) {
            Object k0 = key(w, ship, pos);
            Bus b = BUSES.computeIfAbsent(k0, k -> new Bus());
            b.key = k0;
            b.world = w;
            b.ship = ship;
            long t = w.getTotalWorldTime();
            if (b.tick != t) { b.tick = t; }
            return b;
        }

        void want(Elec e, BlockPos pos, int priority, double joules) { if (joules > 0) this.wants.add(new Object[]{e, priority, joules, pos}); }

        public void offer(Source s) { this.sources.add(s); }

        public boolean hasSources() { return !this.sources.isEmpty() || !this.batteries.isEmpty() || this.lastSupplyW > 0; }

        void settle() {
            double avail = 0, v = 0;
            for (Source s : this.sources) { avail += s.available(); v = Math.max(v, s.volts()); }
            if (this.batteryScan-- <= 0) {
                this.batteryScan = 40;
                this.batteries.clear();
                if (this.ship != null) {
                    for (TileEntity te : nl.melonstudios.create.aeronautics.AeroShips.shipTiles(this.ship))
                        if (te instanceof Extras.BatteryTE) this.batteries.add(te.getPos());
                } else for (TileEntity te : new ArrayList<>(this.world.loadedTileEntityList))     // ground cell: batteries in the same cell
                    if (te instanceof Extras.BatteryTE && key(this.world, null, te.getPos()).equals(this.key)
                            && nl.melonstudios.create.aeronautics.GizmoBridge.ship(this.world, te.getPos()) == null) this.batteries.add(te.getPos());
            }
            double demand = 0;
            for (Object[] w : this.wants) demand += (Double) w[2];
            this.wants.sort(Comparator.comparingInt(o -> -(Integer) o[1]));
            double fromBatteries = 0;
            if (demand > avail) {                                      // shortfall: batteries first
                for (BlockPos p : this.batteries) {
                    IEnergyStorage e = energy(this.world, p);
                    if (e == null) continue;
                    fromBatteries += e.extractEnergy((int) Math.ceil(demand - avail - fromBatteries), false);
                    if (avail + fromBatteries >= demand) break;
                }
                if (v <= 0 && fromBatteries > 0) v = 230;
            }
            double pool = avail + fromBatteries, used = 0;
            for (Object[] w : this.wants) {
                double give = Math.min((Double) w[2], pool - used);
                if (give <= 0) break;
                ((Elec) w[0]).give(give, v);
                used += give;
            }
            double fromSources = Math.max(0, used - fromBatteries);
            double left = avail - fromSources;
            if (left > 1) for (BlockPos p : this.batteries) {             // surplus: charge batteries
                IEnergyStorage e = energy(this.world, p);
                if (e == null) continue;
                double put = e.receiveEnergy((int) left, false);
                fromSources += put;
                left -= put;
                if (left < 1) break;
            }
            // tell each source what it gave (pro rata) and what we want next tick
            for (Source s : this.sources) {
                double share = avail <= 0 ? 0 : s.available() / avail;
                s.taken(fromSources * share);
                s.demand(demand * (this.sources.size() > 0 ? 1.0 / this.sources.size() : 0) + 20);
            }
            this.lastSupplyW = (avail + fromBatteries) * 20;
            this.lastDemandW = demand * 20;
            this.lastVolts = v;
            this.wants.clear();
            this.sources.clear();
        }

        /** total stored in the ship's batteries (for screens) */
        public double batteryJ() {
            double n = 0;
            for (BlockPos p : this.batteries) { IEnergyStorage e = energy(this.world, p); if (e != null) n += e.getEnergyStored(); }
            return n;
        }

        @Nullable
        static IEnergyStorage energy(World w, BlockPos p) {
            TileEntity te = w.getTileEntity(p);
            return te != null && te.hasCapability(CapabilityEnergy.ENERGY, EnumFacing.UP) ? te.getCapability(CapabilityEnergy.ENERGY, EnumFacing.UP)
                    : te != null && te.hasCapability(CapabilityEnergy.ENERGY, null) ? te.getCapability(CapabilityEnergy.ENERGY, null) : null;
        }
    }

    /** settles every bus at the end of the server tick (registered in Gizmos) */
    public static final class Events {
        @SubscribeEvent
        public void tick(TickEvent.ServerTickEvent e) {
            if (e.phase != TickEvent.Phase.END) return;
            for (Bus b : Supply.Bus.BUSES.values()) if (b.world != null) b.settle();
            Bus.BUSES.values().removeIf(b -> b.world == null || b.world.getTotalWorldTime() - b.tick > 200);
        }
    }

    // ================================================================== FE inlet (works without Power Grid)
    /**
     * Power Inlet: put it on the ship (or near machines on the ground) and feed it FE - a New Age connector on it, an
     * andesite cable, any FE cable / generator. It hands that energy to the bus. 20 kJ buffer, 50 kW in.
     */
    public static class InletTE extends Base.GTE implements Source {
        final net.minecraftforge.energy.EnergyStorage store = new net.minecraftforge.energy.EnergyStorage(20000, 2500, 2500);
        double tookLast;
        public double inW;

        public InletTE() { super(); }

        @Override
        protected void serverTick() {
            Bus.of(this.world, this.ship(), this.pos).offer(this);
            if (this.world.getTotalWorldTime() % 20 == 0) this.sync();
        }

        @Override
        public double available() { return this.store.getEnergyStored(); }

        @Override
        public double volts() { return 230; }

        @Override
        public void taken(double joules) { this.store.extractEnergy((int) Math.round(joules), false); this.inW = joules * 20; }

        @Override
        public void demand(double joules) { }

        @Override
        public boolean hasCapability(net.minecraftforge.common.capabilities.Capability<?> cap, @Nullable EnumFacing f) {
            return cap == CapabilityEnergy.ENERGY || super.hasCapability(cap, f);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(net.minecraftforge.common.capabilities.Capability<T> cap, @Nullable EnumFacing f) {
            return cap == CapabilityEnergy.ENERGY ? (T) this.store : super.getCapability(cap, f);
        }

        @Override
        public void readout(List<Base.Line> out) {
            out.add(new Base.Line("gizmos.read.energy", this.store.getEnergyStored() + "/" + this.store.getMaxEnergyStored() + " J", this.store.getEnergyStored() / 20000F));
            out.add(new Base.Line("gizmos.read.power", String.format("%.1f kW", this.inW / 1000), -1));
        }

        @Override
        protected void saveMore(NBTTagCompound t) { t.setInteger("E", this.store.getEnergyStored()); t.setDouble("InW", this.inW); }

        @Override
        protected void loadMore(NBTTagCompound t) {
            this.store.extractEnergy(Integer.MAX_VALUE, false);
            this.store.receiveEnergy(t.getInteger("E"), false);
            this.inW = t.getDouble("InW");
        }
    }

    /** something with a supply screen */
    public interface Host extends Cfg.Holder {
        @Nullable
        Burner burner();

        @Nullable
        Elec elec();

        /** current output 0..1 and its label */
        double output();

        /** max output text (e.g. "400 kN" / "8 kW") */
        String rating();
    }

    public static String fmt(double v, String unit) {
        double a = Math.abs(v);
        if (a >= 1e6) return String.format("%.2f M%s", v / 1e6, unit);
        if (a >= 1e3) return String.format("%.1f k%s", v / 1e3, unit);
        return String.format("%.0f %s", v, unit);
    }
}
