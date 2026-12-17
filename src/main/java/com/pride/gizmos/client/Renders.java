package com.pride.gizmos.client;

import com.pride.gizmos.Actuators;
import com.pride.gizmos.Base;
import com.pride.gizmos.Control;
import com.pride.gizmos.GBlocks;
import com.pride.gizmos.GItems;
import com.pride.gizmos.Gizmos;
import com.pride.gizmos.Kinetics;
import com.pride.gizmos.Propulsion;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import nl.melonstudios.create.tesr.TESRKineticBase;
import nl.melonstudios.create.tileentity.TileEntityKinetic;
import nl.melonstudios.create.tileentity.TileEntitySplitShaftBase;
import org.lwjgl.opengl.GL11;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/** tile + entity renderers (all geometry drawn here is our own: boxes on our own sprites) */
final class Renders {
    private Renders() { }

    static final Minecraft MC = Minecraft.getMinecraft();

    static TextureAtlasSprite sprite(String name) { return MC.getTextureMapBlocks().getAtlasSprite(Gizmos.MODID + ":blocks/part/" + name); }

    /** a textured box in pixels (0..16 = one block), sprite mapped per face by the box's own size */
    static void box(BufferBuilder b, double x0, double y0, double z0, double x1, double y1, double z1, TextureAtlasSprite s, float r, float g, float bl, float a) {
        x0 /= 16; y0 /= 16; z0 /= 16; x1 /= 16; y1 /= 16; z1 /= 16;
        double u0 = s.getMinU(), v0 = s.getMinV(), u1 = s.getMaxU(), v1 = s.getMaxV();
        double[][] faces = {
                {x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1}, {x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0},
                {x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0}, {x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1},
                {x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1}, {x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0}};
        float[] shade = {0.5f, 1f, 0.8f, 0.8f, 0.6f, 0.6f};
        for (int f = 0; f < 6; f++) {
            double[] q = faces[f];
            float k = shade[f];
            b.pos(q[0], q[1], q[2]).tex(u0, v0).color(r * k, g * k, bl * k, a).endVertex();
            b.pos(q[3], q[4], q[5]).tex(u0, v1).color(r * k, g * k, bl * k, a).endVertex();
            b.pos(q[6], q[7], q[8]).tex(u1, v1).color(r * k, g * k, bl * k, a).endVertex();
            b.pos(q[9], q[10], q[11]).tex(u1, v0).color(r * k, g * k, bl * k, a).endVertex();
        }
    }

    static BufferBuilder begin() {
        MC.getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        BufferBuilder b = Tessellator.getInstance().getBuffer();
        b.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        return b;
    }

    static void end() { Tessellator.getInstance().draw(); }

    static void light(TileEntity te) {
        if (te.getWorld() == null) { fullBright(); return; }            // a tile riding in a contraption
        int l = te.getWorld().getCombinedLight(te.getPos(), 0);
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, l & 0xFFFF, l >> 16);
    }

    static void fullBright() { OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240, 240); }

    /** turn GL so that "north" in our drawings faces f (horizontal blocks) */
    static void faceH(EnumFacing f) {
        GlStateManager.translate(0.5, 0, 0.5);
        GlStateManager.rotate(180 - f.getHorizontalAngle(), 0, 1, 0);
        GlStateManager.translate(-0.5, 0, -0.5);
    }

    /** turn GL so that "up" in our drawings faces f (six-way blocks) */
    static void face(EnumFacing f) {
        GlStateManager.translate(0.5, 0.5, 0.5);
        switch (f) {
            case DOWN: GlStateManager.rotate(180, 1, 0, 0); break;
            case NORTH: GlStateManager.rotate(-90, 1, 0, 0); break;
            case SOUTH: GlStateManager.rotate(90, 1, 0, 0); break;
            case WEST: GlStateManager.rotate(90, 0, 0, 1); break;
            case EAST: GlStateManager.rotate(-90, 0, 0, 1); break;
            default: break;
        }
        GlStateManager.translate(-0.5, -0.5, -0.5);
    }

    static void drawBlock(IBlockState s) {
        MC.getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        RenderHelper.disableStandardItemLighting();
        MC.getBlockRendererDispatcher().renderBlockBrightness(s, 1F);
    }

    // ================================================================== thrusters: beam + glowing nozzle core
    static final class ThrusterR extends TileEntitySpecialRenderer<Propulsion.ThrusterTE> {
        @Override
        public void render(Propulsion.ThrusterTE te, double x, double y, double z, float pt, int ds, float alpha) {
            float out = te.prevOut + (te.out - te.prevOut) * pt;
            if (out < 0.02f || !te.cfg().on("plume")) return;
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, z);
            face(te.facing());
            GlStateManager.disableLighting();
            GlStateManager.disableCull();
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            GlStateManager.depthMask(false);
            fullBright();
            int c = te.dye >= 0 ? te.dye : te.lens ? 0x6AB8FF : te.electric() ? 0xFF5A2A : te.hasHaunting() ? 0x3AD4FF : 0xFFB040;
            float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, b = (c & 255) / 255f;
            TextureAtlasSprite white = sprite("screen");
            BufferBuilder buf = begin();
            if (te.electric()) {
                double len = te.plumeLength() * 16;
                double w = te.lens ? 2.2 : 3;
                box(buf, 8 - w, 16, 8 - w, 8 + w, 16 + len * 0.5, 8 + w, white, r, g, b, 0.5f * out);          // bright near the nozzle,
                box(buf, 8 - w * 0.8, 16 + len * 0.5, 8 - w * 0.8, 8 + w * 0.8, 16 + len, 8 + w * 0.8, white, r, g, b, 0.22f * out);   // fading out
                box(buf, 8 - w / 2.5, 16, 8 - w / 2.5, 8 + w / 2.5, 16 + len * 0.35, 8 + w / 2.5, white, 1, 1, 1, 0.7f * out);
            } else {
                boolean mini = te.kind == Propulsion.Kind.MINI;
                double rr = mini ? 2.5 : 4.5, top = mini ? 12 : 16;
                double len = (mini ? 3 : 6) * out * (te.lens ? 1.6 : 1);
                box(buf, 8 - rr, top - 0.6, 8 - rr, 8 + rr, top + len, 8 + rr, white, r, g, b, 0.35f * out);
                box(buf, 8 - rr / 2, top - 0.6, 8 - rr / 2, 8 + rr / 2, top + len * 1.6, 8 + rr / 2, white, 1, 0.95f, 0.8f, 0.45f * out);
            }
            end();
            GlStateManager.depthMask(true);
            GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            GlStateManager.disableBlend();
            GlStateManager.enableCull();
            GlStateManager.enableLighting();
            GlStateManager.popMatrix();
        }

        @Override
        public boolean isGlobalRenderer(Propulsion.ThrusterTE te) { return te.electric(); }
    }

    // ================================================================== kinetic shaft halves
    static final class RcsR extends TESRKineticBase<Propulsion.RcsTE> {
        @Override
        protected void render(Propulsion.RcsTE te, float pt, float alpha) { this.spinHalfShaft(te, te.getSpeed(), EnumFacing.DOWN, pt); }
    }

    static final class HalvesR extends TESRKineticBase<TileEntitySplitShaftBase> {
        @Override
        protected void render(TileEntitySplitShaftBase te, float pt, float alpha) {
            IBlockState s = te.getWorld().getBlockState(te.getPos());
            if (!(s.getBlock() instanceof nl.melonstudios.create.util.interfaces.IRotate)) return;
            nl.melonstudios.create.util.interfaces.IRotate r = (nl.melonstudios.create.util.interfaces.IRotate) s.getBlock();
            for (EnumFacing f : EnumFacing.VALUES) {
                if (!r.hasShaftTowards(te.getWorld(), te.getPos(), s, f)) continue;
                float m = te.hasSource() && te.getSourceFacing() != null && f != te.getSourceFacing() ? te.getRotationSpeedModifier(f) : 1;
                this.spinHalfShaft(te, te.getSpeed() * m, f, pt);
            }
            // ratchet cogwheel: the toothed wheel turns with whatever drives it (cog side or the input shaft)
            if (s.getBlock() == GBlocks.RATCHET_COGWHEEL) this.spinShaftlessCog(te, te.getSpeed(), r.getRotationAxis(s), pt);
            if (s.getBlock() == GBlocks.LARGE_RATCHET) {
                EnumFacing.Axis a = r.getRotationAxis(s);
                IBlockState cog = nl.melonstudios.create.block.BlockRender.byEnum(a == EnumFacing.Axis.X ? nl.melonstudios.create.util.EnumRenderPart.SHAFTLESS_LARGE_COG_X
                        : a == EnumFacing.Axis.Y ? nl.melonstudios.create.util.EnumRenderPart.SHAFTLESS_LARGE_COG_Y : nl.melonstudios.create.util.EnumRenderPart.SHAFTLESS_LARGE_COG_Z);
                this.spinModel(te, pt, a, MC.getBlockRendererDispatcher().getModelForState(cog), cog, 1F);
            }
        }
    }

    static final class MachineR extends TESRKineticBase<TileEntityKinetic> {
        @Override
        protected void render(TileEntityKinetic te, float pt, float alpha) {
            IBlockState s = te.getWorld().getBlockState(te.getPos());
            if (!s.getPropertyKeys().contains(nl.melonstudios.create.block.BlockKineticDirectionalBase.FACING)) return;
            this.spinHalfShaft(te, te.getSpeed(), s.getValue(nl.melonstudios.create.block.BlockKineticDirectionalBase.FACING).getOpposite(), pt);
        }
    }

    static final class GantryShaftR extends TESRKineticBase<Actuators.ShaftTE> {
        @Override
        protected void render(Actuators.ShaftTE te, float pt, float alpha) {
            IBlockState s = te.getWorld().getBlockState(te.getPos());
            if (!s.getPropertyKeys().contains(nl.melonstudios.create.block.BlockKineticRotatedPillarBase.AXIS)) return;
            this.spinShaft(te, pt, s.getValue(nl.melonstudios.create.block.BlockKineticRotatedPillarBase.AXIS));
        }
    }

    // ================================================================== controller (two handles) / joystick (stick)
    static final class ControllerR extends TileEntitySpecialRenderer<Control.ControllerTE> {
        @Override
        public void render(Control.ControllerTE te, double x, double y, double z, float pt, int ds, float alpha) {
            IBlockState s = te.getWorld().getBlockState(te.getPos());
            if (!s.getPropertyKeys().contains(Base.HFACING)) return;
            boolean joy = s.getBlock() == GBlocks.JOYSTICK;
            float f = te.prevF + (te.stickF - te.prevF) * pt, r = te.prevR + (te.stickR - te.prevR) * pt;
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, z);
            faceH(s.getValue(Base.HFACING));
            light(te);
            GlStateManager.disableLighting();
            TextureAtlasSprite stick = sprite("stick"), knob = sprite("knob");
            if (joy) {
                stick(stick, knob, 8, 5, 8, f * 25, r * 25, 9, 0.85f, 0.2f, 0.2f);
            } else {
                stick(stick, knob, 5, 8, 9, f * 30, 0, 6, 0.9f, 0.75f, 0.2f);
                stick(stick, knob, 11, 8, 9, 0, r * 30, 6, 0.3f, 0.5f, 0.95f);
            }
            GlStateManager.enableLighting();
            GlStateManager.popMatrix();
        }

        /** a stick from (px, py, pz) pixels, tilted forward (toward -z) by fwd and right by right degrees */
        static void stick(TextureAtlasSprite stick, TextureAtlasSprite knob, double px, double py, double pz, float fwd, float right, double len, float r, float g, float b) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(px / 16, py / 16, pz / 16);
            GlStateManager.rotate(-fwd, 1, 0, 0);
            GlStateManager.rotate(-right, 0, 0, 1);
            BufferBuilder buf = begin();
            box(buf, -1, -1, -1, 1, len, 1, stick, 1, 1, 1, 1);
            box(buf, -1.6, len, -1.6, 1.6, len + 2.6, 1.6, knob, r, g, b, 1);
            end();
            GlStateManager.popMatrix();
        }
    }

    // ================================================================== double button
    static final class ButtonR extends TileEntitySpecialRenderer<Control.DoubleButtonTE> {
        @Override
        public void render(Control.DoubleButtonTE te, double x, double y, double z, float pt, int ds, float alpha) {
            IBlockState s = te.getWorld().getBlockState(te.getPos());
            if (!s.getPropertyKeys().contains(Base.HFACING)) return;
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, z);
            faceH(s.getValue(Base.HFACING));
            light(te);
            GlStateManager.disableLighting();
            BufferBuilder buf = begin();
            double h0 = te.on[0] > 0 ? 4.6 : 5.6, h1 = te.on[1] > 0 ? 4.6 : 5.6;
            box(buf, 3, 4, 5.5, 7.5, h0, 10.5, sprite("button_red"), 1, 1, 1, 1);
            box(buf, 8.5, 4, 5.5, 13, h1, 10.5, sprite("button_blue"), 1, 1, 1, 1);
            end();
            GlStateManager.enableLighting();
            GlStateManager.popMatrix();
        }
    }

    // ================================================================== vector bearing: yoke + carried block on two axes
    static final class VectorR extends TileEntitySpecialRenderer<Actuators.VectorTE> {
        @Override
        public void render(Actuators.VectorTE te, double x, double y, double z, float pt, int ds, float alpha) {
            EnumFacing f = te.facing();
            float a = te.prevA + (te.a - te.prevA) * pt, b = te.prevB + (te.b - te.prevB) * pt;
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, z);
            light(te);
            GlStateManager.pushMatrix();
            face(f);
            GlStateManager.disableLighting();
            BufferBuilder buf = begin();
            TextureAtlasSprite yoke = sprite("yoke");
            box(buf, 1, 8, 6.5, 3, 16, 9.5, yoke, 1, 1, 1, 1);          // the fork arms reach up into the carried block's pivot
            box(buf, 13, 8, 6.5, 15, 16, 9.5, yoke, 1, 1, 1, 1);
            end();
            GlStateManager.enableLighting();
            GlStateManager.popMatrix();
            if (te.carried.getBlock() != Blocks.AIR) {
                BlockPos front = BlockPos.ORIGIN.offset(f);
                GlStateManager.translate(front.getX() + 0.5, front.getY() + 0.5, front.getZ() + 0.5);
                EnumFacing p0 = Actuators.VectorTE.perp(f, 0), p1 = Actuators.VectorTE.perp(f, 1);
                // pivot at the bearing's face: half a block back toward the bearing
                GlStateManager.translate(-f.getFrontOffsetX() * 0.5, -f.getFrontOffsetY() * 0.5, -f.getFrontOffsetZ() * 0.5);
                GlStateManager.rotate(b, p0.getFrontOffsetX(), p0.getFrontOffsetY(), p0.getFrontOffsetZ());
                GlStateManager.rotate(a, p1.getFrontOffsetX(), p1.getFrontOffsetY(), p1.getFrontOffsetZ());
                GlStateManager.translate(f.getFrontOffsetX() * 0.5, f.getFrontOffsetY() * 0.5, f.getFrontOffsetZ() * 0.5);
                GlStateManager.translate(-0.5, -0.5, -0.5);
                GlStateManager.rotate(90, 0, 1, 0);
                GlStateManager.rotate(-90, 0, 1, 0);
                drawBlock(te.carried);
            }
            GlStateManager.popMatrix();
        }
    }

    // ================================================================== scissor lattice
    static final class ScissorR extends TileEntitySpecialRenderer<Actuators.ScissorTE> {
        @Override
        public void render(Actuators.ScissorTE te, double x, double y, double z, float pt, int ds, float alpha) {
            float ext = te.prevExt + (te.ext - te.prevExt) * pt;
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, z);
            face(te.facing());
            light(te);
            GlStateManager.disableLighting();
            TextureAtlasSprite bar = sprite("scissor_bar");
            double len = ext * 16;                         // pixels from the piston's top face to the platform
            int n = Math.max(1, (int) Math.ceil(ext / 1.0));
            double seg = len / n, half = 6;                // pins 12 px apart across the lift
            for (int side = 0; side < 2; side++) {
                double zc = side == 0 ? 2.5 : 13.5;
                for (int i = 0; i < n; i++) {
                    double y0 = 16 + i * seg, y1 = y0 + seg;
                    bar(bar, 8 - half, y0, 8 + half, y1, zc);
                    bar(bar, 8 + half, y0, 8 - half, y1, zc);
                }
            }
            if (ext > 0.01) {                              // cross rods tie both lattices together at every pin
                BufferBuilder buf = begin();
                for (int i = 0; i <= n; i++) {
                    double yy = 16 + i * seg;
                    box(buf, 8 - half - 0.8, yy - 0.8, 2.5, 8 - half + 0.8, yy + 0.8, 13.5, bar, 0.75f, 0.75f, 0.75f, 1);
                    box(buf, 8 + half - 0.8, yy - 0.8, 2.5, 8 + half + 0.8, yy + 0.8, 13.5, bar, 0.75f, 0.75f, 0.75f, 1);
                }
                end();
            }
            GlStateManager.enableLighting();
            GlStateManager.popMatrix();
        }

        /** one flat bar from (xa, ya) to (xb, yb) in the plane z = zc (pixels) */
        static void bar(TextureAtlasSprite s, double xa, double ya, double xb, double yb, double zc) {
            double dx = xb - xa, dy = yb - ya, l = Math.sqrt(dx * dx + dy * dy);
            GlStateManager.pushMatrix();
            GlStateManager.translate(xa / 16, ya / 16, zc / 16);
            GlStateManager.rotate((float) Math.toDegrees(Math.atan2(dx, dy)), 0, 0, -1);
            BufferBuilder b = begin();
            box(b, -0.9, 0, -0.6, 0.9, l, 0.6, s, 1, 1, 1, 1);
            end();
            GlStateManager.popMatrix();
        }

        @Override
        public boolean isGlobalRenderer(Actuators.ScissorTE te) { return true; }
    }

    // ================================================================== claw: two jaws + carried block
    static final class ClawR extends TileEntitySpecialRenderer<Actuators.ClawTE> {
        @Override
        public void render(Actuators.ClawTE te, double x, double y, double z, float pt, int ds, float alpha) {
            if (te.getWorld() == null) return;            // on a gantry: the load draws the jaws (it knows what they hold)
            float jaw = te.prevJaw + (te.jaw - te.prevJaw) * pt;
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, z);
            light(te);
            drawJaws(jaw);
            if (te.carried.getBlock() != Blocks.AIR) {
                GlStateManager.translate(0.1, -0.85, 0.1);
                GlStateManager.scale(0.8, 0.8, 0.8);
                drawBlock(te.carried);
            }
            GlStateManager.popMatrix();
        }

        /** jaws hinge at the claw's bottom corners and swing in (closed = 1) */
        static void drawJaws(float closed) {
            GlStateManager.disableLighting();
            TextureAtlasSprite s = sprite("jaw");
            for (int side = 0; side < 2; side++) {
                GlStateManager.pushMatrix();
                double hx = side == 0 ? 2.5 / 16 : 13.5 / 16;
                GlStateManager.translate(hx, 2.0 / 16, 0.5);
                GlStateManager.rotate((side == 0 ? -1 : 1) * (35 - 35 * closed), 0, 0, 1);
                BufferBuilder b = begin();
                box(b, -1, -9, -3, 1, 1, 3, s, 1, 1, 1, 1);                 // arm down from the hinge
                box(b, side == 0 ? 0 : -3, -11, -3, side == 0 ? 3 : 0, -9, 3, s, 1, 1, 1, 1);   // the tip turns inward
                end();
                GlStateManager.popMatrix();
            }
            GlStateManager.enableLighting();
        }
    }

    // ================================================================== holographic display
    static final java.util.Set<Control.HologramTE> PENDING = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    /** client tick: (re)build the hologram models that asked for it */
    static void buildPending() {
        if (PENDING.isEmpty()) return;
        for (Control.HologramTE te : new java.util.ArrayList<>(PENDING)) {
            if (te.isInvalid() || te.getWorld() == null) continue;
            if (te.model instanceof ShipModel) ((ShipModel) te.model).free();
            te.model = ShipModel.build(te.getWorld(), te.getPos(), te.cfg().get("radius"), te.getPos());
            te.modelTime = te.getWorld().getTotalWorldTime();
        }
        PENDING.clear();
    }

    static final class HologramR extends TileEntitySpecialRenderer<Control.HologramTE> {
        @Override
        public void render(Control.HologramTE te, double x, double y, double z, float pt, int ds, float alpha) {
            int radius = te.cfg().get("radius");
            long now = te.getWorld().getTotalWorldTime();
            ShipModel model = te.model instanceof ShipModel ? (ShipModel) te.model : null;
            if (model == null || now - te.modelTime > 100 || model.radius != radius) {
                PENDING.add(te);                       // compiled in the client tick: never inside a (ship) render pass
                if (model == null) return;
            }
            float size = te.cfg().get("size");
            float scale = size / (radius * 2 + 1);
            float spin = te.cfg().on("spin") ? (now + pt) * 0.8f : 0;
            int tint = new int[]{0x55E8FF, 0x6BFF8A, 0xFFC04A, 0xFFFFFF}[te.cfg().get("tint")];
            GlStateManager.pushMatrix();
            GlStateManager.translate(x + 0.5, y + 0.4 + te.cfg().get("height") * 0.5 + size / 2, z + 0.5);
            GlStateManager.rotate(spin, 0, 1, 0);
            GlStateManager.scale(scale, scale, scale);
            this.setLightmapDisabled(true);               // shipyard blocks have no light of their own: full bright
            model.draw(tint, 1f);
            model.draw(tint, 0.6f);                      // twice: a hologram should glow, not whisper
            this.setLightmapDisabled(false);
            if (te.cfg().on("labels")) {
                int i = 1;
                for (Map.Entry<BlockPos, List<Base.Line>> e : te.lines.entrySet()) {
                    BlockPos d = e.getKey();
                    model.marker(d, i++);
                }
            }
            GlStateManager.popMatrix();
            // the projector's beam cone + status tags (face the viewer)
            if (te.cfg().on("labels")) {
                int i = 1;
                for (Map.Entry<BlockPos, List<Base.Line>> e : te.lines.entrySet()) {
                    BlockPos d = e.getKey();
                    double a = Math.toRadians(-spin);
                    double lx = (d.getX() * Math.cos(a) - d.getZ() * Math.sin(a)) * scale, lz = (d.getX() * Math.sin(a) + d.getZ() * Math.cos(a)) * scale;
                    tag(x + 0.5 + lx, y + 0.4 + te.cfg().get("height") * 0.5 + size / 2 + d.getY() * scale + 0.35, z + 0.5 + lz, i++, e.getValue(), tint);
                }
            }
            beam(x, y, z, tint, te.cfg().get("height") * 0.5 + size / 2);
        }

        void tag(double x, double y, double z, int index, List<Base.Line> lines, int tint) {
            FontRenderer fr = this.getFontRenderer();
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, z);
            GlStateManager.rotate(-this.rendererDispatcher.entityYaw, 0, 1, 0);
            GlStateManager.rotate(this.rendererDispatcher.entityPitch, 1, 0, 0);
            GlStateManager.scale(-0.012F, -0.012F, 0.012F);
            GlStateManager.disableLighting();
            GlStateManager.depthMask(false);
            int shown = Math.min(3, lines.size());
            int w = 60;
            for (int k = 0; k < shown; k++) w = Math.max(w, fr.getStringWidth(GClient.label(lines.get(k).label) + ": " + lines.get(k).value));
            int h = 11 + shown * 10;
            net.minecraft.client.gui.Gui.drawRect(-w / 2 - 3, -2, w / 2 + 3, h, 0x90102030);
            fr.drawString("#" + index, -w / 2, 0, 0xFF000000 | tint);
            for (int k = 0; k < shown; k++) {
                Base.Line l = lines.get(k);
                fr.drawString(GClient.label(l.label) + ": " + l.value, -w / 2, 10 + k * 10, 0xFFE0F0FF);
                if (l.bar >= 0) net.minecraft.client.gui.Gui.drawRect(-w / 2, 18 + k * 10, -w / 2 + (int) (w * Math.min(1, l.bar)), 19 + k * 10, 0xFF000000 | tint);
            }
            GlStateManager.depthMask(true);
            GlStateManager.enableLighting();
            GlStateManager.color(1, 1, 1, 1);
            GlStateManager.popMatrix();
        }

        static void beam(double x, double y, double z, int tint, double h) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, z);
            GlStateManager.disableLighting();
            GlStateManager.disableTexture2D();
            GlStateManager.disableCull();
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            GlStateManager.depthMask(false);
            float r = (tint >> 16 & 255) / 255f, g = (tint >> 8 & 255) / 255f, b = (tint & 255) / 255f;
            BufferBuilder buf = Tessellator.getInstance().getBuffer();
            buf.begin(GL11.GL_TRIANGLES, DefaultVertexFormats.POSITION_COLOR);
            int seg = 12;
            for (int i = 0; i < seg; i++) {
                double a0 = i * Math.PI * 2 / seg, a1 = (i + 1) * Math.PI * 2 / seg;
                buf.pos(0.5, 0.4, 0.5).color(r, g, b, 0.35f).endVertex();
                buf.pos(0.5 + Math.cos(a0) * 1.2, 0.4 + h + 0.5, 0.5 + Math.sin(a0) * 1.2).color(r, g, b, 0f).endVertex();
                buf.pos(0.5 + Math.cos(a1) * 1.2, 0.4 + h + 0.5, 0.5 + Math.sin(a1) * 1.2).color(r, g, b, 0f).endVertex();
            }
            Tessellator.getInstance().draw();
            GlStateManager.depthMask(true);
            GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            GlStateManager.disableBlend();
            GlStateManager.enableCull();
            GlStateManager.enableTexture2D();
            GlStateManager.enableLighting();
            GlStateManager.popMatrix();
        }

        @Override
        public boolean isGlobalRenderer(Control.HologramTE te) { return true; }
    }

    // ================================================================== ACC display (joins into one big screen)
    static final class DisplayR extends TileEntitySpecialRenderer<Control.DisplayTE> {
        /** the ACC screen look: slate page, title strip, content, a tab strip along the bottom (active tab teal) */
        @Override
        public void render(Control.DisplayTE te, double x, double y, double z, float pt, int ds, float alpha) {
            IBlockState s = te.getWorld().getBlockState(te.getPos());
            if (!s.getPropertyKeys().contains(Base.HFACING)) return;
            EnumFacing f = s.getValue(Base.HFACING);
            EnumFacing right = f.rotateYCCW();      // "right" as you look at the screen
            if (same(te, te.getPos().offset(right.getOpposite()), f) || same(te, te.getPos().down(), f)) return;   // not the bottom-left one
            int w = 1, h = 1;
            while (w < 8 && same(te, te.getPos().offset(right, w), f)) w++;
            while (h < 8 && same(te, te.getPos().up(h), f)) h++;
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, z);
            faceH(f);
            GlStateManager.translate(1, h, (16 - GBlocks.DISPLAY_DEPTH.getOrDefault(s.getBlock(), 3) - 0.1) / 16);
            GlStateManager.scale(-1 / 128F, -1 / 128F, 1 / 128F);
            fullBright();
            GlStateManager.disableLighting();
            GlStateManager.disableCull();
            FontRenderer fr = this.getFontRenderer();
            int pw = w * 128, ph = h * 128;
            int accent = new int[]{Look.GREEN, Look.ORANGE, Look.CYAN, 0xFFF0F0F0}[te.cfg().get("color")];
            int page = te.cfg().get("page");
            net.minecraft.client.gui.Gui.drawRect(4, 4, pw - 4, ph - 4, 0xFF1C2024);
            net.minecraft.client.gui.Gui.drawRect(4, 4, pw - 4, 16, 0xFF15191C);
            String title = te.getBlockType().getLocalizedName();
            fr.drawString(fr.trimStringToWidth(title, pw - 16), pw / 2 - Math.min(pw - 16, fr.getStringWidth(title)) / 2, 6, Look.DIM);
            GlStateManager.translate(0, 0, -0.1);
            int tabH = 13, ty = ph - 4 - tabH;
            String[] tabs = {"Flight", "Graph", "External", "Plotter", "Camera"};
            int tw = (pw - 8) / tabs.length;
            for (int i = 0; i < tabs.length; i++) {
                int x0 = 4 + i * tw;
                net.minecraft.client.gui.Gui.drawRect(x0, ty, x0 + tw, ty + tabH, i == page ? 0xFF3E8C96 : 0xFF0C0F11);
                String t = fr.trimStringToWidth(tabs[i], tw - 4);
                fr.drawString(t, x0 + tw / 2 - fr.getStringWidth(t) / 2, ty + 3, i == page ? 0xFFFFFFFF : 0xFFB0B8BE);
            }
            int cy0 = 20, cy1 = ty - 3;
            if (page == 4) {
                net.minecraft.client.gui.Gui.drawRect(8, cy0, pw - 8, cy1, 0xFF0A0C0E);
                GlStateManager.translate(0, 0, -0.1);
                ParityClient.cameraPicture(te, 10, cy0 + 2, pw - 10, cy1 - 12);
                if (!te.lines.isEmpty()) fr.drawString(fr.trimStringToWidth(te.lines.get(0).value, pw - 24), 12, cy1 - 10, accent);
            } else if (page == 3) {
                // plotter: grid + line of the sampled value
                net.minecraft.client.gui.Gui.drawRect(8, cy0, pw - 8, cy1, 0xFF101316);
                for (int gx = 8; gx < pw - 8; gx += 16) net.minecraft.client.gui.Gui.drawRect(gx, cy0, gx + 1, cy1, 0xFF20262A);
                for (int gy = cy0; gy < cy1; gy += 16) net.minecraft.client.gui.Gui.drawRect(8, gy, pw - 8, gy + 1, 0xFF20262A);
                Float[] v = te.plot.toArray(new Float[0]);
                if (v.length > 1) {
                    float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
                    for (Float q : v) { lo = Math.min(lo, q); hi = Math.max(hi, q); }
                    if (hi - lo < 1e-3f) { hi += 0.5f; lo -= 0.5f; }
                    GlStateManager.translate(0, 0, -0.1);
                    for (int i = 1; i < v.length; i++) {
                        double x0 = 10 + (pw - 20) * (i - 1) / 59.0, x1 = 10 + (pw - 20) * i / 59.0;
                        double y0 = cy1 - 4 - (cy1 - cy0 - 18) * (v[i - 1] - lo) / (hi - lo), y1 = cy1 - 4 - (cy1 - cy0 - 18) * (v[i] - lo) / (hi - lo);
                        Look.wire(x0, y0, x1, y1, accent, 2f);
                    }
                    fr.drawString(String.format("%.1f", hi), 10, cy0 + 2, Look.DIM);
                    fr.drawString(String.format("%.1f", lo), 10, cy1 - 10, Look.DIM);
                }
                if (!te.lines.isEmpty()) {
                    Base.Line l = te.lines.get(0);
                    String t = fr.trimStringToWidth(l.value, pw - 24);
                    fr.drawString(t, pw - 12 - fr.getStringWidth(t), cy0 + 2, accent);
                }
            } else {
                float textScale = Math.min(1.5f, Math.max(0.75f, h * 0.85f));
                GlStateManager.pushMatrix();
                GlStateManager.translate(10, cy0 + 2, 0);
                GlStateManager.scale(textScale, textScale, 1);
                int lineH = 11, maxW = (int) ((pw - 20) / textScale);
                int max = (int) ((cy1 - cy0 - 4) / (lineH * textScale));
                for (int i = 0; i < Math.min(max, te.lines.size()); i++) {
                    Base.Line l = te.lines.get(i);
                    String label = GClient.label(l.label);
                    int ly = i * lineH;
                    fr.drawString(fr.trimStringToWidth(label, maxW / 2), 0, ly, Look.DIM);
                    String v = fr.trimStringToWidth(l.value, maxW - Math.min(maxW / 2, fr.getStringWidth(label)) - 6);
                    fr.drawString(v, maxW - fr.getStringWidth(v), ly, accent);
                    if (l.bar >= 0) {
                        net.minecraft.client.gui.Gui.drawRect(0, ly + 9, maxW, ly + 10, 0xFF2C373E);
                        net.minecraft.client.gui.Gui.drawRect(0, ly + 9, (int) (maxW * Math.min(1, l.bar)), ly + 10, accent);
                    }
                }
                GlStateManager.popMatrix();
            }
            GlStateManager.enableCull();
            GlStateManager.enableLighting();
            GlStateManager.color(1, 1, 1, 1);
            GlStateManager.popMatrix();
        }

        static boolean same(Control.DisplayTE te, BlockPos p, EnumFacing f) {
            IBlockState s = te.getWorld().getBlockState(p);
            return s.getBlock() == te.getBlockType() && s.getValue(Base.HFACING) == f;
        }

        @Override
        public boolean isGlobalRenderer(Control.DisplayTE te) { return true; }
    }

    // ================================================================== entities
    static final class NoRender<T extends Entity> extends Render<T> {
        NoRender(RenderManager m) { super(m); }

        @Override
        public void doRender(T e, double x, double y, double z, float yaw, float pt) { }

        @Nullable
        @Override
        protected ResourceLocation getEntityTexture(T e) { return null; }
    }

    /** gantry / scissor loads: the contraption is drawn by Create Legacy+; we add what the claws carry */
    static final class LoadRender extends Render<Actuators.SlideLoad> {
        LoadRender(RenderManager m) { super(m); }

        @Override
        public void doRender(Actuators.SlideLoad e, double x, double y, double z, float yaw, float pt) {
            if (e.contraption != null) for (Map.Entry<BlockPos, IBlockState> b : e.contraption.blocks.entrySet()) {
                if (b.getValue().getBlock() != GBlocks.CLAW) continue;           // the jaws of claws riding along
                GlStateManager.pushMatrix();
                GlStateManager.translate(x - 0.5 + b.getKey().getX(), y - 0.5 + b.getKey().getY(), z - 0.5 + b.getKey().getZ());
                ClawR.drawJaws(e.grabbed.containsKey(b.getKey()) ? 1 : 0);
                GlStateManager.popMatrix();
            }
            if (e.grabbed.isEmpty()) return;
            for (Map.Entry<BlockPos, IBlockState> g : e.grabbed.entrySet()) {
                GlStateManager.pushMatrix();
                GlStateManager.translate(x - 0.5 + g.getKey().getX(), y - 0.5 + g.getKey().getY() - 1, z - 0.5 + g.getKey().getZ());
                int l = e.world.getCombinedLight(new BlockPos(e.posX, e.posY - 1, e.posZ), 0);
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, l & 0xFFFF, l >> 16);
                GlStateManager.translate(0.05, 0.05, 0.05);
                GlStateManager.scale(0.9, 0.9, 0.9);
                drawBlock(g.getValue());
                GlStateManager.popMatrix();
            }
        }

        @Nullable
        @Override
        protected ResourceLocation getEntityTexture(Actuators.SlideLoad e) { return null; }

        @Override
        public boolean shouldRender(Actuators.SlideLoad e, net.minecraft.client.renderer.culling.ICamera cam, double x, double y, double z) { return true; }
    }

    /** trolley on the rope + the hanger bar the rider holds */
    static final class ZiplineRender extends Render<GItems.Zipline> {
        ZiplineRender(RenderManager m) { super(m); }

        @Override
        public void doRender(GItems.Zipline e, double x, double y, double z, float yaw, float pt) {
            Vec3d d = e.b.subtract(e.a);
            float rot = (float) Math.toDegrees(Math.atan2(d.x, d.z));
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y + 0.3, z);
            GlStateManager.rotate(rot, 0, 1, 0);
            int l = e.world.getCombinedLight(new BlockPos(e.posX, e.posY, e.posZ), 0);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, l & 0xFFFF, l >> 16);
            GlStateManager.disableLighting();
            BufferBuilder b = begin();
            TextureAtlasSprite tr = sprite("trolley"), rope = sprite("rope"), stick = sprite("stick");
            box(b, -3, -2, -5, 3, 3, 5, tr, 1, 1, 1, 1);          // trolley body around the rope
            box(b, -0.6, -24, -0.6, 0.6, -2, 0.6, rope, 1, 1, 1, 1);
            box(b, -6, -25.2, -0.8, 6, -23.8, 0.8, stick, 1, 1, 1, 1);   // handle bar
            end();
            GlStateManager.enableLighting();
            GlStateManager.popMatrix();
        }

        @Nullable
        @Override
        protected ResourceLocation getEntityTexture(GItems.Zipline e) { return null; }
    }

    /** hook + line back to the nearest player (the thrower) */
    static final class HookRender extends Render<GItems.Hook> {
        HookRender(RenderManager m) { super(m); }

        @Override
        public void doRender(GItems.Hook e, double x, double y, double z, float yaw, float pt) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, z);
            GlStateManager.disableLighting();
            BufferBuilder b = begin();
            box(b, -1.5, -1.5, -1.5, 1.5, 1.5, 1.5, sprite("jaw"), 1, 1, 1, 1);
            end();
            EntityPlayer p = e.world.getClosestPlayerToEntity(e, 64);
            if (p != null) {
                double px = p.prevPosX + (p.posX - p.prevPosX) * pt - (e.prevPosX + (e.posX - e.prevPosX) * pt);
                double py = p.prevPosY + (p.posY - p.prevPosY) * pt + p.getEyeHeight() - 0.4 - (e.prevPosY + (e.posY - e.prevPosY) * pt);
                double pz = p.prevPosZ + (p.posZ - p.prevPosZ) * pt - (e.prevPosZ + (e.posZ - e.prevPosZ) * pt);
                GlStateManager.disableTexture2D();
                GlStateManager.glLineWidth(2);
                BufferBuilder l = Tessellator.getInstance().getBuffer();
                l.begin(GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR);
                l.pos(0, 0, 0).color(0.35f, 0.25f, 0.15f, 1f).endVertex();
                l.pos(px, py, pz).color(0.35f, 0.25f, 0.15f, 1f).endVertex();
                Tessellator.getInstance().draw();
                GlStateManager.enableTexture2D();
            }
            GlStateManager.enableLighting();
            GlStateManager.popMatrix();
        }

        @Nullable
        @Override
        protected ResourceLocation getEntityTexture(GItems.Hook e) { return null; }
    }
}
