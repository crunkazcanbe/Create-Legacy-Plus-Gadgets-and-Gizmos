package com.pride.gizmos.client;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.pride.gizmos.Base;
import com.pride.gizmos.Control;
import com.pride.gizmos.GBlocks;
import com.pride.gizmos.Gizmos;
import com.pride.gizmos.Net;
import com.pride.gizmos.Parity;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntitySkull;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.client.event.InputUpdateEvent;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import nl.melonstudios.create.util.ShipSpace;
import org.lwjgl.opengl.GL11;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** client side of the 12-09 parity pass: camera view, world hologram, rope knots, copycat button, display camera page, skins */
public final class ParityClient {
    private ParityClient() { }

    static void init() {
        ClientRegistry.bindTileEntitySpecialRenderer(Parity.WorldHoloTE.class, new WorldHoloR());
        ClientRegistry.bindTileEntitySpecialRenderer(Parity.KnotTE.class, new KnotR());
        ClientRegistry.bindTileEntitySpecialRenderer(Parity.CopycatButtonTE.class, new CopycatR());
        Renders.MC.getItemColors().registerItemColorHandler((s, layer) -> layer == 1 ? Parity.applicatorColor(s) : -1, Parity.DYE_APPLICATOR);
        for (net.minecraft.item.Item d : Parity.DISKS)
            Renders.MC.getItemColors().registerItemColorHandler((s, layer) -> layer == 1 ? ((Parity.Minidisk) s.getItem()).colorValue() : -1, d);
    }

    // ================================================================== camera view
    static BlockPos cam;
    static EntityArmorStand eye;
    static float fov = 70, savedYaw, savedPitch;

    static void view(BlockPos pos) {
        TileEntity te = Renders.MC.world.getTileEntity(pos);
        if (!(te instanceof Parity.CameraTE) || cam != null) return;
        Parity.CameraTE c = (Parity.CameraTE) te;
        cam = pos;
        eye = new EntityArmorStand(Renders.MC.world);
        EntityPlayer p = Renders.MC.player;
        savedYaw = p.rotationYaw;
        savedPitch = p.rotationPitch;
        p.rotationYaw = p.prevRotationYaw = c.yaw();
        p.rotationPitch = p.prevRotationPitch = c.pitch();
        fov = c.cfg().get("zoom");
        place(c, 1);
        Renders.MC.setRenderViewEntity(eye);
        Renders.MC.gameSettings.thirdPersonView = 0;
    }

    static void leave(boolean save) {
        if (cam == null) return;
        EntityPlayer p = Renders.MC.player;
        TileEntity te = Renders.MC.world == null ? null : Renders.MC.world.getTileEntity(cam);
        if (save && te instanceof Parity.CameraTE) {
            Parity.CameraTE c = (Parity.CameraTE) te;
            int yaw = Math.round(MathHelper.wrapDegrees(p.rotationYaw - c.baseYaw()));
            EnumFacing f = c.facing();
            float base = f == EnumFacing.UP ? -89 : f == EnumFacing.DOWN ? 89 : 0;
            int pitch = MathHelper.clamp(Math.round(p.rotationPitch - base), -89, 89);
            Gizmos.NET.sendToServer(new Net.CfgSet(cam, "yaw", String.valueOf(yaw)));
            Gizmos.NET.sendToServer(new Net.CfgSet(cam, "pitch", String.valueOf(pitch)));
            Gizmos.NET.sendToServer(new Net.CfgSet(cam, "zoom", String.valueOf(Math.round(fov))));
        }
        cam = null;
        Renders.MC.setRenderViewEntity(p);
        if (p != null) { p.rotationYaw = p.prevRotationYaw = savedYaw; p.rotationPitch = p.prevRotationPitch = savedPitch; }
        eye = null;
    }

    static void place(Parity.CameraTE c, float pt) {
        Vec3d e = c.eye();
        EntityPlayer p = Renders.MC.player;
        double y = e.y - eye.getEyeHeight();
        eye.setPosition(e.x, y, e.z);
        eye.prevPosX = eye.lastTickPosX = e.x;
        eye.prevPosY = eye.lastTickPosY = y;
        eye.prevPosZ = eye.lastTickPosZ = e.z;
        p.rotationPitch = MathHelper.clamp(p.rotationPitch, -89, 89);
        eye.rotationYaw = eye.prevRotationYaw = eye.rotationYawHead = eye.prevRotationYawHead = p.rotationYaw;
        eye.rotationPitch = eye.prevRotationPitch = p.rotationPitch;
    }

    @SubscribeEvent
    public static void renderTick(TickEvent.RenderTickEvent e) {
        if (cam == null || e.phase != TickEvent.Phase.START) return;
        if (Renders.MC.world == null || Renders.MC.player == null) { cam = null; eye = null; return; }
        TileEntity te = Renders.MC.world.getTileEntity(cam);
        if (!(te instanceof Parity.CameraTE) || Renders.MC.player.isDead) { leave(false); return; }
        place((Parity.CameraTE) te, e.renderTickTime);
    }

    @SubscribeEvent
    public static void clientTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        if (cam != null && (Renders.MC.gameSettings.keyBindSneak.isKeyDown() || Renders.MC.player == null
                || Renders.MC.player.getDistanceSq(cam) > 64 * 64)) leave(true);
        if (Renders.MC.world != null && Renders.MC.world.getTotalWorldTime() % 5 == 0) WorldHoloR.rebuild();
    }

    @SubscribeEvent
    public static void input(InputUpdateEvent e) {
        if (cam == null) return;
        e.getMovementInput().moveForward = 0;
        e.getMovementInput().moveStrafe = 0;
        e.getMovementInput().jump = false;
        e.getMovementInput().sneak = false;
        e.getMovementInput().forwardKeyDown = e.getMovementInput().backKeyDown = e.getMovementInput().leftKeyDown = e.getMovementInput().rightKeyDown = false;
    }

    @SubscribeEvent
    public static void mouse(MouseEvent e) {
        if (cam == null) return;
        if (e.getDwheel() != 0) { fov = MathHelper.clamp(fov - Math.signum(e.getDwheel()) * 5, 10, 100); e.setCanceled(true); }
        if (e.getButton() >= 0) e.setCanceled(true);               // no remote clicking through the lens
    }

    @SubscribeEvent
    public static void fov(EntityViewRenderEvent.FOVModifier e) { if (cam != null) e.setFOV(fov); }

    @SubscribeEvent
    public static void hand(RenderHandEvent e) { if (cam != null) e.setCanceled(true); }

    @SubscribeEvent
    public static void overlay(RenderGameOverlayEvent.Text e) {
        if (cam == null) return;
        e.getLeft().add("§b" + net.minecraft.client.resources.I18n.format("gizmos.msg.camera_view", cam.getX(), cam.getY(), cam.getZ(), Math.round(fov)));
        TileEntity te = Renders.MC.world.getTileEntity(cam);
        if (te instanceof Parity.CameraTE) {
            List<Base.Line> l = Base.readout(te);
            for (Base.Line x : l) e.getLeft().add("§7" + GClient.label(x.label) + ": §f" + x.value);
        }
    }

    // ================================================================== ACC Display camera page
    /** draws the camera picture into (x0,y0)-(x1,y1) of a display page (pixel units of the page) */
    static void cameraPicture(Control.DisplayTE te, int x0, int y0, int x1, int y1) {
        byte[] f = te.cam;
        if (f == null || f.length < Parity.CameraTE.W * Parity.CameraTE.H * 3) return;
        int w = Parity.CameraTE.W, h = Parity.CameraTE.H;
        double cell = Math.min((x1 - x0) / (double) w, (y1 - y0) / (double) h);
        double ox = x0 + ((x1 - x0) - cell * w) / 2, oy = y0 + ((y1 - y0) - cell * h) / 2;
        GlStateManager.disableTexture2D();
        BufferBuilder b = Tessellator.getInstance().getBuffer();
        b.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int i = (y * w + x) * 3;
                int r = f[i] & 255, g = f[i + 1] & 255, bl = f[i + 2] & 255;
                double ax = ox + x * cell, ay = oy + y * cell;
                b.pos(ax, ay + cell, 0).color(r, g, bl, 255).endVertex();
                b.pos(ax + cell, ay + cell, 0).color(r, g, bl, 255).endVertex();
                b.pos(ax + cell, ay, 0).color(r, g, bl, 255).endVertex();
                b.pos(ax, ay, 0).color(r, g, bl, 255).endVertex();
            }
        Tessellator.getInstance().draw();
        GlStateManager.enableTexture2D();
    }

    // ================================================================== World Hologram Projector
    static final class WorldHoloR extends TileEntitySpecialRenderer<Parity.WorldHoloTE> {
        static final class Holo { int list = -1; long built = -1000; int key; }

        static final Map<Parity.WorldHoloTE, Holo> CACHE = new java.util.WeakHashMap<>();
        static final int[] TINTS = {-1, 0x55E6F2, 0x6EF28A, 0xF2B544};

        /** (re)compile the terrain display lists outside the render pass (every 5 s, or when settings change) */
        static void rebuild() {
            World w = Renders.MC.world;
            for (Map.Entry<Parity.WorldHoloTE, Holo> en : CACHE.entrySet()) {
                Parity.WorldHoloTE te = en.getKey();
                Holo h = en.getValue();
                if (te.isInvalid() || te.getWorld() != w) continue;
                int key = te.cfg().get("radius") * 31 + te.cfg().get("tint");
                if (h.list >= 0 && h.key == key && w.getTotalWorldTime() - h.built < 100) continue;
                h.key = key;
                h.built = w.getTotalWorldTime();
                if (h.list < 0) h.list = GLAllocation.generateDisplayLists(1);
                compile(te, h.list);
            }
        }

        static void compile(Parity.WorldHoloTE te, int list) {
            World w = te.getWorld();
            BlockPos c = Base.worldPos(w, te.getPos());
            int r = te.cfg().get("radius"), n = 2 * r + 1, step = Math.max(1, (int) Math.ceil(n / 48.0));
            int cells = (n + step - 1) / step;
            int[][] hgt = new int[cells][cells], col = new int[cells][cells];
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
            for (int i = 0; i < cells; i++)
                for (int j = 0; j < cells; j++) {
                    BlockPos q = new BlockPos(c.getX() - r + i * step, 0, c.getZ() - r + j * step);
                    int y = w.getHeight(q.getX(), q.getZ()) - 1;
                    BlockPos top = new BlockPos(q.getX(), Math.max(0, y), q.getZ());
                    IBlockState s = w.getBlockState(top);
                    while (top.getY() > 0 && s.getMaterial().isReplaceable() && !s.getMaterial().isLiquid()) { top = top.down(); s = w.getBlockState(top); }
                    hgt[i][j] = top.getY();
                    MapColor mc = s.getMapColor(w, top);
                    col[i][j] = mc == MapColor.AIR ? 0x777777 : mc.colorValue;
                    lo = Math.min(lo, top.getY());
                    hi = Math.max(hi, top.getY());
                }
            int tint = TINTS[te.cfg().get("tint")];
            double cs = 1.0 / cells, ys = Math.min(cs, 0.6 / Math.max(1, hi - lo + 1));
            GlStateManager.glNewList(list, GL11.GL_COMPILE);
            BufferBuilder b = Tessellator.getInstance().getBuffer();
            b.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
            for (int i = 0; i < cells; i++)
                for (int j = 0; j < cells; j++) {
                    int rgb = tint < 0 ? col[i][j] : shade(tint, 0.55f + 0.45f * (hgt[i][j] - lo) / Math.max(1f, hi - lo));
                    int rr = rgb >> 16 & 255, gg = rgb >> 8 & 255, bb = rgb & 255;
                    double x0 = i * cs - 0.5, z0 = j * cs - 0.5, x1 = x0 + cs, z1 = z0 + cs, y1 = (hgt[i][j] - lo + 1) * ys;
                    quad(b, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, rr, gg, bb, 190);
                    // sides only where the neighbour is lower (a stepped relief)
                    double yN = j > 0 ? (hgt[i][j - 1] - lo + 1) * ys : 0, yS = j < cells - 1 ? (hgt[i][j + 1] - lo + 1) * ys : 0;
                    double yW = i > 0 ? (hgt[i - 1][j] - lo + 1) * ys : 0, yE = i < cells - 1 ? (hgt[i + 1][j] - lo + 1) * ys : 0;
                    int dr = rr * 7 / 10, dg = gg * 7 / 10, db = bb * 7 / 10;
                    if (yN < y1) quad(b, x0, yN, z0, x0, y1, z0, x1, y1, z0, x1, yN, z0, dr, dg, db, 170);
                    if (yS < y1) quad(b, x1, yS, z1, x1, y1, z1, x0, y1, z1, x0, yS, z1, dr, dg, db, 170);
                    if (yW < y1) quad(b, x0, yW, z1, x0, y1, z1, x0, y1, z0, x0, yW, z0, dr, dg, db, 170);
                    if (yE < y1) quad(b, x1, yE, z0, x1, y1, z0, x1, y1, z1, x1, yE, z1, dr, dg, db, 170);
                }
            Tessellator.getInstance().draw();
            GlStateManager.glEndList();
        }

        static int shade(int c, float k) {
            return (int) Math.min(255, (c >> 16 & 255) * k) << 16 | (int) Math.min(255, (c >> 8 & 255) * k) << 8 | (int) Math.min(255, (c & 255) * k);
        }

        static void quad(BufferBuilder b, double ax, double ay, double az, double bx, double by, double bz, double cx, double cy, double cz, double dx, double dy, double dz, int r, int g, int bl, int a) {
            b.pos(ax, ay, az).color(r, g, bl, a).endVertex();
            b.pos(bx, by, bz).color(r, g, bl, a).endVertex();
            b.pos(cx, cy, cz).color(r, g, bl, a).endVertex();
            b.pos(dx, dy, dz).color(r, g, bl, a).endVertex();
        }

        @Override
        public void render(Parity.WorldHoloTE te, double x, double y, double z, float pt, int ds, float alpha) {
            Holo h = CACHE.computeIfAbsent(te, k -> new Holo());
            if (h.list < 0) return;
            double size = te.cfg().get("size"), lift = te.cfg().get("height");
            GlStateManager.pushMatrix();
            GlStateManager.translate(x + 0.5, y + lift, z + 0.5);
            GlStateManager.scale(size, size, size);
            GlStateManager.disableTexture2D();
            GlStateManager.disableLighting();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA, GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
            GlStateManager.disableCull();
            Renders.fullBright();
            GlStateManager.callList(h.list);
            if (te.cfg().on("mobs")) {                                  // live dots: players gold, mobs red
                World w = te.getWorld();
                Vec3d c = ShipSpace.center(w, te.getPos());
                int r = te.cfg().get("radius");
                double k = 1.0 / (2 * r + 1);
                BufferBuilder b = Tessellator.getInstance().getBuffer();
                b.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
                for (EntityLivingBase l : w.getEntitiesWithinAABB(EntityLivingBase.class, new net.minecraft.util.math.AxisAlignedBB(c, c).grow(r, 48, r))) {
                    if (l instanceof EntityArmorStand) continue;
                    double ex = (l.posX - c.x) * k, ez = (l.posZ - c.z) * k, d = Math.max(0.012, 1.2 * k);
                    int col = l instanceof EntityPlayer ? 0xF2C14E : 0xE04848;
                    quad(b, ex - d, 0.62, ez - d, ex - d, 0.62, ez + d, ex + d, 0.62, ez + d, ex + d, 0.62, ez - d, col >> 16 & 255, col >> 8 & 255, col & 255, 255);
                }
                Tessellator.getInstance().draw();
            }
            GlStateManager.enableCull();
            GlStateManager.disableBlend();
            GlStateManager.enableLighting();
            GlStateManager.enableTexture2D();
            GlStateManager.popMatrix();
        }

        @Override
        public boolean isGlobalRenderer(Parity.WorldHoloTE te) { return true; }
    }

    // ================================================================== rope between two knots
    static final class KnotR extends TileEntitySpecialRenderer<Parity.KnotTE> {
        @Override
        public void render(Parity.KnotTE te, double x, double y, double z, float pt, int ds, float alpha) {
            if (te.partner == null || te.getPos().compareTo(te.partner) > 0) return;
            BlockPos d = te.partner.subtract(te.getPos());
            TextureAtlasSprite s = Renders.sprite("rope");
            GlStateManager.pushMatrix();
            GlStateManager.translate(x + 0.5, y + 0.5, z + 0.5);
            Renders.light(te);
            GlStateManager.disableCull();
            BufferBuilder b = Renders.begin();
            double ax = 0, ay = 0, az = 0, bx = d.getX(), by = d.getY(), bz = d.getZ();
            double len = Math.sqrt(bx * bx + by * by + bz * bz), w = 0.045;
            // two crossed ribbons along the rope
            Vec3d dir = new Vec3d(bx, by, bz).normalize();
            Vec3d side = dir.crossProduct(new Vec3d(0, 1, 0));
            if (side.lengthSquared() < 1e-4) side = new Vec3d(1, 0, 0);
            side = side.normalize().scale(w);
            Vec3d up = dir.crossProduct(side).normalize().scale(w);
            double v = len * (s.getMaxV() - s.getMinV());
            for (Vec3d o : new Vec3d[]{side, up}) {
                b.pos(ax - o.x, ay - o.y, az - o.z).tex(s.getMinU(), s.getMinV()).color(1f, 1f, 1f, 1f).endVertex();
                b.pos(ax + o.x, ay + o.y, az + o.z).tex(s.getMaxU(), s.getMinV()).color(1f, 1f, 1f, 1f).endVertex();
                b.pos(bx + o.x, by + o.y, bz + o.z).tex(s.getMaxU(), s.getMaxV()).color(1f, 1f, 1f, 1f).endVertex();
                b.pos(bx - o.x, by - o.y, bz - o.z).tex(s.getMinU(), s.getMaxV()).color(1f, 1f, 1f, 1f).endVertex();
            }
            Renders.end();
            GlStateManager.enableCull();
            GlStateManager.popMatrix();
        }

        @Override
        public boolean isGlobalRenderer(Parity.KnotTE te) { return true; }
    }

    // ================================================================== Copycat Double Button: plate + caps in the copied block's texture
    static final class CopycatR extends TileEntitySpecialRenderer<Parity.CopycatButtonTE> {
        @Override
        public void render(Parity.CopycatButtonTE te, double x, double y, double z, float pt, int ds, float alpha) {
            IBlockState s = te.getWorld().getBlockState(te.getPos());
            if (!s.getPropertyKeys().contains(Base.HFACING)) return;
            boolean plain = te.material.getBlock() == Blocks.AIR;
            TextureAtlasSprite mat = plain ? null : Renders.MC.getBlockRendererDispatcher().getBlockModelShapes().getTexture(te.material);
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, z);
            Renders.faceH(s.getValue(Base.HFACING));
            Renders.light(te);
            GlStateManager.disableLighting();
            BufferBuilder b = Renders.begin();
            double h0 = te.on[0] > 0 ? 4.6 : 5.6, h1 = te.on[1] > 0 ? 4.6 : 5.6;
            if (mat != null) Renders.box(b, 1.9, -0.01, 3.9, 14.1, 4.02, 12.1, mat, 1, 1, 1, 1);
            Renders.box(b, 3, 4, 5.5, 7.5, h0, 10.5, mat != null ? mat : Renders.sprite("button_red"), 1, mat != null ? 0.72f : 1, mat != null ? 0.72f : 1, 1);
            Renders.box(b, 8.5, 4, 5.5, 13, h1, 10.5, mat != null ? mat : Renders.sprite("button_blue"), mat != null ? 0.72f : 1, mat != null ? 0.8f : 1, 1, 1);
            Renders.end();
            GlStateManager.enableLighting();
            GlStateManager.popMatrix();
        }
    }

    // ================================================================== Custom Mannequin skins (looked up once per name)
    static final Map<String, ResourceLocation> SKINS = new ConcurrentHashMap<>();
    static final java.util.Set<String> ASKED = ConcurrentHashMap.newKeySet();

    static ResourceLocation skin(String name, ResourceLocation fallback) {
        ResourceLocation r = SKINS.get(name);
        if (r != null) return r;
        if (ASKED.add(name)) {
            Thread t = new Thread(() -> {
                try {
                    GameProfile gp = TileEntitySkull.updateGameprofile(new GameProfile(null, name));
                    if (gp == null) return;
                    Renders.MC.addScheduledTask(() -> {
                        Map<MinecraftProfileTexture.Type, MinecraftProfileTexture> m = Renders.MC.getSkinManager().loadSkinFromCache(gp);
                        if (m.containsKey(MinecraftProfileTexture.Type.SKIN))
                            SKINS.put(name, Renders.MC.getSkinManager().loadSkin(m.get(MinecraftProfileTexture.Type.SKIN), MinecraftProfileTexture.Type.SKIN));
                        else Renders.MC.getSkinManager().loadProfileTextures(gp, (type, loc, tex) -> { if (type == MinecraftProfileTexture.Type.SKIN) SKINS.put(name, loc); }, true);
                    });
                } catch (RuntimeException ignored) { }
            }, "gizmos-skin-" + name);
            t.setDaemon(true);
            t.start();
        }
        return fallback;
    }
}
