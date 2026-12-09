package com.pride.gizmos;

import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.MathHelper;
import nl.melonstudios.create.aeronautics.AeroForces;
import nl.melonstudios.create.aeronautics.GizmoBridge;
import org.joml.Matrix3d;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.mod.common.ships.ship_world.PhysicsObject;
import valkyrienwarfare.api.TransformType;

import javax.annotation.Nullable;
import net.minecraft.util.math.BlockPos;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The flight computer of one ship (in the spirit of Flight Control / G&G's Ship Control Module, written from scratch):
 * reads the pilot's keys or an autopilot command, and turns them into
 * - per-direction thrust levels for every AUTO thruster, from where each one points (6 ship-space bins; a bin's level
 *   is the force the ship needs that way / what all thrusters pushing that way can give), with gravity compensation
 *   through an integrator (so balloons / burners carrying part of the weight just lower it);
 * - attitude: auto-level (or held pitch / roll targets), heading hold, yaw rate from A/D, RCS yaw demand;
 * - altitude hold, hover (brake to a stop when no key is held), max speed, climb rate.
 * Runs on the VS physics thread as an extra force source of the ship's Physics Assembler (AeroForces.EXTRA).
 */
public final class Flight implements AeroForces.Source {
    static final Map<UUID, Flight> SHIPS = new ConcurrentHashMap<>();

    final UUID id;
    /** last server tick something (thruster, controller, ACC) touched this computer */
    volatile long seen;

    // ------------------------------------------------ commands (server -> physics)
    /** pilot keys (GizmoBridge bits), -1 = no pilot */
    volatile int keys = -1;
    /** a controller / ACC on board wants the computer on (hover when idle) */
    volatile long controllerTick = -100;
    volatile boolean levelOn = true, holdAlt, holdHeading = true, hover = true;
    volatile double altTarget = Double.NaN, headingTarget = Double.NaN, pitchTarget, rollTarget;
    volatile double maxSpeed = 14, climbRate = 6, boost = 1.6;
    /** autopilot: wanted world velocity (x, y, z) or null; and a yaw target in degrees (NaN = keep) */
    @Nullable
    volatile double[] autoVel;
    volatile double autoHeading = Double.NaN;
    /** node graph overrides: thruster group name -> 0..1 */
    final Map<String, Double> groups = new ConcurrentHashMap<>();
    volatile long groupsTick = -100;
    /** motion trails (wing tips) on/off - client effect setting copied from the controller */
    volatile boolean trails;

    // ------------------------------------------------ capacity (server, summed by thrusters each tick)
    private final double[] capAcc = new double[6];
    private long capTick = -1;
    volatile double[] cap = new double[6];

    // ------------------------------------------------ outputs (physics -> server / HUD)
    volatile double[] bins = new double[6];
    volatile double rcsYaw;
    volatile double mass, alt, speed, vs, heading, pitch, roll, yawRate, liftIntegral = Double.NaN;
    volatile double comX, comY, comZ;
    volatile boolean running;
    private int dbg;

    private Flight(UUID id) { this.id = id; }

    /** the computer of this ship (created + hooked into the ship's force hub on first use) */
    static Flight of(PhysicsObject ship, long tick) {
        Flight f = SHIPS.computeIfAbsent(ship.getUuid(), k -> {
            Flight n = new Flight(k);
            List<AeroForces.Source> l = AeroForces.EXTRA.computeIfAbsent(k, x -> new CopyOnWriteArrayList<>());
            l.add(n);
            return n;
        });
        f.seen = tick;
        return f;
    }

    @Nullable
    static Flight get(@Nullable PhysicsObject ship) { return ship == null ? null : SHIPS.get(ship.getUuid()); }

    /** server tick housekeeping: forget computers of ships nobody touched for 10 s */
    static void cleanup(long tick) {
        SHIPS.values().removeIf(f -> {
            if (tick - f.seen < 200 && f.seen <= tick) return false;
            List<AeroForces.Source> l = AeroForces.EXTRA.get(f.id);
            if (l != null) l.remove(f);
            return true;
        });
    }

    /** a thruster's share of the push in one ship-space direction (bin = EnumFacing index of the push) */
    void capacity(long tick, int bin, double newtons) {
        synchronized (this.capAcc) {
            if (tick != this.capTick) {
                this.cap = this.capAcc.clone();
                java.util.Arrays.fill(this.capAcc, 0);
                this.capTick = tick;
            }
            this.capAcc[bin] += newtons;
        }
    }

    boolean active(long tick) { return this.keys >= 0 || this.autoVel != null || tick - this.controllerTick < 10; }

    /** level 0..1 for an AUTO thruster pushing the ship toward `push` (ship space) */
    double binLevel(EnumFacing push) { return this.bins[push.getIndex()]; }

    // ------------------------------------------------ per-thruster trim (thrust shared out by position, like a flight controller)
    private final List<double[]> engAcc = new java.util.ArrayList<>();
    private long engTick = -1;
    volatile List<double[]> engines = new java.util.ArrayList<>();
    final Map<BlockPos, Double> trimmed = new ConcurrentHashMap<>();

    /** an AUTO engine at pos (ship space) pushing along `push` with `newtons` at full */
    void engine(long tick, BlockPos pos, EnumFacing push, double newtons) {
        synchronized (this.engAcc) {
            if (tick != this.engTick) {
                this.engines = new java.util.ArrayList<>(this.engAcc);
                this.engAcc.clear();
                this.engTick = tick;
            }
            this.engAcc.add(new double[]{pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, push.getIndex(), newtons});
        }
    }

    /** this engine's level: its direction's share, trimmed by where it sits so the thrust also holds the attitude */
    double level(BlockPos pos, EnumFacing push) {
        Double d = this.trimmed.get(pos);
        return d != null ? d : this.binLevel(push);
    }

    @Nullable
    Double group(String name, long tick) {
        if (name.isEmpty() || tick - this.groupsTick > 10) return null;
        return this.groups.get(name);
    }

    // ================================================================== physics thread
    @Override
    public void physics(AeroForces.Phys p) {
        PhysicsObject ship = p.ship;
        Vector3d vel = p.calc.getLinearVelocity();
        Vector3d w = p.calc.getAngularVelocity();
        Vector3dc comL = p.calc.getPhysCenterOfMass();
        if (vel == null || w == null || comL == null) return;
        double m = p.mass();
        Vector3d com = p.worldPos(comL);
        Vector3dc fl = p.forward();
        Vector3d fwdL = fl == null ? new Vector3d(0, 0, 1) : new Vector3d(fl);
        Vector3d fwd = p.worldDir(fwdL), up = p.worldDir(new Vector3d(0, 1, 0));
        Vector3d right = new Vector3d(fwd).cross(up);
        double heading = Math.toDegrees(Math.atan2(-fwd.x, fwd.z));
        this.mass = m;
        this.comX = com.x; this.comY = com.y; this.comZ = com.z;
        this.alt = com.y;
        this.speed = vel.length();
        this.vs = vel.y;
        this.heading = heading;
        this.pitch = Math.toDegrees(Math.asin(MathHelper.clamp(fwd.y, -1, 1)));
        this.roll = Math.toDegrees(Math.asin(MathHelper.clamp(-right.y, -1, 1)));
        this.yawRate = w.dot(up);

        long tick = ship.getWorld().getTotalWorldTime();
        boolean on = this.active(tick);
        this.running = on;
        if (!on) { java.util.Arrays.fill(this.bins, 0); this.rcsYaw = 0; this.liftIntegral = Double.NaN; return; }
        int k = this.keys;
        boolean piloted = k >= 0;
        double dt = Math.max(1e-3, p.calc.getPhysicsTimeDeltaPerPhysTick());

        // ---------------- wanted velocity
        double[] auto = this.autoVel;
        Vector3d want = new Vector3d();
        double fwdKey = piloted ? ((k & GizmoBridge.FORWARD) != 0 ? 1 : 0) - ((k & GizmoBridge.BACK) != 0 ? 1 : 0) : 0;
        double upKey = piloted ? ((k & GizmoBridge.UP) != 0 ? 1 : 0) - ((k & GizmoBridge.DOWN) != 0 ? 1 : 0) : 0;
        double turnKey = piloted ? ((k & GizmoBridge.LEFT) != 0 ? 1 : 0) - ((k & GizmoBridge.RIGHT) != 0 ? 1 : 0) : 0;
        if (auto != null && fwdKey == 0 && upKey == 0) want.set(auto[0], auto[1], auto[2]);
        else {
            Vector3d flat = new Vector3d(fwd.x, 0, fwd.z);
            if (flat.lengthSquared() > 1e-6) flat.normalize();
            double sp = this.maxSpeed * (piloted && (k & GizmoBridge.SPRINT) != 0 ? this.boost : 1);
            want.set(flat.mul(fwdKey * sp));
            if (this.holdAlt && (Double.isNaN(this.altTarget) || upKey != 0)) this.altTarget = com.y;   // Space / X move the held altitude
            if (upKey != 0) want.y = upKey * this.climbRate;
            else if (this.holdAlt && !Double.isNaN(this.altTarget)) want.y = MathHelper.clamp((this.altTarget - com.y) * 0.6, -this.climbRate, this.climbRate);
            if (!this.hover && fwdKey == 0) { want.x = vel.x; want.z = vel.z; }   // coast instead of braking
        }

        // ---------------- acceleration: PI on vertical speed (integrator = weight the thrusters must carry), P sideways
        if (Double.isNaN(this.liftIntegral)) this.liftIntegral = 9.81;
        double ey = want.y - vel.y;
        double li = MathHelper.clamp(this.liftIntegral + ey * 1.2 * dt, 0, 20);
        this.liftIntegral = li;
        Vector3d acc = new Vector3d((want.x - vel.x) * 1.6, ey * 2.0 + li, (want.z - vel.z) * 1.6);
        double h = Math.sqrt(acc.x * acc.x + acc.z * acc.z);
        if (h > 8) { acc.x *= 8 / h; acc.z *= 8 / h; }
        Vector3d force = acc.mul(m);
        Vector3d local = new Vector3d(force);
        ship.getShipTransformationManager().getCurrentPhysicsTransform().transformDirection(local, TransformType.GLOBAL_TO_SUBSPACE);
        double[] cap = this.cap, out = new double[6];
        for (EnumFacing f : EnumFacing.VALUES) {
            double need = local.x * f.getFrontOffsetX() + local.y * f.getFrontOffsetY() + local.z * f.getFrontOffsetZ();
            out[f.getIndex()] = need <= 0 || cap[f.getIndex()] <= 0 ? 0 : Math.min(1, need / cap[f.getIndex()]);
        }
        this.bins = out;

        // what the thrusters cannot give sideways, a tilt of the whole ship gives (quadcopter style, max 25 deg)
        Vector3d got = new Vector3d();
        for (EnumFacing f : EnumFacing.VALUES) {
            double n = out[f.getIndex()] * cap[f.getIndex()];
            got.add(f.getFrontOffsetX() * n, f.getFrontOffsetY() * n, f.getFrontOffsetZ() * n);
        }
        Vector3d residual = new Vector3d(local).sub(got);
        ship.getShipTransformationManager().getCurrentPhysicsTransform().transformDirection(residual, TransformType.SUBSPACE_TO_GLOBAL);
        Vector3d tilt = new Vector3d(residual.x / m, 0, residual.z / m);
        double tl = tilt.length(), maxTilt = 9.81 * Math.tan(Math.toRadians(25));
        if (tl > maxTilt) tilt.mul(maxTilt / tl);
        if (cap[EnumFacing.UP.getIndex()] <= 0) tilt.set(0, 0, 0);      // nothing lifts: tilting would not help
        if (Gizmos.Conf.debugFlight && ++this.dbg % 300 == 0)
            Gizmos.LOG.info("flight {} vel {} want {} localF {} cap {} bins {} tilt {} up {} keys {}", this.id, vel, want, local,
                    java.util.Arrays.toString(cap), java.util.Arrays.toString(out), tilt, up, k);

        // ---------------- attitude: level / held pitch+roll, heading hold, yaw rate
        Vector3d attTorque = this.levelOn ? this.attitude(p, up, fwd, w, this.pitchTarget, this.rollTarget, tilt) : new Vector3d();
        double yawWant;
        if (turnKey != 0) { yawWant = turnKey * 0.6; this.headingTarget = Double.NaN; }
        else {
            double target = !Double.isNaN(this.autoHeading) ? this.autoHeading : this.headingTarget;
            if (Double.isNaN(target) && this.holdHeading) { this.headingTarget = heading; target = heading; }
            yawWant = Double.isNaN(target) ? 0 : MathHelper.clamp(-MathHelper.wrapDegrees(target - heading) * 0.04, -0.6, 0.6);   // MC yaw grows turning right; + yaw rate = left
        }
        double yawErr = yawWant - this.yawRate;
        this.rcsYaw = MathHelper.clamp(yawErr * 2, -1, 1);
        Matrix3d inertia = p.calc.getPhysMOITensor();
        if (inertia != null && !(piloted && turnKey != 0)) {         // a seated pilot's A/D is turned by the helm itself
            Vector3d yawAlpha = new Vector3d(up).mul((yawWant - this.yawRate) * 3.0);
            attTorque.add(inertia.transform(yawAlpha, new Vector3d()));
        }
        this.share(p, comL, out, attTorque);
    }

    /**
     * Thrust sharing by position: each AUTO engine's level is its direction's level plus a trim, chosen (least squares)
     * so all engines together also make the attitude torque and cancel the twist an off-centre centre of mass gives
     * equal thrust. What the engines cannot make is added as a gyro torque.
     */
    private void share(AeroForces.Phys p, Vector3dc comL, double[] base, Vector3d torqueWorld) {
        List<double[]> eng = this.engines;
        Vector3d need = new Vector3d(torqueWorld);
        p.ship.getShipTransformationManager().getCurrentPhysicsTransform().transformDirection(need, TransformType.GLOBAL_TO_SUBSPACE);
        Vector3d wanted = new Vector3d(need);
        Matrix3d a = new Matrix3d().zero();
        Vector3d[] lever = new Vector3d[eng.size()];
        for (int i = 0; i < eng.size(); i++) {
            double[] e = eng.get(i);
            EnumFacing f = EnumFacing.getFront((int) e[3]);
            Vector3d r = new Vector3d(e[0], e[1], e[2]).sub(comL);
            Vector3d l = r.cross(f.getFrontOffsetX(), f.getFrontOffsetY(), f.getFrontOffsetZ(), new Vector3d());
            lever[i] = l;
            double b = base[(int) e[3]];
            need.sub(new Vector3d(l).mul(b * e[4]));                      // the twist equal levels already make
            double c2 = e[4] * e[4];
            a.m00 += c2 * l.x * l.x; a.m01 += c2 * l.x * l.y; a.m02 += c2 * l.x * l.z;
            a.m10 += c2 * l.y * l.x; a.m11 += c2 * l.y * l.y; a.m12 += c2 * l.y * l.z;
            a.m20 += c2 * l.z * l.x; a.m21 += c2 * l.z * l.y; a.m22 += c2 * l.z * l.z;
        }
        double tr = a.m00 + a.m11 + a.m22;
        if (eng.isEmpty() || tr < 1e-3) {
            this.trimmed.clear();
            p.calc.addTorque(torqueWorld);
            return;
        }
        double eps = tr * 1e-3;
        a.m00 += eps; a.m11 += eps; a.m22 += eps;
        Vector3d lambda = a.invert().transform(new Vector3d(need));
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        Vector3d made = new Vector3d();
        for (int i = 0; i < eng.size(); i++) {
            double[] e = eng.get(i);
            double lv = MathHelper.clamp(base[(int) e[3]] + e[4] * lever[i].dot(lambda), 0, 1);
            made.add(new Vector3d(lever[i]).mul(lv * e[4]));
            BlockPos bp = new BlockPos(e[0], e[1], e[2]);
            this.trimmed.put(bp, lv);
            seen.add(bp);
        }
        this.trimmed.keySet().retainAll(seen);
        // what the engines cannot make (no lever that way, or saturated) comes from the computer's gyro
        Vector3d rest = wanted.sub(made);
        p.ship.getShipTransformationManager().getCurrentPhysicsTransform().transformDirection(rest, TransformType.SUBSPACE_TO_GLOBAL);
        p.calc.addTorque(rest);
    }

    /** torque that turns the deck toward the wanted up vector (level, or tilted by pitch / roll degrees) */
    private Vector3d attitude(AeroForces.Phys p, Vector3d up, Vector3d fwd, Vector3d w, double pitchDeg, double rollDeg, Vector3d tilt) {
        Matrix3d inertia = p.calc.getPhysMOITensor();
        if (inertia == null) return new Vector3d();
        Vector3d flat = new Vector3d(fwd.x, 0, fwd.z);
        if (flat.lengthSquared() < 1e-6) flat.set(0, 0, 1);
        flat.normalize();
        Vector3d side = new Vector3d(flat).cross(0, 1, 0, new Vector3d());
        Vector3d wantUp = new Vector3d(0, 1, 0)
                .rotateAxis(Math.toRadians(pitchDeg), side.x, side.y, side.z)
                .rotateAxis(Math.toRadians(rollDeg), flat.x, flat.y, flat.z);
        wantUp.add(tilt.x / 9.81, 0, tilt.z / 9.81).normalize();
        double wUp = w.dot(up);
        Vector3d err = new Vector3d(up).cross(wantUp);
        Vector3d wTilt = new Vector3d(w).sub(new Vector3d(up).mul(wUp));
        Vector3d alpha = err.mul(5.0).sub(wTilt.mul(3.5));
        return inertia.transform(alpha, new Vector3d());
    }
}
