package com.pride.gizmos;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.nbt.NBTTagCompound;
import org.patryk3211.powergrid.electricity.base.ElectricBlockEntity;
import org.patryk3211.powergrid.electricity.base.HorizontalElectricBlock;
import org.patryk3211.powergrid.electricity.base.ThermalBehaviour;
import org.patryk3211.powergrid.electricity.deviceconnector.IAcceptConnector;
import org.patryk3211.powergrid.electricity.sim.ElectricWire;
import org.patryk3211.powergrid.electricity.wire.powercord.IAcceptCord;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Grid Inlet (only with Create: Power Grid Legacy installed): the ship's connection to a real Power Grid circuit. Put a
 * Device Connector on its side (or plug a power cord in) and wire it like any Power Grid load. It is a variable load:
 * it sets its resistance to draw what the bus asked for at its rated 230 V (R = V^2 / P), and what the circuit really
 * pushes through it (V x I, so a weak or overloaded supply sags) is what the bus gets. Only loaded when Power Grid is.
 */
public final class PgInlet {
    private PgInlet() { }

    public static final double RATED_V = 230;

    public static Block make() {
        InletBlock b = new InletBlock();
        b.setRegistryName(Gizmos.MODID, "grid_inlet");
        b.setUnlocalizedName(Gizmos.MODID + ".grid_inlet");
        b.setCreativeTab(Gizmos.TAB);
        b.setHardness(2.0F);
        return b;
    }

    public static Class<? extends net.minecraft.tileentity.TileEntity> tile() { return InletTE.class; }

    public static class InletBlock extends HorizontalElectricBlock implements IAcceptConnector, IAcceptCord {
        public InletBlock() {
            super(Material.IRON);
            this.tile(InletTE::new);
        }

        @Override
        public boolean isPolarized() { return false; }
    }

    public static class InletTE extends ElectricBlockEntity implements Supply.Source, Base.Readable {
        @Nullable
        ElectricWire wire;
        /** joules received from the circuit, not yet handed out (capped at 1 s worth) */
        double stored, wantJ = 20;
        public double volts, amps;

        @Override
        public void buildCircuit(CircuitBuilder builder) {
            builder.setTerminalCount(2);
            this.wire = builder.connect((float) this.loadOhms(), builder.terminalNode(0), builder.terminalNode(1));
        }

        double loadOhms() {
            double p = Math.max(20, this.wantJ * 20);
            return Math.max(0.5, Math.min(100000, RATED_V * RATED_V / p));
        }

        @Nullable
        @Override
        public ThermalBehaviour specifyThermalBehaviour() { return null; }

        @Override
        public void electricalTick() {
            if (this.wire == null) return;
            this.volts = Math.abs(this.wire.potentialDifference());
            this.amps = Math.abs(this.wire.current());
            double j = this.volts * this.amps / 20.0;
            this.stored = Math.min(Math.max(1000, this.wantJ * 20), this.stored + j);
            double r = this.loadOhms();
            if (Math.abs(r - this.wire.getResistance()) / Math.max(1, r) > 0.05) this.wire.setResistance(r);
        }

        @Override
        public void tick() {
            super.tick();
            if (this.world == null || this.world.isRemote) return;
            Supply.Bus.of(this.world, nl.melonstudios.create.aeronautics.GizmoBridge.ship(this.world, this.pos), this.pos).offer(this);
            if (this.world.getTotalWorldTime() % 20 == 0) {
                net.minecraft.block.state.IBlockState s = this.world.getBlockState(this.pos);
                this.world.notifyBlockUpdate(this.pos, s, s, 3);
            }
        }

        @Override
        public double available() { return this.stored; }

        @Override
        public double volts() { return this.volts; }

        @Override
        public void taken(double joules) { this.stored = Math.max(0, this.stored - joules); }

        @Override
        public void demand(double joules) { this.wantJ = Math.max(1, joules); }

        @Override
        public void readout(List<Base.Line> out) {
            out.add(new Base.Line("gizmos.read.volts", String.format("%.1f V", this.volts), (float) Math.min(1, this.volts / RATED_V)));
            out.add(new Base.Line("gizmos.read.amps", String.format("%.2f A", this.amps), -1));
            out.add(new Base.Line("gizmos.read.power", Supply.fmt(this.volts * this.amps, "W"), -1));
        }

        @Override
        protected void write(NBTTagCompound tag, boolean clientPacket) {
            super.write(tag, clientPacket);
            tag.setDouble("Stored", this.stored);
            tag.setDouble("WantJ", this.wantJ);
            tag.setDouble("V", this.volts);
            tag.setDouble("A", this.amps);
        }

        @Override
        protected void read(NBTTagCompound tag, boolean clientPacket) {
            super.read(tag, clientPacket);
            this.stored = tag.getDouble("Stored");
            this.wantJ = tag.hasKey("WantJ") ? tag.getDouble("WantJ") : 20;
            this.volts = tag.getDouble("V");
            this.amps = tag.getDouble("A");
        }
    }
}
