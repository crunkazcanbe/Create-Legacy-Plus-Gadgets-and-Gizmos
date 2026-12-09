package com.pride.gizmos.client;

import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;

/**
 * A compiled model of the blocks around a point (on a ship: the ship's blocks, as they sit in its shipyard) for the
 * hologram and the node editor's ship view. Drawn centred on the origin, 1 unit = 1 block.
 */
public final class ShipModel {
    final int list, radius;
    final BlockPos centre;
    int blocks;

    private ShipModel(int list, int radius, BlockPos centre) { this.list = list; this.radius = radius; this.centre = centre; }

    public static ShipModel build(World w, BlockPos centre, int radius, BlockPos skip) {
        Minecraft mc = Minecraft.getMinecraft();
        int list = GLAllocation.generateDisplayLists(1);
        ShipModel m = new ShipModel(list, radius, centre);
        BufferBuilder b = Tessellator.getInstance().getBuffer();
        GlStateManager.glNewList(list, GL11.GL_COMPILE);
        mc.getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        b.begin(GL11.GL_QUADS, DefaultVertexFormats.BLOCK);
        b.setTranslation(-centre.getX() - 0.5, -centre.getY() - 0.5, -centre.getZ() - 0.5);
        for (BlockPos p : BlockPos.getAllInBoxMutable(centre.add(-radius, -radius, -radius), centre.add(radius, radius, radius))) {
            if (p.equals(skip)) continue;
            IBlockState s = w.getBlockState(p);
            if (s.getRenderType() != EnumBlockRenderType.MODEL) continue;
            try {
                if (mc.getBlockRendererDispatcher().renderBlock(s.getActualState(w, p), p, w, b)) m.blocks++;
            } catch (RuntimeException ignored) { }
        }
        b.setTranslation(0, 0, 0);
        Tessellator.getInstance().draw();
        GlStateManager.glEndList();
        return m;
    }

    /** translucent tinted copy (hologram) or plain (tint < 0) */
    public void draw(int tint, float alpha) {
        Minecraft.getMinecraft().getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        GlStateManager.disableLighting();
        if (tint >= 0) {
            // hologram look: the block colours, scaled by the tint (constant blend colour), added onto what is behind
            GlStateManager.enableBlend();
            org.lwjgl.opengl.GL14.glBlendColor((tint >> 16 & 255) / 255f * alpha, (tint >> 8 & 255) / 255f * alpha, (tint & 255) / 255f * alpha, 1f);
            GlStateManager.blendFunc(0x8001 /* GL_CONSTANT_COLOR */, GL11.GL_ONE);
            GlStateManager.depthMask(false);
        }
        GlStateManager.callList(this.list);
        if (tint >= 0) {
            GlStateManager.depthMask(true);
            GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            GlStateManager.disableBlend();
            GlStateManager.color(1, 1, 1, 1);
        }
        GlStateManager.enableLighting();
    }

    /** a glowing box around a block (relative to the centre) - linked component markers */
    public void marker(BlockPos rel, int index) {
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();
        GlStateManager.glLineWidth(2);
        float hue = (index * 0.17f) % 1f;
        int c = java.awt.Color.HSBtoRGB(hue, 0.6f, 1f);
        float r = (c >> 16 & 255) / 255f, g = (c >> 8 & 255) / 255f, bl = (c & 255) / 255f;
        net.minecraft.client.renderer.RenderGlobal.drawBoundingBox(rel.getX() - 0.52, rel.getY() - 0.52, rel.getZ() - 0.52, rel.getX() + 0.52, rel.getY() + 0.52, rel.getZ() + 0.52, r, g, bl, 1f);
        GlStateManager.enableDepth();
        GlStateManager.enableTexture2D();
        GlStateManager.enableLighting();
    }

    public void free() { GLAllocation.deleteDisplayLists(this.list); }
}
