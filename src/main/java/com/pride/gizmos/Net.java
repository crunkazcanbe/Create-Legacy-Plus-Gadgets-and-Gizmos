package com.pride.gizmos;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.relauncher.Side;
import nl.melonstudios.create.util.ShipSpace;

/** packets: settings, node graph, remote / seat keys, staff, schedule edits (C2S); claw contents (S2C) */
public final class Net {
    private Net() { }

    static void register() {
        int id = 0;
        Gizmos.NET.registerMessage(CfgSet.H.class, CfgSet.class, id++, Side.SERVER);
        Gizmos.NET.registerMessage(GraphSave.H.class, GraphSave.class, id++, Side.SERVER);
        Gizmos.NET.registerMessage(Keys.H.class, Keys.class, id++, Side.SERVER);
        Gizmos.NET.registerMessage(Staff.H.class, Staff.class, id++, Side.SERVER);
        Gizmos.NET.registerMessage(ItemTag.H.class, ItemTag.class, id++, Side.SERVER);
        Gizmos.NET.registerMessage(LoadClaws.H.class, LoadClaws.class, id++, Side.CLIENT);
        Gizmos.NET.registerMessage(Hud.H.class, Hud.class, id++, Side.CLIENT);
        Gizmos.NET.registerMessage(Read.H.class, Read.class, id++, Side.SERVER);
        Gizmos.NET.registerMessage(ReadOut.H.class, ReadOut.class, id++, Side.CLIENT);
    }

    /** a player may edit a block this close (ship blocks count from where the ship really is) */
    static boolean near(EntityPlayerMP p, BlockPos pos, double range) {
        return p.world.isBlockLoaded(pos) && ShipSpace.distSq(p, pos) < range * range;
    }

    public static class CfgSet implements IMessage {
        BlockPos pos; String key, value;

        public CfgSet() { }

        public CfgSet(BlockPos pos, String key, String value) { this.pos = pos; this.key = key; this.value = value; }

        @Override
        public void fromBytes(ByteBuf b) { this.pos = BlockPos.fromLong(b.readLong()); this.key = ByteBufUtils.readUTF8String(b); this.value = ByteBufUtils.readUTF8String(b); }

        @Override
        public void toBytes(ByteBuf b) { b.writeLong(this.pos.toLong()); ByteBufUtils.writeUTF8String(b, this.key); ByteBufUtils.writeUTF8String(b, this.value); }

        public static class H implements IMessageHandler<CfgSet, IMessage> {
            @Override
            public IMessage onMessage(CfgSet m, MessageContext ctx) {
                EntityPlayerMP p = ctx.getServerHandler().player;
                p.getServerWorld().addScheduledTask(() -> {
                    if (!near(p, m.pos, 12) && !boundRemote(p, m.pos)) return;
                    TileEntity te = p.world.getTileEntity(m.pos);
                    if (te instanceof Cfg.Holder && ((Cfg.Holder) te).cfg().set(m.key, m.value)) ((Cfg.Holder) te).cfgChanged();
                });
                return null;
            }
        }
    }

    /** the node editor's Save (also from a bound Portable ACC, any distance in the same dimension) */
    public static class GraphSave implements IMessage {
        BlockPos pos; NBTTagCompound graph;

        public GraphSave() { }

        public GraphSave(BlockPos pos, NBTTagCompound graph) { this.pos = pos; this.graph = graph; }

        @Override
        public void fromBytes(ByteBuf b) { this.pos = BlockPos.fromLong(b.readLong()); this.graph = ByteBufUtils.readTag(b); }

        @Override
        public void toBytes(ByteBuf b) { b.writeLong(this.pos.toLong()); ByteBufUtils.writeTag(b, this.graph); }

        public static class H implements IMessageHandler<GraphSave, IMessage> {
            @Override
            public IMessage onMessage(GraphSave m, MessageContext ctx) {
                EntityPlayerMP p = ctx.getServerHandler().player;
                p.getServerWorld().addScheduledTask(() -> {
                    if (m.graph == null || !(near(p, m.pos, 12) || boundRemote(p, m.pos))) return;
                    TileEntity te = p.world.getTileEntity(m.pos);
                    if (te instanceof Control.AccTE) {
                        Parity.backup((Control.AccTE) te);
                        ((Control.AccTE) te).graph = Graph.read(m.graph);
                        ((Control.AccTE) te).sync();
                    }
                });
                return null;
            }
        }
    }

    static boolean boundRemote(EntityPlayerMP p, BlockPos pos) {
        for (EnumHand h : EnumHand.values()) {
            ItemStack s = p.getHeldItem(h);
            if (s.getItem() instanceof GItems.Remote && s.hasTagCompound() && s.getTagCompound().getLong("Bound") == pos.toLong()
                    && s.getTagCompound().getInteger("Dim") == p.world.provider.getDimension()) return true;
        }
        return false;
    }

    /** keys from a portable controller or a ground seat at a controller / joystick */
    public static class Keys implements IMessage {
        BlockPos pos; int keys;

        public Keys() { }

        public Keys(BlockPos pos, int keys) { this.pos = pos; this.keys = keys; }

        @Override
        public void fromBytes(ByteBuf b) { this.pos = BlockPos.fromLong(b.readLong()); this.keys = b.readInt(); }

        @Override
        public void toBytes(ByteBuf b) { b.writeLong(this.pos.toLong()); b.writeInt(this.keys); }

        public static class H implements IMessageHandler<Keys, IMessage> {
            @Override
            public IMessage onMessage(Keys m, MessageContext ctx) {
                EntityPlayerMP p = ctx.getServerHandler().player;
                p.getServerWorld().addScheduledTask(() -> {
                    Entity r = p.getRidingEntity();
                    boolean seated = r instanceof GItems.Seat && ((GItems.Seat) r).block().equals(m.pos);
                    if (!seated && !boundRemote(p, m.pos)) return;
                    TileEntity te = p.world.getTileEntity(m.pos);
                    if (te instanceof Control.ControllerTE) ((Control.ControllerTE) te).remote(m.keys);
                });
                return null;
            }
        }
    }

    /** staff: 0 = pin, +-1 = scroll reach */
    public static class Staff implements IMessage {
        int what;

        public Staff() { }

        public Staff(int what) { this.what = what; }

        @Override
        public void fromBytes(ByteBuf b) { this.what = b.readByte(); }

        @Override
        public void toBytes(ByteBuf b) { b.writeByte(this.what); }

        public static class H implements IMessageHandler<Staff, IMessage> {
            @Override
            public IMessage onMessage(Staff m, MessageContext ctx) {
                EntityPlayerMP p = ctx.getServerHandler().player;
                p.getServerWorld().addScheduledTask(() -> {
                    if (p.getHeldItemMainhand().getItem() != GItems.STAFF) return;
                    if (m.what == 0) GItems.Staff.pin(p); else GItems.Staff.scroll(p, m.what);
                });
                return null;
            }
        }
    }

    /** the held Shipping Schedule's stops from its editor */
    public static class ItemTag implements IMessage {
        int hand; NBTTagCompound tag;

        public ItemTag() { }

        public ItemTag(EnumHand hand, NBTTagCompound tag) { this.hand = hand.ordinal(); this.tag = tag; }

        @Override
        public void fromBytes(ByteBuf b) { this.hand = b.readByte(); this.tag = ByteBufUtils.readTag(b); }

        @Override
        public void toBytes(ByteBuf b) { b.writeByte(this.hand); ByteBufUtils.writeTag(b, this.tag); }

        public static class H implements IMessageHandler<ItemTag, IMessage> {
            @Override
            public IMessage onMessage(ItemTag m, MessageContext ctx) {
                EntityPlayerMP p = ctx.getServerHandler().player;
                p.getServerWorld().addScheduledTask(() -> {
                    ItemStack s = p.getHeldItem(EnumHand.values()[m.hand & 1]);
                    if ((s.getItem() == GItems.SCHEDULE || s.getItem() == FlightControl.NAV_PROFILE) && m.tag != null && m.tag.getSize() < 64) s.setTagCompound(m.tag);
                });
                return null;
            }
        }
    }

    public static class LoadClaws implements IMessage {
        int id; NBTTagCompound tag;

        public LoadClaws() { }

        LoadClaws(Actuators.SlideLoad e) { this.id = e.getEntityId(); this.tag = e.grabbedTag(); }

        @Override
        public void fromBytes(ByteBuf b) { this.id = b.readInt(); this.tag = ByteBufUtils.readTag(b); }

        @Override
        public void toBytes(ByteBuf b) { b.writeInt(this.id); ByteBufUtils.writeTag(b, this.tag); }

        public static class H implements IMessageHandler<LoadClaws, IMessage> {
            @Override
            public IMessage onMessage(LoadClaws m, MessageContext ctx) {
                net.minecraft.client.Minecraft.getMinecraft().addScheduledTask(() -> {
                    net.minecraft.world.World w = Gizmos.proxy.clientWorld();
                    Entity e = w == null ? null : w.getEntityByID(m.id);
                    if (e instanceof Actuators.SlideLoad && m.tag != null) ((Actuators.SlideLoad) e).readGrabbed(m.tag);
                });
                return null;
            }
        }
    }

    /** flight HUD numbers for a pilot: alt, speed, vs, heading, pitch, roll, thrust %, fuel %, alt hold (0/1), alt target, computer on, auto */
    public static class Hud implements IMessage {
        float[] v;

        public Hud() { }

        public Hud(float[] v) { this.v = v; }

        @Override
        public void fromBytes(ByteBuf b) { int n = b.readByte(); this.v = new float[n]; for (int i = 0; i < n; i++) this.v[i] = b.readFloat(); }

        @Override
        public void toBytes(ByteBuf b) { b.writeByte(this.v.length); for (float f : this.v) b.writeFloat(f); }

        public static class H implements IMessageHandler<Hud, IMessage> {
            @Override
            public IMessage onMessage(Hud m, MessageContext ctx) {
                net.minecraft.client.Minecraft.getMinecraft().addScheduledTask(() -> {
                    com.pride.gizmos.client.GClient.hud = m.v;
                    net.minecraft.world.World w = Gizmos.proxy.clientWorld();
                    com.pride.gizmos.client.GClient.hudTime = w == null ? 0 : w.getTotalWorldTime();
                });
                return null;
            }
        }
    }

    /** tablet / portable screens: "what does this block say right now" (any distance, loaded chunks only) */
    public static class Read implements IMessage {
        long pos;

        public Read() { }

        public Read(net.minecraft.util.math.BlockPos pos) { this.pos = pos.toLong(); }

        @Override
        public void fromBytes(ByteBuf b) { this.pos = b.readLong(); }

        @Override
        public void toBytes(ByteBuf b) { b.writeLong(this.pos); }

        public static class H implements IMessageHandler<Read, IMessage> {
            @Override
            public IMessage onMessage(Read m, MessageContext ctx) {
                EntityPlayerMP p = ctx.getServerHandler().player;
                p.getServerWorld().addScheduledTask(() -> {
                    net.minecraft.util.math.BlockPos at = net.minecraft.util.math.BlockPos.fromLong(m.pos);
                    net.minecraft.world.World w = p.world;
                    NBTTagCompound t = new NBTTagCompound();
                    t.setLong("Pos", m.pos);
                    if (!w.isBlockLoaded(at)) t.setString("Name", "(not loaded)");
                    else {
                        t.setString("Name", w.getBlockState(at).getBlock().getLocalizedName());
                        net.minecraft.nbt.NBTTagList l = new net.minecraft.nbt.NBTTagList();
                        for (Base.Line line : Base.readout(w.getTileEntity(at))) l.appendTag(line.write());
                        t.setTag("Lines", l);
                        org.valkyrienskies.mod.common.ships.ship_world.PhysicsObject ship = nl.melonstudios.create.aeronautics.GizmoBridge.ship(w, at);
                        Flight fc = ship == null ? null : Flight.get(ship);
                        if (fc != null) {
                            net.minecraft.nbt.NBTTagList h = new net.minecraft.nbt.NBTTagList();
                            for (float f : Control.hudData(fc, ship)) h.appendTag(new net.minecraft.nbt.NBTTagFloat(f));
                            t.setTag("Hud", h);
                        }
                        net.minecraft.util.math.Vec3d c = nl.melonstudios.create.util.ShipSpace.center(w, at);     // a ship's block: where it really is
                        t.setString("Where", (int) Math.floor(c.x) + " " + (int) Math.floor(c.y) + " " + (int) Math.floor(c.z));
                        t.setInteger("Dist", (int) Math.sqrt(p.getDistanceSq(c.x, c.y, c.z)));
                    }
                    Gizmos.NET.sendTo(new ReadOut(t), p);
                });
                return null;
            }
        }
    }

    public static class ReadOut implements IMessage {
        NBTTagCompound tag;

        public ReadOut() { }

        public ReadOut(NBTTagCompound tag) { this.tag = tag; }

        @Override
        public void fromBytes(ByteBuf b) { this.tag = ByteBufUtils.readTag(b); }

        @Override
        public void toBytes(ByteBuf b) { ByteBufUtils.writeTag(b, this.tag); }

        public static class H implements IMessageHandler<ReadOut, IMessage> {
            @Override
            public IMessage onMessage(ReadOut m, MessageContext ctx) {
                net.minecraft.client.Minecraft.getMinecraft().addScheduledTask(() -> com.pride.gizmos.client.Pad.got(m.tag));
                return null;
            }
        }
    }
}
