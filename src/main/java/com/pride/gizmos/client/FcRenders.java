package com.pride.gizmos.client;

import com.pride.gizmos.FlightControl;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemBlock;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import nl.melonstudios.create.tesr.TESRKineticBase;
import nl.melonstudios.create.util.ShipSpace;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;

/** Flight Control renders: gimballed SVT nozzles + flame, attitude hologram, sail panels, trails, arresting cables, tool-gun link lines */
public final class FcRenders {
    private FcRenders() { }

    static final Minecraft MC = Minecraft.getMinecraft();
    /** tool gun left-click: link lines on / off */
    static boolean lines = true;

    static void bind() {
        for (Class<? extends FlightControl.CtlTE> c : java.util.Arrays.asList(FlightControl.AttitudeTE.class, FlightControl.AltitudeTE.class, FlightControl.VelocityTE.class,
                FlightControl.AngularTE.class, FlightControl.DistanceTE.class, FlightControl.TerminalTE.class))
            bindCtl(c);
        ClientRegistry.bindTileEntitySpecialRenderer(FlightControl.SvtTE.class, new SvtR());
        ClientRegistry.bindTileEntitySpecialRenderer(FlightControl.AttDisplayTE.class, new AttR());
        ClientRegistry.bindTileEntitySpecialRenderer(FlightControl.SailTE.class, new SailR());
    }

    @SuppressWarnings("unchecked")
    static <T extends FlightControl.CtlTE> void bindCtl(Class<T> c) { ClientRegistry.bindTileEntitySpecialRenderer(c, (TileEntitySpecialRenderer<T>) (TileEntitySpecialRenderer<?>) new CtlR()); }

    static final class CtlR extends TESRKineticBase<FlightControl.CtlTE> {
        @Override
        protected void render(FlightControl.CtlTE te, float pt, float alpha) { this.spinHalfShaft(te, te.getSpeed(), EnumFacing.DOWN, pt); }
    }

    // ------------------------------------------------------------------ Smart Vector Thruster: nozzle on its gimbal + flame
    static final class SvtR extends TileEntitySpecialRenderer<FlightControl.SvtTE> {
        @Override
        public void render(FlightControl.SvtTE te, double x, double y, double z, float pt, int ds, float alpha) {
            boolean small = te.small();
            boolean nozzle = te.nozzle || small || te.kind.creative;
            float a = te.prevA + (te.gA - te.prevA) * pt, b = te.prevB + (te.gB - te.prevB) * pt;
            EnumFacing f = te.facing();
            EnumFacing push = f.getOpposite();
            EnumFacing[] ab = FlightControl.SvtTE.across(push);
            Vec3d d = new Vec3d(push.getFrontOffsetX(), push.getFrontOffsetY(), push.getFrontOffsetZ())
                    .add(new Vec3d(ab[0].getFrontOffsetX(), ab[0].getFrontOffsetY(), ab[0].getFrontOffsetZ()).scale(Math.tan(Math.toRadians(a))))
                    .add(new Vec3d(ab[1].getFrontOffsetX(), ab[1].getFrontOffsetY(), ab[1].getFrontOffsetZ()).scale(Math.tan(Math.toRadians(b)))).normalize();
            Vec3d n = d.scale(-1);                                      // nozzle points against the push
            GlStateManager.pushMatrix();
            double piv = small ? 10 / 16.0 - 0.5 : 10 / 16.0 - 0.5;
            GlStateManager.translate(x + 0.5 + f.getFrontOffsetX() * piv, y + 0.5 + f.getFrontOffsetY() * piv, z + 0.5 + f.getFrontOffsetZ() * piv);
            // rotate +Y onto n
            Vec3d up = new Vec3d(0, 1, 0), axis = up.crossProduct(n);
            double ang = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, up.dotProduct(n)))));
            if (axis.lengthSquared() < 1e-8) { if (n.y < 0) GlStateManager.rotate(180, 1, 0, 0); }
            else GlStateManager.rotate((float) ang, (float) axis.x, (float) axis.y, (float) axis.z);
            GlStateManager.translate(-0.5, 0, -0.5);
            Renders.light(te);
            GlStateManager.disableLighting();
            if (nozzle) {
                TextureAtlasSprite s = Renders.sprite("svt_nozzle");
                float k = small ? 0.7f : 1f;
                BufferBuilder buf = Renders.begin();
                Renders.box(buf, 8 - 3 * k, 0, 8 - 3 * k, 8 + 3 * k, 2 * k, 8 + 3 * k, s, 0.75f, 0.75f, 0.78f, 1);       // gimbal ring
                Renders.box(buf, 8 - 4 * k, 2 * k, 8 - 4 * k, 8 + 4 * k, 5 * k, 8 + 4 * k, s, 0.9f, 0.85f, 0.8f, 1);    // bell
                Renders.box(buf, 8 - 5 * k, 5 * k, 8 - 5 * k, 8 + 5 * k, 8 * k, 8 + 5 * k, s, 1f, 0.95f, 0.88f, 1);
                Renders.end();
            }
            float out = te.prevOut + (te.out - te.prevOut) * pt;
            if (nozzle && out > 0.02f && te.cfg().get("flame") != 2) {
                GlStateManager.disableCull();
                GlStateManager.enableBlend();
                GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
                GlStateManager.depthMask(false);
                Renders.fullBright();
                int c = te.dye >= 0 ? te.dye : te.electric() ? 0x5AA8FF : 0xFFA040;
                float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, bl = (c & 255) / 255f;
                TextureAtlasSprite white = Renders.sprite("screen");
                BufferBuilder buf = Renders.begin();
                double len = te.plumeLength() * 16, k = small ? 0.7 : 1, base = 8 * k;
                boolean jet = te.cfg().get("flame") == 1;
                for (int i = 0; i < 4; i++) {
                    double w0 = (4.5 - i) * k * (jet ? 0.7 : 1), w1 = jet ? w0 * 0.8 : w0 * 0.25;
                    double l = len * (1 - i * 0.18);
                    Renders.box(buf, 8 - w0, base, 8 - w0, 8 + w0, base + l * 0.4, 8 + w0, white, r, g, bl, 0.22f * out);
                    Renders.box(buf, 8 - (w0 + w1) / 2, base + l * 0.4, 8 - (w0 + w1) / 2, 8 + (w0 + w1) / 2, base + l, 8 + (w0 + w1) / 2, white, r, g * 0.9f, bl, 0.14f * out);
                }
                Renders.box(buf, 8 - 1.5 * k, base, 8 - 1.5 * k, 8 + 1.5 * k, base + len * 0.5, 8 + 1.5 * k, white, 1, 1, 0.9f, 0.5f * out);
                Renders.end();
                GlStateManager.depthMask(true);
                GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                GlStateManager.disableBlend();
                GlStateManager.enableCull();
            }
            GlStateManager.enableLighting();
            GlStateManager.popMatrix();
        }

        @Override
        public boolean isGlobalRenderer(FlightControl.SvtTE te) { return true; }
    }

    // ------------------------------------------------------------------ Attitude Display: level horizon grid (world frame) + body axes
    static final class AttR extends TileEntitySpecialRenderer<FlightControl.AttDisplayTE> {
        @Override
        public void render(FlightControl.AttDisplayTE te, double x, double y, double z, float pt, int ds, float alpha) {
            if (te.getWorld() == null) return;
            float h = te.cfg().get("height") / 10f, s = te.cfg().get("scale") / 10f, g = te.cfg().get("ground") / 10f;
            BlockPos p = te.getPos();
            Vec3d c = ShipSpace.center(te.getWorld(), p);
            Vec3d ex = ShipSpace.center(te.getWorld(), p.east()).subtract(c), ey = ShipSpace.center(te.getWorld(), p.up()).subtract(c), ez = ShipSpace.center(te.getWorld(), p.south()).subtract(c);
            GlStateManager.pushMatrix();
            GlStateManager.translate(x + 0.5, y + 0.3 + h, z + 0.5);
            GlStateManager.disableTexture2D();
            GlStateManager.disableLighting();
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            GlStateManager.depthMask(false);
            GL11.glLineWidth(2F);
            Renders.fullBright();
            if (te.cfg().on("axes")) {                                    // body axes in the ship frame: X red, Y green, Z blue
                line(0, 0, 0, s, 0, 0, 1, 0.25f, 0.25f, 0.9f);
                line(0, 0, 0, 0, s, 0, 0.3f, 1, 0.3f, 0.9f);
                line(0, 0, 0, 0, 0, s, 0.3f, 0.5f, 1, 0.9f);
            }
            if (te.cfg().on("plane")) {                                   // undo the ship's rotation: a level grid in the world frame
                FloatBuffer m = org.lwjgl.BufferUtils.createFloatBuffer(16);
                m.put(new float[]{(float) ex.x, (float) ey.x, (float) ez.x, 0, (float) ex.y, (float) ey.y, (float) ez.y, 0, (float) ex.z, (float) ey.z, (float) ez.z, 0, 0, 0, 0, 1});
                m.flip();
                GlStateManager.multMatrix(m);
                GlStateManager.translate(0, g, 0);
                for (int i = -4; i <= 4; i++) {
                    float k = i / 4f * s;
                    line(k, 0, -s, k, 0, s, 0.2f, 0.9f, 1, i == 0 ? 0.8f : 0.35f);
                    line(-s, 0, k, s, 0, k, 0.2f, 0.9f, 1, i == 0 ? 0.8f : 0.35f);
                }
                for (int i = 0; i < 32; i++) {
                    double a0 = i / 32.0 * Math.PI * 2, a1 = (i + 1) / 32.0 * Math.PI * 2;
                    line(Math.cos(a0) * s, 0, Math.sin(a0) * s, Math.cos(a1) * s, 0, Math.sin(a1) * s, 1, 0.8f, 0.2f, 0.7f);
                }
            }
            GL11.glLineWidth(1F);
            GlStateManager.depthMask(true);
            GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            GlStateManager.disableBlend();
            GlStateManager.enableTexture2D();
            GlStateManager.enableLighting();
            GlStateManager.popMatrix();
        }

        @Override
        public boolean isGlobalRenderer(FlightControl.AttDisplayTE te) { return true; }
    }

    static void line(double x0, double y0, double z0, double x1, double y1, double z1, float r, float g, float b, float a) {
        BufferBuilder buf = Tessellator.getInstance().getBuffer();
        buf.begin(GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR);
        buf.pos(x0, y0, z0).color(r, g, b, a).endVertex();
        buf.pos(x1, y1, z1).color(r, g, b, a).endVertex();
        Tessellator.getInstance().draw();
    }

    // ------------------------------------------------------------------ Copycat Integrated Sail: the panel in its material (rectangle / triangle)
    static final class SailR extends TileEntitySpecialRenderer<FlightControl.SailTE> {
        @Override
        public void render(FlightControl.SailTE te, double x, double y, double z, float pt, int ds, float alpha) {
            TextureAtlasSprite s = Renders.sprite("sail_cloth");
            if (!te.material.isEmpty() && te.material.getItem() instanceof ItemBlock) {
                Block bl = ((ItemBlock) te.material.getItem()).getBlock();
                @SuppressWarnings("deprecation") IBlockState st = bl.getStateFromMeta(te.material.getMetadata());
                s = MC.getBlockRendererDispatcher().getModelForState(st).getParticleTexture();
            }
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, z);
            Renders.face(te.facing());
            Renders.light(te);
            GlStateManager.disableLighting();
            GlStateManager.disableCull();
            BufferBuilder buf = Renders.begin();
            double y0 = 0.25 / 16, y1 = 1.75 / 16, a0 = 1 / 16.0, a1 = 15 / 16.0;
            double u0 = s.getMinU(), v0 = s.getMinV(), u1 = s.getMaxU(), v1 = s.getMaxV();
            for (double yy : new double[]{y0, y1}) {
                float k = yy == y1 ? 1f : 0.6f;
                buf.pos(a0, yy, a0).tex(u0, v0).color(k, k, k, 1f).endVertex();
                buf.pos(a0, yy, a1).tex(u0, v1).color(k, k, k, 1f).endVertex();
                if (te.triangle) buf.pos(a1, yy, a1).tex(u1, v1).color(k, k, k, 1f).endVertex();
                else buf.pos(a1, yy, a1).tex(u1, v1).color(k, k, k, 1f).endVertex();
                if (te.triangle) buf.pos(a1, yy, a1).tex(u1, v1).color(k, k, k, 1f).endVertex();
                else buf.pos(a1, yy, a0).tex(u1, v0).color(k, k, k, 1f).endVertex();
            }
            Renders.end();
            GlStateManager.enableCull();
            GlStateManager.enableLighting();
            GlStateManager.popMatrix();
        }
    }

    // ------------------------------------------------------------------ world-space: trails, arresting cables, tool-gun link lines
    @SubscribeEvent
    public static void world(RenderWorldLastEvent e) {
        if (MC.world == null || MC.player == null) return;
        double cx = TileEntityRendererDispatcher.staticPlayerX, cy = TileEntityRendererDispatcher.staticPlayerY, cz = TileEntityRendererDispatcher.staticPlayerZ;
        boolean gun = MC.player.getHeldItemMainhand().getItem() == FlightControl.TOOL_GUN && lines;
        GlStateManager.pushMatrix();
        GlStateManager.translate(-cx, -cy, -cz);
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        GlStateManager.disableCull();
        Renders.fullBright();
        for (TileEntity te : MC.world.loadedTileEntityList) {
            if (te instanceof FlightControl.TrailTE) trail((FlightControl.TrailTE) te);
            else if (te instanceof FlightControl.WireTE) cable((FlightControl.WireTE) te);
            if (gun && te.getDistanceSq(MC.player.posX, MC.player.posY, MC.player.posZ) < 48 * 48 || gun && ShipSpace.distSq(MC.player, te.getPos()) < 48 * 48) {
                java.util.List<BlockPos> l = FlightControl.linkTargets(te);
                if (l.isEmpty()) continue;
                Vec3d a = ShipSpace.center(MC.world, te.getPos());
                GL11.glLineWidth(2.5F);
                GlStateManager.disableDepth();
                for (BlockPos p : l) {
                    Vec3d b = ShipSpace.center(MC.world, p);
                    boolean ctl = MC.world.getTileEntity(p) instanceof FlightControl.CtlTE;
                    line(a.x, a.y, a.z, b.x, b.y, b.z, ctl ? 0.75f : 0.2f, ctl ? 0.35f : 0.85f, ctl ? 1f : 0.85f, 0.9f);
                }
                GlStateManager.enableDepth();
                GL11.glLineWidth(1F);
            }
        }
        GlStateManager.enableCull();
        GlStateManager.disableBlend();
        GlStateManager.enableTexture2D();
        GlStateManager.enableLighting();
        GlStateManager.popMatrix();
    }

    static void trail(FlightControl.TrailTE te) {
        if (te.points.size() < 2) return;
        int rgb = te.cfg().get("rgb");
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f, a = te.cfg().get("alpha") / 255f;
        double w = te.cfg().get("thick") / 20.0;
        BufferBuilder buf = Tessellator.getInstance().getBuffer();
        buf.begin(GL11.GL_QUAD_STRIP, DefaultVertexFormats.POSITION_COLOR);
        int i = 0, n = te.points.size();
        for (double[] p : te.points) {
            float k = (float) i++ / n;
            buf.pos(p[0], p[1] - w, p[2]).color(r, g, b, a * k).endVertex();
            buf.pos(p[0], p[1] + w, p[2]).color(r, g, b, a * k).endVertex();
        }
        Tessellator.getInstance().draw();
    }

    static void cable(FlightControl.WireTE te) {
        if (te.partner == null) return;
        Vec3d a = ShipSpace.center(MC.world, te.getPos()).addVector(0, 0.2, 0), b = ShipSpace.center(MC.world, te.partner).addVector(0, 0.2, 0);
        GL11.glLineWidth(3F);
        if (te.caught != null) {                                         // pulled out to the hook
            line(a.x, a.y, a.z, te.caught[0], te.caught[1], te.caught[2], 0.15f, 0.15f, 0.15f, 1);
            line(te.caught[0], te.caught[1], te.caught[2], b.x, b.y, b.z, 0.15f, 0.15f, 0.15f, 1);
        } else line(a.x, a.y, a.z, b.x, b.y, b.z, 0.15f, 0.15f, 0.15f, 1);
        GL11.glLineWidth(1F);
    }

    // ------------------------------------------------------------------ tool gun left-click: inspect, never break
    @SubscribeEvent
    public static void leftClick(PlayerInteractEvent.LeftClickBlock e) {
        if (e.getItemStack().getItem() != FlightControl.TOOL_GUN) return;
        e.setCanceled(true);
        if (e.getWorld().isRemote && e.getEntityPlayer() == MC.player && MC.player.ticksExisted % 1 == 0) toggle();
    }

    @SubscribeEvent
    public static void leftAir(PlayerInteractEvent.LeftClickEmpty e) { if (e.getItemStack().getItem() == FlightControl.TOOL_GUN) toggle(); }

    static long lastToggle;

    static void toggle() {
        long now = System.currentTimeMillis();
        if (now - lastToggle < 300) return;
        lastToggle = now;
        lines = !lines;
        MC.player.sendStatusMessage(new net.minecraft.util.text.TextComponentTranslation(lines ? "gizmos.msg.gun_lines_on" : "gizmos.msg.gun_lines_off"), true);
    }

}
