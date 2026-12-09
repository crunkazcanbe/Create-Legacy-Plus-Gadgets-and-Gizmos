package com.pride.gizmos.client;

import com.pride.gizmos.Base;
import com.pride.gizmos.Cfg;
import com.pride.gizmos.Ghost;
import com.pride.gizmos.Gizmos;
import com.pride.gizmos.Net;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.resources.I18n;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.common.util.Constants;
import org.lwjgl.input.Keyboard;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Block screens in the G&G / Create block-panel style (drawn by us, see {@link Look}): settings of every gizmo
 * (label column, "<  value  >" for choices, "-  value  +" for numbers, brass On / Off, text well + Set), frequency
 * slots, and the Shipping Schedule editor.
 */
public final class Screens {
    private Screens() { }

    // ================================================================== settings
    public static class CfgScreen extends GuiScreen {
        final BlockPos pos;
        final List<GuiTextField> fields = new ArrayList<>();
        final List<Cfg.Opt> fieldOpts = new ArrayList<>();
        int left, top, w = 236, labelW = 86;
        static final int ROW = 17;

        /** the scissor piston's "length" is its extension, not a plume */
        String labelKey(Cfg.Opt o) {
            boolean scissor = this.mc.world.getTileEntity(this.pos) instanceof com.pride.gizmos.Actuators.ScissorTE;
            return "gizmos.cfg." + (scissor && o.key.equals("length") ? "extension" : o.key);
        }

        public CfgScreen(BlockPos pos) { this.pos = pos; }

        Cfg cfg() {
            TileEntity te = this.mc.world.getTileEntity(this.pos);
            return te instanceof Cfg.Holder ? ((Cfg.Holder) te).cfg() : null;
        }

        int height(Cfg c, List<Base.Line> lines) { return 12 + c.schema.length * ROW + 10 + Math.min(8, lines.size()) * 10 + 8; }

        @Override
        public void initGui() {
            Cfg c = this.cfg();
            if (c == null) { this.mc.displayGuiScreen(null); return; }
            this.fields.clear();
            this.fieldOpts.clear();
            this.labelW = 60;   // label column as wide as the longest label (no cut-off "Refuel docked s")
            for (Cfg.Opt o : c.schema) this.labelW = Math.max(this.labelW, this.fontRenderer.getStringWidth(GClient.label(this.labelKey(o))));
            this.w = Math.min(Math.max(236, this.labelW + 10 + 140), this.width - 16);
            this.left = (this.width - this.w) / 2;
            int h = this.height(c, Base.readout(this.mc.world.getTileEntity(this.pos)));
            this.top = Math.max(16, (this.height - h) / 2);
            int y = this.top + 10;
            for (Cfg.Opt o : c.schema) {
                if (o.kind == Cfg.Kind.TEXT) {
                    GuiTextField f = new GuiTextField(this.fields.size(), this.fontRenderer, this.colX() + 4, y + 3, this.w - (this.colX() - this.left) - 44, 10);
                    f.setEnableBackgroundDrawing(false);
                    f.setMaxStringLength(64);
                    f.setText(c.text(o.key));
                    f.setTextColor(Look.WELL_TEXT);
                    this.fields.add(f);
                    this.fieldOpts.add(o);
                }
                y += ROW;
            }
        }

        int colX() { return this.left + Math.max(Math.min(96, this.w / 2 - 20), Math.min(this.labelW + 12, this.w - 120)); }

        @Override
        public void drawScreen(int mx, int my, float pt) {
            this.drawDefaultBackground();
            Cfg c = this.cfg();
            if (c == null) return;
            TileEntity te = this.mc.world.getTileEntity(this.pos);
            List<Base.Line> lines = Base.readout(te);
            int h = this.height(c, lines);
            Look.blockPanel(this.fontRenderer, this.left, this.top, this.left + this.w, this.top + h, te.getBlockType().getLocalizedName());
            int y = this.top + 10, x1 = this.left + this.w - 6, cx = this.colX();
            for (Cfg.Opt o : c.schema) {
                this.fontRenderer.drawString(this.fontRenderer.trimStringToWidth(GClient.label(this.labelKey(o)), cx - this.left - 8), this.left + 6, y + 4, Look.LABEL);
                switch (o.kind) {
                    case INT:
                        Look.brass(this.fontRenderer, cx, y, cx + 14, y + 14, "-", this.in(mx, my, cx, y, cx + 14, y + 14));
                        Look.well(this.fontRenderer, cx + 17, y, x1 - 17, y + 14, c.shown(o) + (o.key.contains("limit") || o.key.contains("lane") || o.key.equals("lift") || this.labelKey(o).endsWith(".length") ? "%" : ""));
                        Look.brass(this.fontRenderer, x1 - 14, y, x1, y + 14, "+", this.in(mx, my, x1 - 14, y, x1, y + 14));
                        break;
                    case ENUM:
                        Look.brass(this.fontRenderer, cx, y, cx + 14, y + 14, "<", this.in(mx, my, cx, y, cx + 14, y + 14));
                        Look.well(this.fontRenderer, cx + 17, y, x1 - 17, y + 14, GClient.label(c.shown(o)));
                        Look.brass(this.fontRenderer, x1 - 14, y, x1, y + 14, ">", this.in(mx, my, x1 - 14, y, x1, y + 14));
                        break;
                    case BOOL:
                        Look.brass(this.fontRenderer, cx, y, x1, y + 14, GClient.label(c.shown(o)), this.in(mx, my, cx, y, x1, y + 14));
                        break;
                    default:
                        Gui.drawRect(cx, y, x1 - 34, y + 14, Look.WELL);
                        Look.brass(this.fontRenderer, x1 - 31, y, x1, y + 14, I18n.format("gizmos.gui.set"), this.in(mx, my, x1 - 31, y, x1, y + 14));
                }
                y += ROW;
            }
            for (GuiTextField f : this.fields) f.drawTextBox();
            Look.rule(this.left + 2, this.left + this.w - 2, y + 2);
            y += 8;
            for (int i = 0; i < Math.min(8, lines.size()); i++) {
                Base.Line l = lines.get(i);
                String s = this.fontRenderer.trimStringToWidth(GClient.label(l.label) + ": " + l.value, this.w - 14);
                this.fontRenderer.drawString(s, this.left + 6, y, Look.LABEL);
                if (l.bar >= 0) {
                    Gui.drawRect(this.left + 6, y + 8, this.left + this.w - 8, y + 9, 0x50000000);
                    Gui.drawRect(this.left + 6, y + 8, this.left + 6 + (int) ((this.w - 14) * Math.min(1, l.bar)), y + 9, Look.BRASS_LIGHT);
                }
                y += 10;
            }
            super.drawScreen(mx, my, pt);
        }

        boolean in(int mx, int my, int x0, int y0, int x1, int y1) { return mx >= x0 && mx < x1 && my >= y0 && my < y1; }

        void send(Cfg c, Cfg.Opt o, String v) {
            c.set(o.key, v);                                // shows at once; the server confirms
            Gizmos.NET.sendToServer(new Net.CfgSet(this.pos, o.key, v));
            this.mc.getSoundHandler().playSound(net.minecraft.client.audio.PositionedSoundRecord.getMasterRecord(net.minecraft.init.SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }

        @Override
        protected void mouseClicked(int mx, int my, int b) throws IOException {
            super.mouseClicked(mx, my, b);
            for (GuiTextField f : this.fields) f.mouseClicked(mx, my, b);
            Cfg c = this.cfg();
            if (c == null) return;
            int y = this.top + 10, x1 = this.left + this.w - 6, cx = this.colX();
            int step = isShiftKeyDown() ? 10 : 1;
            for (Cfg.Opt o : c.schema) {
                if (my >= y && my < y + 14) {
                    switch (o.kind) {
                        case INT:
                            if (this.in(mx, my, cx, y, cx + 14, y + 14)) this.send(c, o, Integer.toString(c.get(o.key) - step));
                            else if (this.in(mx, my, x1 - 14, y, x1, y + 14)) this.send(c, o, Integer.toString(c.get(o.key) + step));
                            break;
                        case ENUM: {
                            int n = o.max + 1;
                            if (this.in(mx, my, cx, y, cx + 14, y + 14)) this.send(c, o, Integer.toString((c.get(o.key) + n - 1) % n));
                            else if (this.in(mx, my, x1 - 14, y, x1, y + 14) || this.in(mx, my, cx + 17, y, x1 - 17, y + 14)) this.send(c, o, Integer.toString((c.get(o.key) + 1) % n));
                            break;
                        }
                        case BOOL:
                            if (this.in(mx, my, cx, y, x1, y + 14)) this.send(c, o, c.on(o.key) ? "0" : "1");
                            break;
                        default:
                            if (this.in(mx, my, x1 - 31, y, x1, y + 14)) this.send(c, o, this.fields.get(this.fieldOpts.indexOf(o)).getText());
                    }
                }
                y += ROW;
            }
        }

        @Override
        protected void keyTyped(char ch, int key) throws IOException {
            Cfg c = this.cfg();
            for (int i = 0; i < this.fields.size(); i++) {
                GuiTextField f = this.fields.get(i);
                if (!f.isFocused()) continue;
                if (key == Keyboard.KEY_RETURN && c != null) { this.send(c, this.fieldOpts.get(i), f.getText()); f.setFocused(false); }
                else if (key == Keyboard.KEY_ESCAPE) f.setFocused(false);
                else f.textboxKeyTyped(ch, key);
                return;
            }
            super.keyTyped(ch, key);
        }

        @Override
        public void updateScreen() { for (GuiTextField f : this.fields) f.updateCursorCounter(); }

        @Override
        public boolean doesGuiPauseGame() { return false; }
    }

    // ================================================================== frequency slots (controller DAC)
    public static class GhostScreen extends GuiContainer {
        final Ghost.Menu menu;

        public GhostScreen(Container c) {
            super(c);
            this.menu = (Ghost.Menu) c;
            this.xSize = 176;
            this.ySize = 26 + this.menu.rows * 20 + 82;
        }

        @Override
        protected void drawGuiContainerBackgroundLayer(float pt, int mx, int my) {
            int top = this.guiTop + 6, rowsEnd = this.guiTop + 18 + this.menu.rows * 20 + 2;
            Look.blockPanel(this.fontRenderer, this.guiLeft, top, this.guiLeft + this.xSize, rowsEnd, I18n.format("gizmos.gui.frequencies"));
            // player inventory: Create's grey tray, redrawn
            int iy = this.guiTop + 22 + this.menu.rows * 20;
            Gui.drawRect(this.guiLeft, iy, this.guiLeft + this.xSize, this.guiTop + this.ySize, 0xFF6C7477);
            Gui.drawRect(this.guiLeft + 1, iy + 1, this.guiLeft + this.xSize - 1, this.guiTop + this.ySize - 1, 0xFFC6CCCE);
            for (Slot s : this.inventorySlots.inventorySlots) {
                boolean ghost = s.slotNumber < this.menu.rows * 2;
                Gui.drawRect(this.guiLeft + s.xPos - 1, this.guiTop + s.yPos - 1, this.guiLeft + s.xPos + 17, this.guiTop + s.yPos + 17, ghost ? Look.BRASS_DARK : 0xFF8B8B8B);
                Gui.drawRect(this.guiLeft + s.xPos, this.guiTop + s.yPos, this.guiLeft + s.xPos + 16, this.guiTop + s.yPos + 16, ghost ? Look.WELL : 0xFF8B8B8B);
            }
        }

        @Override
        protected void drawGuiContainerForegroundLayer(int mx, int my) {
            for (int r = 0; r < this.menu.rows; r++)
                this.fontRenderer.drawString(GClient.label("gizmos.key." + this.menu.holder.ghostLabel(r)), 10, 22 + r * 20, Look.LABEL);
            this.fontRenderer.drawString(I18n.format("container.inventory"), 8, 16 + this.menu.rows * 20 + 6 + 4, 0xFF404040);
        }

        @Override
        public void drawScreen(int mx, int my, float pt) {
            this.drawDefaultBackground();
            super.drawScreen(mx, my, pt);
            this.renderHoveredToolTip(mx, my);
        }
    }

    // ================================================================== Shipping Schedule editor
    public static class ScheduleScreen extends GuiScreen {
        final EnumHand hand;
        final GuiTextField[] docks = new GuiTextField[8], waits = new GuiTextField[8];
        int left, top;

        public ScheduleScreen(EnumHand hand) { this.hand = hand; }

        @Override
        public void initGui() {
            this.left = (this.width - 220) / 2;
            this.top = Math.max(14, (this.height - 226) / 2);
            ItemStack st = this.mc.player.getHeldItem(this.hand);
            NBTTagList l = st.hasTagCompound() ? st.getTagCompound().getTagList("Stops", Constants.NBT.TAG_COMPOUND) : new NBTTagList();
            for (int i = 0; i < 8; i++) {
                this.docks[i] = new GuiTextField(i, this.fontRenderer, this.left + 30, this.top + 24 + i * 22, 112, 10);
                this.waits[i] = new GuiTextField(100 + i, this.fontRenderer, this.left + 158, this.top + 24 + i * 22, 36, 10);
                for (GuiTextField f : new GuiTextField[]{this.docks[i], this.waits[i]}) { f.setEnableBackgroundDrawing(false); f.setTextColor(Look.WELL_TEXT); }
                if (i < l.tagCount()) {
                    this.docks[i].setText(l.getCompoundTagAt(i).getString("Dock"));
                    this.waits[i].setText(Integer.toString(l.getCompoundTagAt(i).getInteger("Wait")));
                }
            }
        }

        void save() {
            NBTTagList l = new NBTTagList();
            for (int i = 0; i < 8; i++) {
                String d = this.docks[i].getText().trim();
                if (d.isEmpty()) continue;
                NBTTagCompound c = new NBTTagCompound();
                c.setString("Dock", d);
                int w;
                try { w = Integer.parseInt(this.waits[i].getText().trim()); } catch (NumberFormatException e) { w = 5; }
                c.setInteger("Wait", Math.max(0, Math.min(3600, w)));
                l.appendTag(c);
            }
            NBTTagCompound t = new NBTTagCompound();
            t.setTag("Stops", l);
            this.mc.player.getHeldItem(this.hand).setTagCompound(t);
            Gizmos.NET.sendToServer(new Net.ItemTag(this.hand, t));
            this.mc.displayGuiScreen(null);
        }

        @Override
        public void drawScreen(int mx, int my, float pt) {
            this.drawDefaultBackground();
            Look.blockPanel(this.fontRenderer, this.left, this.top, this.left + 220, this.top + 222, I18n.format("item.createlegacygizmos.shipping_schedule.name"));
            this.fontRenderer.drawString(I18n.format("gizmos.gui.dock"), this.left + 30, this.top + 9, Look.LABEL);
            this.fontRenderer.drawString(I18n.format("gizmos.gui.wait"), this.left + 156, this.top + 9, Look.LABEL);
            for (int i = 0; i < 8; i++) {
                int y = this.top + 20 + i * 22;
                Look.brass(this.fontRenderer, this.left + 6, y, this.left + 24, y + 16, Integer.toString(i + 1), false);
                Gui.drawRect(this.left + 27, y, this.left + 146, y + 16, Look.WELL);
                Gui.drawRect(this.left + 155, y, this.left + 198, y + 16, Look.WELL);
                this.docks[i].drawTextBox();
                this.waits[i].drawTextBox();
            }
            Look.rule(this.left + 2, this.left + 218, this.top + 198);
            Look.brass(this.fontRenderer, this.left + 150, this.top + 203, this.left + 212, this.top + 218, I18n.format("gizmos.gui.save"), mx >= this.left + 150 && mx < this.left + 212 && my >= this.top + 203 && my < this.top + 218);
            super.drawScreen(mx, my, pt);
        }

        @Override
        protected void keyTyped(char ch, int key) throws IOException {
            for (int i = 0; i < 8; i++) { this.docks[i].textboxKeyTyped(ch, key); this.waits[i].textboxKeyTyped(ch, key); }
            if (key == Keyboard.KEY_ESCAPE) super.keyTyped(ch, key);
        }

        @Override
        protected void mouseClicked(int mx, int my, int b) throws IOException {
            super.mouseClicked(mx, my, b);
            for (int i = 0; i < 8; i++) { this.docks[i].mouseClicked(mx, my, b); this.waits[i].mouseClicked(mx, my, b); }
            if (mx >= this.left + 150 && mx < this.left + 212 && my >= this.top + 203 && my < this.top + 218) this.save();
        }

        @Override
        public boolean doesGuiPauseGame() { return false; }
    }
}
