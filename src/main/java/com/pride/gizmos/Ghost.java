package com.pride.gizmos;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.ClickType;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.network.IGuiHandler;

/** frequency ("ghost") slots: click with an item = a copy of it is the frequency item; empty hand clears it */
public final class Ghost {
    private Ghost() { }

    public interface Holder {
        ItemStack[] ghosts();

        String ghostLabel(int row);

        void ghostsChanged();
    }

    public static class Menu extends Container {
        public final Holder holder;
        public final int rows;
        final BlockPos pos;
        final InventoryBasic inv;

        public Menu(InventoryPlayer player, Holder h, BlockPos pos) {
            this.holder = h;
            this.pos = pos;
            ItemStack[] g = h.ghosts();
            this.rows = g.length / 2;
            this.inv = new InventoryBasic("ghosts", false, g.length);
            for (int i = 0; i < g.length; i++) this.inv.setInventorySlotContents(i, g[i]);
            for (int r = 0; r < this.rows; r++) for (int c = 0; c < 2; c++) this.addSlotToContainer(new Slot(this.inv, r * 2 + c, 98 + c * 20, 18 + r * 20));
            int top = 26 + this.rows * 20;
            for (int y = 0; y < 3; y++) for (int x = 0; x < 9; x++) this.addSlotToContainer(new Slot(player, 9 + y * 9 + x, 8 + x * 18, top + y * 18));
            for (int x = 0; x < 9; x++) this.addSlotToContainer(new Slot(player, x, 8 + x * 18, top + 58));
        }

        @Override
        public ItemStack slotClick(int id, int drag, ClickType type, EntityPlayer p) {
            if (id >= 0 && id < this.rows * 2) {
                ItemStack cursor = p.inventory.getItemStack();
                ItemStack set = cursor.isEmpty() ? ItemStack.EMPTY : cursor.copy().splitStack(1);
                this.inv.setInventorySlotContents(id, set);
                this.holder.ghosts()[id] = set;
                this.holder.ghostsChanged();
                return ItemStack.EMPTY;
            }
            return super.slotClick(id, drag, type, p);
        }

        @Override
        public ItemStack transferStackInSlot(EntityPlayer p, int index) { return ItemStack.EMPTY; }

        @Override
        public boolean canInteractWith(EntityPlayer p) { return p.world.isRemote || Net.near((net.minecraft.entity.player.EntityPlayerMP) p, this.pos, 12); }
    }

    public static class Handler implements IGuiHandler {
        @Override
        public Object getServerGuiElement(int id, EntityPlayer p, World w, int x, int y, int z) {
            TileEntity te = w.getTileEntity(new BlockPos(x, y, z));
            if (id == Extras.GUI_VAULT) return te instanceof Extras.VaultTE ? new Extras.VaultMenu(p.inventory, (Extras.VaultTE) te) : null;
            return te instanceof Holder ? new Menu(p.inventory, (Holder) te, te.getPos()) : null;
        }

        @Override
        public Object getClientGuiElement(int id, EntityPlayer p, World w, int x, int y, int z) {
            TileEntity te = w.getTileEntity(new BlockPos(x, y, z));
            if (id == Extras.GUI_VAULT) return te instanceof Extras.VaultTE ? new com.pride.gizmos.client.Pad.VaultScreen(new Extras.VaultMenu(p.inventory, (Extras.VaultTE) te)) : null;
            return te instanceof Holder ? new com.pride.gizmos.client.Screens.GhostScreen(new Menu(p.inventory, (Holder) te, te.getPos())) : null;
        }
    }
}
