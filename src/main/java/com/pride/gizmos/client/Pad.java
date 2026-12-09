package com.pride.gizmos.client;

import com.pride.gizmos.Actuators;
import com.pride.gizmos.Base;
import com.pride.gizmos.Extras;
import com.pride.gizmos.Gizmos;
import com.pride.gizmos.Net;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderLivingBase;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.entity.layers.LayerBipedArmor;
import net.minecraft.client.renderer.entity.layers.LayerHeldItem;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.Entity;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fluids.FluidStack;
import nl.melonstudios.create.tesr.TESRKineticBase;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** client side of the completion pass: tablet / remote screens, vault screen, tank + belt + battery renders, mannequin */
public final class Pad {
    private Pad() { }

    static final Minecraft MC = Minecraft.getMinecraft();

    // ================================================================== live read-outs from the server
    static final Map<Long, NBTTagCompound> CACHE = new HashMap<>();

    public static void got(NBTTagCompound t) { CACHE.put(t.getLong("Pos"), t); }

    static void ask(BlockPos p) { Gizmos.NET.sendToServer(new Net.Read(p)); }

    static List<Base.Line> lines(NBTTagCompound t) {
        List<Base.Line> out = new ArrayList<>();
        NBTTagList l = t.getTagList("Lines", 10);
        for (int i = 0; i < l.tagCount(); i++) out.add(Base.Line.read(l.getCompoundTagAt(i)));
        return out;
    }

    static float[] hud(NBTTagCompound t) {
        if (!t.hasKey("Hud")) return null;
        NBTTagList l = t.getTagList("Hud", 5);
        float[] v = new float[l.tagCount()];
        for (int i = 0; i < v.length; i++) v[i] = l.getFloatAt(i);
        return v;
    }

    // ================================================================== Smart Tablet / portable controller screen
    /** kind 0 = tablet (pages of bound machines), 1 = portable controller (Fly button), 2 = portable ACC (Editor button) */
    public static class PadScreen extends GuiScreen {
        final List<BlockPos> blocks;
        final int kind;
        int page, ticks;

        public PadScreen(List<BlockPos> blocks, int page, int kind) { this.blocks = blocks; this.page = page; this.kind = kind; }

        @Override
        public void initGui() { if (!this.blocks.isEmpty()) ask(this.blocks.get(this.page)); }

        @Override
        public void updateScreen() { if (++this.ticks % 10 == 0 && !this.blocks.isEmpty()) ask(this.blocks.get(this.page)); }

        @Override
        public boolean doesGuiPauseGame() { return false; }

        int x0() { return this.width / 2 - 130; }

        int y0() { return this.height / 2 - 82; }

        @Override
        public void drawScreen(int mx, int my, float pt) {
            this.drawDefaultBackground();
            FontRenderer fr = this.fontRenderer;
            int x0 = this.x0(), y0 = this.y0(), x1 = x0 + 260, y1 = y0 + 170;
            String title = I18n.format(this.kind == 0 ? "item.createlegacygizmos.smart_tablet.name" : this.kind == 1
                    ? "item.createlegacygizmos.portable_contraption_controller.name" : "item.createlegacygizmos.portable_advanced_contraption_controller.name");
            Look.blockPanel(fr, x0, y0, x1, y1, title);
            if (this.blocks.isEmpty()) { fr.drawString(I18n.format("gizmos.pad.empty"), x0 + 10, y0 + 20, Look.LABEL); super.drawScreen(mx, my, pt); return; }
            // page tabs
            for (int i = 0; i < this.blocks.size(); i++) {
                int bx = x0 + 8 + i * 22;
                boolean on = i == this.page;
                if (on) Gui.drawRect(bx - 1, y0 + 9, bx + 21, y0 + 25, Look.BRASS_LIGHT);
                Look.brass(fr, bx, y0 + 10, bx + 20, y0 + 24, Integer.toString(i + 1), hit(mx, my, bx, y0 + 10, bx + 20, y0 + 24));
            }
            NBTTagCompound t = CACHE.get(this.blocks.get(this.page).toLong());
            // screen glass: our dark device display
            int sx0 = x0 + 8, sy0 = y0 + 30, sx1 = x1 - 8, sy1 = y1 - 26;
            Gui.drawRect(sx0 - 1, sy0 - 1, sx1 + 1, sy1 + 1, 0xFF140C0A);
            Gui.drawRect(sx0, sy0, sx1, sy1, 0xFF0E1A1C);
            for (int y = sy0; y < sy1; y += 2) Gui.drawRect(sx0, y, sx1, y + 1, 0x0A5BC8D8);
            if (t == null) fr.drawString(I18n.format("gizmos.pad.waiting"), sx0 + 6, sy0 + 6, Look.DIM);
            else {
                String where = t.getString("Where") + (t.hasKey("Dist") ? "  (" + t.getInteger("Dist") + " m)" : "");
                int ww = fr.getStringWidth(where);
                fr.drawString(fr.trimStringToWidth(t.getString("Name"), sx1 - sx0 - 18 - ww), sx0 + 6, sy0 + 5, 0xFF5BC8D8);
                fr.drawString(where, sx1 - 6 - ww, sy0 + 5, Look.DIM);
                int y = sy0 + 18;
                float[] h = hud(t);
                if (h != null && h.length >= 8) {
                    String[] lab = {"ALT", "SPD", "V/S", "HDG", "PITCH", "ROLL"};
                    String[] val = {String.format("%.1f", h[0]), String.format("%.1f", h[1]), String.format("%+.1f", h[2]), String.format("%03.0f", h[3]),
                            String.format("%+.0f", h[4]), String.format("%+.0f", h[5])};
                    for (int i = 0; i < 6; i++) {
                        int bx = sx0 + 6 + i * 40;
                        fr.drawString(lab[i], bx, y, Look.DIM);
                        fr.drawString(val[i], bx, y + 9, Look.GREEN);
                    }
                    y += 22;
                    bar(fr, sx0 + 6, y, "THR", h[6] / 100F, Look.GREEN);
                    if (h[7] >= 0) bar(fr, sx0 + 124, y, "FUEL", h[7] / 100F, h[7] < 15 ? Look.ORANGE : Look.GREEN);
                    y += 13;
                }
                for (Base.Line l : lines(t)) {
                    if (y > sy1 - 10) break;
                    String s = GClient.label(l.label) + ": " + l.value;
                    fr.drawString(fr.trimStringToWidth(s, sx1 - sx0 - 70), sx0 + 6, y, Look.TEXT);
                    if (l.bar >= 0) {
                        Gui.drawRect(sx1 - 62, y + 2, sx1 - 6, y + 6, 0xFF22302F);
                        Gui.drawRect(sx1 - 62, y + 2, sx1 - 62 + (int) (56 * Math.min(1, l.bar)), y + 6, 0xFF5BC8D8);
                    }
                    y += 11;
                }
            }
            // device buttons
            if (this.kind == 1) Look.brass(fr, x1 - 72, y1 - 21, x1 - 8, y1 - 5, I18n.format(GClient.remote != null ? "gizmos.pad.stop" : "gizmos.pad.fly"), hit(mx, my, x1 - 72, y1 - 21, x1 - 8, y1 - 5));
            if (this.kind == 2) Look.brass(fr, x1 - 72, y1 - 21, x1 - 8, y1 - 5, I18n.format("gizmos.pad.editor"), hit(mx, my, x1 - 72, y1 - 21, x1 - 8, y1 - 5));
            fr.drawString(I18n.format("gizmos.pad.hint"), x0 + 8, y1 - 16, Look.LABEL);
            super.drawScreen(mx, my, pt);
        }

        static void bar(FontRenderer fr, int x, int y, String label, float f, int color) {
            fr.drawString(label, x, y, Look.DIM);
            Gui.drawRect(x + 30, y + 1, x + 110, y + 7, 0xFF22302F);
            Gui.drawRect(x + 30, y + 1, x + 30 + (int) (80 * Math.max(0, Math.min(1, f))), y + 7, color);
        }

        static boolean hit(int mx, int my, int x0, int y0, int x1, int y1) { return mx >= x0 && mx < x1 && my >= y0 && my < y1; }

        @Override
        protected void mouseClicked(int mx, int my, int button) throws java.io.IOException {
            int x0 = this.x0(), y0 = this.y0(), x1 = x0 + 260, y1 = y0 + 170;
            for (int i = 0; i < this.blocks.size(); i++) {
                int bx = x0 + 8 + i * 22;
                if (hit(mx, my, bx, y0 + 10, bx + 20, y0 + 24)) { this.page = i; ask(this.blocks.get(i)); return; }
            }
            if (hit(mx, my, x1 - 72, y1 - 21, x1 - 8, y1 - 5) && !this.blocks.isEmpty()) {
                if (this.kind == 1) { Gizmos.proxy.toggleRemote(this.blocks.get(0)); MC.displayGuiScreen(null); }
                if (this.kind == 2) Gizmos.proxy.openGraph(this.blocks.get(0));
                return;
            }
            super.mouseClicked(mx, my, button);
        }
    }

    /** the portable controller's own little screen while flying remotely (bottom right) */
    static void remotePanel(FontRenderer fr, ScaledResolution sr, BlockPos at, long tick) {
        if (tick % 10 == 0) ask(at);
        NBTTagCompound t = CACHE.get(at.toLong());
        int w = 132, h = 62, x = sr.getScaledWidth() - w - 6, y = sr.getScaledHeight() - h - 30;      // above the hotbar
        Gui.drawRect(x - 3, y - 3, x + w + 3, y + h + 3, Look.FRAME_DARK);
        Gui.drawRect(x - 2, y - 2, x + w + 2, y + h + 2, Look.BRASS_DARK);
        Gui.drawRect(x, y, x + w, y + h, 0xF00E1A1C);
        fr.drawString(I18n.format("gizmos.hud.remote_short"), x + 4, y + 3, 0xFF5BC8D8);
        float[] v = t == null ? null : hud(t);
        if (v == null || v.length < 8) { fr.drawString(I18n.format("gizmos.pad.waiting"), x + 4, y + 16, Look.DIM); GlStateManager.color(1, 1, 1, 1); return; }
        fr.drawString(String.format("ALT %.0f  SPD %.1f", v[0], v[1]), x + 4, y + 15, Look.GREEN);
        fr.drawString(String.format("HDG %03.0f  V/S %+.1f", v[3], v[2]), x + 4, y + 26, Look.GREEN);
        PadScreen.bar(fr, x + 4, y + 38, "THR", v[6] / 100F, Look.GREEN);
        if (v[7] >= 0) PadScreen.bar(fr, x + 4, y + 49, "FUEL", v[7] / 100F, v[7] < 15 ? Look.ORANGE : Look.GREEN);
        GlStateManager.color(1, 1, 1, 1);
    }

    // ================================================================== Smart Vault screen (vanilla chest art, 4 rows)
    public static class VaultScreen extends GuiContainer {
        static final ResourceLocation TEX = new ResourceLocation("textures/gui/container/generic_54.png");

        public VaultScreen(Extras.VaultMenu m) { super(m); this.ySize = 114 + 4 * 18; }

        @Override
        public void drawScreen(int mx, int my, float pt) { this.drawDefaultBackground(); super.drawScreen(mx, my, pt); this.renderHoveredToolTip(mx, my); }

        @Override
        protected void drawGuiContainerForegroundLayer(int mx, int my) {
            this.fontRenderer.drawString(I18n.format("tile.createlegacygizmos.smart_vault.name"), 8, 6, 0x404040);
            this.fontRenderer.drawString(MC.player.inventory.getDisplayName().getUnformattedText(), 8, this.ySize - 96 + 2, 0x404040);
        }

        @Override
        protected void drawGuiContainerBackgroundLayer(float pt, int mx, int my) {
            GlStateManager.color(1, 1, 1, 1);
            this.mc.getTextureManager().bindTexture(TEX);
            int x = (this.width - this.xSize) / 2, y = (this.height - this.ySize) / 2;
            this.drawTexturedModalRect(x, y, 0, 0, this.xSize, 4 * 18 + 17);
            this.drawTexturedModalRect(x, y + 4 * 18 + 17, 0, 126, this.xSize, 96);
        }
    }

    // ================================================================== Smart Tank: fluid level
    static final class TankR extends TileEntitySpecialRenderer<Extras.TankTE> {
        @Override
        public void render(Extras.TankTE te, double x, double y, double z, float pt, int ds, float alpha) {
            FluidStack fs = te.tank.getFluid();
            if (fs == null || fs.amount <= 0) return;
            TextureAtlasSprite sp = MC.getTextureMapBlocks().getAtlasSprite(fs.getFluid().getStill(fs).toString());
            int c = fs.getFluid().getColor(fs);
            float h = 0.0625F + 0.875F * fs.amount / te.tank.getCapacity();
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, y, z);
            GlStateManager.disableLighting();
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            this.bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
            Tessellator ts = Tessellator.getInstance();
            BufferBuilder b = ts.getBuffer();
            b.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
            box(b, sp, 2.2F / 16, 0.0625F, 2.2F / 16, 13.8F / 16, h, 13.8F / 16, c);
            ts.draw();
            GlStateManager.disableBlend();
            GlStateManager.enableLighting();
            GlStateManager.popMatrix();
        }

        static void box(BufferBuilder b, TextureAtlasSprite s, float x0, float y0, float z0, float x1, float y1, float z1, int c) {
            int r = c >> 16 & 255, g = c >> 8 & 255, bl = c & 255, a = Math.max(160, c >>> 24);
            float u0 = s.getMinU(), u1 = s.getMaxU(), v0 = s.getMinV(), v1 = s.getInterpolatedV(16 * (y1 - y0));
            float[][] q = {
                    {x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0},                // top
                    {x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0},                // north
                    {x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, z1},                // south
                    {x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0},                // west
                    {x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1}};               // east
            for (int i = 0; i < q.length; i++) {
                float[] p = q[i];
                float vb = i == 0 ? s.getMaxV() : v1;
                b.pos(p[0], p[1], p[2]).tex(u0, i == 0 ? v0 : vb).color(r, g, bl, a).endVertex();
                b.pos(p[3], p[4], p[5]).tex(u0, v0).color(r, g, bl, a).endVertex();
                b.pos(p[6], p[7], p[8]).tex(u1, v0).color(r, g, bl, a).endVertex();
                b.pos(p[9], p[10], p[11]).tex(u1, i == 0 ? v0 : vb).color(r, g, bl, a).endVertex();
            }
        }
    }

    // ================================================================== Smart Battery: charge bar on its face
    static final class BatteryR extends TileEntitySpecialRenderer<Extras.BatteryTE> {
        @Override
        public void render(Extras.BatteryTE te, double x, double y, double z, float pt, int ds, float alpha) {
            if (!te.getWorld().getBlockState(te.getPos()).getPropertyKeys().contains(Base.FACING)) return;
            EnumFacing f = te.getWorld().getBlockState(te.getPos()).getValue(Base.FACING);
            GlStateManager.pushMatrix();
            GlStateManager.translate(x + 0.5, y + 0.5, z + 0.5);
            // draw on the four side faces around the facing axis: a vertical glowing column, filled to the charge
            GlStateManager.disableTexture2D();
            GlStateManager.disableLighting();
            net.minecraft.client.renderer.OpenGlHelper.setLightmapTextureCoords(net.minecraft.client.renderer.OpenGlHelper.lightmapTexUnit, 240, 240);
            Tessellator ts = Tessellator.getInstance();
            BufferBuilder b = ts.getBuffer();
            b.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
            float lv = Math.max(0, Math.min(1, te.level));
            for (EnumFacing side : EnumFacing.HORIZONTALS) {
                if (side.getAxis() == f.getAxis()) continue;
                float h0 = -5 / 16F, h1 = h0 + 10 / 16F * lv;
                float o = 0.5F + 0.002F;
                int g = lv < 0.15F ? 0xE25A3A : 0x6BE08A;
                quad(b, side, o, -1.5F / 16, 1.5F / 16, -5 / 16F, 5 / 16F, 0x1A2420);
                if (lv > 0) quad(b, side, o + 0.001F, -1 / 16F, 1 / 16F, h0, h1, g);
            }
            ts.draw();
            GlStateManager.enableTexture2D();
            GlStateManager.enableLighting();
            GlStateManager.popMatrix();
        }

        static void quad(BufferBuilder b, EnumFacing side, float o, float a0, float a1, float y0, float y1, int c) {
            int r = c >> 16 & 255, g = c >> 8 & 255, bl = c & 255;
            float nx = side.getFrontOffsetX(), nz = side.getFrontOffsetZ();
            float tx = -nz, tz = nx;                                         // tangent along the face
            float[][] pts = {{a0, y0}, {a1, y0}, {a1, y1}, {a0, y1}};
            if (nx + nz < 0) pts = new float[][]{{a0, y1}, {a1, y1}, {a1, y0}, {a0, y0}};
            for (float[] p : pts) b.pos(nx * o + tx * p[0], p[1], nz * o + tz * p[0]).color(r, g, bl, 255).endVertex();
        }
    }

    // ================================================================== Belt Wheel: pulley + moving belt
    static final class BeltR extends TESRKineticBase<Extras.BeltWheelTE> {
        @Override
        protected void render(Extras.BeltWheelTE te, float pt, float alpha) {
            net.minecraft.block.state.IBlockState s = te.getWorld().getBlockState(te.getPos());
            if (!(s.getBlock() instanceof Extras.BeltWheel)) return;
            EnumFacing.Axis ax = s.getValue(Extras.BeltWheel.AXIS);
            this.spinShaft(te, pt, ax);
            float ang = this.calculateAngle(te, ax, pt, te.getSpeed());
            GlStateManager.pushMatrix();
            GlStateManager.disableTexture2D();
            GlStateManager.translate(0.5, 0.5, 0.5);
            if (ax == EnumFacing.Axis.X) GlStateManager.rotate(90, 0, 0, 1);
            else if (ax == EnumFacing.Axis.Z) GlStateManager.rotate(90, 1, 0, 0);
            // now the wheel axis is Y: draw the pulley turning about Y
            GlStateManager.pushMatrix();
            GlStateManager.rotate(ang, 0, 1, 0);
            Tessellator ts = Tessellator.getInstance();
            BufferBuilder b = ts.getBuffer();
            b.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
            pulley(b);
            ts.draw();
            GlStateManager.popMatrix();
            // belt: only the wheel with the lower position draws it (once per pair)
            BlockPos o = te.partner;
            if (o != null && te.getPos().toLong() < o.toLong()) {
                BlockPos d = o.subtract(te.getPos());
                float dx = d.getX(), dy = d.getY(), dz = d.getZ();
                // the same turn as above, into the wheel-is-Y frame
                if (ax == EnumFacing.Axis.X) { float t = dx; dx = dy; dy = -t; }
                else if (ax == EnumFacing.Axis.Z) { float t = dy; dy = dz; dz = -t; }
                float len = (float) Math.sqrt(dx * dx + dz * dz);
                float nx = -dz / len, nz = dx / len;                             // in-plane normal to the run
                float r = 6.5F / 16, phase = (float) (((ang / 360F) * 2 * Math.PI * r) % 0.25F + 0.25F) % 0.25F;
                b.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
                for (int side = -1; side <= 1; side += 2) {
                    float ox = nx * r * side, oz = nz * r * side;
                    int n = (int) (len / 0.25F) + 1;
                    for (int i = 0; i < n; i++) {
                        float t0 = Math.max(0, i * 0.25F - phase * side) / len, t1 = Math.min(len, i * 0.25F + 0.25F - phase * side) / len;
                        if (t1 <= t0) continue;
                        int c = i % 2 == 0 ? 0x2A2622 : 0x3C3530;
                        strip(b, ox + dx * t0, oz + dz * t0, ox + dx * t1, oz + dz * t1, c);
                    }
                }
                ts.draw();
            }
            GlStateManager.enableTexture2D();
            GlStateManager.popMatrix();
        }

        /** an 8-sided pulley disc (brass rim, wood spokes), centre plane, axis Y */
        static void pulley(BufferBuilder b) {
            float r = 6.5F / 16, ri = 5F / 16, h = 2.5F / 16;
            for (int i = 0; i < 8; i++) {
                double a0 = i * Math.PI / 4, a1 = (i + 1) * Math.PI / 4;
                float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
                int rim = i % 2 == 0 ? 0xC8913E : 0xB07D34;
                // outer rim band
                q(b, c0 * r, -h, s0 * r, c1 * r, -h, s1 * r, c1 * r, h, s1 * r, c0 * r, h, s0 * r, rim);
                // faces (top / bottom ring)
                q(b, c0 * ri, h, s0 * ri, c1 * ri, h, s1 * ri, c1 * r, h, s1 * r, c0 * r, h, s0 * r, 0xD9A24E);
                q(b, c0 * r, -h, s0 * r, c1 * r, -h, s1 * r, c1 * ri, -h, s1 * ri, c0 * ri, -h, s0 * ri, 0x8E6127);
                // wooden web inside the rim
                q(b, 0, h * 0.6F, 0, c1 * ri, h * 0.6F, s1 * ri, c0 * ri, h * 0.6F, s0 * ri, 0, h * 0.6F, 0, i % 2 == 0 ? 0x8C6238 : 0x6E4A2A);
                q(b, 0, -h * 0.6F, 0, c0 * ri, -h * 0.6F, s0 * ri, c1 * ri, -h * 0.6F, s1 * ri, 0, -h * 0.6F, 0, 0x5E3E22);
            }
        }

        static void strip(BufferBuilder b, float x0, float z0, float x1, float z1, int c) {
            float w = 2F / 16;
            q(b, x0, w, z0, x1, w, z1, x1, -w, z1, x0, -w, z0, c);
            q(b, x0, -w, z0, x1, -w, z1, x1, w, z1, x0, w, z0, c);
        }

        static void q(BufferBuilder b, float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz, int c) {
            int r = c >> 16 & 255, g = c >> 8 & 255, bl = c & 255;
            b.pos(ax, ay, az).color(r, g, bl, 255).endVertex();
            b.pos(bx, by, bz).color(r, g, bl, 255).endVertex();
            b.pos(cx, cy, cz).color(r, g, bl, 255).endVertex();
            b.pos(dx, dy, dz).color(r, g, bl, 255).endVertex();
        }
    }

    // ================================================================== Player Mannequin
    static final ResourceLocation MANNEQUIN_TEX = new ResourceLocation(Gizmos.MODID, "textures/entity/player_mannequin.png");

    /** a player model that stands still (no idle arm sway) */
    static final class StillModel extends ModelPlayer {
        StillModel() { super(0, false); }

        @Override
        public void setRotationAngles(float limb, float limbAmt, float age, float yaw, float pitch, float scale, Entity e) {
            super.setRotationAngles(0, 0, 0, 0, 0, scale, e);
        }
    }

    static final class MannequinRender extends RenderLivingBase<Extras.Mannequin> {
        MannequinRender(RenderManager rm) {
            super(rm, new StillModel(), 0.4F);
            this.addLayer(new LayerBipedArmor(this));
            this.addLayer(new LayerHeldItem(this));
        }

        @Override
        protected ResourceLocation getEntityTexture(Extras.Mannequin e) { return e.skin().isEmpty() ? MANNEQUIN_TEX : ParityClient.skin(e.skin(), MANNEQUIN_TEX); }

        @Override
        protected boolean canRenderName(Extras.Mannequin e) { return e.hasCustomName() && e.getAlwaysRenderNameTag(); }

        @Override
        protected void preRenderCallback(Extras.Mannequin e, float pt) { GlStateManager.scale(0.9375F, 0.9375F, 0.9375F); }
    }

    static void register() {
        net.minecraftforge.fml.client.registry.RenderingRegistry.registerEntityRenderingHandler(Extras.Mannequin.class, MannequinRender::new);
        net.minecraftforge.fml.client.registry.RenderingRegistry.registerEntityRenderingHandler(Actuators.GimbalLoad.class, Renders.NoRender::new);
    }

    static void bind() {
        net.minecraftforge.fml.client.registry.ClientRegistry.bindTileEntitySpecialRenderer(Extras.TankTE.class, new TankR());
        net.minecraftforge.fml.client.registry.ClientRegistry.bindTileEntitySpecialRenderer(Extras.BatteryTE.class, new BatteryR());
        net.minecraftforge.fml.client.registry.ClientRegistry.bindTileEntitySpecialRenderer(Extras.BeltWheelTE.class, new BeltR());
    }
}
