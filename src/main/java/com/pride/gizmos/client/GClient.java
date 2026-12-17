package com.pride.gizmos.client;

import com.pride.gizmos.Actuators;
import com.pride.gizmos.Base;
import com.pride.gizmos.Control;
import com.pride.gizmos.GBlocks;
import com.pride.gizmos.GItems;
import com.pride.gizmos.Gizmos;
import com.pride.gizmos.Kinetics;
import com.pride.gizmos.Net;
import com.pride.gizmos.Propulsion;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.client.registry.RenderingRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import nl.melonstudios.create.aeronautics.GizmoBridge;
import nl.melonstudios.create.util.ShipSpace;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Random;

/** client side: models, renderers, effects, screens, remote / seat keys, staff mouse, goggles + flight HUD */
public class GClient extends Gizmos.Proxy {
    static final Minecraft MC = Minecraft.getMinecraft();
    static final Random RNG = new Random();
    /** portable controller in remote mode: the bound controller */
    @Nullable
    static BlockPos remote;
    /** last flight data sent to the pilot (Net.Hud) */
    public static float[] hud;
    public static long hudTime;

    @Override
    public void preInit() {
        MinecraftForge.EVENT_BUS.register(this);
        RenderingRegistry.registerEntityRenderingHandler(Actuators.SlideLoad.class, Renders.LoadRender::new);
        RenderingRegistry.registerEntityRenderingHandler(GItems.Zipline.class, Renders.ZiplineRender::new);
        RenderingRegistry.registerEntityRenderingHandler(GItems.Hook.class, Renders.HookRender::new);
        RenderingRegistry.registerEntityRenderingHandler(GItems.Seat.class, Renders.NoRender::new);
        Pad.register();
        MinecraftForge.EVENT_BUS.register(ParityClient.class);
        MinecraftForge.EVENT_BUS.register(FcRenders.class);
    }

    @Override
    public void init() {
        ClientRegistry.bindTileEntitySpecialRenderer(Propulsion.ThrusterTE.class, new Renders.ThrusterR());
        ClientRegistry.bindTileEntitySpecialRenderer(Propulsion.MiniThrusterTE.class, new Renders.ThrusterR());
        ClientRegistry.bindTileEntitySpecialRenderer(Propulsion.BeamThrusterTE.class, new Renders.ThrusterR());
        ClientRegistry.bindTileEntitySpecialRenderer(Propulsion.RcsTE.class, new Renders.RcsR());
        ClientRegistry.bindTileEntitySpecialRenderer(Control.ControllerTE.class, new Renders.ControllerR());
        ClientRegistry.bindTileEntitySpecialRenderer(Control.HologramTE.class, new Renders.HologramR());
        ClientRegistry.bindTileEntitySpecialRenderer(Control.DisplayTE.class, new Renders.DisplayR());
        ClientRegistry.bindTileEntitySpecialRenderer(Control.DoubleButtonTE.class, new Renders.ButtonR());
        ClientRegistry.bindTileEntitySpecialRenderer(Actuators.VectorTE.class, new Renders.VectorR());
        ClientRegistry.bindTileEntitySpecialRenderer(Actuators.ScissorTE.class, new Renders.ScissorR());
        ClientRegistry.bindTileEntitySpecialRenderer(Actuators.ClawTE.class, new Renders.ClawR());
        ClientRegistry.bindTileEntitySpecialRenderer(Actuators.ShaftTE.class, new Renders.GantryShaftR());
        ClientRegistry.bindTileEntitySpecialRenderer(Kinetics.SmartBoxTE.class, new Renders.HalvesR());
        ClientRegistry.bindTileEntitySpecialRenderer(Kinetics.InlineTE.class, new Renders.HalvesR());
        ClientRegistry.bindTileEntitySpecialRenderer(Kinetics.AlternatorTE.class, new Renders.MachineR());
        ClientRegistry.bindTileEntitySpecialRenderer(Kinetics.MotorTE.class, new Renders.MachineR());
        Pad.bind();
        ParityClient.init();
        FcRenders.bind();
    }

    @SubscribeEvent
    public void models(ModelRegistryEvent e) {
        for (Block b : GBlocks.ALL) {
            Item i = Item.getItemFromBlock(b);
            ModelLoader.setCustomModelResourceLocation(i, 0, new ModelResourceLocation(b.getRegistryName(), "inventory"));
        }
        for (Item i : com.pride.gizmos.Gizmos.ITEMS)
            ModelLoader.setCustomModelResourceLocation(i, 0, new ModelResourceLocation(i.getRegistryName(), "inventory"));
    }

    @SubscribeEvent
    public void stitch(net.minecraftforge.client.event.TextureStitchEvent.Pre e) {
        for (String s : new String[]{"part/stick", "part/knob", "part/jaw", "part/yoke", "part/scissor_bar", "part/trolley", "part/rope", "part/button_red", "part/button_blue", "part/screen", "part/svt_nozzle", "part/sail_cloth"})
            e.getMap().registerSprite(new net.minecraft.util.ResourceLocation(Gizmos.MODID, "blocks/" + s));
    }

    // ------------------------------------------------------------------ screens
    @Override
    public void openCfg(BlockPos pos) {
        if (MC.world.getTileEntity(pos) instanceof com.pride.gizmos.FlightControl.FcGui) { FcScreens.open(pos); return; }
        boolean supply = MC.world.getTileEntity(pos) instanceof com.pride.gizmos.Supply.Host;
        MC.displayGuiScreen(supply ? new SupplyScreen(pos) : new Screens.CfgScreen(pos));
    }

    @Override
    public void openGraph(BlockPos pos) { MC.displayGuiScreen(new GraphScreen(pos)); }

    @Override
    public void openPad(List<BlockPos> blocks, int page) {
        net.minecraft.item.Item held = MC.player.getHeldItemMainhand().getItem();
        int kind = held == GItems.PORTABLE_CONTROLLER ? 1 : held == GItems.PORTABLE_ACC ? 2 : 0;
        MC.displayGuiScreen(new Pad.PadScreen(blocks, page, kind));
    }

    @Override
    public void openSchedule(EnumHand hand) { MC.displayGuiScreen(new Screens.ScheduleScreen(hand)); }

    @Override
    public void toggleRemote(BlockPos pos) {
        remote = pos.equals(remote) ? null : pos;
        MC.player.sendStatusMessage(new net.minecraft.util.text.TextComponentTranslation(remote == null ? "gizmos.msg.remote_off" : "gizmos.msg.remote_on"), true);
    }

    @Override
    public World clientWorld() { return MC.world; }

    @Override
    public void openNavBuilder(EnumHand profileHand) { MC.displayGuiScreen(new FcScreens.NavBuilderScreen(profileHand)); }

    @Override
    public void openCalculator(EnumHand hand) { MC.displayGuiScreen(new FcScreens.CalcScreen(hand)); }

    @Override
    public void viewCamera(BlockPos pos) { ParityClient.view(pos); }

    // ------------------------------------------------------------------ keys: portable controller + ground seat
    static int keys() {
        GameSettings g = MC.gameSettings;
        int k = 0;
        if (g.keyBindForward.isKeyDown()) k |= GizmoBridge.FORWARD;
        if (g.keyBindBack.isKeyDown()) k |= GizmoBridge.BACK;
        if (g.keyBindLeft.isKeyDown()) k |= GizmoBridge.LEFT;
        if (g.keyBindRight.isKeyDown()) k |= GizmoBridge.RIGHT;
        if (g.keyBindJump.isKeyDown()) k |= GizmoBridge.UP;
        if (org.lwjgl.input.Keyboard.isKeyDown(org.lwjgl.input.Keyboard.KEY_X)) k |= GizmoBridge.DOWN;
        if (g.keyBindSprint.isKeyDown()) k |= GizmoBridge.SPRINT;
        return k;
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent e) {
        if (e.phase == TickEvent.Phase.END && MC.world != null) Renders.buildPending();
        if (e.phase != TickEvent.Phase.END || MC.player == null || MC.currentScreen != null) return;
        EntityPlayer p = MC.player;
        Entity r = p.getRidingEntity();
        if (r instanceof GItems.Seat) Gizmos.NET.sendToServer(new Net.Keys(((GItems.Seat) r).block(), keys()));
        if (remote != null) {
            boolean holding = p.getHeldItemMainhand().getItem() == GItems.PORTABLE_CONTROLLER || p.getHeldItemOffhand().getItem() == GItems.PORTABLE_CONTROLLER;
            if (!holding) { remote = null; return; }
            int k = keys();
            Gizmos.NET.sendToServer(new Net.Keys(remote, k));
            TileEntity te = MC.world.getTileEntity(remote);
            if (te instanceof Control.ControllerTE) ((Control.ControllerTE) te).remote(k);
        }
    }

    /** remote mode eats the movement keys: you stand still while flying the ship */
    @SubscribeEvent
    public void input(net.minecraftforge.client.event.InputUpdateEvent e) {
        if (remote != null) { e.getMovementInput().moveForward = 0; e.getMovementInput().moveStrafe = 0; e.getMovementInput().jump = false; }
    }

    // ------------------------------------------------------------------ physics staff: scroll + left click
    @SubscribeEvent
    public void mouse(MouseEvent e) {
        if (MC.player == null || MC.player.getHeldItemMainhand().getItem() != GItems.STAFF) return;
        if (e.getDwheel() != 0 && MC.player.isSneaking()) { Gizmos.NET.sendToServer(new Net.Staff(e.getDwheel() > 0 ? 1 : -1)); e.setCanceled(true); }
    }

    @SubscribeEvent
    public void leftClick(PlayerInteractEvent.LeftClickEmpty e) {
        if (e.getItemStack().getItem() == GItems.STAFF) Gizmos.NET.sendToServer(new Net.Staff(0));
    }

    @SubscribeEvent
    public void leftClickBlock(PlayerInteractEvent.LeftClickBlock e) {
        if (e.getWorld().isRemote && e.getItemStack().getItem() == GItems.STAFF) { Gizmos.NET.sendToServer(new Net.Staff(0)); e.setCanceled(true); }
    }

    // ------------------------------------------------------------------ effects
    static Vec3d at(World w, BlockPos p, double ox, double oy, double oz) {
        Vec3d c = ShipSpace.center(w, p);
        if (ox == 0 && oy == 0 && oz == 0) return c;
        Vec3d o = ShipSpace.center(w, p.add(ox * 8, oy * 8, oz * 8));       // a far point gives the turned direction
        return c.add(o.subtract(c).scale(1 / 8.0).scale(1));
    }

    /** a world-space unit vector for a ship-space facing at this block */
    static Vec3d dir(World w, BlockPos p, EnumFacing f) {
        Vec3d c = ShipSpace.center(w, p), o = ShipSpace.center(w, p.offset(f, 8));
        return o.subtract(c).normalize();
    }

    @Override
    public void thrusterFx(Propulsion.ThrusterTE te) {
        World w = te.getWorld();
        EnumFacing f = te.facing();
        Vec3d d = dir(w, te.getPos(), f), c = ShipSpace.center(w, te.getPos());
        boolean mini = te.kind == Propulsion.Kind.MINI || te.kind == Propulsion.Kind.SMALL, beam = te.electric();
        if (te.kind == Propulsion.Kind.CELEBRATION) {                 // rainbow plume + firework sparks
            double l = te.plumeLength();
            Vec3d m = c.add(d.scale(0.55));
            for (int i = 0; i < 3; i++) {
                int rgb = java.awt.Color.HSBtoRGB(((w.getTotalWorldTime() * 3 + i * 40) % 360) / 360F, 0.85F, 1F);
                Vec3d q = m.add(d.scale(RNG.nextDouble() * l * 0.8));
                w.spawnParticle(EnumParticleTypes.REDSTONE, q.x + RNG.nextGaussian() * 0.08, q.y + RNG.nextGaussian() * 0.08, q.z + RNG.nextGaussian() * 0.08,
                        Math.max(0.001, (rgb >> 16 & 255) / 255.0), (rgb >> 8 & 255) / 255.0, (rgb & 255) / 255.0);
            }
            if (RNG.nextInt(3) == 0) w.spawnParticle(EnumParticleTypes.FIREWORKS_SPARK, m.x, m.y, m.z, d.x * 0.35 + RNG.nextGaussian() * 0.05, d.y * 0.35 + RNG.nextGaussian() * 0.05, d.z * 0.35 + RNG.nextGaussian() * 0.05);
            return;
        }
        double len = te.plumeLength();
        Vec3d mouth = c.add(d.scale(mini ? 0.45 : 0.55));
        if (beam) {
            if (RNG.nextInt(3) == 0) w.spawnParticle(EnumParticleTypes.FIREWORKS_SPARK, mouth.x, mouth.y, mouth.z, d.x * 0.3, d.y * 0.3, d.z * 0.3);
            return;
        }
        int n = mini ? 1 : 2 + Math.round(te.out * 3);
        double spread = te.lens ? 0.02 : 0.07;
        double speed = 0.25 + 0.35 * te.out * len / 6;
        for (int i = 0; i < n; i++) {
            double vx = d.x * speed + RNG.nextGaussian() * spread, vy = d.y * speed + RNG.nextGaussian() * spread, vz = d.z * speed + RNG.nextGaussian() * spread;
            if (te.dye >= 0) {
                float r = ((te.dye >> 16) & 255) / 255F, g = ((te.dye >> 8) & 255) / 255F, b = (te.dye & 255) / 255F;
                Vec3d q = mouth.add(d.scale(RNG.nextDouble() * len * 0.8));
                w.spawnParticle(EnumParticleTypes.REDSTONE, q.x + RNG.nextGaussian() * 0.06, q.y + RNG.nextGaussian() * 0.06, q.z + RNG.nextGaussian() * 0.06, Math.max(0.001, r), g, b);
            } else w.spawnParticle(te.hasHaunting() ? EnumParticleTypes.SPELL_WITCH : EnumParticleTypes.FLAME, mouth.x, mouth.y, mouth.z, vx, vy, vz);
        }
        if (RNG.nextInt(mini ? 4 : 2) == 0) {
            Vec3d q = mouth.add(d.scale(len * (0.6 + RNG.nextDouble() * 0.4)));
            w.spawnParticle(te.oxidized ? EnumParticleTypes.CLOUD : EnumParticleTypes.SMOKE_LARGE, q.x, q.y, q.z, d.x * 0.05, d.y * 0.05 + 0.02, d.z * 0.05);
        }
    }

    @Override
    public void rcsFx(Propulsion.RcsTE te, EnumFacing nozzle, float level) {
        if (RNG.nextFloat() > level + 0.2f) return;
        World w = te.getWorld();
        Vec3d d = dir(w, te.getPos(), nozzle), c = ShipSpace.center(w, te.getPos());
        Vec3d m = c.add(d.scale(0.6)).addVector(0, -0.15, 0);
        w.spawnParticle(EnumParticleTypes.CLOUD, m.x, m.y, m.z, d.x * 0.25 * level, d.y * 0.25 * level, d.z * 0.25 * level);
    }

    @Override
    public void vectorFx(Actuators.VectorTE te) {
        World w = te.getWorld();
        org.joml.Vector3d n = te.nozzle(te.a, te.b);
        BlockPos front = te.getPos().offset(te.facing());
        Vec3d c = ShipSpace.center(w, front);
        Vec3d far = ShipSpace.center(w, new BlockPos(front.getX() + n.x * 8, front.getY() + n.y * 8, front.getZ() + n.z * 8));
        Vec3d d = far.subtract(c).normalize();
        Vec3d mouth = c.add(d.scale(0.55));
        for (int i = 0; i < 2; i++) w.spawnParticle(EnumParticleTypes.FLAME, mouth.x, mouth.y, mouth.z, d.x * 0.35 + RNG.nextGaussian() * 0.05, d.y * 0.35 + RNG.nextGaussian() * 0.05, d.z * 0.35 + RNG.nextGaussian() * 0.05);
    }

    // ------------------------------------------------------------------ HUD: flight data (pilots) + goggles read-outs
    @SubscribeEvent
    public void overlay(RenderGameOverlayEvent.Post e) {
        if (e.getType() != RenderGameOverlayEvent.ElementType.ALL || MC.player == null || MC.gameSettings.hideGUI) return;
        ScaledResolution sr = e.getResolution();
        FontRenderer fr = MC.fontRenderer;
        if (hud != null && MC.world.getTotalWorldTime() - hudTime < 20) Hud.flight(fr, sr, hud);
        if (remote != null) {
            fr.drawStringWithShadow(I18n.format("gizmos.hud.remote"), sr.getScaledWidth() / 2F - 60, sr.getScaledHeight() - 70, 0x7fd6ff);
            Pad.remotePanel(fr, sr, remote, MC.world.getTotalWorldTime());
        }
        if (!GItems.Goggles.worn(MC.player)) return;
        RayTraceResult r = MC.objectMouseOver;
        if (r == null || r.typeOfHit != RayTraceResult.Type.BLOCK) return;
        TileEntity te = MC.world.getTileEntity(r.getBlockPos());
        if (te == null) return;
        List<Base.Line> lines = Base.readout(te);
        if (lines.isEmpty()) return;
        Hud.goggles(fr, sr, MC.world.getBlockState(r.getBlockPos()).getBlock().getLocalizedName(), lines);
    }

    static void rect(int x0, int y0, int x1, int y1, int c) { Gui.drawRect(x0, y0, x1, y1, c); }

    static String label(String key) { return I18n.hasKey(key) ? I18n.format(key) : key; }

    static void resetGl() { GlStateManager.color(1, 1, 1, 1); }
}
