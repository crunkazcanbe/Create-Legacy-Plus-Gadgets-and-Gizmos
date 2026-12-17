package com.pride.gizmos;

import com.pride.gizmos.Base.GBlock;
import com.pride.gizmos.Base.GDir;
import com.pride.gizmos.Base.GHor;
import com.pride.gizmos.Base.Place;
import net.minecraft.block.Block;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.material.Material;
import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.state.BlockStateContainer;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/** every block of the add-on (registry names match G&G's block names where they exist) */
public final class GBlocks {
    private GBlocks() { }

    public static final List<Block> ALL = new ArrayList<>();

    static <T extends Block> T reg(T b, String name) {
        b.setRegistryName(Gizmos.MODID, name);
        b.setUnlocalizedName(Gizmos.MODID + "." + name);
        b.setCreativeTab(Gizmos.TAB);
        ALL.add(b);
        return b;
    }

    // propulsion
    public static final GDir THRUSTER = reg((GDir) new GDir(Material.IRON, MapColor.BLACK, SoundType.METAL).place(Place.TOWARD_PLAYER)
            .tile(Propulsion.ThrusterTE::new).see(), "thruster");
    public static final GDir MINI_THRUSTER = reg((GDir) new GDir(Material.IRON, MapColor.BLACK, SoundType.METAL).place(Place.TOWARD_PLAYER)
            .tile(Propulsion.MiniThrusterTE::new).box(3, 0, 3, 13, 12, 13), "mini_thruster");
    public static final GDir BEAM_THRUSTER = reg((GDir) new GDir(Material.IRON, MapColor.BLACK, SoundType.METAL).place(Place.TOWARD_PLAYER)
            .tile(Propulsion.BeamThrusterTE::new).see(), "beam_thruster");
    public static final Block RCS_THRUSTER = reg(new Rcs(), "rcs_thruster");
    /** supply lines: FE in -> the ship's bus (New Age connector / andesite cable / any FE cable) */
    public static final GBlock POWER_INLET = reg(new GBlock(Material.IRON, MapColor.YELLOW, SoundType.METAL).tile(Supply.InletTE::new), "power_inlet");
    public static final GBlock FUEL_OXIDIZER = reg(new GBlock(Material.IRON, MapColor.SILVER, SoundType.METAL).tile(Propulsion.OxidizerTE::new).box(2, 0, 2, 14, 16, 14), "fuel_oxidizer");

    // control
    public static final Block CONTROLLER = reg(new Control.ControllerBlock(false), "contraption_controller");
    public static final Block JOYSTICK = reg(new Control.ControllerBlock(true), "joystick");
    public static final GHor ACC = reg((GHor) new GHor(Material.IRON, MapColor.GREEN, SoundType.METAL).tile(Control.AccTE::new), "advanced_contraption_controller");
    public static final GDir DATA_LINK = reg((GDir) new GDir(Material.IRON, MapColor.GRAY, SoundType.METAL).tile(Control.DataLinkTE::new).box(3, 0, 3, 13, 5, 13), "advanced_data_link");
    public static final GHor DOUBLE_BUTTON = reg((GHor) new GHor(Material.CIRCUITS, MapColor.GRAY, SoundType.STONE).tile(Control.DoubleButtonTE::new).box(2, 0, 4, 14, 4, 12), "double_button");
    public static final GBlock SHIP_CONTROL_MODULE = reg(new GBlock(Material.IRON, MapColor.BLACK, SoundType.METAL), "ship_control_module");
    public static final GBlock SHIP_DOCK = reg(new GBlock(Material.IRON, MapColor.YELLOW, SoundType.METAL).tile(Control.DockTE::new), "ship_dock");
    public static final GBlock HOLOGRAM = reg(new GBlock(Material.IRON, MapColor.CYAN, SoundType.METAL).tile(Control.HologramTE::new).box(1, 0, 1, 15, 6, 15), "holographic_display");
    public static final GHor ACC_DISPLAY = reg((GHor) new GHor(Material.IRON, MapColor.BLACK, SoundType.METAL).tile(Control.DisplayTE::new).box(0, 0, 13, 16, 16, 16), "acc_display");
    public static final GBlock DISPLAY_ADAPTOR = reg(new GBlock(Material.IRON, MapColor.SILVER, SoundType.METAL).box(1, 1, 1, 15, 15, 15), "universal_display_adaptor");

    // bearings / actuators
    public static final Block SERVO_BEARING = reg(new Actuators.ServoBlock(false), "servo_bearing");
    public static final Block AILERON_BEARING = reg(new Actuators.ServoBlock(true), "aileron_bearing");
    public static final GDir VECTOR_BEARING = reg((GDir) new GDir(Material.IRON, MapColor.GREEN, SoundType.METAL).tile(Actuators.VectorTE::new).box(0, 0, 0, 16, 8, 16), "vector_bearing");
    public static final GDir SCISSOR_PISTON = reg((GDir) new Actuators.ScissorBlock().tile(Actuators.ScissorTE::new).see(), "scissor_piston");
    public static final Block SMART_GEARBOX = reg(new Kinetics.SmartBox(false), "smart_gearbox");
    public static final Block BIDI_GEARSHIFT = reg(new Kinetics.SmartBox(true), "bidirectional_gearshift");
    public static final Block VARIABLE_TRANSMISSION = reg(new Kinetics.Inline(false), "variable_transmission");
    public static final Block RATCHET_COGWHEEL = reg(new Kinetics.Inline(true), "ratchet_cogwheel");
    public static final Block GANTRY_SHAFT = reg(new Actuators.GantryShaft(), "physics_gantry_shaft");
    public static final GDir GANTRY_CARRIAGE = reg((GDir) new Actuators.CarriageBlock().tile(Actuators.CarriageTE::new).box(1, 0, 1, 15, 10, 15), "physics_gantry_carriage");
    public static final GBlock CLAW = reg(new GBlock(Material.IRON, MapColor.WOOD, SoundType.WOOD).tile(Actuators.ClawTE::new).box(2, 0, 2, 14, 16, 14), "claw");

    // power / other
    public static final Block ALTERNATOR = reg(new Kinetics.Machine(false), "industrial_alternator");
    public static final Block MOTOR = reg(new Kinetics.Machine(true), "industrial_motor");
    public static final Block CABLE = reg(new Cable(), "andesite_cable");
    public static final Block BLACKSTONE_ALLOY_BLOCK = reg(new GBlock(Material.IRON, MapColor.BLACK, SoundType.METAL), "blackstone_alloy_block");

    // completion pass: storage, ship parts, belt wheel
    public static final GHor SMART_VAULT = reg((GHor) new GHor(Material.IRON, MapColor.BLACK, SoundType.METAL).tile(Extras.VaultTE::new), "smart_vault");
    public static final GBlock SMART_TANK = reg(new GBlock(Material.IRON, MapColor.BLACK, SoundType.METAL).tile(Extras.TankTE::new).box(1, 0, 1, 15, 16, 15).see(), "smart_tank");
    public static final GDir SMART_BATTERY = reg((GDir) new GDir(Material.IRON, MapColor.BLACK, SoundType.METAL).place(Place.TOWARD_PLAYER).tile(Extras.BatteryTE::new), "smart_battery");
    public static final Block HULL_DOOR = reg(new Extras.HullDoor(), "hull_door");
    public static final GDir SHIP_COUPLER = reg((GDir) new GDir(Material.IRON, MapColor.YELLOW, SoundType.METAL).place(Place.TOWARD_PLAYER).tile(Extras.CouplerTE::new).box(2, 0, 2, 14, 10, 14), "ship_coupler");
    public static final Block BELT_WHEEL = reg(new Extras.BeltWheel(), "belt_wheel");

    // 12-09 parity pass (see Parity)
    public static final GDir SMALL_THRUSTER = reg((GDir) new GDir(Material.IRON, MapColor.BLACK, SoundType.METAL).place(Place.TOWARD_PLAYER)
            .tile(Propulsion.SmallThrusterTE::new).box(2, 0, 2, 14, 13, 14), "small_thruster");
    public static final GDir CELEBRATION_THRUSTER = reg((GDir) new GDir(Material.IRON, MapColor.PINK, SoundType.METAL).place(Place.TOWARD_PLAYER)
            .tile(Propulsion.CelebrationThrusterTE::new).see(), "celebration_thruster");
    public static final Block CREATIVE_RCS = reg(new Rcs(true), "creative_rcs_thruster");
    /** ACC Display shapes: screen depth in pixels (the original acc_display = 3) */
    public static final java.util.Map<Block, Integer> DISPLAY_DEPTH = new java.util.HashMap<>();
    public static final GHor ACC_DISPLAY_BLOCK = display(16, "acc_display_block");
    public static final GHor ACC_DISPLAY_SLAB = display(8, "acc_display_slab");
    public static final GHor ACC_DISPLAY_PANEL = display(4, "acc_display_panel");
    public static final GHor ACC_DISPLAY_HALF_PANEL = display(2, "acc_display_half_panel");
    public static final Block LARGE_RATCHET = reg(new Kinetics.Inline(true, true), "large_ratchet_cogwheel");
    public static final GHor COPYCAT_BUTTON = reg((GHor) new GHor(Material.CIRCUITS, MapColor.GRAY, SoundType.STONE).tile(Parity.CopycatButtonTE::new).box(2, 0, 4, 14, 4, 12), "copycat_double_button");
    public static final GHor ADV_NAV_TABLE = reg((GHor) new GHor(Material.WOOD, MapColor.WOOD, SoundType.WOOD).tile(Parity.NavTE::new).box(0, 0, 0, 16, 12, 16), "advanced_navigation_table");
    public static final GBlock COMPUTE_MODULE = reg(new GBlock(Material.IRON, MapColor.BLACK, SoundType.METAL).tile(Parity.ComputeTE::new), "compute_module");
    public static final GDir CAMERA = reg((GDir) new GDir(Material.IRON, MapColor.GRAY, SoundType.METAL).place(Place.AWAY_FROM_PLAYER).tile(Parity.CameraTE::new).box(4, 0, 4, 12, 10, 12), "camera");
    public static final GBlock WORLD_HOLOGRAM = reg(new GBlock(Material.IRON, MapColor.CYAN, SoundType.METAL).tile(Parity.WorldHoloTE::new).box(0, 0, 0, 16, 6, 16), "world_hologram_projector");
    public static final GBlock WORKER_POD = reg(new GBlock(Material.IRON, MapColor.YELLOW, SoundType.METAL).tile(Parity.PodTE::new).box(0, 0, 0, 16, 8, 16), "worker_pod");
    public static final GDir ROPE_KNOT = reg((GDir) new GDir(Material.CLOTH, MapColor.WOOD, SoundType.CLOTH).tile(Parity.KnotTE::new).box(5, 0, 5, 11, 6, 11), "rope_knot");

    static GHor display(int depth, String name) {
        GHor b = reg((GHor) new GHor(Material.IRON, MapColor.BLACK, SoundType.METAL).tile(Control.DisplayTE::new).box(0, 0, 16 - depth, 16, 16, 16), name);
        DISPLAY_DEPTH.put(b, depth);
        if (depth == 16) b.opaque = true;
        return b;
    }

    static {
        DISPLAY_DEPTH.put(ACC_DISPLAY, 3);
        HOLOGRAM.setLightLevel(0.6F);
        WORLD_HOLOGRAM.setLightLevel(0.6F);
        CAMERA.setHardness(1.5F);
        ROPE_KNOT.setHardness(0.3F);
        for (Block b : new Block[]{COMPUTE_MODULE, WORKER_POD, ADV_NAV_TABLE}) b.setHardness(3F);
        CREATIVE_RCS.setBlockUnbreakable().setResistance(6000000F);
    }

    static {
        SHIP_CONTROL_MODULE.setHardness(3F);
        BLACKSTONE_ALLOY_BLOCK.setHardness(4F);
        HOLOGRAM.setLightLevel(0.6F);
        for (Block b : new Block[]{SMART_VAULT, SMART_TANK, SMART_BATTERY, SHIP_COUPLER}) b.setHardness(3F);
    }

    // ================================================================== RCS block (kinetic, shaft from below)
    public static class Rcs extends nl.melonstudios.create.block.BlockKineticBase implements net.minecraft.block.ITileEntityProvider {
        final boolean creative;

        public Rcs() { this(false); }

        public Rcs(boolean creative) {
            super(Material.IRON, creative ? MapColor.MAGENTA : MapColor.BLACK);
            this.creative = creative;
            this.setSoundType(SoundType.METAL);
        }

        @Override
        public TileEntity createNewTileEntity(World w, int meta) { return this.creative ? new Propulsion.CreativeRcsTE() : new Propulsion.RcsTE(); }

        @Override
        public boolean hasShaftTowards(World world, BlockPos pos, IBlockState state, EnumFacing side) { return !this.creative && side == EnumFacing.DOWN; }

        @Override
        public EnumFacing.Axis getRotationAxis(IBlockState state) { return EnumFacing.Axis.Y; }

        @Override
        public boolean onBlockActivated(World w, BlockPos pos, IBlockState s, EntityPlayer p, EnumHand hand, EnumFacing side, float hx, float hy, float hz) {
            if (hand != EnumHand.MAIN_HAND) return false;
            TileEntity te = w.getTileEntity(pos);
            if (!(te instanceof Propulsion.RcsTE)) return false;
            ItemStack held = p.getHeldItem(hand);
            if (p.isSneaking()) {
                if (!w.isRemote) ((Propulsion.RcsTE) te).configure(p, held, side, hy);
                return true;
            }
            if (held.isEmpty()) { if (w.isRemote) Gizmos.proxy.openCfg(pos); return true; }
            return false;
        }

        /** nozzle puffs: the tile's block events must reach the client (Block's default drops them) */
        @Override
        @SuppressWarnings("deprecation")
        public boolean eventReceived(IBlockState s, World w, BlockPos pos, int id, int param) {
            TileEntity te = w.getTileEntity(pos);
            return te != null && te.receiveClientEvent(id, param);
        }

        private static final AxisAlignedBB BOX = new AxisAlignedBB(0, 0, 0, 1, 10 / 16.0, 1);

        @Override
        @SuppressWarnings("deprecation")
        public AxisAlignedBB getBoundingBox(IBlockState s, IBlockAccess w, BlockPos p) { return BOX; }
    }

    // ================================================================== Andesite Cable (FE)
    public static class Cable extends GBlock {
        public static final PropertyBool[] SIDES = new PropertyBool[6];

        static {
            for (EnumFacing f : EnumFacing.VALUES) SIDES[f.getIndex()] = PropertyBool.create(f.getName());
        }

        public Cable() {
            super(Material.CIRCUITS, MapColor.STONE, SoundType.STONE);
            this.tile(Kinetics.CableTE::new).box(5, 5, 5, 11, 11, 11);
            this.setHardness(0.5F);
        }

        @Override
        protected BlockStateContainer createBlockState() { return new BlockStateContainer(this, SIDES); }

        @Override
        public int getMetaFromState(IBlockState s) { return 0; }

        @Override
        @SuppressWarnings("deprecation")
        public IBlockState getActualState(IBlockState s, IBlockAccess w, BlockPos pos) {
            for (EnumFacing f : EnumFacing.VALUES) s = s.withProperty(SIDES[f.getIndex()], Kinetics.connects(w, pos, f));
            return s;
        }

        @Override
        @SuppressWarnings("deprecation")
        public AxisAlignedBB getBoundingBox(IBlockState s, IBlockAccess w, BlockPos pos) {
            AxisAlignedBB b = new AxisAlignedBB(5 / 16.0, 5 / 16.0, 5 / 16.0, 11 / 16.0, 11 / 16.0, 11 / 16.0);
            for (EnumFacing f : EnumFacing.VALUES) if (Kinetics.connects(w, pos, f))
                b = b.union(new AxisAlignedBB(0.5 + f.getFrontOffsetX() * 0.5 - 3 / 16.0, 0.5 + f.getFrontOffsetY() * 0.5 - 3 / 16.0, 0.5 + f.getFrontOffsetZ() * 0.5 - 3 / 16.0,
                        0.5 + f.getFrontOffsetX() * 0.5 + 3 / 16.0, 0.5 + f.getFrontOffsetY() * 0.5 + 3 / 16.0, 0.5 + f.getFrontOffsetZ() * 0.5 + 3 / 16.0).intersect(FULL_BLOCK_AABB));
            return b;
        }

        @Override
        @SuppressWarnings("deprecation")
        public boolean canProvidePower(IBlockState s) { return false; }

        @Override
        @SuppressWarnings("deprecation")
        public boolean hasComparatorInputOverride(IBlockState s) { return false; }
    }
}
