package com.pride.gizmos;

import com.pride.gizmos.Base.GBlock;
import com.pride.gizmos.Base.GDir;
import com.pride.gizmos.Base.GHor;
import com.pride.gizmos.Base.GTE;
import com.pride.gizmos.Base.Line;
import com.pride.gizmos.Base.Place;
import net.minecraft.block.Block;
import net.minecraft.block.ITileEntityProvider;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.init.SoundEvents;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fluids.capability.CapabilityFluidHandler;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import nl.melonstudios.create.aeronautics.AeroForces;
import nl.melonstudios.create.aeronautics.GizmoBridge;
import nl.melonstudios.create.tileentity.TileEntityKinetic;
import nl.melonstudios.create.util.ShipSpace;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.mod.common.ships.ship_world.PhysicsObject;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Our own take on Create: Flight Control (ARR - nothing of theirs here: behaviour and look matched from the public
 * pages and from playing it, see research/aero-suite-1216/reference-play-notes.md). Blocks feed the ship's {@link Flight}
 * computer:
 * - Flight Control Computer (allocates force/torque across linked Smart Vector Thrusters; Work / Debug / fixed-wing /
 *   sonic boom), Creative FCC (direct force at the centre of mass);
 * - shaft-powered (64 su) controllers: Attitude / Altitude Stabilizer, Velocity / Angular Velocity / Distance Coupler,
 *   Flight Control Terminal (mouse flight), each with a P/D loop and proxy inputs;
 * - Smart Vector Thrusters (fuel / ion / creative, normal + small) with a gimballed nozzle and the nozzle item;
 * - HUD Projector, Attitude Display, Forward Indicator, Redstone Proxy, Copycat Integrated Sails I-III, Navigation
 *   Terminal + Profile + Profile Builder, Aerodynamic Trail Creator, Tailhook + Arresting Cable Anchor, Calculator,
 *   Tool Gun, Control Unit.
 * Supply lines: the FCC needs bus power (like the controller computer), fuel thrusters burn piped fuel, ion ones FE.
 */
public final class FlightControl {
    private FlightControl() { }

    /** registry hook from Gizmos.preInit (touching the class registers the blocks below) */
    static void init() {
        NOZZLE = Gizmos.item(new GItems.Tip("gizmos.tip.svt_nozzle"), "smart_vector_thruster_nozzle");
        NAV_PROFILE = Gizmos.item(new NavProfile(), "navigation_profile");
        NAV_BUILDER = Gizmos.item(new NavBuilder(), "navigation_profile_builder");
        CALCULATOR = Gizmos.item(new Calculator(), "calculator");
        TOOL_GUN = Gizmos.item(new ToolGun(), "flight_control_tool_gun");
        CONTROL_UNIT = Gizmos.item(new GItems.Tip(null), "control_unit");
        INCOMPLETE_CONTROL_UNIT = Gizmos.item(new GItems.Tip(null).setMaxStackSize(1), "incomplete_control_unit");
        INCOMPLETE_CONTROL_UNIT.setCreativeTab(null);
        GBlocks.BEAM_THRUSTER.setCreativeTab(null);                 // old worlds only: the ION Thruster is a Thruster + Thruster Lens now
        ItemStack ion = new ItemStack(GBlocks.THRUSTER);
        NBTTagCompound bet = new NBTTagCompound();
        bet.setBoolean("Lens", true);
        ion.setTagInfo("BlockEntityTag", bet);
        ion.setStackDisplayName("\u00a7rION Thruster");
        GBlocks.THRUSTER.extraSubs.add(ion);
        for (Block b : new Block[]{FCC, CREATIVE_FCC, ATTITUDE_DISPLAY, HUD_PROJECTOR, FORWARD_INDICATOR, REDSTONE_PROXY, NAV_TERMINAL, TRAIL_CREATOR,
                ARRESTER_HOOK, ARRESTER_WIRE}) b.setHardness(2.5F);
        CREATIVE_FCC.setBlockUnbreakable().setResistance(6000000F);
        for (Block b : SVTS) b.setHardness(3F);
        for (Block b : CONTROLLERS) b.setHardness(2.5F);
        ATTITUDE_DISPLAY.setLightLevel(0.4F);
        HUD_PROJECTOR.setLightLevel(0.3F);
        String[] te = {"flight_control_computer", "creative_flight_control_computer", "fc_attitude", "fc_altitude", "fc_velocity", "fc_angular", "fc_distance",
                "fc_terminal", "attitude_display", "hud_projector", "forward_indicator", "flight_control_redstone_proxy", "smart_vector_thruster",
                "copycat_integrated_sail", "navigation_terminal", "aerodynamic_trail_creator", "arrester_hook", "arrester_wire"};
        Class<?>[] cls = {FccTE.class, CreativeFccTE.class, AttitudeTE.class, AltitudeTE.class, VelocityTE.class, AngularTE.class, DistanceTE.class,
                TerminalTE.class, AttDisplayTE.class, HudProjTE.class, ForwardTE.class, ProxyTE.class, SvtTE.class, SailTE.class, NavTermTE.class,
                TrailTE.class, HookTE.class, WireTE.class};
        for (int i = 0; i < te.length; i++)
            net.minecraftforge.fml.common.registry.GameRegistry.registerTileEntity(cls[i].asSubclass(TileEntity.class), new net.minecraft.util.ResourceLocation(Gizmos.MODID, te[i]));
    }

    static void stress(nl.melonstudios.create.event.RegisterStressValuesEvent e) {
        for (Block b : CONTROLLERS) e.registerStress(b, 1F);          // 64 su at 64 RPM, like FC's controllers
    }

    static void sequenced() {
        nl.melonstudios.create.recipe.sequence.SequencedRecipes.instance.addRecipe("createlegacygizmos:control_unit",
                com.melonstudios.melonlib.recipe.Ingredient.of(new ItemStack(GItems.COMPUTATION_MECHANISM), false),
                new ItemStack(INCOMPLETE_CONTROL_UNIT),
                com.google.common.collect.ImmutableList.of(
                        nl.melonstudios.create.recipe.sequence.SequenceStep.deploying(new ItemStack(Item.getByNameOrId("create:ingredient"), 1, 10)),
                        nl.melonstudios.create.recipe.sequence.SequenceStep.deploying(new ItemStack(Items.COMPARATOR)),
                        nl.melonstudios.create.recipe.sequence.SequenceStep.pressing()), 1,
                new ItemStack(CONTROL_UNIT));
    }

    public static Item NOZZLE, NAV_PROFILE, NAV_BUILDER, CALCULATOR, TOOL_GUN, CONTROL_UNIT, INCOMPLETE_CONTROL_UNIT;

    // ================================================================== blocks
    public static final GHor FCC = GBlocks.reg((GHor) new GHor(Material.IRON, MapColor.YELLOW, SoundType.METAL).tile(FccTE::new).box(0, 0, 0, 16, 14, 16), "flight_control_computer");
    public static final GHor CREATIVE_FCC = GBlocks.reg((GHor) new GHor(Material.IRON, MapColor.MAGENTA, SoundType.METAL).tile(CreativeFccTE::new).box(0, 0, 0, 16, 14, 16), "creative_flight_control_computer");
    public static final String[] CTL_NAMES = {"attitude_hold", "altitude_hold", "velocity_coupler", "angular_velocity_coupler", "distance_coupler", "mouse_flight_controller"};
    public static final Block[] CONTROLLERS = new Block[6];

    static {
        for (int i = 0; i < 6; i++) CONTROLLERS[i] = GBlocks.reg(new CtlBlock(i), CTL_NAMES[i]);
    }

    public static final GBlock ATTITUDE_DISPLAY = GBlocks.reg(new GBlock(Material.IRON, MapColor.CYAN, SoundType.METAL).tile(AttDisplayTE::new).box(1, 0, 1, 15, 5, 15), "attitude_display");
    public static final GHor HUD_PROJECTOR = GBlocks.reg((GHor) new GHor(Material.IRON, MapColor.CYAN, SoundType.METAL).tile(HudProjTE::new).box(2, 0, 2, 14, 9, 14), "hud_projector");
    public static final GHor FORWARD_INDICATOR = GBlocks.reg((GHor) new GHor(Material.IRON, MapColor.YELLOW, SoundType.METAL).tile(ForwardTE::new).box(1, 0, 1, 15, 6, 15), "forward_indicator");
    public static final GHor REDSTONE_PROXY = GBlocks.reg((GHor) new GHor(Material.IRON, MapColor.RED, SoundType.METAL).tile(ProxyTE::new), "flight_control_redstone_proxy");
    public static final String[] SVT_NAMES = {"smart_vector_thruster", "smart_vector_thruster_small", "smart_vector_ion_thruster", "smart_vector_ion_thruster_small",
            "creative_smart_vector_thruster", "creative_smart_vector_thruster_small"};
    static final Propulsion.Kind[] SVT_KINDS = {Propulsion.Kind.SVT, Propulsion.Kind.SVT_SMALL, Propulsion.Kind.SVT_ION, Propulsion.Kind.SVT_ION_SMALL,
            Propulsion.Kind.SVT_CREATIVE, Propulsion.Kind.SVT_CREATIVE_SMALL};
    public static final GDir[] SVTS = new GDir[6];

    static {
        for (int i = 0; i < 6; i++) {
            final int k = i;
            boolean small = (i & 1) == 1;
            GDir b = (GDir) new GDir(Material.IRON, i >= 4 ? MapColor.MAGENTA : MapColor.GRAY, SoundType.METAL).place(Place.TOWARD_PLAYER).tile(() -> new SvtTE(SVT_KINDS[k]));
            if (small) b.box(3, 0, 3, 13, 10, 13); else b.see();
            SVTS[i] = GBlocks.reg(b, SVT_NAMES[i]);
        }
    }

    public static final GDir[] SAILS = new GDir[3];

    static {
        for (int i = 0; i < 3; i++) SAILS[i] = GBlocks.reg((GDir) new GDir(Material.CLOTH, MapColor.SNOW, SoundType.CLOTH).tile(SailTE::new).box(0, 0, 0, 16, 2, 16),
                "copycat_integrated_sail_" + new String[]{"i", "ii", "iii"}[i]);
    }

    public static final GHor NAV_TERMINAL = GBlocks.reg((GHor) new GHor(Material.IRON, MapColor.BLUE, SoundType.METAL).tile(NavTermTE::new).box(0, 0, 0, 16, 12, 16), "navigation_terminal");
    public static final GBlock TRAIL_CREATOR = GBlocks.reg(new GBlock(Material.IRON, MapColor.SILVER, SoundType.METAL).tile(TrailTE::new).box(4, 0, 4, 12, 8, 12), "aerodynamic_trail_creator");
    public static final GDir ARRESTER_HOOK = GBlocks.reg((GDir) new GDir(Material.IRON, MapColor.YELLOW, SoundType.METAL).tile(HookTE::new).box(5, 0, 2, 11, 6, 14), "arrester_hook");
    public static final GHor ARRESTER_WIRE = GBlocks.reg((GHor) new GHor(Material.IRON, MapColor.YELLOW, SoundType.METAL).tile(WireTE::new).box(3, 0, 3, 13, 10, 13), "arrester_wire");

    /** tiles with an FC-style screen (FcScreens) instead of the generic settings / supply panel */
    public interface FcGui extends Cfg.Holder { }

    /** the forward a block on a ship sees as "nose" (N/E/S/W cfg index 0..3) in ship space */
    static double[] nose(int i) {
        switch (i & 3) {
            case 1: return new double[]{1, 0, 0};
            case 2: return new double[]{0, 0, 1};
            case 3: return new double[]{-1, 0, 0};
            default: return new double[]{0, 0, -1};
        }
    }

    // ================================================================== Redstone Proxy inputs (shared by every device)
    public static final String[] ACTIONS = {"none", "master", "plus_x", "minus_x", "plus_y", "minus_y", "plus_z", "minus_z", "mode", "level"};
    public static final int A_MASTER = 1, A_PX = 2, A_NX = 3, A_PY = 4, A_NY = 5, A_PZ = 6, A_NZ = 7, A_MODE = 8, A_LEVEL = 9;

    static final class Inputs {
        long tick;
        int[] cur = new int[ACTIONS.length], last = new int[ACTIONS.length];
    }

    static final Map<Long, Inputs> PROXY = new HashMap<>();

    static long key(World w, BlockPos p) { return p.toLong() * 31 + w.provider.getDimension(); }

    static void feed(World w, BlockPos device, int action, int level, long t) {
        Inputs in = PROXY.computeIfAbsent(key(w, device), k -> new Inputs());
        if (in.tick != t) { in.last = in.cur; in.cur = new int[ACTIONS.length]; in.tick = t; }
        in.cur[action] = Math.min(15, in.cur[action] + level);         // analog inputs on one channel sum, capped at 15
    }

    /** what the proxies linked to this device send for an action (0..15) */
    public static int input(World w, BlockPos device, int action) {
        Inputs in = PROXY.get(key(w, device));
        if (in == null || w.getTotalWorldTime() - in.tick > 2) return 0;
        return Math.max(in.cur[action], in.last[action]);
    }

    /** a device's "enabled": its Default state, flipped by a Master Switch input */
    static boolean enabled(World w, BlockPos pos, Cfg cfg) { return cfg.on("default") != input(w, pos, A_MASTER) > 0; }

    static List<BlockPos> readLinks(NBTTagCompound t, String k) {
        List<BlockPos> l = new ArrayList<>();
        for (long v : t.hasKey(k) ? toLongs(t.getTag(k)) : new long[0]) l.add(BlockPos.fromLong(v));
        return l;
    }

    static long[] toLongs(net.minecraft.nbt.NBTBase b) {
        if (b instanceof net.minecraft.nbt.NBTTagList) {           // setblock-friendly form: [{X,Y,Z}, ...]
            NBTTagList l = (NBTTagList) b;
            long[] r = new long[l.tagCount()];
            for (int i = 0; i < r.length; i++) { NBTTagCompound c = l.getCompoundTagAt(i); r[i] = new BlockPos(c.getInteger("X"), c.getInteger("Y"), c.getInteger("Z")).toLong(); }
            return r;
        }
        return new long[0];
    }

    static void writeLinks(NBTTagCompound t, String k, List<BlockPos> l) {
        NBTTagList list = new NBTTagList();
        for (BlockPos p : l) {
            NBTTagCompound c = new NBTTagCompound();
            c.setInteger("X", p.getX()); c.setInteger("Y", p.getY()); c.setInteger("Z", p.getZ());
            list.appendTag(c);
        }
        t.setTag(k, list);
    }

    static String nameAt(World w, BlockPos p) {
        IBlockState s = w.getBlockState(p);
        return s.getBlock().getLocalizedName();
    }

    /** a tile with links set by the Tool Gun (offsets from itself, so they survive a ship being built / landed) */
    public interface Linking {
        List<BlockPos> links(int list);

        void linksChanged();
    }

    // ================================================================== Flight Control Computer
    public static class FccTE extends GTE implements FcGui, Linking, Supply.Host {
        /** links: 0 controllers, 1 engines, 2 sails ("mounts") */
        final List<List<BlockPos>> links = new ArrayList<>();
        public final Supply.Elec elec = new Supply.Elec(3000, 24);
        public boolean powered = true;
        /** client copy for the screen */
        public NBTTagCompound live = new NBTTagCompound();

        public FccTE() {
            super(Cfg.b("default", false), Cfg.b("gravity", true), Cfg.e("iter", 1, "i30", "i60", "i120"), Cfg.b("debug", false), Cfg.b("apply", false),
                    Cfg.e("preset", 0, "fx_pos", "fx_neg", "fy_pos", "fy_neg", "fz_pos", "fz_neg", "tx_pos", "tx_neg", "ty_pos", "ty_neg", "tz_pos", "tz_neg"),
                    Cfg.b("wings", true), Cfg.b("boom", false), Cfg.i("boomspeed", 10, 200, 60),
                    Cfg.i("priority", 0, 3, 3), Cfg.i("breaker", 0, 400, 0), Cfg.b("tripped", false));
            for (int i = 0; i < 3; i++) this.links.add(new ArrayList<>());
        }

        @Override
        public List<BlockPos> links(int list) { return this.links.get(list); }

        @Override
        public void linksChanged() { this.sync(); this.markDirty(); }

        @Nullable
        @Override
        public Supply.Burner burner() { return null; }

        @Override
        public Supply.Elec elec() { return this.elec; }

        @Override
        public double output() { return this.powered ? 1 : 0; }

        @Override
        public String rating() { return Supply.fmt(Gizmos.Conf.computerWatts, "W"); }

        boolean on() { return enabled(this.world, this.pos, this.cfg); }

        @Override
        protected void serverTick() {
            long t = this.world.getTotalWorldTime();
            PhysicsObject ship = this.ship();
            boolean want = this.on();
            this.elec.tick(this.world, this.pos, ship, this.cfg, want ? Gizmos.Conf.computerWatts : 5);
            boolean was = this.powered;
            this.powered = !this.elec.needed() || this.elec.draw(want ? Gizmos.Conf.computerWatts : 5) > 0.9;
            if (was != this.powered) this.world.playSound(null, this.pos, this.powered ? SoundEvents.BLOCK_NOTE_CHIME : SoundEvents.BLOCK_NOTE_BASS, SoundCategory.BLOCKS, 1, this.powered ? 1.5F : 0.5F);
            Flight fc = ship == null ? null : Flight.of(ship, t);
            int engines = 0, engActive = 0, ctls = 0, ctlActive = 0, sails = 0;
            for (BlockPos rel : this.links.get(1)) {
                TileEntity te = this.world.getTileEntity(this.pos.add(rel));
                if (te instanceof SvtTE) {
                    engines++;
                    SvtTE s = (SvtTE) te;
                    if (want && this.powered) { s.fccTick = t; s.fccRel = rel; }
                    if (s.usable()) engActive++;
                } else if (te instanceof Propulsion.ThrusterTE) {     // a G&G thruster linked with the Tool Gun: flown like an AUTO one
                    engines++;
                    if (((Propulsion.ThrusterTE) te).out > 0.01) engActive++;
                }
            }
            for (BlockPos rel : this.links.get(0)) {
                TileEntity te = this.world.getTileEntity(this.pos.add(rel));
                if (te instanceof CtlTE) { ctls++; if (((CtlTE) te).active) ctlActive++; }
            }
            for (BlockPos rel : this.links.get(2)) if (this.world.getTileEntity(this.pos.add(rel)) instanceof SailTE) sails++;
            if (fc != null) {
                if (!this.powered && want) fc.noPowerTick = t;
                if (want && this.powered) {
                    fc.controllerTick = t;
                    fc.gravity = this.cfg.on("gravity");
                    fc.iterations = new int[]{30, 60, 120}[this.cfg.get("iter")];
                    if (this.cfg.on("debug")) {
                        fc.debugTick = t;
                        double[] w = new double[6];
                        int pr = this.cfg.get("preset");
                        w[pr / 2] = pr % 2 == 0 ? 0.25 : -0.25;
                        fc.debugWrench = w;
                        fc.debugApply = this.cfg.on("apply");
                    }
                    if (this.cfg.on("wings")) for (BlockPos rel : this.links.get(2)) {
                        TileEntity te = this.world.getTileEntity(this.pos.add(rel));
                        if (te instanceof SailTE) ((SailTE) te).fccTick = t;
                    }
                }
                // sonic boom
                double bs = this.cfg.get("boomspeed");
                if (this.cfg.on("boom") && fc.speed > bs && !fc.boomed) {
                    fc.boomed = true;
                    Vec3d c = ShipSpace.center(this.world, this.pos);
                    this.world.playSound(null, c.x, c.y, c.z, SoundEvents.ENTITY_GENERIC_EXPLODE, SoundCategory.BLOCKS, 6, 0.5F);
                    if (this.world instanceof WorldServer) ((WorldServer) this.world).spawnParticle(EnumParticleTypes.CLOUD, c.x, c.y, c.z, 80, 2, 2, 2, 0.05);
                } else if (fc.speed < bs * 0.9) fc.boomed = false;
            }
            if (t % 10 == 0) {
                NBTTagCompound l = new NBTTagCompound();
                l.setIntArray("N", new int[]{ctls, ctlActive, engines, engActive, sails});
                if (fc != null) {
                    l.setTag("T", doubles(fc.target));
                    l.setTag("A", doubles(fc.actual));
                    l.setDouble("Spd", fc.speed);
                }
                NBTTagList names = new NBTTagList();
                for (BlockPos rel : this.links.get(0)) {
                    TileEntity te = this.world.getTileEntity(this.pos.add(rel));
                    names.appendTag(new net.minecraft.nbt.NBTTagString(nameAt(this.world, this.pos.add(rel)) + (te instanceof CtlTE ? ((CtlTE) te).active ? "|1" : "|0" : "|0")));
                }
                l.setTag("C", names);
                l.setBoolean("P", this.powered);
                l.setBoolean("S", ship != null);
                this.live = l;
                this.sync();
            }
        }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.computer", this.powered ? (this.on() ? "on " : "standby ") + Supply.fmt(this.elec.gotW, "W") : "NO POWER", (float) this.elec.met));
            out.add(new Line("gizmos.read.links", this.links.get(0).size() + " controllers, " + this.links.get(1).size() + " engines", -1));
        }

        @Override
        protected void saveMore(NBTTagCompound t) {
            writeLinks(t, "Ctl", this.links.get(0));
            writeLinks(t, "Eng", this.links.get(1));
            writeLinks(t, "Sail", this.links.get(2));
            t.setTag("Live", this.live);
            t.setBoolean("Pw", this.powered);
            this.elec.save(t);
            this.elec.saveHistory(t);
        }

        @Override
        protected void loadMore(NBTTagCompound t) {
            this.links.set(0, readLinks(t, "Ctl"));
            this.links.set(1, readLinks(t, "Eng"));
            this.links.set(2, readLinks(t, "Sail"));
            this.live = t.getCompoundTag("Live");
            this.powered = !t.hasKey("Pw") || t.getBoolean("Pw");
            this.elec.load(t);
        }
    }

    static NBTTagList doubles(double[] d) {
        NBTTagList l = new NBTTagList();
        for (double v : d) l.appendTag(new net.minecraft.nbt.NBTTagDouble(v));
        return l;
    }

    /** Creative FCC: the controllers built in, pushing at the centre of mass - no stress, no engines, no power */
    public static class CreativeFccTE extends GTE implements FcGui {
        public NBTTagCompound live = new NBTTagCompound();

        public CreativeFccTE() {
            super(Cfg.b("default", false), Cfg.e("att", 1, "off", "level", "level_heading", "hold"), Cfg.e("alt", 1, "off", "current", "set", "minimum"), Cfg.t("altset", ""),
                    Cfg.b("vel", true), Cfg.b("ang", true), Cfg.b("gravity", true));
        }

        @Override
        protected void serverTick() {
            PhysicsObject ship = this.ship();
            if (ship == null || !enabled(this.world, this.pos, this.cfg)) { this.live(null); return; }
            long t = this.world.getTotalWorldTime();
            Flight fc = Flight.of(ship, t);
            fc.directTick = t;
            fc.controllerTick = t;
            fc.gravity = this.cfg.on("gravity");
            int att = this.cfg.get("att");
            if (att > 0) {
                if (att == 3 && fc.attMode != 3) { fc.holdPitch = fc.pitch; fc.holdRoll = fc.roll; }
                fc.attTick = t; fc.attMode = att; fc.attP = 5; fc.attD = 1;
            }
            int alt = this.cfg.get("alt");
            if (alt > 0) {
                fc.altTick = t; fc.altMode = alt - 1;
                double set = parse(this.cfg.text("altset"));
                fc.altSet = alt == 1 ? Double.NaN : set;
                if (alt == 1 && Double.isNaN(fc.altTarget)) fc.altTarget = fc.alt;
            }
            if (this.cfg.on("vel")) { fc.velTick = t; fc.velBody = new double[]{0, Double.NaN, 0}; }
            if (this.cfg.on("ang")) { fc.angTick = t; fc.angBody = new double[]{0, 0, 0}; }
            if (t % 10 == 0) this.live(fc);
        }

        void live(@Nullable Flight fc) {
            if (this.world.getTotalWorldTime() % 10 != 0) return;
            NBTTagCompound l = new NBTTagCompound();
            if (fc != null) { l.setTag("T", doubles(fc.target)); l.setDouble("Alt", fc.alt); l.setDouble("Spd", fc.speed); }
            l.setBoolean("S", this.ship() != null);
            this.live = l;
            this.sync();
        }

        @Override
        protected void saveMore(NBTTagCompound t) { t.setTag("Live", this.live); }

        @Override
        protected void loadMore(NBTTagCompound t) { this.live = t.getCompoundTag("Live"); }
    }

    static double parse(String s) {
        try { return s.trim().isEmpty() ? Double.NaN : Double.parseDouble(s.trim()); } catch (NumberFormatException e) { return Double.NaN; }
    }

    // ================================================================== shaft-powered controllers
    public static class CtlBlock extends nl.melonstudios.create.block.BlockKineticBase implements ITileEntityProvider {
        public final int kind;

        public CtlBlock(int kind) {
            super(Material.IRON, MapColor.YELLOW);
            this.kind = kind;
            this.setSoundType(SoundType.METAL);
            this.setDefaultState(this.blockState.getBaseState().withProperty(Base.HFACING, EnumFacing.NORTH));
        }

        @Override
        protected BlockStateContainer createBlockState() { return new BlockStateContainer(this, Base.HFACING); }

        @Override
        public int getMetaFromState(IBlockState s) { return s.getValue(Base.HFACING).getHorizontalIndex(); }

        @Override
        @SuppressWarnings("deprecation")
        public IBlockState getStateFromMeta(int m) { return this.getDefaultState().withProperty(Base.HFACING, EnumFacing.getHorizontal(m & 3)); }

        @Override
        public IBlockState getStateForPlacement(World w, BlockPos pos, EnumFacing side, float hx, float hy, float hz, int meta, EntityLivingBase placer, EnumHand hand) {
            return this.getDefaultState().withProperty(Base.HFACING, placer.getHorizontalFacing().getOpposite());
        }

        @Override
        public TileEntity createNewTileEntity(World w, int meta) {
            switch (this.kind) {
                case 0: return new AttitudeTE();
                case 1: return new AltitudeTE();
                case 2: return new VelocityTE();
                case 3: return new AngularTE();
                case 4: return new DistanceTE();
                default: return new TerminalTE();
            }
        }

        @Override
        public boolean hasShaftTowards(World world, BlockPos pos, IBlockState state, EnumFacing side) { return side == EnumFacing.DOWN; }

        @Override
        public EnumFacing.Axis getRotationAxis(IBlockState state) { return EnumFacing.Axis.Y; }

        @Override
        public boolean onBlockActivated(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            if (hand != EnumHand.MAIN_HAND || !p.getHeldItem(hand).isEmpty()) return false;
            if (w.isRemote) Gizmos.proxy.openCfg(pos);
            return true;
        }

        private static final AxisAlignedBB BOX = new AxisAlignedBB(0, 0, 0, 1, 14 / 16.0, 1);

        @Override
        @SuppressWarnings("deprecation")
        public AxisAlignedBB getBoundingBox(IBlockState s, IBlockAccess w, BlockPos p) { return BOX; }

        @Override
        @SideOnly(Side.CLIENT)
        public void addInformation(ItemStack stack, @Nullable World w, List<String> tip, ITooltipFlag adv) {
            tipLines(this.getUnlocalizedName(), tip);
            super.addInformation(stack, w, tip, adv);
        }
    }

    @SideOnly(Side.CLIENT)
    static void tipLines(String unloc, List<String> tip) {
        String k = unloc + ".tip";
        if (!net.minecraft.client.resources.I18n.hasKey(k)) return;
        if (!net.minecraft.client.gui.GuiScreen.isShiftKeyDown()) { tip.add("§8Hold [§7Shift§8] for Summary"); return; }
        for (String l : net.minecraft.client.resources.I18n.format(k).split("\\\\n")) tip.add("§7" + l);
    }

    /** one controller: kind 0 attitude, 1 altitude, 2 velocity, 3 angular velocity, 4 distance, 5 terminal */
    public abstract static class CtlTE extends TileEntityKinetic implements FcGui, Base.Readable, Linking {
        public final int kind;
        final Cfg cfg;
        public boolean active;
        public String status = "-", status2 = "";
        final List<BlockPos> links = new ArrayList<>();
        private int lastMode = -1, modeIn, stepWait;
        private boolean wasOn;

        CtlTE(int kind, Cfg.Opt... schema) { this.kind = kind; this.cfg = new Cfg(schema); }

        @Override
        public Cfg cfg() { return this.cfg; }

        @Override
        public BlockPos cfgPos() { return this.pos; }

        @Override
        public void cfgChanged() { this.sync(); this.markDirty(); }

        @Override
        public List<BlockPos> links(int list) { return this.links; }

        @Override
        public void linksChanged() { this.sync(); this.markDirty(); }

        /** turning, not overstressed */
        boolean driven() { return Math.abs(this.getSpeed()) > 0.01 && !this.overstressed; }

        @Override
        public void tick() {
            super.tick();
            if (this.world.isRemote) return;
            long t = this.world.getTotalWorldTime();
            boolean on = enabled(this.world, this.pos, this.cfg);
            int mp = input(this.world, this.pos, A_MODE);                 // rising edge of the mode input: next mode / toggle
            if (mp > 0 && this.modeIn == 0) this.pulse();
            this.modeIn = mp;
            PhysicsObject ship = GizmoBridge.ship(this.world, this.pos);
            boolean was = this.active;
            this.active = on && this.driven() && ship != null;
            if (this.active) {
                Flight fc = Flight.of(ship, t);
                this.act(fc, t, !this.wasOn);
            } else this.status = !on ? "Off" : ship == null ? "Not on a craft" : !this.driven() ? (this.overstressed ? "Overstressed" : "No rotation") : "-";
            this.wasOn = this.active;
            if (was != this.active || t % 10 == 0) this.sync();
        }

        void pulse() { }

        abstract void act(Flight fc, long t, boolean justOn);

        double p() { return this.cfg.get("p") / 10.0; }

        double d() { return this.cfg.get("d") / 10.0; }

        int axis(int plus, int minus) { return input(this.world, this.pos, plus) - input(this.world, this.pos, minus); }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.status", this.active ? "Active" : this.status, -1));
            if (this.active && !this.status2.isEmpty()) out.add(new Line("gizmos.read.value", this.status2, -1));
        }

        @Override
        public void writePacket(com.melonstudios.melonlib.network.TrackedByteBuf buf) throws java.io.IOException {
            super.writePacket(buf);
            NBTTagCompound t = this.cfg.write();
            NBTTagCompound x = new NBTTagCompound();
            x.setTag("Cfg", t);
            x.setBoolean("Act", this.active);
            x.setString("St", this.status);
            x.setString("St2", this.status2);
            writeLinks(x, "L", this.links);
            Kinetics.writeTag(buf, x);
        }

        @Override
        public void readPacket(io.netty.buffer.ByteBuf buf) throws java.io.IOException {
            super.readPacket(buf);
            NBTTagCompound x = Kinetics.readTag(buf);
            this.cfg.read(x.getCompoundTag("Cfg"));
            this.active = x.getBoolean("Act");
            this.status = x.getString("St");
            this.status2 = x.getString("St2");
            this.links.clear();
            this.links.addAll(readLinks(x, "L"));
        }

        @Override
        public NBTTagCompound writeToNBT(NBTTagCompound t) {
            super.writeToNBT(t);
            t.setTag("Cfg", this.cfg.write());
            writeLinks(t, "L", this.links);
            return t;
        }

        @Override
        public void readFromNBT(NBTTagCompound t) {
            super.readFromNBT(t);
            this.cfg.read(t.getCompoundTag("Cfg"));
            this.links.clear();
            this.links.addAll(readLinks(t, "L"));
        }
    }

    public static class AttitudeTE extends CtlTE {
        public AttitudeTE() { super(0, Cfg.b("default", false), Cfg.i("p", 1, 300, 50), Cfg.i("d", 0, 200, 10), Cfg.e("nose", 0, "n", "e", "s", "w"),
                Cfg.e("mode", 0, "level", "level_heading", "hold")); }

        @Override
        void pulse() { this.cfg.setInt("mode", (this.cfg.get("mode") + 1) % 3); this.cfgChanged(); }

        @Override
        void act(Flight fc, long t, boolean justOn) {
            int mode = this.cfg.get("mode") + 1;
            if (mode == 3 && (justOn || fc.attMode != 3)) { fc.holdPitch = fc.pitch; fc.holdRoll = fc.roll; }
            fc.attTick = t; fc.attMode = mode; fc.attP = this.p(); fc.attD = this.d();
            if (t - fc.fwdLock > 5) { fc.fwdShip = nose(this.cfg.get("nose")); fc.fwdTick = t; }
            this.status2 = String.format("pitch %.1f  roll %.1f", fc.pitch, fc.roll);
        }
    }

    public static class AltitudeTE extends CtlTE {
        double held = Double.NaN;

        public AltitudeTE() { super(1, Cfg.b("default", false), Cfg.i("p", 1, 300, 100), Cfg.i("d", 0, 200, 50), Cfg.e("hmode", 0, "current", "set", "minimum"),
                Cfg.i("delay", 1, 100, 5), Cfg.i("step", 1, 50, 5), Cfg.t("alt", "")); }

        @Override
        void pulse() { this.cfg.setInt("hmode", (this.cfg.get("hmode") + 1) % 3); this.cfgChanged(); }

        private int wait;

        @Override
        void act(Flight fc, long t, boolean justOn) {
            int mode = this.cfg.get("hmode");
            double set = parse(this.cfg.text("alt"));
            if (mode > 0 && Double.isNaN(set)) { set = Math.round(fc.alt); this.cfg.tag.setString("alt", Long.toString(Math.round(fc.alt))); this.cfgChanged(); }   // blank = capture
            if (mode == 0 && (justOn || Double.isNaN(this.held))) this.held = fc.alt;
            int dir = this.axis(A_PY, A_NY);                               // proxy +Y / -Y: step the target every Delay
            if (dir != 0 && --this.wait <= 0) {
                this.wait = Math.max(1, this.cfg.get("delay") * 2);
                double step = this.cfg.get("step") * Math.signum(dir);
                if (mode == 0) this.held += step;
                else { set += step; this.cfg.tag.setString("alt", Long.toString(Math.round(set))); this.cfgChanged(); }
            }
            fc.altTick = t; fc.altMode = mode; fc.altP = this.p(); fc.altD = this.d();
            fc.altSet = mode == 0 ? this.held : set;
            fc.altTarget = fc.altSet;
            this.status2 = String.format("Y %.1f  E %+.1f", fc.alt, fc.altSet - fc.alt);
        }
    }

    public static class VelocityTE extends CtlTE {
        public VelocityTE() { super(2, Cfg.b("default", true), Cfg.i("p", 1, 100, 16), Cfg.i("max", 1, 60, 10),
                Cfg.b("cx", true), Cfg.b("cy", false), Cfg.b("cz", true)); }

        @Override
        void act(Flight fc, long t, boolean justOn) {
            double m = this.cfg.get("max") / 15.0;
            double vx = this.cfg.on("cx") ? this.axis(A_PX, A_NX) * m : Double.NaN;
            double vy = this.cfg.on("cy") ? this.axis(A_PY, A_NY) * m : Double.NaN;
            double vz = this.cfg.on("cz") ? this.axis(A_PZ, A_NZ) * m : Double.NaN;
            fc.velTick = t; fc.velBody = new double[]{vx, vy, vz}; fc.velP = this.p();
            this.status2 = String.format("v %.1f m/s", fc.speed);
        }
    }

    public static class AngularTE extends CtlTE {
        public AngularTE() { super(3, Cfg.b("default", true), Cfg.i("xmax", 0, 50, 2), Cfg.i("ymax", 0, 50, 2), Cfg.i("zmax", 0, 50, 2), Cfg.i("p", 1, 100, 10)); }

        @Override
        void act(Flight fc, long t, boolean justOn) {
            double[] w = {this.axis(A_PX, A_NX) / 15.0 * this.cfg.get("xmax") / 10.0, this.axis(A_PY, A_NY) / 15.0 * this.cfg.get("ymax") / 10.0,
                    this.axis(A_PZ, A_NZ) / 15.0 * this.cfg.get("zmax") / 10.0};
            fc.angTick = t; fc.angBody = w; fc.angP = this.p();
            this.status2 = String.format("wy %.2f rad/s", fc.yawRate);
        }
    }

    public static class DistanceTE extends CtlTE {
        public double measured = -1;

        public DistanceTE() { super(4, Cfg.b("default", false), Cfg.e("dmode", 0, "average", "max", "min"), Cfg.i("p", 1, 100, 30),
                Cfg.i("lower", 0, 640, 20), Cfg.i("upper", 0, 640, 80), Cfg.b("invert", false), Cfg.i("range", 4, 64, 32)); }

        @Override
        void act(Flight fc, long t, boolean justOn) {
            List<BlockPos> sensors = new ArrayList<>(this.links);
            if (sensors.isEmpty()) sensors.add(BlockPos.ORIGIN);          // no optical sensor linked: the coupler looks down itself
            double sum = 0, best = Double.NaN;
            int n = 0;
            Vec3d dirSum = Vec3d.ZERO;
            int mode = this.cfg.get("dmode");
            for (BlockPos rel : sensors) {
                BlockPos at = this.pos.add(rel);
                IBlockState s = this.world.getBlockState(at);
                EnumFacing f = s.getPropertyKeys().contains(Base.FACING) ? s.getValue(Base.FACING) : EnumFacing.DOWN;
                Vec3d c = ShipSpace.center(this.world, at), dir = ShipSpace.center(this.world, at.offset(f)).subtract(c).normalize();
                double d = march(this.world, c.add(dir.scale(0.55)), dir, this.cfg.get("range"));
                if (d < 0) continue;
                n++; sum += d; dirSum = dirSum.add(dir);
                best = Double.isNaN(best) ? d : mode == 1 ? Math.max(best, d) : mode == 2 ? Math.min(best, d) : best;
            }
            fc.distTick = t;
            if (n == 0) { this.measured = -1; fc.distVel = new double[3]; this.status2 = "no ground in range"; return; }
            double d = mode == 0 ? sum / n : best;
            this.measured = d;
            double lo = this.cfg.get("lower") / 10.0, hi = this.cfg.get("upper") / 10.0;
            double err;                                                    // + = move along the ray (closer), - = away
            if (!this.cfg.on("invert")) err = d < lo ? d - lo : d > hi ? d - hi : 0;
            else err = d > lo && d < hi ? (d - lo < hi - d ? d - lo : d - hi) : 0;
            Vec3d dir = dirSum.normalize();
            double v = MathHelper.clamp(err * this.p() * 0.5, -8, 8);
            fc.distVel = new double[]{dir.x * v, dir.y * v, dir.z * v};
            this.status2 = String.format("d %.1f  [%.1f..%.1f]", d, lo, hi);
        }
    }

    /** blocks along a world-space ray until a solid world block (ship blocks live elsewhere, so the ray never sees its own craft) */
    static double march(World w, Vec3d from, Vec3d dir, double range) {
        for (double s = 0; s <= range; s += 0.25) {
            BlockPos b = new BlockPos(from.add(dir.scale(s)));
            if (w.isBlockLoaded(b) && w.getBlockState(b).getMaterial().blocksMovement()) return s + 0.55;
        }
        return -1;
    }

    /** Flight Control Terminal: mouse flight from a bound seat */
    public static class TerminalTE extends CtlTE {
        public TerminalTE() { super(5, Cfg.b("default", false), Cfg.e("nose", 0, "n", "e", "s", "w"), Cfg.i("xhair", 0, 128, 64),
                Cfg.e("preset", 0, "agile", "steady"), Cfg.i("maxbank", 10, 85, 65), Cfg.i("fullbank", 5, 85, 35)); }

        @Override
        void pulse() { this.cfg.setInt("default", this.cfg.on("default") ? 0 : 1); this.cfgChanged(); }   // rising edge toggles it

        @Override
        void act(Flight fc, long t, boolean justOn) {
            EntityPlayer pilot = this.pilot();
            if (pilot == null) { this.status2 = this.links.isEmpty() ? "no seat bound" : "seat empty"; return; }
            fc.mouseTick = t;
            fc.mouseYaw = MathHelper.wrapDegrees(pilot.rotationYaw);
            fc.mousePitch = pilot.rotationPitch;
            fc.maxBank = Math.min(this.cfg.get("maxbank"), this.cfg.get("fullbank") * (this.cfg.get("preset") == 0 ? 1.85 : 1.2));
            if (t - fc.fwdLock > 5) { fc.fwdShip = nose(this.cfg.get("nose")); fc.fwdTick = t; }
            this.status2 = pilot.getName() + String.format(" yaw %.0f pitch %.0f", fc.mouseYaw, fc.mousePitch);
        }

        @Nullable
        EntityPlayer pilot() {
            List<BlockPos> seats = this.links.isEmpty() ? null : this.links;
            Vec3d me = ShipSpace.center(this.world, this.pos);
            for (EntityPlayer p : this.world.playerEntities) {
                if (p.getRidingEntity() == null) continue;
                if (seats == null) { if (p.getDistanceSq(me.x, me.y, me.z) < 64) return p; continue; }
                for (BlockPos rel : seats) {
                    Vec3d c = ShipSpace.center(this.world, this.pos.add(rel));
                    if (p.getDistanceSq(c.x, c.y, c.z) < 4) return p;
                }
            }
            return null;
        }
    }

    // ================================================================== displays
    public static class AttDisplayTE extends GTE implements FcGui {
        public AttDisplayTE() { super(Cfg.i("height", 0, 60, 12), Cfg.i("scale", 2, 40, 10), Cfg.i("ground", -50, 50, 0), Cfg.b("plane", true), Cfg.b("axes", true)); }

        @Override
        protected void serverTick() {
            PhysicsObject ship = this.ship();
            if (ship != null) Flight.of(ship, this.world.getTotalWorldTime());    // keeps the attitude numbers flowing for the HUD / goggles
        }
    }

    public static class HudProjTE extends GTE implements FcGui {
        public HudProjTE() { super(Cfg.i("height", 0, 50, 20), Cfg.i("offset", 0, 100, 53), Cfg.i("size", 5, 30, 10), Cfg.e("nose", 0, "n", "e", "s", "w")); }

        @Override
        protected void serverTick() {
            long t = this.world.getTotalWorldTime();
            PhysicsObject ship = this.ship();
            if (ship == null || t % 4 != 0) return;
            Flight fc = Flight.of(ship, t);
            float[] v = Control.hudData(fc, ship);
            float[] w = java.util.Arrays.copyOf(v, v.length + 3);
            w[v.length] = this.cfg.get("size") / 10f;
            w[v.length + 1] = 1;                                           // from a projector: pitch / yaw / roll read-out
            w[v.length + 2] = this.cfg.get("offset") / 100f;
            Vec3d c = ShipSpace.center(this.world, this.pos);
            for (EntityPlayer p : this.world.playerEntities)
                if (p instanceof EntityPlayerMP && p.getDistanceSq(c.x, c.y, c.z) < 14 * 14) Gizmos.NET.sendTo(new Net.Hud(w), (EntityPlayerMP) p);
        }
    }

    public static class ForwardTE extends GTE {
        @Override
        protected void serverTick() {
            PhysicsObject ship = this.ship();
            if (ship == null) return;
            long t = this.world.getTotalWorldTime();
            Flight fc = Flight.of(ship, t);
            EnumFacing f = this.facing();
            fc.fwdShip = new double[]{f.getFrontOffsetX(), 0, f.getFrontOffsetZ()};
            fc.fwdTick = t;
            fc.fwdLock = t;
        }

        @Override
        public void readout(List<Line> out) {
            Vec3d a = ShipSpace.center(this.world, this.pos), b = ShipSpace.center(this.world, this.pos.offset(this.facing()));
            EnumFacing w = EnumFacing.getFacingFromVector((float) (b.x - a.x), 0, (float) (b.z - a.z));
            out.add(new Line("gizmos.read.forward", w.getName().substring(0, 1).toUpperCase(java.util.Locale.ROOT), -1));
        }
    }

    // ================================================================== Redstone Proxy
    public static class ProxyTE extends GTE implements FcGui, Linking {
        final List<BlockPos> links = new ArrayList<>();
        /** last face levels (front, back, left, right, top, bottom) for the screen */
        public int[] faces = new int[6];

        public ProxyTE() {
            super(Cfg.e("f0", 0, ACTIONS), Cfg.e("f1", 0, ACTIONS), Cfg.e("f2", 0, ACTIONS), Cfg.e("f3", 0, ACTIONS), Cfg.e("f4", 0, ACTIONS), Cfg.e("f5", 0, ACTIONS));
        }

        @Override
        public List<BlockPos> links(int list) { return this.links; }

        @Override
        public void linksChanged() { this.sync(); this.markDirty(); }

        /** front, back, left, right, top, bottom as world faces */
        public EnumFacing face(int i) {
            EnumFacing f = this.facing();
            switch (i) {
                case 0: return f;
                case 1: return f.getOpposite();
                case 2: return f.rotateYCCW();
                case 3: return f.rotateY();
                case 4: return EnumFacing.UP;
                default: return EnumFacing.DOWN;
            }
        }

        @Override
        protected void serverTick() {
            long t = this.world.getTotalWorldTime();
            int[] lv = new int[6];
            boolean changed = false;
            for (int i = 0; i < 6; i++) {
                EnumFacing f = this.face(i);
                lv[i] = this.world.getRedstonePower(this.pos.offset(f), f);
                changed |= lv[i] != this.faces[i];
                int a = this.cfg.get("f" + i);
                if (a == 0 || lv[i] == 0) continue;
                for (BlockPos rel : this.links) feed(this.world, this.pos.add(rel), a, lv[i], t);
            }
            this.faces = lv;
            if (changed) this.sync();
        }

        @Override
        protected void saveMore(NBTTagCompound t) { writeLinks(t, "L", this.links); t.setIntArray("Faces", this.faces); }

        @Override
        protected void loadMore(NBTTagCompound t) {
            this.links.clear();
            this.links.addAll(readLinks(t, "L"));
            int[] f = t.getIntArray("Faces");
            if (f.length == 6) this.faces = f;
        }
    }

    // ================================================================== Smart Vector Thrusters
    public static class SvtTE extends Propulsion.ThrusterTE implements FcGui {
        public boolean nozzle;
        long fccTick = -100;
        BlockPos fccRel = BlockPos.ORIGIN;
        /** gimbal: degrees about the two axes across the nozzle (synced), physics copy of the push direction */
        public float gA, gB, prevA, prevB;
        volatile double dx, dy, dz;
        private int gSync;

        public SvtTE() { this(Propulsion.Kind.SVT); }

        public SvtTE(Propulsion.Kind kind) {
            super(kind, Cfg.b("default", true), Cfg.e("flame", 0, "cone", "jet", "off"), Cfg.i("deflect", 0, 30, 30), Cfg.i("nspeed", 30, 720, 270),
                    Cfg.i("volume", 0, 100, 100), Cfg.i("maxthrust", 10, small(kind) ? 600 : 2000, small(kind) ? 200 : 600),
                    Cfg.e("svmode", 0, "smart", "player", "computer"), Cfg.i("idleyaw", -30, 30, 0), Cfg.i("idlepitch", -30, 30, 0), Cfg.b("resetdye", false));
            if (small(kind)) this.burner.tank.setCapacity(1000);
        }

        @Override
        public void cfgChanged() {
            if (this.cfg.on("resetdye")) { this.cfg.setInt("resetdye", 0); this.dye = -1; }   // the screen's [Reset Flame Color]
            super.cfgChanged();
        }

        public static boolean small(Propulsion.Kind k) { return k == Propulsion.Kind.SVT_SMALL || k == Propulsion.Kind.SVT_ION_SMALL || k == Propulsion.Kind.SVT_CREATIVE_SMALL; }

        public boolean small() { return small(this.kind); }

        boolean hasNozzle() { return this.nozzle || this.small() || this.kind.creative; }

        boolean computer(long t) { return t - this.fccTick < 5 && this.cfg.get("svmode") != 1; }

        /** for the FCC: enabled, fuelled / powered and fitted with a nozzle */
        boolean usable() {
            if (!this.hasNozzle() || !enabled(this.world, this.pos, this.cfg)) return false;
            if (this.kind.creative) return true;
            return this.electric() ? this.elec.buffer > 1 || this.elec.met > 0.5 : this.burner.tank.getFluidAmount() > 0;
        }

        @Override
        protected boolean autoEngine(long t) { return this.computer(t) && this.hasNozzle() && enabled(this.world, this.pos, this.cfg); }

        @Override
        protected double wantLevel(@Nullable Flight fc, @Nullable Double g, long t) {
            if (!enabled(this.world, this.pos, this.cfg)) return 0;
            int mode = this.cfg.get("svmode");
            double manual = Math.max(this.redstone(), input(this.world, this.pos, A_LEVEL)) / 15.0;
            if (g != null) return g;
            boolean comp = this.computer(t) && fc != null && fc.active(t);
            if (mode == 2) return comp ? fc.level(this.pos, this.push) : 0;
            if (mode == 1) return manual;
            return comp ? fc.level(this.pos, this.push) : manual;            // Smart Takeover
        }

        @Override
        double maxNewtons() { return this.hasNozzle() ? this.cfg.get("maxthrust") * 1000.0 * (this.oxidized ? 1.25 : 1) : 0; }

        @Override
        public double plumeLength() { return this.cfg.get("flame") == 2 ? 0 : this.kind.plume * this.out * this.cfg.get("length") / 100.0; }

        @Override
        protected void serverTick() {
            super.serverTick();
            long t = this.world.getTotalWorldTime();
            // ---------------- gimbal: lean the nozzle toward the sideways force the computer still misses
            double ta = 0, tb = 0;
            EnumFacing push = this.push;
            EnumFacing[] ab = across(push);
            PhysicsObject ship = this.ship();
            Flight fc = Flight.get(ship);
            int lim = this.cfg.get("deflect");
            if (this.computer(t) && fc != null && fc.active(t) && this.out > 0.01) {
                double[] r = fc.residual, cap = fc.cap;
                double total = 0;
                for (double c : cap) total += c;
                double mine = this.maxNewtons() * this.out, share = total <= 0 ? 0 : this.maxNewtons() / total;
                double la = (r[0] * ab[0].getFrontOffsetX() + r[1] * ab[0].getFrontOffsetY() + r[2] * ab[0].getFrontOffsetZ()) * share;
                double lb = (r[0] * ab[1].getFrontOffsetX() + r[1] * ab[1].getFrontOffsetY() + r[2] * ab[1].getFrontOffsetZ()) * share;
                if (mine > 1) { ta = Math.toDegrees(Math.atan2(la, mine)); tb = Math.toDegrees(Math.atan2(lb, mine)); }
            } else if (this.small()) { ta = this.cfg.get("idleyaw"); tb = this.cfg.get("idlepitch"); }
            ta = MathHelper.clamp(ta, -lim, lim);
            tb = MathHelper.clamp(tb, -lim, lim);
            float step = this.cfg.get("nspeed") / 20f;
            this.gA += MathHelper.clamp((float) ta - this.gA, -step, step);
            this.gB += MathHelper.clamp((float) tb - this.gB, -step, step);
            double a = Math.toRadians(this.gA), b = Math.toRadians(this.gB);
            Vector3d d = new Vector3d(push.getFrontOffsetX(), push.getFrontOffsetY(), push.getFrontOffsetZ())
                    .add(new Vector3d(ab[0].getFrontOffsetX(), ab[0].getFrontOffsetY(), ab[0].getFrontOffsetZ()).mul(Math.tan(a)))
                    .add(new Vector3d(ab[1].getFrontOffsetX(), ab[1].getFrontOffsetY(), ab[1].getFrontOffsetZ()).mul(Math.tan(b))).normalize();
            this.dx = d.x; this.dy = d.y; this.dz = d.z;
            int q = Math.round(this.gA) * 100 + Math.round(this.gB);
            if (q != this.gSync) { this.gSync = q; this.sync(); }
        }

        /** the two axes across a push direction */
        public static EnumFacing[] across(EnumFacing f) {
            switch (f.getAxis()) {
                case Y: return new EnumFacing[]{EnumFacing.EAST, EnumFacing.SOUTH};
                case X: return new EnumFacing[]{EnumFacing.UP, EnumFacing.SOUTH};
                default: return new EnumFacing[]{EnumFacing.EAST, EnumFacing.UP};
            }
        }

        @Override
        public void physics(AeroForces.Phys p) {
            double n = this.newtons;
            if (n <= 0 || this.isInvalid()) return;
            Vector3d at = new Vector3d(this.pos.getX() + 0.5, this.pos.getY() + 0.5, this.pos.getZ() + 0.5);
            double x = this.dx, y = this.dy, z = this.dz;
            if (x == 0 && y == 0 && z == 0) { x = this.push.getFrontOffsetX(); y = this.push.getFrontOffsetY(); z = this.push.getFrontOffsetZ(); }
            p.pushLocal(at, new Vector3d(x * n, y * n, z * n));
        }

        @Override
        protected void clientTick() {
            this.prevA = this.gA;
            this.prevB = this.gB;
            if (this.cfg.get("flame") != 2) super.clientTick();
        }

        @Override
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) {
            if (held.getItem() == NOZZLE && !this.hasNozzle()) {
                if (!this.world.isRemote) { this.nozzle = true; if (!p.capabilities.isCreativeMode) held.shrink(1); this.sync(); }
                return 1;
            }
            if (held.getItem() == GItems.THRUSTER_LENS || held.getItem() instanceof GItems.Upgrade) return -1;   // not a G&G thruster
            if (p.isSneaking() && held.isEmpty() && this.nozzle) {
                if (!this.world.isRemote) { this.nozzle = false; p.inventory.placeItemBackInInventory(this.world, new ItemStack(NOZZLE)); this.sync(); }
                return 1;
            }
            return super.use(p, held, side, hx, hy, hz);
        }

        @Override
        protected void broken() {
            super.broken();
            if (this.nozzle) Block.spawnAsEntity(this.world, this.pos, new ItemStack(NOZZLE));
        }

        /** fuel into the 4 faces across the nozzle (small: the base underside) */
        boolean fuelFace(@Nullable EnumFacing f) {
            if (f == null) return true;
            return this.small() ? f == this.facing().getOpposite() : f.getAxis() != this.facing().getAxis();
        }

        @Override
        public boolean hasCapability(Capability<?> cap, @Nullable EnumFacing f) {
            if (cap == CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY) return !this.electric() && !this.kind.creative && this.fuelFace(f);
            if (cap == net.minecraftforge.energy.CapabilityEnergy.ENERGY) return this.electric() && (f == null || f.getAxis() != this.facing().getAxis() || this.small());
            return super.hasCapability(cap, f);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T getCapability(Capability<T> cap, @Nullable EnumFacing f) {
            if (cap == CapabilityFluidHandler.FLUID_HANDLER_CAPABILITY) return !this.electric() && !this.kind.creative && this.fuelFace(f) ? (T) this.burner.tank : null;
            return super.getCapability(cap, f);
        }

        @Override
        public void readout(List<Line> out) {
            super.readout(out);
            out.add(new Line("gizmos.read.nozzle", (this.hasNozzle() ? "fitted" : "MISSING") + String.format("  gimbal %.0f/%.0f deg", this.gA, this.gB), -1));
        }

        @Override
        protected void saveMore(NBTTagCompound t) {
            super.saveMore(t);
            t.setBoolean("Nozzle", this.nozzle);
            t.setFloat("GA", this.gA);
            t.setFloat("GB", this.gB);
            t.setInteger("SvtKind", this.kind.ordinal());
        }

        @Override
        protected void loadMore(NBTTagCompound t) {
            super.loadMore(t);
            this.nozzle = t.getBoolean("Nozzle");
            this.gA = t.getFloat("GA");
            this.gB = t.getFloat("GB");
        }
    }

    // ================================================================== Copycat Integrated Sails
    public static class SailTE extends GTE implements FcGui, AeroForces.Source {
        public ItemStack material = ItemStack.EMPTY;
        public boolean triangle;
        long fccTick = -100;
        volatile boolean on;
        volatile double area;
        volatile int nx, ny, nz;

        public SailTE() { super(Cfg.b("default", false)); }

        public int tier() {
            Block b = this.getBlockType();
            return b == SAILS[2] ? 3 : b == SAILS[1] ? 2 : 1;
        }

        @Override
        protected void serverTick() {
            EnumFacing f = this.facing();
            this.nx = f.getFrontOffsetX(); this.ny = f.getFrontOffsetY(); this.nz = f.getFrontOffsetZ();
            // aerodynamics off by default (like FC): Default State / Master Switch, or a fixed-wing FCC that links it
            this.on = enabled(this.world, this.pos, this.cfg) || this.world.getTotalWorldTime() - this.fccTick < 5;
            this.area = Gizmos.Conf.plateArea * new double[]{0, 1.0, 1.6, 2.4}[this.tier()] * (this.triangle ? 0.5 : 1);
        }

        @Override
        public void physics(AeroForces.Phys p) {
            if (!this.on || this.isInvalid()) return;
            Vector3d at = new Vector3d(this.pos.getX() + 0.5, this.pos.getY() + 0.5, this.pos.getZ() + 0.5);
            Vector3d nw = p.worldDir(new Vector3d(this.nx, this.ny, this.nz));
            Vector3d v = p.velocityAt(at);
            double vn = v.dot(nw);
            p.push(at, nw.mul(-0.6 * vn * v.length() * this.area));          // flat plate: shape + material only look, the tier sets the lift
        }

        @Override
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) {
            if (p.isSneaking() && held.isEmpty()) {
                if (!this.world.isRemote) { this.triangle = !this.triangle; this.sync(); }
                return 1;
            }
            if (!held.isEmpty() && held.getItem() instanceof net.minecraft.item.ItemBlock && this.material.isEmpty()) {
                Block b = ((net.minecraft.item.ItemBlock) held.getItem()).getBlock();
                if (b.getDefaultState().isFullCube()) {
                    if (!this.world.isRemote) { this.material = held.copy().splitStack(1); if (!p.capabilities.isCreativeMode) held.shrink(1); this.sync(); }
                    return 1;
                }
            }
            if (p.isSneaking() && !this.material.isEmpty() && held.isEmpty()) return 0;
            return 0;
        }

        @Override
        protected void broken() { if (!this.material.isEmpty()) Block.spawnAsEntity(this.world, this.pos, this.material); }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.status", (this.on ? "aerodynamics ON" : "aerodynamics off") + (this.triangle ? ", triangle" : ""), -1));
        }

        @Override
        protected void saveMore(NBTTagCompound t) { Base.writeStack(t, "Mat", this.material); t.setBoolean("Tri", this.triangle); }

        @Override
        protected void loadMore(NBTTagCompound t) { this.material = Base.readStack(t, "Mat"); this.triangle = t.getBoolean("Tri"); }
    }

    // ================================================================== Navigation Terminal + Profile
    public static class NavTermTE extends GTE implements FcGui {
        public ItemStack profile = ItemStack.EMPTY;
        int wp;
        double ox, oy, oz;
        boolean started;
        public String task = "Blocked", reason = "Insert a navigation profile.";
        private boolean drove;

        public NavTermTE() { super(Cfg.b("default", false), Cfg.b("pathaa", false)); }

        @Override
        protected void serverTick() {
            long t = this.world.getTotalWorldTime();
            PhysicsObject ship = this.ship();
            Flight fc = ship == null ? null : Flight.of(ship, t);
            String task, reason = "";
            List<double[]> wps = waypoints(this.profile);
            boolean on = enabled(this.world, this.pos, this.cfg);
            if (!on) { task = "Blocked"; reason = "Terminal disabled."; this.started = false; }
            else if (wps.isEmpty()) { task = "Blocked"; reason = this.profile.isEmpty() ? "Insert a navigation profile." : "The profile has no waypoints."; }
            else if (fc == null) { task = "Blocked"; reason = "Not on a craft."; }
            else {
                NBTTagCompound tag = this.profile.getTagCompound();
                Vec3d me = ShipSpace.center(this.world, this.pos);
                if (!this.started) { this.started = true; this.wp = 0; this.ox = me.x; this.oy = me.y; this.oz = me.z; }
                boolean rel = tag.getInteger("Frame") == 1;
                if (this.wp >= wps.size()) {
                    task = "Done";
                    fc.autoVel = new double[]{0, 0, 0};
                } else {
                    double[] w = wps.get(this.wp);
                    double tx = w[0] + (rel ? this.ox : 0), ty = w[1] + (rel ? this.oy : 0), tz = w[2] + (rel ? this.oz : 0);
                    double ex = tx - fc.comX, ey = ty - fc.comY, ez = tz - fc.comZ;
                    double dist = Math.sqrt(ex * ex + ey * ey + ez * ez);
                    double lin = Math.max(1, tag.getInteger("Lin")), sp = Math.min(lin, dist * 0.5 + 0.5);
                    if (this.cfg.on("pathaa") && ey < 2 && march(this.world, me, new Vec3d(ex, 0, ez).normalize(), 12) > 0) ey = 6;   // path obstacle avoidance: climb over
                    fc.autoVel = dist < 0.01 ? new double[3] : new double[]{ex / dist * sp, ey / dist * sp, ez / dist * sp};
                    double hd = Math.toDegrees(Math.atan2(-ex, ez));
                    fc.autoHeading = tag.getInteger("Att") == 0 && Math.sqrt(ex * ex + ez * ez) > 3 ? hd : tag.getInteger("Att") == 1 ? tag.getDouble("Yaw") : Double.NaN;
                    fc.controllerTick = t;
                    if (dist < 2.5) this.wp++;
                    task = "Waypoint " + (this.wp + 1) + "/" + wps.size() + String.format(" (%.0f m)", dist);
                }
                this.drove = true;
            }
            if ((!on || wps.isEmpty()) && this.drove && fc != null) { fc.autoVel = null; fc.autoHeading = Double.NaN; this.drove = false; }
            if (!task.equals(this.task) || !reason.equals(this.reason) || t % 20 == 0) { this.task = task; this.reason = reason; this.sync(); }
        }

        @Override
        protected int use(EntityPlayer p, ItemStack held, EnumFacing side, float hx, float hy, float hz) {
            if (held.getItem() == NAV_PROFILE && this.profile.isEmpty()) {
                if (!this.world.isRemote) { this.profile = held.copy().splitStack(1); held.shrink(1); this.started = false; this.sync(); }
                return 1;
            }
            if (p.isSneaking() && held.isEmpty() && !this.profile.isEmpty()) {
                if (!this.world.isRemote) { p.inventory.placeItemBackInInventory(this.world, this.profile); this.profile = ItemStack.EMPTY; this.sync(); }
                return 1;
            }
            return 0;
        }

        @Override
        protected void broken() { if (!this.profile.isEmpty()) Block.spawnAsEntity(this.world, this.pos, this.profile); }

        @Override
        public void readout(List<Line> out) {
            out.add(new Line("gizmos.read.status", "Task: " + this.task, -1));
            out.add(new Line("gizmos.read.profile", this.profile.isEmpty() ? "Empty" : NavProfile.name(this.profile), -1));
        }

        @Override
        protected void saveMore(NBTTagCompound t) {
            Base.writeStack(t, "Profile", this.profile);
            t.setInteger("Wp", this.wp);
            t.setBoolean("Started", this.started);
            t.setDouble("OX", this.ox); t.setDouble("OY", this.oy); t.setDouble("OZ", this.oz);
            t.setString("Task", this.task);
            t.setString("Reason", this.reason);
        }

        @Override
        protected void loadMore(NBTTagCompound t) {
            this.profile = Base.readStack(t, "Profile");
            this.wp = t.getInteger("Wp");
            this.started = t.getBoolean("Started");
            this.ox = t.getDouble("OX"); this.oy = t.getDouble("OY"); this.oz = t.getDouble("OZ");
            this.task = t.getString("Task");
            this.reason = t.getString("Reason");
        }
    }

    /** profile waypoints [x, y, z] */
    public static List<double[]> waypoints(ItemStack s) {
        List<double[]> r = new ArrayList<>();
        if (s.isEmpty() || !s.hasTagCompound()) return r;
        NBTTagList l = s.getTagCompound().getTagList("Wps", 10);
        for (int i = 0; i < l.tagCount(); i++) { NBTTagCompound c = l.getCompoundTagAt(i); r.add(new double[]{c.getDouble("X"), c.getDouble("Y"), c.getDouble("Z")}); }
        return r;
    }

    public static class NavProfile extends GItems.Tip {
        public NavProfile() { super("gizmos.tip.nav_profile"); this.setMaxStackSize(1); }

        static String name(ItemStack s) {
            String n = s.hasTagCompound() ? s.getTagCompound().getString("Name") : "";
            return n.isEmpty() ? "(unnamed)" : n;
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void addInformation(ItemStack s, @Nullable World w, List<String> t, ITooltipFlag f) {
            super.addInformation(s, w, t, f);
            if (s.hasTagCompound()) t.add("§e" + name(s) + " §7- " + waypoints(s).size() + " waypoint(s)");
        }
    }

    /** edits the Navigation Profile held in the other hand */
    public static class NavBuilder extends GItems.Tip {
        public NavBuilder() { super("gizmos.tip.nav_builder"); this.setMaxStackSize(1); }

        @Override
        public ActionResult<ItemStack> onItemRightClick(World w, EntityPlayer p, EnumHand hand) {
            EnumHand other = hand == EnumHand.MAIN_HAND ? EnumHand.OFF_HAND : EnumHand.MAIN_HAND;
            if (p.getHeldItem(other).getItem() != NAV_PROFILE) {
                if (!w.isRemote) Base.say(p, "gizmos.msg.nav_hold_profile");
                return new ActionResult<>(EnumActionResult.FAIL, p.getHeldItem(hand));
            }
            if (w.isRemote) Gizmos.proxy.openNavBuilder(other);
            return new ActionResult<>(EnumActionResult.SUCCESS, p.getHeldItem(hand));
        }
    }

    // ================================================================== Aerodynamic Trail Creator
    public static class TrailTE extends GTE implements FcGui {
        /** client: world points of the ribbon (newest last) */
        public final java.util.ArrayDeque<double[]> points = new java.util.ArrayDeque<>();
        private Vec3d last;

        public TrailTE() { super(Cfg.i("length", 5, 400, 80), Cfg.i("thick", 1, 50, 2), Cfg.i("minspeed", 0, 100, 0), Cfg.i("density", 10, 100, 100),
                Cfg.b("default", true), Cfg.i("rgb", 0, 0xFFFFFF, 0xFFFFFF), Cfg.i("alpha", 0, 255, 118)); }

        @Override
        protected void clientTick() {
            Vec3d c = ShipSpace.center(this.world, this.pos);
            double speed = this.last == null ? 0 : c.distanceTo(this.last) * 20;
            this.last = c;
            boolean emit = this.cfg.on("default") && speed >= this.cfg.get("minspeed") && speed > 0.5
                    && (this.cfg.get("density") >= 100 || this.world.rand.nextInt(100) < this.cfg.get("density"));
            if (emit) this.points.addLast(new double[]{c.x, c.y, c.z, this.world.getTotalWorldTime()});
            long now = this.world.getTotalWorldTime();
            while (!this.points.isEmpty() && (this.points.size() > this.cfg.get("length") || now - this.points.peekFirst()[3] > this.cfg.get("length"))) this.points.removeFirst();
        }
    }

    // ================================================================== Tailhook + Arresting Cable Anchor
    static final Set<WireTE> WIRES = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    public static class WireTE extends GTE {
        @Nullable
        public BlockPos partner;
        /** world point the cable is pulled to while a hook is caught (client render), or null */
        @Nullable
        public double[] caught;

        @Override
        protected void serverTick() {
            WIRES.add(this);
            if (this.world.getTotalWorldTime() % 40 != 0) return;
            BlockPos p = null;
            EnumFacing f = this.facing();
            for (int i = 2; i <= 32 && p == null; i++) {
                BlockPos q = this.pos.offset(f, i);
                if (this.world.getTileEntity(q) instanceof WireTE) p = q;
            }
            if (p == null ? this.partner != null : !p.equals(this.partner)) { this.partner = p; this.sync(); }
        }

        @Override
        public void invalidate() { super.invalidate(); WIRES.remove(this); }

        @Override
        protected void saveMore(NBTTagCompound t) {
            if (this.partner != null) t.setLong("Partner", this.partner.toLong());
            if (this.caught != null) t.setTag("Caught", doubles(this.caught));
        }

        @Override
        protected void loadMore(NBTTagCompound t) {
            this.partner = t.hasKey("Partner") ? BlockPos.fromLong(t.getLong("Partner")) : null;
            if (t.hasKey("Caught")) { NBTTagList l = t.getTagList("Caught", 6); this.caught = new double[]{l.getDoubleAt(0), l.getDoubleAt(1), l.getDoubleAt(2)}; }
            else this.caught = null;
        }

        @Override
        public void readout(List<Line> out) { out.add(new Line("gizmos.read.status", this.partner == null ? "no partner anchor in line" : this.caught != null ? "CAUGHT" : "armed", -1)); }
    }

    public static class HookTE extends GTE implements FcGui, AeroForces.Source {
        @Nullable
        WireTE wire;
        int caughtTicks;
        volatile boolean braking;

        public HookTE() { super(Cfg.b("default", true), Cfg.i("brake", 5, 100, 25)); }

        @Override
        protected void serverTick() {
            PhysicsObject ship = this.ship();
            if (ship == null) { this.release(); return; }
            long t = this.world.getTotalWorldTime();
            Flight fc = Flight.of(ship, t);
            Vec3d tip = ShipSpace.center(this.world, this.pos).add(ShipSpace.center(this.world, this.pos.offset(this.facing())).subtract(ShipSpace.center(this.world, this.pos)).scale(0.5));
            if (this.wire == null) {
                if (!enabled(this.world, this.pos, this.cfg) || fc.speed < 1) return;
                for (WireTE w : WIRES) {
                    if (w.isInvalid() || w.partner == null || w.getWorld() != this.world) continue;
                    Vec3d a = ShipSpace.center(this.world, w.getPos()).addVector(0, 0.2, 0), b = ShipSpace.center(this.world, w.partner).addVector(0, 0.2, 0);
                    if (segDist(tip, a, b) < 0.8) {
                        this.wire = w; this.caughtTicks = 0;
                        this.world.playSound(null, tip.x, tip.y, tip.z, SoundEvents.ENTITY_LEASHKNOT_PLACE, SoundCategory.BLOCKS, 2, 0.6F);
                        break;
                    }
                }
                return;
            }
            this.caughtTicks++;
            this.braking = true;
            this.wire.caught = new double[]{tip.x, tip.y, tip.z};
            if (this.caughtTicks % 2 == 0) this.wire.sync();
            if ((fc.speed < 0.3 && this.caughtTicks > 10) || this.caughtTicks > 400) this.release();
        }

        void release() {
            this.braking = false;
            if (this.wire != null) { this.wire.caught = null; this.wire.sync(); this.wire = null; }
        }

        @Override
        public void physics(AeroForces.Phys p) {
            if (!this.braking || this.isInvalid()) return;
            Vector3dc v = p.calc.getLinearVelocity();
            if (v == null) return;
            Vector3d at = new Vector3d(this.pos.getX() + 0.5, this.pos.getY() + 0.5, this.pos.getZ() + 0.5);
            Vector3d f = new Vector3d(v.x(), 0, v.z()).mul(-p.mass() * this.cfg.get("brake") / 10.0);   // the cable pays out against a brake
            p.push(at, f);
        }

        @Override
        public void readout(List<Line> out) { out.add(new Line("gizmos.read.status", this.braking ? "CAUGHT - braking" : enabled(this.world, this.pos, this.cfg) ? "hook down" : "hook up", -1)); }
    }

    static double segDist(Vec3d p, Vec3d a, Vec3d b) {
        Vec3d ab = b.subtract(a);
        double l = ab.lengthSquared();
        double s = l < 1e-6 ? 0 : MathHelper.clamp(p.subtract(a).dotProduct(ab) / l, 0, 1);
        return p.distanceTo(a.add(ab.scale(s)));
    }

    // ================================================================== Calculator
    public static class Calculator extends GItems.Tip {
        public Calculator() { super("gizmos.tip.calculator"); this.setMaxStackSize(1); }

        @Override
        public EnumActionResult onItemUse(EntityPlayer p, World w, BlockPos pos, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            if (w.isRemote) return EnumActionResult.SUCCESS;
            PhysicsObject ship = GizmoBridge.ship(w, pos);
            if (ship == null) { Base.say(p, "gizmos.msg.calc_no_craft"); return EnumActionResult.SUCCESS; }
            ItemStack st = p.getHeldItem(hand);
            NBTTagCompound tag = st.hasTagCompound() ? st.getTagCompound() : new NBTTagCompound();
            NBTTagList l = tag.getTagList("Crafts", 10);
            Flight fc = Flight.of(ship, w.getTotalWorldTime());
            NBTTagCompound r = new NBTTagCompound();
            double mass = ship.getInertiaData() == null ? 0 : ship.getInertiaData().getGameTickMass();
            Vec3d c = ShipSpace.center(w, pos);
            r.setDouble("Mass", mass);
            r.setDouble("X", fc.comX == 0 ? c.x : fc.comX); r.setDouble("Y", fc.comY == 0 ? c.y : fc.comY); r.setDouble("Z", fc.comZ == 0 ? c.z : fc.comZ);
            r.setDouble("Pitch", fc.pitch); r.setDouble("Yaw", fc.heading); r.setDouble("Roll", fc.roll);
            r.setDouble("Speed", fc.speed);
            r.setDouble("Lift", fc.cap[EnumFacing.UP.getIndex()]);
            double total = 0;
            for (double v : fc.cap) total += v;
            r.setDouble("Thrust", total);
            r.setLong("Time", w.getTotalWorldTime());
            l.appendTag(r);
            while (l.tagCount() > 8) l.removeTag(0);
            tag.setTag("Crafts", l);
            st.setTagCompound(tag);
            Base.say(p, "gizmos.msg.calc_recorded", l.tagCount());
            return EnumActionResult.SUCCESS;
        }

        @Override
        public ActionResult<ItemStack> onItemRightClick(World w, EntityPlayer p, EnumHand hand) {
            if (w.isRemote) Gizmos.proxy.openCalculator(hand);
            return new ActionResult<>(EnumActionResult.SUCCESS, p.getHeldItem(hand));
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void addInformation(ItemStack s, @Nullable World w, List<String> t, ITooltipFlag f) {
            super.addInformation(s, w, t, f);
            t.add("§7Recorded craft: " + (s.hasTagCompound() ? s.getTagCompound().getTagList("Crafts", 10).tagCount() : 0));
        }
    }

    // ================================================================== Tool Gun
    public static class ToolGun extends GItems.Tip {
        static final java.util.UUID REACH = java.util.UUID.fromString("6c3e1a52-9b0f-4f7e-a1d3-5f0c9e2b7a41");

        public ToolGun() { super("gizmos.tip.tool_gun"); this.setMaxStackSize(1); }

        @Override
        public EnumActionResult onItemUse(EntityPlayer p, World w, BlockPos pos, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            if (w.isRemote) return EnumActionResult.SUCCESS;
            ItemStack st = p.getHeldItem(hand);
            NBTTagCompound tag = st.hasTagCompound() ? st.getTagCompound() : new NBTTagCompound();
            TileEntity te = w.getTileEntity(pos);
            boolean hub = te instanceof FccTE || te instanceof ProxyTE || te instanceof TerminalTE || te instanceof DistanceTE;
            if (p.isSneaking() && hub) {                                    // clear its links
                Linking l = (Linking) te;
                for (int i = 0; i < 3; i++) l.links(i).clear();
                l.linksChanged();
                Base.say(p, "gizmos.msg.gun_cleared", nameAt(w, pos));
                return EnumActionResult.SUCCESS;
            }
            if (hub && tag.hasKey("Sel") && tag.getInteger("Dim") == w.provider.getDimension()) {
                BlockPos sel = BlockPos.fromLong(tag.getLong("Sel"));
                TileEntity st2 = w.getTileEntity(sel);
                int list;
                if (te instanceof FccTE) {
                    if (st2 instanceof CtlTE) list = 0;
                    else if (st2 instanceof Propulsion.ThrusterTE) list = 1;
                    else if (st2 instanceof SailTE) list = 2;
                    else { Base.say(p, "gizmos.msg.gun_wrong"); return EnumActionResult.SUCCESS; }
                } else list = 0;                                            // proxy: any device; terminal: a seat; distance: a sensor
                if (te instanceof ProxyTE && !(st2 instanceof FcGui || st2 instanceof CtlTE)) { Base.say(p, "gizmos.msg.gun_wrong"); return EnumActionResult.SUCCESS; }
                List<BlockPos> l = ((Linking) te).links(list);
                BlockPos rel = sel.subtract(pos);
                if (l.remove(rel)) Base.say(p, "gizmos.msg.gun_unlinked", nameAt(w, sel), nameAt(w, pos));
                else if (l.size() >= 32) Base.say(p, "gizmos.msg.linker_full");
                else { l.add(rel); Base.say(p, "gizmos.msg.gun_linked", nameAt(w, sel), nameAt(w, pos)); }
                ((Linking) te).linksChanged();
                return EnumActionResult.SUCCESS;
            }
            tag.setLong("Sel", pos.toLong());
            tag.setInteger("Dim", w.provider.getDimension());
            st.setTagCompound(tag);
            Base.say(p, "gizmos.msg.gun_selected", nameAt(w, pos));
            return EnumActionResult.SUCCESS;
        }

        @Override
        public boolean hasEffect(ItemStack s) { return s.hasTagCompound() && s.getTagCompound().hasKey("Sel"); }

        @Override
        public boolean canDestroyBlockInCreative(World w, BlockPos pos, ItemStack s, EntityPlayer p) { return false; }

        @Override
        public float getDestroySpeed(ItemStack s, IBlockState st) { return 0; }

        @Override
        @SuppressWarnings("deprecation")
        public com.google.common.collect.Multimap<String, AttributeModifier> getAttributeModifiers(EntityEquipmentSlot slot, ItemStack s) {
            com.google.common.collect.Multimap<String, AttributeModifier> m = super.getAttributeModifiers(slot, s);
            if (slot == EntityEquipmentSlot.MAINHAND) m.put(EntityPlayer.REACH_DISTANCE.getName(), new AttributeModifier(REACH, "Tool Gun reach", 1.5, 0));
            return m;
        }
    }

    /** the tool gun's link lines need every linking tile near the player (client) */
    public static List<BlockPos> linkTargets(TileEntity te) {
        List<BlockPos> r = new ArrayList<>();
        if (!(te instanceof Linking)) return r;
        Linking l = (Linking) te;
        int n = te instanceof FccTE ? 3 : 1;
        for (int i = 0; i < n; i++) for (BlockPos rel : l.links(i)) r.add(te.getPos().add(rel));
        return r;
    }

}
