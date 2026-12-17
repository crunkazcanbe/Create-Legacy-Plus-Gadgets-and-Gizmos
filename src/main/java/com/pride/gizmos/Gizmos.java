package com.pride.gizmos;

import net.minecraft.block.Block;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.config.Config;
import net.minecraftforge.common.config.ConfigManager;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.client.event.ConfigChangedEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.common.registry.EntityRegistry;
import net.minecraftforge.fml.common.registry.GameRegistry;
import nl.melonstudios.create.event.RegisterStressValuesEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Create Legacy+: Gadgets & Gizmos - our own 1.12.2 take on "Create Aeronautics: Gadgets & Gizmos" (Riieno) and the
 * flight computer / node editor / hologram ideas of "Create: Flight Control". Both originals are All Rights Reserved:
 * nothing of theirs is copied here - code, art, models and text are written new, only behaviour and look are matched.
 * Built on Create Legacy+ (kinetics, Redstone Links, contraptions) and its Aeronautics port on Valkyrien Skies 1.
 */
@Mod(modid = Gizmos.MODID, name = "Create Legacy+: Gadgets & Gizmos", version = "1.0.0",
        dependencies = "required-after:create;required-after:valkyrienskies;required-after:melonlib", acceptedMinecraftVersions = "1.12.2")
public class Gizmos {
    public static final String MODID = "createlegacygizmos";
    public static final Logger LOG = LogManager.getLogger("createlegacygizmos");
    public static final SimpleNetworkWrapper NET = NetworkRegistry.INSTANCE.newSimpleChannel(MODID);

    @Mod.Instance(MODID)
    public static Gizmos INSTANCE;

    @SidedProxy(clientSide = "com.pride.gizmos.client.GClient", serverSide = "com.pride.gizmos.Gizmos$Proxy")
    public static Proxy proxy;

    public static final CreativeTabs TAB = new CreativeTabs(MODID) {
        @Override
        public ItemStack getTabIconItem() { return new ItemStack(GBlocks.THRUSTER); }
    };

    @Config(modid = MODID, name = "createlegacygizmos")
    public static final class Conf {
        @Config.Comment("Thruster full thrust in newtons (mini x0.35, beam x2.5; upgrades/lens/oxidizer add on top)")
        public static double thrusterNewtons = 400000;
        @Config.Comment("RCS thruster: newtons per nozzle at 256 RPM")
        public static double rcsNewtons = 80000;
        @Config.Comment("Thrusters burn furnace fuel (beam thrusters FE); false = free")
        public static boolean thrustersNeedFuel = true;
        @Config.Comment("Furnace burn-ticks a full-throttle thruster uses per tick (coal = 1600)")
        public static double fuelPerTick = 4;
        @Config.Comment("FE per tick of a full-throttle beam thruster")
        public static int beamFePerTick = 400;
        @Config.Comment("Industrial Alternator FE per tick per RPM")
        public static double alternatorFePerRpm = 2;
        @Config.Comment("Industrial Motor FE per tick per RPM")
        public static double motorFePerRpm = 2.5;
        @Config.Comment("Industrial Motor stress capacity (SU)")
        public static double motorCapacity = 1024;
        @Config.Comment("Aileron bearing: lifting area per rotor block (m^2)")
        public static double plateArea = 12;
        @Config.Comment("Physics staff uses backtank air")
        public static boolean staffNeedsAir = true;
        @Config.Comment("Powered zipline: motor acceleration (m/s^2) and top speed (m/s)")
        public static double ziplineAccel = 6, ziplineMaxSpeed = 14;

        @Config.Comment("mB per tick a full-throttle Thruster burns at impulse 1.0, 100 % mixture (kerosene 1.25 = 0.4 mB/t = 480 mB/min; mini x0.4)")
        public static double fuelMbPerTick = 0.5;
        @Config.Comment("Extra liquid fuels: 'fluid name fragment=impulse' (kerosene = 1.25, diesel = 1.0, ethanol = 0.8)")
        public static String[] extraFuels = {};
        @Config.Comment("Electric machines (ion/beam thruster, servo/vector bearings, controllers) need power from a bus. Machines placed before supply lines existed keep running until a supply is fitted on their ship")
        public static boolean machinesNeedPower = true;
        @Config.Comment("Watts: beam (ion) thruster at full output")
        public static double beamWatts = 8000;
        @Config.Comment("Watts: a flight controller / advanced controller computer")
        public static double computerWatts = 150;
        @Config.Comment("Watts: a servo / vector / aileron bearing while it moves")
        public static double servoWatts = 1200;

        @Config.Comment("Log the flight computer's numbers every few seconds (debugging)")
        public static boolean debugFlight = false;

        private Conf() { }
    }

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent e) {
        MinecraftForge.EVENT_BUS.register(this);
        MinecraftForge.EVENT_BUS.register(new Supply.Events());
        if (net.minecraftforge.fml.common.Loader.isModLoaded("powergrid")) GBlocks.ALL.add(PgInlet.make());
        GItems.THRUSTER_LENS = item(new GItems.Tip("gizmos.tip.lens"), "thruster_lens");
        for (int i = 0; i < 16; i++) {                       // G&G names: propulsion_upgrade_tN, processing_upgrade_<kind>_tN
            int k = i & 3, tier = (i >> 2) + 1;
            GItems.UPGRADES[i] = item(new GItems.Upgrade(i), k == 0 ? "propulsion_upgrade_t" + tier : "processing_upgrade_" + Propulsion.UPGRADES[k] + "_t" + tier);
        }
        for (int i = 0; i < 4; i++) item(new GItems.Upgrade(i), Propulsion.UPGRADES[i] + "_upgrade").setCreativeTab(null);   // pre-tier items (old worlds) = tier 1
        GItems.BLACKSTONE_ALLOY = item(new GItems.Tip(null), "blackstone_alloy");
        GItems.BLACKSTONE_SHEET = item(new GItems.Tip(null), "blackstone_sheet");
        GItems.COMPUTATION_MECHANISM = item(new GItems.Tip(null), "computation_mechanism");
        GItems.LINKER = item(new GItems.Linker(), "contraption_network_linker");
        GItems.CLIPBOARD = item(new GItems.Clipboard(), "configuration_clipboard");
        GItems.SCHEDULE = item(new GItems.Schedule(), "shipping_schedule");
        GItems.STAFF = item(new GItems.Staff(), "physics_staff");
        GItems.GOGGLES = item(new GItems.Goggles(), "smart_goggles");
        GItems.PORTABLE_CONTROLLER = item(new GItems.Remote(false), "portable_contraption_controller");
        GItems.PORTABLE_ACC = item(new GItems.Remote(true), "portable_advanced_contraption_controller");
        GItems.ZIPLINE = item(new GItems.ZiplineItem(), "powered_zipline");
        GItems.LAUNCHER = item(new GItems.Launcher(), "entity_launcher");
        Extras.MANNEQUIN_ITEM = item(new Extras.MannequinItem(), "player_mannequin");
        Extras.MANIFEST = item(new Extras.Manifest(), "shipping_manifest");
        Extras.TABLET = item(new Extras.Tablet(), "smart_tablet");
        Parity.items();
        FlightControl.init();

        GameRegistry.registerTileEntity(Propulsion.ThrusterTE.class, new ResourceLocation(MODID, "thruster"));
        GameRegistry.registerTileEntity(Supply.InletTE.class, new ResourceLocation(MODID, "power_inlet"));
        if (net.minecraftforge.fml.common.Loader.isModLoaded("powergrid")) GameRegistry.registerTileEntity(PgInlet.tile(), new ResourceLocation(MODID, "grid_inlet"));
        GameRegistry.registerTileEntity(Propulsion.MiniThrusterTE.class, new ResourceLocation(MODID, "mini_thruster"));
        GameRegistry.registerTileEntity(Propulsion.BeamThrusterTE.class, new ResourceLocation(MODID, "beam_thruster"));
        GameRegistry.registerTileEntity(Propulsion.RcsTE.class, new ResourceLocation(MODID, "rcs_thruster"));
        GameRegistry.registerTileEntity(Propulsion.OxidizerTE.class, new ResourceLocation(MODID, "fuel_oxidizer"));
        GameRegistry.registerTileEntity(Control.ControllerTE.class, new ResourceLocation(MODID, "contraption_controller"));
        GameRegistry.registerTileEntity(Control.AccTE.class, new ResourceLocation(MODID, "advanced_contraption_controller"));
        GameRegistry.registerTileEntity(Control.DockTE.class, new ResourceLocation(MODID, "ship_dock"));
        GameRegistry.registerTileEntity(Control.DataLinkTE.class, new ResourceLocation(MODID, "advanced_data_link"));
        GameRegistry.registerTileEntity(Control.DoubleButtonTE.class, new ResourceLocation(MODID, "double_button"));
        GameRegistry.registerTileEntity(Control.HologramTE.class, new ResourceLocation(MODID, "holographic_display"));
        GameRegistry.registerTileEntity(Control.DisplayTE.class, new ResourceLocation(MODID, "acc_display"));
        GameRegistry.registerTileEntity(Actuators.ServoTE.class, new ResourceLocation(MODID, "servo_bearing"));
        GameRegistry.registerTileEntity(Actuators.VectorTE.class, new ResourceLocation(MODID, "vector_bearing"));
        GameRegistry.registerTileEntity(Actuators.ScissorTE.class, new ResourceLocation(MODID, "scissor_piston"));
        GameRegistry.registerTileEntity(Actuators.ShaftTE.class, new ResourceLocation(MODID, "physics_gantry_shaft"));
        GameRegistry.registerTileEntity(Actuators.CarriageTE.class, new ResourceLocation(MODID, "physics_gantry_carriage"));
        GameRegistry.registerTileEntity(Actuators.ClawTE.class, new ResourceLocation(MODID, "claw"));
        GameRegistry.registerTileEntity(Kinetics.SmartBoxTE.class, new ResourceLocation(MODID, "smart_gearbox"));
        GameRegistry.registerTileEntity(Kinetics.InlineTE.class, new ResourceLocation(MODID, "inline_shaft"));
        GameRegistry.registerTileEntity(Kinetics.AlternatorTE.class, new ResourceLocation(MODID, "industrial_alternator"));
        GameRegistry.registerTileEntity(Kinetics.MotorTE.class, new ResourceLocation(MODID, "industrial_motor"));
        GameRegistry.registerTileEntity(Kinetics.CableTE.class, new ResourceLocation(MODID, "andesite_cable"));
        GameRegistry.registerTileEntity(Extras.VaultTE.class, new ResourceLocation(MODID, "smart_vault"));
        GameRegistry.registerTileEntity(Extras.TankTE.class, new ResourceLocation(MODID, "smart_tank"));
        GameRegistry.registerTileEntity(Extras.BatteryTE.class, new ResourceLocation(MODID, "smart_battery"));
        GameRegistry.registerTileEntity(Extras.CouplerTE.class, new ResourceLocation(MODID, "ship_coupler"));
        GameRegistry.registerTileEntity(Extras.BeltWheelTE.class, new ResourceLocation(MODID, "belt_wheel"));
        GameRegistry.registerTileEntity(Propulsion.SmallThrusterTE.class, new ResourceLocation(MODID, "small_thruster"));
        GameRegistry.registerTileEntity(Propulsion.CelebrationThrusterTE.class, new ResourceLocation(MODID, "celebration_thruster"));
        GameRegistry.registerTileEntity(Propulsion.CreativeRcsTE.class, new ResourceLocation(MODID, "creative_rcs_thruster"));
        GameRegistry.registerTileEntity(Parity.ComputeTE.class, new ResourceLocation(MODID, "compute_module"));
        GameRegistry.registerTileEntity(Parity.CameraTE.class, new ResourceLocation(MODID, "camera"));
        GameRegistry.registerTileEntity(Parity.WorldHoloTE.class, new ResourceLocation(MODID, "world_hologram_projector"));
        GameRegistry.registerTileEntity(Parity.NavTE.class, new ResourceLocation(MODID, "advanced_navigation_table"));
        GameRegistry.registerTileEntity(Parity.CopycatButtonTE.class, new ResourceLocation(MODID, "copycat_double_button"));
        GameRegistry.registerTileEntity(Parity.KnotTE.class, new ResourceLocation(MODID, "rope_knot"));
        GameRegistry.registerTileEntity(Parity.PodTE.class, new ResourceLocation(MODID, "worker_pod"));

        int id = 0;
        EntityRegistry.registerModEntity(new ResourceLocation(MODID, "slide_load"), Actuators.SlideLoad.class, "gizmos_slide_load", id++, this, 128, 1, true);
        EntityRegistry.registerModEntity(new ResourceLocation(MODID, "zipline"), GItems.Zipline.class, "gizmos_zipline", id++, this, 96, 1, true);
        EntityRegistry.registerModEntity(new ResourceLocation(MODID, "grapple_hook"), GItems.Hook.class, "gizmos_grapple_hook", id++, this, 96, 2, true);
        EntityRegistry.registerModEntity(new ResourceLocation(MODID, "seat"), GItems.Seat.class, "gizmos_seat", id++, this, 64, 20, false);
        EntityRegistry.registerModEntity(new ResourceLocation(MODID, "gimbal_load"), Actuators.GimbalLoad.class, "gizmos_gimbal_load", id++, this, 128, 1, true);
        EntityRegistry.registerModEntity(new ResourceLocation(MODID, "player_mannequin"), Extras.Mannequin.class, "gizmos_player_mannequin", id++, this, 64, 3, true);
        MinecraftForge.EVENT_BUS.register(Extras.class);

        Net.register();
        NetworkRegistry.INSTANCE.registerGuiHandler(this, new Ghost.Handler());
        proxy.preInit();
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent e) {
        proxy.init();
        Parity.sequenced();
        FlightControl.sequenced();
    }

    @SubscribeEvent
    public void loot(net.minecraftforge.event.LootTableLoadEvent e) { Parity.loot(e); }

    @SubscribeEvent
    public void sounds(RegistryEvent.Register<net.minecraft.util.SoundEvent> e) { for (net.minecraft.util.SoundEvent s : Parity.SOUNDS) e.getRegistry().register(s); }

    public static final java.util.List<Item> ITEMS = new java.util.ArrayList<>();

    static Item item(Item i, String name) {
        i.setRegistryName(MODID, name);
        i.setUnlocalizedName(MODID + "." + name);
        i.setCreativeTab(TAB);
        ITEMS.add(i);
        return i;
    }

    @SubscribeEvent
    public void blocks(RegistryEvent.Register<Block> e) { for (Block b : GBlocks.ALL) e.getRegistry().register(b); }

    @SubscribeEvent
    public void items(RegistryEvent.Register<Item> e) {
        for (Block b : GBlocks.ALL) e.getRegistry().register(new ItemBlock(b).setRegistryName(b.getRegistryName()));
        for (Item i : ITEMS) e.getRegistry().register(i);
    }

    @SubscribeEvent
    public void stress(RegisterStressValuesEvent e) {
        e.registerStress(GBlocks.RCS_THRUSTER, 4F);
        e.registerStress(GBlocks.ALTERNATOR, 8F);
        e.registerStress(GBlocks.GANTRY_SHAFT, 1F);
        e.registerStress(GBlocks.BELT_WHEEL, 0.5F);
        e.registerCapacity(GBlocks.MOTOR, (float) Conf.motorCapacity);
        FlightControl.stress(e);
    }

    @SubscribeEvent
    public void config(ConfigChangedEvent.OnConfigChangedEvent e) { if (MODID.equals(e.getModID())) ConfigManager.sync(MODID, Config.Type.INSTANCE); }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        net.minecraft.server.MinecraftServer s = net.minecraftforge.fml.common.FMLCommonHandler.instance().getMinecraftServerInstance();
        if (s != null && s.getTickCounter() % 100 == 0) Flight.cleanup(s.worlds[0].getTotalWorldTime());
    }

    static void openGhost(EntityPlayer p, BlockPos pos) { p.openGui(INSTANCE, 0, p.world, pos.getX(), pos.getY(), pos.getZ()); }

    /** client-only things the common code asks for (server: nothing) */
    public static class Proxy {
        public void preInit() { }

        public void init() { }

        public void openCfg(BlockPos pos) { }

        public void openGraph(BlockPos pos) { }

        /** tablet / portable controller screen over these blocks (page = which one first) */
        public void openPad(java.util.List<BlockPos> blocks, int page) { }

        public void openSchedule(EnumHand hand) { }

        public void toggleRemote(BlockPos pos) { }

        /** look through the Camera at pos */
        public void viewCamera(BlockPos pos) { }

        public void openNavBuilder(EnumHand profileHand) { }

        public void openCalculator(EnumHand hand) { }

        public void thrusterFx(Propulsion.ThrusterTE te) { }

        public void rcsFx(Propulsion.RcsTE te, net.minecraft.util.EnumFacing nozzle, float level) { }

        public void vectorFx(Actuators.VectorTE te) { }

        @javax.annotation.Nullable
        public World clientWorld() { return null; }
    }
}
